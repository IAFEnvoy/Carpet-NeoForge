package carpet.script;

import carpet.script.exception.LoadException;
import carpet.script.external.Carpet;
import carpet.script.external.Vanilla;
import carpet.script.utils.AppStoreManager;
import carpet.script.value.FunctionValue;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static carpet.script.CarpetEventServer.Event.PLAYER_CONNECTS;
import static carpet.script.CarpetEventServer.Event.PLAYER_DISCONNECTS;

public class CarpetScriptServer extends ScriptServer {
    //make static for now, but will change that later:
    public static final Logger LOG = LoggerFactory.getLogger("CarpetScripts");
    public final MinecraftServer server;
    public CarpetScriptHost globalHost;
    public Map<String, CarpetScriptHost> modules;
    public long tickStart;
    public boolean stopAll;
    public int tickDepth;
    private Set<String> holyMoly;
    public CarpetEventServer events;

    private static final List<Module> BUNDLED_MODULES = List.of(
            Module.carpetNative("camera", false),
            Module.carpetNative("overlay", false),
            Module.carpetNative("event_test", false),
            Module.carpetNative("stats_test", false),
            Module.carpetNative("math", true),
            Module.carpetNative("chunk_display", false),
            Module.carpetNative("ai_tracker", false),
            Module.carpetNative("draw_beta", false),
            Module.carpetNative("shapes", true),
            Module.carpetNative("distance_beta", false)
    );

    public CarpetScriptServer(MinecraftServer server) {
        this.server = server;
        this.init();
    }

    private void init() {
        this.events = new CarpetEventServer(this);
        this.modules = new HashMap<>();
        this.tickStart = 0L;
        this.stopAll = !JavaScripts.isAvailable();
        this.holyMoly = this.server.getCommands().getDispatcher().getRoot().getChildren().stream().map(CommandNode::getName).collect(Collectors.toSet());
        this.globalHost = CarpetScriptHost.create(this, null, false, null, null);
    }

    public void initializeForWorld() {
        if (Vanilla.MinecraftServer_doScriptsAutoload(this.server)) {
            for (String moduleName : this.listAvailableModules(false)) {
                this.addScriptHost(this.server.createCommandSourceStack(), moduleName, true, true, null);
            }
        }
        CarpetEventServer.Event.START.onTick(this.server);
    }

    public Module getModule(String name, boolean allowLibraries) {
        try {
            Path folder = this.server.getWorldPath(LevelResource.ROOT).resolve("scripts");
            if (!Files.exists(folder)) {
                Files.createDirectories(folder);
            }
            try (Stream<Path> folderLister = Files.list(folder)) {
                Optional<Path> scriptPath = folderLister
                        .filter(script -> Files.isRegularFile(script) && Module.matchesPath(script, name, allowLibraries)).min(Comparator.comparing(path -> !Module.isAppPath(path)));
                if (scriptPath.isPresent()) {
                    return Module.fromPath(scriptPath.get());
                }
            }

            Module globalModule = Carpet.fetchGlobalModule(name, allowLibraries);
            if (globalModule != null) {
                return globalModule;
            }
        } catch (IOException e) {
            LOG.error("Exception while loading the app: ", e);
        }
        for (Module moduleData : BUNDLED_MODULES) {
            if (moduleData.name().equalsIgnoreCase(name) && (allowLibraries || !moduleData.library())) {
                return moduleData;
            }
        }
        return null;
    }

    public List<String> listAvailableModules(boolean includeBuiltIns) {
        List<String> moduleNames = new ArrayList<>();
        if (includeBuiltIns) {
            for (Module mi : BUNDLED_MODULES) {
                if (!mi.library() && !mi.name().endsWith("_beta")) {
                    moduleNames.add(mi.name());
                }
            }
        }
        try {
            Path worldScripts = this.server.getWorldPath(LevelResource.ROOT).resolve("scripts");
            if (!Files.exists(worldScripts)) {
                Files.createDirectories(worldScripts);
            }
            try (Stream<Path> folderLister = Files.list(worldScripts)) {
                folderLister
                        .filter(file -> Files.isRegularFile(file) && Module.isAppPath(file))
                        .map(Module::pathName).forEach(moduleNames::add);
            }

            Carpet.addGlobalModules(moduleNames, includeBuiltIns);

        } catch (IOException e) {
            LOG.error("Exception while searching for apps: ", e);
        }
        return moduleNames.stream().distinct().sorted().toList();
    }

    public CarpetScriptHost getAppHostByName(String name) {
        return name == null ? this.globalHost : this.modules.get(name);
    }

