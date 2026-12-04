package carpet.script;

import carpet.script.api.Auxiliary;
import carpet.script.argument.FileArgument;
import carpet.script.argument.FunctionArgument;
import carpet.script.command.CommandArgument;
import carpet.script.command.CommandToken;
import carpet.script.exception.*;
import carpet.script.external.Carpet;
import carpet.script.external.Vanilla;
import carpet.script.utils.AppStoreManager;
import carpet.script.value.*;
import com.google.gson.JsonElement;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.*;
import java.util.Map.Entry;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public class CarpetScriptHost extends ScriptHost {
    public CommandSourceStack responsibleSource;

    private Tag globalState;
    private int saveTimeout;
    public boolean persistenceRequired;
    public double eventPriority;

    public Map<Value, Value> appConfig;
    public Map<String, CommandArgument> appArgTypes;

    public AppStoreManager.StoreNode storeSource;
    CommandDispatcher<CommandSourceStack> commandDispatcher;
    private JavaScripts.Engine jsEngine;

    JavaScripts.Engine javaScript() {
        if (this.jsEngine == null) this.jsEngine = JavaScripts.create();
        return this.jsEngine;
    }

    private CarpetScriptHost(CarpetScriptServer server, @Nullable Module code, boolean perUser, ScriptHost parent,
                             Map<Value, Value> config, Map<String, CommandArgument> argTypes) {
        super(code, server, perUser, parent);
        this.saveTimeout = 0;
        this.persistenceRequired = true;
        if (parent == null && code != null) // app, not a global host
        {
            this.globalState = this.loadState();
        } else if (parent != null) {
            this.persistenceRequired = ((CarpetScriptHost) parent).persistenceRequired;
            this.strict = parent.strict;
        }
        this.appConfig = config;
        this.appArgTypes = argTypes;
        this.storeSource = null;
    }

    static CarpetScriptHost create(CarpetScriptServer scriptServer, @Nullable Module module, boolean perPlayer,
                                   CommandSourceStack source, AppStoreManager.StoreNode storeSource) {
        CarpetScriptHost host = new CarpetScriptHost(scriptServer, module, perPlayer, null, Collections.emptyMap(), new HashMap<>());
        // parse code and convert to expression
        if (module != null) {
            try {
                host.setChatErrorSnooper(source);
                CarpetExpression ex = new CarpetExpression(host.main, module.code(), source, new BlockPos(0, 0, 0));
                host.storeSource = storeSource;
                ex.runJavaScript(host, BlockPos.containing(source.getPosition()), true);
            } catch (CarpetExpressionException e) {
                host.handleErrorWithStack("Error while evaluating JavaScript", e);
                throw new LoadException(e.getMessage());
            } catch (
                    ArithmeticException ae) // is this branch ever reached? Seems like arithmetic exceptions are converted to CEEs earlier
            {
                host.handleErrorWithStack("Math doesn't compute", ae);
                throw new LoadException();
            } catch (StackOverflowError soe) {
                host.handleErrorWithStack("Your thoughts are too deep", soe);
            } finally {
                host.storeSource = null;
            }
        }
        return host;
    }

    private record CommandBinding(Value configKey, FunctionArgument template) {
        FunctionArgument resolve(CarpetScriptHost host) throws CommandSyntaxException {
            if (host.parent == null) return this.template;
            if (host.appConfig.get(StringValue.of("commands")) instanceof MapValue commands) {
                Value spec = commands.getMap().get(this.configKey);
                if (spec != null) return FunctionArgument.fromCommandSpec(host, spec);
            }
            throw CommandArgument.error("Command '" + this.configKey.getString() + "' is missing from this player's app config");
        }
    }

    private static int execute(CommandContext<CommandSourceStack> ctx, String hostName, CommandBinding binding, List<String> paramNames) throws CommandSyntaxException {
        Runnable token = Carpet.startProfilerSection("Script command");
        CarpetScriptServer scriptServer = Vanilla.MinecraftServer_getScriptServer(ctx.getSource().getServer());
        CarpetScriptHost cHost = scriptServer.modules.get(hostName).retrieveOwnForExecution(ctx.getSource());
        FunctionArgument funcSpec = binding.resolve(cHost);
        List<Value> args = new ArrayList<>(paramNames.size() + funcSpec.args.size());
        for (String s : paramNames) {
            args.add(CommandArgument.getValue(ctx, s, cHost));
        }
        args.addAll(funcSpec.args);
        Value response = cHost.handleCommand(ctx.getSource(), funcSpec.function, args);
        int intres = (int) response.readInteger();
        token.run();
        return intres;
    }

    private LiteralArgumentBuilder<CommandSourceStack> addPathToCommand(
            LiteralArgumentBuilder<CommandSourceStack> command,
            List<CommandToken> path,
            CommandBinding binding
    ) throws CommandSyntaxException {
        String hostName = this.main.name();
        List<String> commandArgs = path.stream().filter(t -> t.isArgument).map(t -> t.surface).toList();
        if (path.isEmpty()) {
            return command.executes((c) -> execute(c, hostName, binding, Collections.emptyList()));
        }
        List<CommandToken> reversedPath = new ArrayList<>(path);
        Collections.reverse(reversedPath);
        ArgumentBuilder<CommandSourceStack, ?> argChain = reversedPath.getFirst().getCommandNode(this).executes(c -> execute(c, hostName, binding, commandArgs));
        for (int i = 1; i < reversedPath.size(); i++) {
            argChain = reversedPath.get(i).getCommandNode(this).then(argChain);
        }
        return command.then(argChain);
    }

    private LiteralArgumentBuilder<CommandSourceStack> getNewCommandTree(
            List<Pair<List<CommandToken>, CommandBinding>> entries
    ) throws CommandSyntaxException {
        String hostName = this.main.name();
        LiteralArgumentBuilder<CommandSourceStack> command = literal(hostName).requires(this.getCommandConfigPermissions());
        for (Pair<List<CommandToken>, CommandBinding> commandData : entries) {
            command = this.addPathToCommand(command, commandData.getKey(), commandData.getValue());
        }
        return command;
    }

    private static boolean sourceHasPermissionLevel(CommandSourceStack source, int level) {
        return switch (level) {
            case 0 -> Commands.LEVEL_ALL.check(source.permissions());
            case 1 -> Commands.LEVEL_MODERATORS.check(source.permissions());
            case 2 -> Commands.LEVEL_GAMEMASTERS.check(source.permissions());
            case 3 -> Commands.LEVEL_ADMINS.check(source.permissions());
            case 4 -> Commands.LEVEL_OWNERS.check(source.permissions());
            default -> false;
        };
    }

    private Predicate<CommandSourceStack> getCommandConfigPermissions() throws CommandSyntaxException {
        Value confValue = this.appConfig.get(StringValue.of("command_permission"));
        if (confValue == null) {
            return s -> true;
        }
        if (confValue instanceof final NumericValue number) {
            int level = number.getInt();
            if (level < 1 || level > 4) {
                throw CommandArgument.error("Numeric permission level for custom commands should be between 1 and 4");
            }
            return s -> sourceHasPermissionLevel(s, level);
        }
        if (!(confValue instanceof final FunctionValue fun)) {
            String perm = confValue.getString().toLowerCase(Locale.ROOT);
            return switch (perm) {
                case "ops" -> s -> sourceHasPermissionLevel(s, 2);
                case "server" -> s -> !(s.getEntity() instanceof ServerPlayer);
                case "players" -> s -> s.getEntity() instanceof ServerPlayer;
                case "all" -> s -> true;
                default -> throw CommandArgument.error("Unknown command permission: " + perm);
            };
        }
        String hostName = this.getName();
        return s -> {
            try {
                Runnable token = Carpet.startProfilerSection("Script command");
                CarpetScriptHost cHost = this.scriptServer().modules.get(hostName).retrieveOwnForExecution(s);
                if (!(cHost.appConfig.get(StringValue.of("command_permission")) instanceof FunctionValue permission))
                    return false;
                Value response = cHost.handleCommand(s, permission, Collections.singletonList(
                        (s.getEntity() instanceof ServerPlayer) ? new EntityValue(s.getEntity()) : Value.NULL)
                );
                boolean res = response.getBoolean();
                token.run();
                return res;
            } catch (CommandSyntaxException e) {
                Carpet.Messenger_message(s, "rb Unable to run app command: " + e.getMessage());
                return false;
            }
        };
    }

    @Override
    protected ScriptHost duplicate() {
        return new CarpetScriptHost(this.scriptServer(), this.main, false, this, this.appConfig, new HashMap<>(this.appArgTypes));
    }

    @Override
    protected void setupUserHost(ScriptHost host) {
        CarpetScriptHost child = (CarpetScriptHost) host;
        ServerPlayer player = this.scriptServer().server.getPlayerList().getPlayerByName(child.user);
        CommandSourceStack source = player == null ? this.responsibleSource : player.createCommandSourceStack();
        child.setChatErrorSnooper(source);
        new CarpetExpression(this.main, this.main.code(), source, BlockPos.ZERO)
                .runJavaScript(child, BlockPos.containing(source.getPosition()), true);
        try {
            child.readCustomArgumentTypes();
        } catch (CommandSyntaxException error) {
            throw new CarpetExpressionException(error.getMessage(), null);
        }
        FunctionValue onStart = child.getFunction("__on_start");
        if (onStart != null) {
            child.callNow(onStart, Collections.emptyList());
        }
    }

    @Override
    public void addUserDefinedFunction(Context ctx, Module module, String funName, FunctionValue function) {
        super.addUserDefinedFunction(ctx, module, funName, function);
        if (ctx.host.main != module) {
            return; // not dealing with automatic imports / exports /configs / apps from imports
        }
        if (funName.startsWith("__")) // potential fishy activity
        {
            if (funName.startsWith("__on_")) // here we can make a determination if we want to only accept events from main module.
            {
                // this is nasty, we have the host and function, yet we add it via names, but hey - works for now
                String event = funName.replaceFirst("__on_", "");
                if (CarpetEventServer.Event.byName.containsKey(event)) {
                    this.scriptServer().events.addBuiltInEvent(event, this, function, null);
                }
            } else if (funName.equals("__config")) {
                // needs to be added as we read the code, cause other events may be affected.
                if (!this.readConfig()) {
                    throw new InternalExpressionException("Invalid app config (via '__config()' function)");
                }
            }
        }
    }

    private boolean readConfig() {
        try {
            FunctionValue configFunction = this.getFunction("__config");
            if (configFunction == null) {
                return false;
            }
            Value ret = this.callNow(configFunction, Collections.emptyList());
            if (!(ret instanceof final MapValue map)) {
                return false;
            }
            Map<Value, Value> config = map.getMap();
            if (this.parent != null) {
                this.appConfig = config;
                return true;
            }
            this.setPerPlayer(this.perUser && config.getOrDefault(StringValue.of("scope"), StringValue.of("player"))
                    .getString().equalsIgnoreCase("player"));
            this.persistenceRequired = config.getOrDefault(new StringValue("stay_loaded"), Value.TRUE).getBoolean();
            this.strict = config.getOrDefault(StringValue.of("strict"), Value.FALSE).getBoolean();
            this.eventPriority = config.getOrDefault(new StringValue("event_priority"), Value.ZERO).readDoubleNumber();
            // check requires
            Value loadRequirements = config.get(new StringValue("requires"));
            if (loadRequirements instanceof final FunctionValue functionValue) {
                Value reqResult = this.callNow(functionValue, Collections.emptyList());
                if (reqResult.getBoolean()) // != false or null
                {
                    throw new LoadException(reqResult.getString());
                }
            } else {
                this.checkModVersionRequirements(loadRequirements);
            }
            if (this.storeSource != null) {
                Value resources = config.get(new StringValue("resources"));
                if (resources != null) {
                    if (!(resources instanceof final ListValue list)) {
                        throw new InternalExpressionException("App resources not defined as a list");
                    }
                    for (Value resource : list.getItems()) {
                        AppStoreManager.addResource(this, this.storeSource, resource);
                    }
                }
                Value libraries = config.get(new StringValue("libraries"));
                if (libraries != null) {
                    if (!(libraries instanceof final ListValue list)) {
                        throw new InternalExpressionException("App libraries not defined as a list");
                    }
                    for (Value library : list.getItems()) {
                        AppStoreManager.addLibrary(this, this.storeSource, library);
                    }
                }
            }
            this.appConfig = config;
        } catch (NullPointerException ignored) {
            return false;
        }
        return true;
    }

    static class ListComparator<T extends Comparable<T>> implements Comparator<Pair<List<T>, ?>> {
        @Override
        public int compare(Pair<List<T>, ?> p1, Pair<List<T>, ?> p2) {
            List<T> o1 = p1.getKey();
            List<T> o2 = p2.getKey();
            for (int i = 0; i < Math.min(o1.size(), o2.size()); i++) {
                int c = o1.get(i).compareTo(o2.get(i));
                if (c != 0) {
                    return c;
                }
            }
            return Integer.compare(o1.size(), o2.size());
        }
    }

    // Used to ensure app gets marked as holding command from a central place
    private void registerCommand(LiteralArgumentBuilder<CommandSourceStack> command) {
        this.commandDispatcher = this.scriptServer().server.getCommands().getDispatcher();
        this.commandDispatcher.register(command);
    }

    private void readCustomArgumentTypes() throws CommandSyntaxException {
        // read custom arguments
        Value arguments = this.appConfig.get(StringValue.of("arguments"));
        if (arguments != null) {
            if (!(arguments instanceof final MapValue map)) {
                throw CommandArgument.error("'arguments' element in config should be a map");
            }
            this.appArgTypes.clear();
            for (Map.Entry<Value, Value> typeData : map.getMap().entrySet()) {
                String argument = typeData.getKey().getString();
                Value spec = typeData.getValue();
                if (!(spec instanceof final MapValue specMap)) {
                    throw CommandArgument.error("Spec for '" + argument + "' should be a map");
                }
                Map<String, Value> specData = specMap.getMap().entrySet().stream().collect(Collectors.toMap(e -> e.getKey().getString(), Map.Entry::getValue));
                this.appArgTypes.put(argument, CommandArgument.buildFromConfig(argument, specData, this));
            }
        }
    }

    public Boolean addAppCommands(Consumer<Component> notifier) {
        try {
            this.readCustomArgumentTypes();
        } catch (CommandSyntaxException e) {
            notifier.accept(Carpet.Messenger_compose("r Error when handling of setting up custom argument types: " + e.getMessage()));
            return false;
        }
        if (this.appConfig.get(StringValue.of("commands")) != null) {
            if (this.scriptServer().isInvalidCommandRoot(this.getName())) {
                notifier.accept(Carpet.Messenger_compose("g A command with the app's name already exists in vanilla or an installed mod."));
                return null;
            }
            try {
                LiteralArgumentBuilder<CommandSourceStack> command = this.readCommands();
                if (command != null) {
                    this.registerCommand(command);
                    return true;
                }
                return false;
            } catch (CommandSyntaxException cse) {
                // failed
                notifier.accept(Carpet.Messenger_compose("r Failed to build command system: ", cse.getRawMessage()));
                return null;
            }

        }
        return this.addLegacyCommand(notifier);
    }

    private void checkModVersionRequirements(Value reqs) {
        if (reqs == null) {
            return;
        }
        if (!(reqs instanceof final MapValue map)) {
            throw new InternalExpressionException("`requires` field must be a map of mod dependencies or a function to be executed");
        }

        Map<Value, Value> requirements = map.getMap();
        for (Entry<Value, Value> requirement : requirements.entrySet()) {
            String requiredModId = requirement.getKey().getString();
            String stringPredicate = requirement.getValue().getString();
            Carpet.assertRequirementMet(this, requiredModId, stringPredicate);
        }
    }

    private Boolean addLegacyCommand(Consumer<Component> notifier) {
        if (this.main == null || this.getFunction("__command") == null) {
            return false;
        }

        if (this.scriptServer().isInvalidCommandRoot(this.getName())) {
            notifier.accept(Carpet.Messenger_compose("g A command with the app's name already exists in vanilla or an installed mod."));
            return null;
        }

        Predicate<CommandSourceStack> configValidator;
        try {
            configValidator = this.getCommandConfigPermissions();
        } catch (CommandSyntaxException e) {
            notifier.accept(Carpet.Messenger_compose("rb " + e.getMessage()));
            return null;
        }
        String hostName = this.getName();
        LiteralArgumentBuilder<CommandSourceStack> command = literal(hostName).
                requires(configValidator).
                executes((c) ->
                {
                    CarpetScriptHost targetHost = this.scriptServer().modules.get(hostName).retrieveOwnForExecution(c.getSource());
                    Value response = targetHost.handleInvoke(c.getSource(), "__command", null, "");
                    if (!response.isNull()) {
                        Carpet.Messenger_message(c.getSource(), "gi " + response.getString());
                    }
                    return (int) response.readInteger();
                });

        for (String function : this.globalFunctionNames(this.main, s -> !s.startsWith("_")).sorted().toList()) {
            command = command.
                    then(literal(function).
                            requires((player) -> this.scriptServer().modules.get(hostName).getFunction(function) != null).
                            executes((c) -> {
                                CarpetScriptHost targetHost = this.scriptServer().modules.get(hostName).retrieveOwnForExecution(c.getSource());
                                Value response = targetHost.handleInvoke(c.getSource(), function, null, "");
                                if (!response.isNull()) {
                                    Carpet.Messenger_message(c.getSource(), "gi " + response.getString());
                                }
                                return (int) response.readInteger();
                            }).
                            then(argument("args...", StringArgumentType.greedyString()).
                                    executes((c) -> {
                                        CarpetScriptHost targetHost = this.scriptServer().modules.get(hostName).retrieveOwnForExecution(c.getSource());
                                        Value response = targetHost.handleInvoke(c.getSource(), function, null, StringArgumentType.getString(c, "args..."));
                                        if (!response.isNull()) {
                                            Carpet.Messenger_message(c.getSource(), "gi " + response.getString());
                                        }
                                        return (int) response.readInteger();
                                    })));
        }
        this.registerCommand(command);
        return true;
    }

    private LiteralArgumentBuilder<CommandSourceStack> readCommands() throws CommandSyntaxException {
        Value commands = this.appConfig.get(StringValue.of("commands"));

        if (commands == null) {
            return null;
        }
        if (!(commands instanceof final MapValue map)) {
            throw CommandArgument.error("'commands' element in config should be a map");
        }
        List<Pair<List<CommandToken>, CommandBinding>> commandEntries = new ArrayList<>();

        for (Map.Entry<Value, Value> commandsData : map.getMap().entrySet().stream().sorted(Entry.comparingByKey()).toList()) {
            List<CommandToken> elements = CommandToken.parseSpec(commandsData.getKey().getString(), this);
            FunctionArgument funSpec = FunctionArgument.fromCommandSpec(this, commandsData.getValue());
            commandEntries.add(Pair.of(elements, new CommandBinding(commandsData.getKey(), funSpec)));
        }
        commandEntries.sort(new ListComparator<>());
        if (!this.appConfig.getOrDefault(StringValue.of("allow_command_conflicts"), Value.FALSE).getBoolean()) {
            for (int i = 0; i < commandEntries.size() - 1; i++) {
                List<CommandToken> first = commandEntries.get(i).getKey();
                List<CommandToken> other = commandEntries.get(i + 1).getKey();
                int checkSize = Math.min(first.size(), other.size());
                for (int t = 0; t < checkSize; t++) {
                    CommandToken tik = first.get(t);
                    CommandToken tok = other.get(t);
                    if (tik.isArgument && tok.isArgument && !tik.surface.equals(tok.surface)) {
                        throw CommandArgument.error("Conflicting commands: \n" +
                                " - [" + first.stream().map(tt -> tt.surface).collect(Collectors.joining(" ")) + "] at " + tik.surface + "\n" +
                                " - [" + other.stream().map(tt -> tt.surface).collect(Collectors.joining(" ")) + "] at " + tok.surface + "\n");
                    }
                    if (!tik.equals(tok)) {
                        break;
                    }
                }
            }
        }
        return this.getNewCommandTree(commandEntries);
    }

    @Override
    protected Module getModuleOrLibraryByName(String name) {
        Module module = this.scriptServer().getModule(name, true);
        if (module == null) {
            throw new InternalExpressionException("Unable to locate package: " + name);
        }
        return module;
    }

    @Override
    protected void runModuleCode(Context c, Module module) {
        CarpetContext cc = (CarpetContext) c;
        CarpetExpression ex = new CarpetExpression(module, module.code(), cc.source(), cc.origin());
        ex.runJavaScript(this, cc.origin(), true);
    }

    @Override
    public void delFunction(Module module, String funName) {
        super.delFunction(module, funName);
        // mcarpet
        if (funName.startsWith("__on_")) {
            // this is nasty, we have the host and function, yet we add it via names, but hey - works for now
            String event = funName.replaceFirst("__on_", "");
            this.scriptServer().events.removeBuiltInEvent(event, this, funName);
        }
    }

    public CarpetScriptHost retrieveForExecution(CommandSourceStack source, ServerPlayer player) {
        CarpetScriptHost target = null;
        if (!this.perUser) {
            target = this;
        } else if (player != null) {
            target = (CarpetScriptHost) this.retrieveForExecution(player.getScoreboardName());
        }
        if (target != null && target.errorSnooper == null) {
            target.setChatErrorSnooper(source);
        }
        return target;
    }

    public CarpetScriptHost retrieveOwnForExecution(CommandSourceStack source) throws CommandSyntaxException {
        if (!this.perUser) {
            if (this.errorSnooper == null) {
                this.setChatErrorSnooper(source);
            }
            return this;
        }
        // user based
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            throw new SimpleCommandExceptionType(Component.literal("Cannot run player based apps without the player context")).create();
        }
        CarpetScriptHost userHost = (CarpetScriptHost) this.retrieveForExecution(player.getScoreboardName());
        if (userHost.errorSnooper == null) {
            userHost.setChatErrorSnooper(source);
        }
        return userHost;
    }

    public Value handleInvoke(CommandSourceStack source, String call, List<Integer> coords, String arg) {
        try {
            Runnable token = Carpet.startProfilerSection("Script command");
            Value res = this.invoke(source, call, coords, arg);
            token.run();
            return res;
        } catch (CarpetExpressionException exc) {
            this.handleErrorWithStack("Error while running custom command", exc);
        } catch (ArithmeticException ae) {
            this.handleErrorWithStack("Math doesn't compute", ae);
        } catch (StackOverflowError soe) {
            this.handleErrorWithStack("Your thoughts are too deep", soe);
        }
        return Value.NULL;
    }

    public Value handleCommand(CommandSourceStack source, FunctionValue function, List<Value> args) {
        try {
            return this.scriptServer().events.handleEvents.getWhileDisabled(() -> this.call(source, function, args));
        } catch (CarpetExpressionException exc) {
            this.handleErrorWithStack("Error while running custom command", exc);
        } catch (ArithmeticException ae) {
            this.handleErrorWithStack("Math doesn't compute", ae);
        } catch (StackOverflowError soe) {
            this.handleErrorWithStack("Your thoughts are too deep", soe);
        }
        return Value.NULL;
    }

    public Value invoke(CommandSourceStack source, String name, List<Integer> coordinates, String arguments) {
        this.requireRunning();
        BlockPos pos = BlockPos.containing(source.getPosition());
        CarpetContext context = new CarpetContext(this, source, BlockPos.ZERO);
        CarpetExpression.setPosition(context, source, BlockPos.ZERO, pos);
        return this.scriptServer().events.handleEvents.getWhileDisabled(
                () -> this.javaScript().invoke(context, this.main, name, coordinates, arguments,
                        Vanilla.ServerPlayer_canScriptACE(source)));
    }

    private void requireRunning() {
        if (this.scriptServer().stopAll) {
            throw new CarpetExpressionException("Scripting is paused (use /script resume)", null);
        }
    }

    public Value call(CommandSourceStack source, FunctionValue function, List<Value> argv) {
        this.requireRunning();
        try {
            this.assertAppIntegrity(function.getModule());
            Context context = new CarpetContext(this, source);
            return function.getExpression().evaluatePartial(
                    () -> function.callInContext(context, Context.VOID, argv),
                    context,
                    Context.VOID
            );
        } catch (ExpressionException e) {
            throw new CarpetExpressionException(e.getMessage(), e.stack);
        }
    }

    public Value callUDF(CommandSourceStack source, FunctionValue fun, List<Value> argv) throws IntegrityException {
        return this.callUDF(BlockPos.ZERO, source, fun, argv);
    }

    public Value callUDF(BlockPos origin, CommandSourceStack source, FunctionValue fun, List<Value> argv) throws IntegrityException {
        if (this.scriptServer().stopAll) {
            return Value.NULL;
        }
        try {
            this.assertAppIntegrity(fun.getModule());
            Context context = new CarpetContext(this, source, origin);
            return fun.getExpression().evaluatePartial(
                    () -> fun.callInContext(context, Context.VOID, argv),
                    context,
                    Context.VOID);
        } catch (ExpressionException e) {
            this.handleExpressionException("Callback failed", e);
        } catch (CarpetExpressionException e) {
            this.handleErrorWithStack("JavaScript callback failed", e);
        }
        return Value.NULL;
    }

    public Value callNow(FunctionValue fun, List<Value> arguments) {
        ServerPlayer player = (this.user == null) ? null : this.scriptServer().server.getPlayerList().getPlayerByName(this.user);
        CommandSourceStack source = (player != null) ? player.createCommandSourceStack() : this.scriptServer().server.createCommandSourceStack();
        return this.scriptServer().events.handleEvents.getWhileDisabled(() -> this.callUDF(source, fun, arguments));
    }


    @Override
    public void onClose() {
        super.onClose();
        FunctionValue closing = this.getFunction("__on_close");
        if (closing != null && (this.parent != null || !this.isPerUser()))
        // either global instance of a global task, or
        // user host in player scoped app
        {
            this.callNow(closing, Collections.emptyList());
        }
        if (this.user == null) {

            String markerName = Auxiliary.MARKER_STRING + "_" + ((this.getName() == null) ? "" : this.getName());
            for (ServerLevel world : this.scriptServer().server.getAllLevels()) {
                for (Entity e : world.getEntities(EntityType.ARMOR_STAND, (as) -> as.entityTags().contains(markerName))) {
                    e.discard();
                }
            }
            if (this.saveTimeout > 0) {
                this.dumpState();
            }
        }
    }

    private void dumpState() {
        Module.saveData(this.main, this.globalState, this.scriptServer());
    }

    private Tag loadState() {
        return Module.getData(this.main, this.scriptServer());
    }

    public Tag readFileTag(FileArgument fdesc) {
        if (this.isDefaultApp() && !fdesc.isShared) {
            return null;
        }
        if (fdesc.resource != null) {
            return fdesc.getNbtData(this.main);
        }
        if (this.parent == null) {
            return this.globalState;
        }
        return ((CarpetScriptHost) this.parent).globalState;
    }

    public boolean writeTagFile(Tag tag, FileArgument fdesc) {
        if (this.isDefaultApp() && !fdesc.isShared) {
            return false; // if belongs to an app, cannot be default host.
        }

        if (fdesc.resource != null) {
            return fdesc.saveNbtData(this.main, tag);
        }

        CarpetScriptHost responsibleHost = (this.parent != null) ? (CarpetScriptHost) this.parent : this;
        responsibleHost.globalState = tag;
        if (responsibleHost.saveTimeout == 0) {
            responsibleHost.dumpState();
            responsibleHost.saveTimeout = 200;
        }
        return true;
    }

    public boolean removeResourceFile(FileArgument fdesc) {
        return (!this.isDefaultApp() || fdesc.isShared) && fdesc.dropExistingFile(this.main); //
    }

    public boolean appendLogFile(FileArgument fdesc, List<String> data) {
        return (!this.isDefaultApp() || fdesc.isShared) && fdesc.appendToTextFile(this.main, data); // if belongs to an app, cannot be default host.
    }

    public List<String> readTextResource(FileArgument fdesc) {
        return this.isDefaultApp() && !fdesc.isShared ? null : fdesc.listFile(this.main);
    }

    public JsonElement readJsonFile(FileArgument fdesc) {
        return this.isDefaultApp() && !fdesc.isShared ? null : fdesc.readJsonFile(this.main);
    }

    public Stream<String> listFolder(FileArgument fdesc) {
        return this.isDefaultApp() && !fdesc.isShared ? null : fdesc.listFolder(this.main);
    }

    public boolean applyActionForResource(String path, boolean shared, Consumer<Path> action) {
        FileArgument fdesc = FileArgument.resourceFromPath(this, path, FileArgument.Reason.CREATE, shared);
        return fdesc.findPathAndApply(this.main, action);
    }

    public void tick() {
        if (this.saveTimeout > 0) {
            this.saveTimeout--;
            if (this.saveTimeout == 0) {
                this.dumpState();
            }
        }
    }

    public void setChatErrorSnooper(CommandSourceStack source) {
        this.responsibleSource = source;
        this.errorSnooper = (expr, /*Nullable*/ token, ctx, message) ->
        {
            if (!source.isPlayer()) {
                return null;
            }

            String shebang = message + " in " + expr.getModuleName();
            if (token != null) {
                String[] lines = expr.getCodeString().split("\n");

                if (lines.length > 1) {
                    shebang += " at line " + (token.lineno + 1) + ", pos " + (token.linepos + 1);
                } else {
                    shebang += " at pos " + (token.pos + 1);
                }
                Carpet.Messenger_message(source, "r " + shebang);
                if (lines.length > 1 && token.lineno > 0) {
                    Carpet.Messenger_message(source, withLocals("l", lines[token.lineno - 1], ctx));
                }
                Carpet.Messenger_message(source, withLocals("l", lines[token.lineno].substring(0, token.linepos), ctx), "r  HERE>> ",
                        withLocals("l", lines[token.lineno].substring(token.linepos), ctx));
                if (lines.length > 1 && token.lineno < lines.length - 1) {
                    Carpet.Messenger_message(source, withLocals("l", lines[token.lineno + 1], ctx));
                }
            } else {
                Carpet.Messenger_message(source, "r " + shebang);
            }
            return new ArrayList<>();
        };
    }

    /**
     * <p>Creates a {@link Component} using {@link carper.utils.Messenger} that has the locals in the {@code line} snippet with a hover over
     * tooltip with the value of the local at that location</p>
     *
     * @param line    The line to find references to locals on
     * @param context The {@link Context} to extract the locals from
     * @param format  The format to apply to each part of the line, without the trailing space
     * @return A BaseText of the given line with the given format, that is visibly the same as passing those to Messenger, but with references to the
     * locals in the {@link Context} with a hover over tooltip text
     * @implNote The implementation of this method is far from perfect, and won't detect actual references to variables, but try to find the strings
     * and add the hover effect to anything that equals to any variable name, so short variable names may appear on random positions
     */
    private static Component withLocals(String format, String line, Context context) {
        format += " ";
        List<String> stringsToFormat = new ArrayList<>();
        TreeMap<Integer, String> posToLocal = new TreeMap<>(); //Holds whether a local variable name is found at a specific index
        for (String local : context.variables.keySet()) {
            int pos = line.indexOf(local);
            while (pos != -1) {
                posToLocal.merge(pos, local, (existingLocal, newLocal) ->
                {
                    // Prefer longer variable names at the same position, since else single chars everywhere
                    return newLocal.length() > existingLocal.length() ? local : existingLocal;
                });
                pos = line.indexOf(local, pos + 1);
            }
        }
        int lastPos = 0;
        for (Entry<Integer, String> foundLocal : posToLocal.entrySet()) {
            if (foundLocal.getKey() < lastPos) // system isn't perfect: part of another local
            {
                continue;
            }
            stringsToFormat.add(format + line.substring(lastPos, foundLocal.getKey()));
            stringsToFormat.add(format + foundLocal.getValue());
            Value val = context.variables.get(foundLocal.getValue()).evalValue(context);
            String type = val.getTypeString();
            String value;
            try {
                value = val.getPrettyString();
            } catch (StackOverflowError e) {
                value = "Exception while rendering variable, there seems to be a recursive reference in there";
            }
            stringsToFormat.add("^ Value of '" + foundLocal.getValue() + "' at position (" + type + "): \n"
                    + value);
            lastPos = foundLocal.getKey() + foundLocal.getValue().length();
        }
        if (line.length() != lastPos) {
            stringsToFormat.add(format + line.substring(lastPos));
        }
        return Carpet.Messenger_compose(stringsToFormat.toArray());
    }

    @Override
    public void resetErrorSnooper() {
        this.responsibleSource = null;
        super.resetErrorSnooper();
    }

    public void handleErrorWithStack(String intro, Throwable exception) {
        if (this.responsibleSource != null) {
            if (exception instanceof final CarpetExpressionException cee) {
                cee.printStack(this.responsibleSource);
            }
            String message = exception.getMessage();
            Carpet.Messenger_message(this.responsibleSource, "r " + intro + ((message == null || message.isEmpty()) ? "" : ": " + message));
        } else {
            CarpetScriptServer.LOG.error("{}: {}", intro, exception.getMessage());
        }
    }

    @Override
    public synchronized void handleExpressionException(String message, ExpressionException exc) {
        this.handleErrorWithStack(message, new CarpetExpressionException(exc.getMessage(), exc.stack));
    }

    @Override
    public CarpetScriptServer scriptServer() {
        return (CarpetScriptServer) super.scriptServer();
    }

    @Override
    public boolean canSynchronouslyExecute() {
        return !this.scriptServer().server.isSameThread();
    }
}