    public int addScriptHost(CommandSourceStack source, String name, boolean perPlayer, boolean autoload,
                             AppStoreManager.StoreNode installer) {
        if (!JavaScripts.isAvailable()) return 0;
        Runnable token = Carpet.startProfilerSection("Script load");
        long start = System.nanoTime();
        name = name.toLowerCase(Locale.ROOT);
        boolean reload = this.removeScriptHost(source, name, false);
        Module module = this.getModule(name, false);
        if (module == null) {
            Carpet.Messenger_message(source, "r Failed to add " + name + " app: App not found");
            return 0;
        }
        CarpetScriptHost newHost;
        try {
            newHost = CarpetScriptHost.create(this, module, perPlayer, source, installer);
        } catch (LoadException e) {
            LOG.warn("Could not load JavaScript app {}: {}", name, e.getMessage());
            Carpet.Messenger_message(source, "r Failed to add " + name + " app" + (e.getMessage() == null ? "" : ": " + e.getMessage()));
            return 0;
        }

        this.modules.put(name, newHost);
        if (autoload && !newHost.persistenceRequired) {
            this.removeScriptHost(source, name, false);
            return 0;
        }
        String action = (installer != null) ? (reload ? "reinstalled" : "installed") : (reload ? "reloaded" : "loaded");

        String finalName = name;
        Boolean isCommandAdded = newHost.addAppCommands(s -> {
            LOG.warn("Could not register the command for JavaScript app {}: {}", finalName, s);
            Carpet.Messenger_message(source, "r Failed to add app '" + finalName + "': ", s);
        });
        if (isCommandAdded == null) // error should be dispatched
        {
            this.removeScriptHost(source, name, false);
            return 0;
        } else if (isCommandAdded) {
            Vanilla.MinecraftServer_notifyPlayersCommandsChanged(this.server);
            Carpet.Messenger_message(source, "gi " + name + " app " + action + " with /" + name + " command");
        } else {
            Carpet.Messenger_message(source, "gi " + name + " app " + action);
        }

        if (newHost.isPerUser()) {
            // that will provide player hosts right at the startup
            for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
                newHost.retrieveForExecution(player.createCommandSourceStack(), player);
            }
        } else {
            // global app - calling start now.
            FunctionValue onStart = newHost.getFunction("__on_start");
            if (onStart != null) {
                newHost.callNow(onStart, Collections.emptyList());
            }
        }
        token.run();
        long end = System.nanoTime();
        LOG.info("App {} loaded in {} ms", name, (end - start) / 1000000);
        return 1;
    }

    public boolean isInvalidCommandRoot(String appName) {
        return this.holyMoly.contains(appName);
    }


    boolean removeScriptHost(CommandSourceStack source, String name, boolean notifySource) {
        name = name.toLowerCase(Locale.ROOT);
        CarpetScriptHost host = this.modules.remove(name);
        if (host == null) {
            if (notifySource) {
                Carpet.Messenger_message(source, "r No such app found: ", "wb  " + name);
            }
            return false;
        }
        // stop all events associated with name
        this.events.removeAllHostEvents(host);
        host.onClose();
        if (host.hasCommand) {
            Vanilla.CommandDispatcher_unregisterCommand(this.server.getCommands().getDispatcher(), name);
        }
        Vanilla.MinecraftServer_notifyPlayersCommandsChanged(this.server);
        if (notifySource) {
            Carpet.Messenger_message(source, "gi Removed " + name + " app");
        }
        return true;
    }

    public boolean uninstallApp(CommandSourceStack source, String name) {
        try {
            name = name.toLowerCase(Locale.ROOT);
            Path folder = this.server.getWorldPath(LevelResource.ROOT).resolve("scripts/trash");
            if (!Files.exists(folder)) {
                Files.createDirectories(folder);
            }
            if (!Files.exists(folder.getParent().resolve(name + ".js"))) {
                Carpet.Messenger_message(source, "App doesn't exist in the world scripts folder, so can only be unloaded");
                return false;
            }
            this.removeScriptHost(source, name, false);
            Files.move(folder.getParent().resolve(name + ".js"), folder.resolve(name + ".js"), StandardCopyOption.REPLACE_EXISTING);
            Carpet.Messenger_message(source, "gi Removed " + name + " app");
            return true;
        } catch (IOException exc) {
            Carpet.Messenger_message(source, "rb Failed to uninstall the app");
        }
        return false;
    }

    public void tick() {
        Runnable token;
        token = Carpet.startProfilerSection("Script schedule");
        this.events.handleEvents.getWhileDisabled(() -> {
            this.events.tick();
            return null;
        });
        token.run();
        token = Carpet.startProfilerSection("Script app data");
        for (CarpetScriptHost host : this.modules.values()) {
            host.tick();
        }
        token.run();
    }

    public void onClose() {
        CarpetEventServer.Event.SHUTDOWN.onTick(this.server);
        for (CarpetScriptHost host : this.modules.values()) {
            host.onClose();
            this.events.removeAllHostEvents(host);
        }
        this.stopAll = true;
    }

    public void onPlayerJoin(ServerPlayer player) {
        PLAYER_CONNECTS.onPlayerEvent(player);
        this.modules.values().forEach(h ->
        {
            if (h.isPerUser()) {
                try {
                    h.retrieveOwnForExecution(player.createCommandSourceStack());
                } catch (CommandSyntaxException ignored) {
                }
            }
        });
    }

    @Override
    public Path resolveResource(String suffix) {
        return this.server.getWorldPath(LevelResource.ROOT).resolve("scripts/" + suffix);
    }

    public void onPlayerLoggedOut(ServerPlayer player, Component reason) {
        if (PLAYER_DISCONNECTS.isNeeded()) {
            PLAYER_DISCONNECTS.onPlayerMessage(player, reason.getContents().toString());
        }
    }

    public void reload(MinecraftServer server) {
        CommandSourceStack source = server.createCommandSourceStack();
        Map<String, Boolean> apps = new HashMap<>();
        this.modules.forEach((name, host) -> apps.put(name, host.isPerUser()));
        apps.keySet().forEach(name -> this.removeScriptHost(source, name, false));
        CarpetEventServer.Event.clearAllBuiltinEvents();
        this.init();
        apps.forEach((name, perUser) -> this.addScriptHost(source, name, perUser, false, null));
    }

    public void reAddCommands() {
        this.modules.values().forEach(host -> host.addAppCommands(s -> {
        }));
    }
}
