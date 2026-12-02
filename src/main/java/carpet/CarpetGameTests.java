package carpet;

import carpet.api.settings.CarpetRule;
import carpet.api.settings.InvalidRuleValueException;
import carpet.api.settings.SettingsManager;
import carpet.logging.LoggerRegistry;
import carpet.network.CarpetClient;
import carpet.script.CarpetExpression;
import carpet.script.CarpetScriptHost;
import carpet.script.value.NumericValue;
import carpet.script.value.StringValue;
import carpet.script.value.Value;
import carpet.utils.Translations;
import com.mojang.serialization.MapCodec;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInstance;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.server.loading.ServerModLoader;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * GameTest suite for the NeoForge port.
 *
 * <p>MC 26.1 replaced the old {@code @GameTestHolder}/{@code @GameTest} annotations with a
 * data-driven {@link GameTestInstance} registry. Tests are registered directly on the mod bus
 * through NeoForge's {@link RegisterGameTestsEvent}.</p>
 */
public final class CarpetGameTests
{
    private static final String MOD_ID = "carpet";
    private static final Identifier EMPTY_STRUCTURE = Identifier.withDefaultNamespace("empty");
    private static final Identifier WORLD_STRUCTURE = id("empty_9x5x9");

    private CarpetGameTests()
    {
    }

    public static void register(final RegisterGameTestsEvent event)
    {
        // GameTest instances live in a synced registry. Only register them for the dedicated
        // game-test server, otherwise a normal client/server connection would try to
        // serialize test instances whose TEST_INSTANCE_TYPE codec is not registered.
        if (!ServerModLoader.isGameTestServer())
        {
            return;
        }

        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(
                id("default"),
                new TestEnvironmentDefinition.AllOf()
        );

        // Settings system
        add(event, environment, "settings_rules_loaded", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsRulesLoaded);
        add(event, environment, "settings_known_rules", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsKnownRules);
        add(event, environment, "settings_set_toggle", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsSetToggle);
        add(event, environment, "settings_invalid_value", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsInvalidValue);
        add(event, environment, "settings_command", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsCommand);
        add(event, environment, "settings_rule_observer", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsRuleObserver);
        add(event, environment, "settings_defaults", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsDefaults);
        add(event, environment, "settings_all_rules_valid", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsAllRulesValid);
        add(event, environment, "settings_numeric_rule", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsNumericRule);
        add(event, environment, "commands_registered", 1, EMPTY_STRUCTURE, CarpetGameTests::commandsRegistered);

        // Server I18n integration
        add(event, environment, "translations_default", 1, EMPTY_STRUCTURE, CarpetGameTests::translationsDefault);
        add(event, environment, "translations_console_language", 1, EMPTY_STRUCTURE, CarpetGameTests::translationsConsoleLanguage);
        add(event, environment, "translations_player_language", 1, EMPTY_STRUCTURE, CarpetGameTests::translationsPlayerLanguage);

        // Scarpet
        add(event, environment, "scarpet_arithmetic", 1, EMPTY_STRUCTURE, CarpetGameTests::scarpetArithmetic);
        add(event, environment, "scarpet_functions", 1, EMPTY_STRUCTURE, CarpetGameTests::scarpetFunctions);
        add(event, environment, "scarpet_string", 1, EMPTY_STRUCTURE, CarpetGameTests::scarpetString);
        add(event, environment, "scarpet_list", 1, EMPTY_STRUCTURE, CarpetGameTests::scarpetList);
        add(event, environment, "scarpet_error", 1, EMPTY_STRUCTURE, CarpetGameTests::scarpetError);
        add(event, environment, "scarpet_boolean", 1, EMPTY_STRUCTURE, CarpetGameTests::scarpetBoolean);

        // Rules / world behavior
        add(event, environment, "stackable_shulker_boxes", 1, EMPTY_STRUCTURE, CarpetGameTests::stackableShulkerBoxes);
        add(event, environment, "movable_block_entities", 40, WORLD_STRUCTURE, CarpetGameTests::movableBlockEntities);
        add(event, environment, "piston_push_limit", 40, WORLD_STRUCTURE, CarpetGameTests::pistonPushLimit);
        add(event, environment, "piston_pushes_block", 40, WORLD_STRUCTURE, CarpetGameTests::pistonPushesBlock);
        add(event, environment, "optimized_tnt", 60, WORLD_STRUCTURE, CarpetGameTests::optimizedTnt);

        // Networking
        add(event, environment, "payload_roundtrip", 1, EMPTY_STRUCTURE, CarpetGameTests::payloadRoundtrip);
        add(event, environment, "payload_type_id", 1, EMPTY_STRUCTURE, CarpetGameTests::payloadTypeId);

        // Misc subsystems
        add(event, environment, "extensions_manage", 1, EMPTY_STRUCTURE, CarpetGameTests::extensionsManage);
        add(event, environment, "logger_registry", 1, EMPTY_STRUCTURE, CarpetGameTests::loggerRegistry);
        add(event, environment, "logger_count", 1, EMPTY_STRUCTURE, CarpetGameTests::loggerCount);
    }

    private static void add(
            final RegisterGameTestsEvent event,
            final Holder<TestEnvironmentDefinition<?>> environment,
            final String name,
            final int maxTicks,
            final Identifier structure,
            final Consumer<GameTestHelper> action
    )
    {
        TestData<Holder<TestEnvironmentDefinition<?>>> data =
                new TestData<>(environment, structure, maxTicks, 1, true);
        event.registerTest(id(name), new CarpetTestInstance(data, action));
    }

    private static Identifier id(final String path)
    {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    // ---------------------------------------------------------------------
    // Settings
    // ---------------------------------------------------------------------

    private static void settingsRulesLoaded(final GameTestHelper helper)
    {
        helper.assertTrue(CarpetServer.settingsManager != null, "settings manager not initialized");
        helper.assertTrue(CarpetServer.settingsManager.getCarpetRules().size() > 50,
                "expected a large rule set, got " + CarpetServer.settingsManager.getCarpetRules().size());
        helper.succeed();
    }

    private static void settingsKnownRules(final GameTestHelper helper)
    {
        for (String rule : List.of(
                "fillUpdates", "movableBlockEntities", "fastRedstoneDust", "stackableShulkerBoxes",
                "commandScript", "commandPlayer", "xpNoCooldown", "renewableCoral",
                "tntPrimerMomentumRemoved", "optimizedTNT", "superSecretSetting", "language"
        ))
        {
            helper.assertTrue(CarpetServer.settingsManager.getCarpetRule(rule) != null, "missing rule: " + rule);
        }
        helper.succeed();
    }

    private static void settingsSetToggle(final GameTestHelper helper)
    {
        setRule(helper, "fillUpdates", "false");
        helper.assertTrue(!CarpetSettings.fillUpdates, "fillUpdates should be false");
        setRule(helper, "fillUpdates", "true");
        helper.assertTrue(CarpetSettings.fillUpdates, "fillUpdates should be true");
        helper.succeed();
    }

    private static void settingsInvalidValue(final GameTestHelper helper)
    {
        boolean before = CarpetSettings.fillUpdates;
        try
        {
            CarpetServer.settingsManager.getCarpetRule("fillUpdates").set(source(helper), "definitely_not_a_bool");
            helper.fail("invalid rule value was accepted");
        }
        catch (InvalidRuleValueException expected)
        {
            // expected
        }
        helper.assertTrue(CarpetSettings.fillUpdates == before, "rule value changed after invalid input");
        helper.succeed();
    }

    private static void settingsCommand(final GameTestHelper helper)
    {
        MinecraftServer server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(source(helper), "carpet fillUpdates false");
        helper.assertTrue(!CarpetSettings.fillUpdates, "rule was not updated by command");
        server.getCommands().performPrefixedCommand(source(helper), "carpet fillUpdates true");
        helper.assertTrue(CarpetSettings.fillUpdates, "rule was not restored by command");
        helper.succeed();
    }

    private static void settingsRuleObserver(final GameTestHelper helper)
    {
        AtomicInteger changes = new AtomicInteger();
        SettingsManager.RuleObserver observer = (source, rule, input) -> {
            if ("fillUpdates".equals(rule.name()))
            {
                changes.incrementAndGet();
            }
        };
        SettingsManager.registerGlobalRuleObserver(observer);
        setRule(helper, "fillUpdates", "false");
        setRule(helper, "fillUpdates", "true");
        helper.assertTrue(changes.get() >= 2, "rule observer was not notified, changes=" + changes.get());
        helper.succeed();
    }

    private static void translationsDefault(final GameTestHelper helper)
    {
        String key = "carpet.settings.command.version";
        String direct = com.iafenvoy.server.i18n.ServerI18nReloader.translate("en_us", key);
        helper.assertTrue("version".equals(direct), "Server I18n did not load data/carpet/lang/en_us.json: " + direct);
        String translated = Translations.tr(key);
        helper.assertTrue("version".equals(translated), "Carpet translation lookup is broken: " + translated);
        helper.succeed();
    }

    private static void translationsConsoleLanguage(final GameTestHelper helper)
    {
        String previous = CarpetSettings.language;
        try
        {
            CarpetSettings.language = "zh_cn";
            String translated = Translations.tr("carpet.settings.command.version");
            helper.assertTrue("版本".equals(translated), "configured console language ignored, got " + translated);
            helper.succeed();
        }
        finally
        {
            CarpetSettings.language = previous;
        }
    }

    private static void translationsPlayerLanguage(final GameTestHelper helper)
    {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        ClientInformation defaults = player.clientInformation();
        player.updateOptions(new ClientInformation(
                "zh_cn",
                defaults.viewDistance(),
                defaults.chatVisibility(),
                defaults.chatColors(),
                defaults.modelCustomisation(),
                defaults.mainHand(),
                defaults.textFilteringEnabled(),
                defaults.allowsListing(),
                defaults.particleStatus()
        ));
        var source = player.createCommandSourceStack();
        String translated = Translations.tr(source, "carpet.settings.command.version");
        helper.assertTrue("版本".equals(translated), "player language ignored, got " + translated);
        helper.assertTrue("选项".equals(Translations.tr(source, "carpet.settings.command.options")),
                "options label was not translated");
        helper.assertTrue(Translations.tr(source, "carpet.rule.allowSpawningOfflinePlayers.desc").contains("离线"),
                "rule description was not translated");
        player.discard();
        helper.succeed();
    }

    private static void commandsRegistered(final GameTestHelper helper)
    {
        var root = helper.getLevel().getServer().getCommands().getDispatcher().getRoot();
        for (String command : List.of(
                "carpet", "script", "log", "counter", "spawn", "draw",
                "info", "distance", "perimeterinfo", "profile", "track"
        ))
        {
            helper.assertTrue(root.getChild(command) != null, "missing command: /" + command);
        }
        helper.succeed();
    }

    // ---------------------------------------------------------------------
    // Scarpet
    // ---------------------------------------------------------------------

    private static void scarpetArithmetic(final GameTestHelper helper)
    {
        Value value = eval(helper, "1+2*3");
        helper.assertTrue(value instanceof NumericValue numeric && numeric.getInt() == 7,
                "1+2*3 = " + value.getString());
        helper.succeed();
    }

    private static void scarpetFunctions(final GameTestHelper helper)
    {
        Value value = eval(helper, "max([1,5,3])");
        helper.assertTrue(value instanceof NumericValue numeric && numeric.getInt() == 5,
                "max([1,5,3]) = " + value.getString());
        helper.succeed();
    }

    private static void scarpetString(final GameTestHelper helper)
    {
        Value value = eval(helper, "'car' + 'pet'");
        helper.assertTrue(value instanceof StringValue && "carpet".equals(value.getString()),
                "string result = " + value.getString());
        helper.succeed();
    }

    private static void scarpetList(final GameTestHelper helper)
    {
        Value value = eval(helper, "[1,2,3]");
        helper.assertTrue(value.length() == 3, "list length = " + value.length());
        helper.succeed();
    }

    private static void scarpetError(final GameTestHelper helper)
    {
        try
        {
            eval(helper, "1/0");
            helper.fail("expected scarpet evaluation to fail");
        }
        catch (RuntimeException expected)
        {
            helper.succeed();
        }
    }

    private static Value eval(final GameTestHelper helper, final String expression)
    {
        CarpetScriptHost host = CarpetServer.scriptServer.getAppHostByName(null);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        return new CarpetExpression(null, expression, source(helper), origin)
                .scriptRunCommand(host, origin)
                .getLeft();
    }

    // ---------------------------------------------------------------------
    // Rules / world behavior
    // ---------------------------------------------------------------------

    private static void stackableShulkerBoxes(final GameTestHelper helper)
    {
        setRule(helper, "stackableShulkerBoxes", "true");
        helper.assertTrue(new ItemStack(Items.SHULKER_BOX).getMaxStackSize() == 64,
                "empty shulker box should stack to 64");
        setRule(helper, "stackableShulkerBoxes", "false");
        helper.assertTrue(new ItemStack(Items.SHULKER_BOX).getMaxStackSize() == 1,
                "shulker box should stack to 1 when disabled");
        helper.succeed();
    }

    private static void movableBlockEntities(final GameTestHelper helper)
    {
        setRule(helper, "movableBlockEntities", "true");
        BlockState piston = Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        helper.setBlock(new BlockPos(1, 1, 1), piston);
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.CHEST);
        helper.setBlock(new BlockPos(0, 1, 1), Blocks.REDSTONE_BLOCK);

        helper.runAfterDelay(20, () -> {
            helper.assertBlockPresent(Blocks.CHEST, 3, 1, 1);
            setRule(helper, "movableBlockEntities", "false");
            helper.succeed();
        });
    }

    private static void pistonPushLimit(final GameTestHelper helper)
    {
        // A normal piston can push at most 12 blocks. Sanity-check the rule is exposed and
        // the limit is still enforced by the vanilla resolver.
        setRule(helper, "pushLimit", "2");
        BlockState piston = Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        helper.setBlock(new BlockPos(1, 1, 1), piston);
        for (int x = 2; x <= 4; x++)
        {
            helper.setBlock(new BlockPos(x, 1, 1), Blocks.STONE);
        }
        helper.setBlock(new BlockPos(0, 1, 1), Blocks.REDSTONE_BLOCK);

        helper.runAfterDelay(20, () -> {
            // The third block exceeds the configured limit, so the piston must not extend.
            helper.assertBlockPresent(Blocks.STONE, 2, 1, 1);
            helper.assertBlockPresent(Blocks.STONE, 3, 1, 1);
            setRule(helper, "pushLimit", "12");
            helper.succeed();
        });
    }

    // ---------------------------------------------------------------------
    // Networking
    // ---------------------------------------------------------------------

    private static void payloadRoundtrip(final GameTestHelper helper)
    {
        CompoundTag tag = new CompoundTag();
        tag.putString("hello", "carpet");
        tag.putInt("answer", 42);

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        CarpetClient.CarpetPayload.STREAM_CODEC.encode(buffer, new CarpetClient.CarpetPayload(tag));
        CarpetClient.CarpetPayload decoded = CarpetClient.CarpetPayload.STREAM_CODEC.decode(buffer);

        helper.assertTrue("carpet".equals(decoded.data().getString("hello").orElse("")), "string payload mismatch");
        helper.assertTrue(decoded.data().getInt("answer").orElse(0) == 42, "int payload mismatch");
        helper.succeed();
    }

    private static void payloadTypeId(final GameTestHelper helper)
    {
        helper.assertTrue(id("hello").equals(CarpetClient.CarpetPayload.TYPE.id()),
                "payload id = " + CarpetClient.CarpetPayload.TYPE.id());
        helper.succeed();
    }

    // ---------------------------------------------------------------------
    // Misc
    // ---------------------------------------------------------------------

    private static void extensionsManage(final GameTestHelper helper)
    {
        CarpetExtension extension = new CarpetExtension()
        {
        };
        CarpetServer.manageExtension(extension);
        try
        {
            helper.assertTrue(CarpetServer.extensions.contains(extension), "extension was not registered");
        }
        finally
        {
            CarpetServer.extensions.remove(extension);
        }
        helper.succeed();
    }

    private static void loggerRegistry(final GameTestHelper helper)
    {
        helper.assertTrue(LoggerRegistry.getLoggerNames().contains("tps"), "tps logger missing");
        helper.assertTrue(LoggerRegistry.getLoggerNames().contains("tnt"), "tnt logger missing");
        helper.assertTrue(LoggerRegistry.getLogger("tps") != null, "tps logger is null");
        helper.succeed();
    }

    private static void settingsDefaults(final GameTestHelper helper)
    {
        setRule(helper, "fillUpdates", "true");
        setRule(helper, "movableBlockEntities", "false");
        setRule(helper, "pushLimit", "12");

        helper.assertTrue(CarpetSettings.fillUpdates, "fillUpdates default should be true");
        helper.assertTrue(!CarpetSettings.movableBlockEntities, "movableBlockEntities default should be false");
        helper.assertTrue(!CarpetSettings.fastRedstoneDust, "fastRedstoneDust default should be false");
        helper.assertTrue(!CarpetSettings.xpNoCooldown, "xpNoCooldown default should be false");
        helper.assertTrue(CarpetSettings.pushLimit == 12, "pushLimit default should be 12");
        helper.succeed();
    }

    private static void settingsAllRulesValid(final GameTestHelper helper)
    {
        int checked = 0;
        for (CarpetRule<?> rule : CarpetServer.settingsManager.getCarpetRules())
        {
            helper.assertTrue(rule.name() != null && !rule.name().isEmpty(), "rule with empty name");
            helper.assertTrue(rule.defaultValue() != null, "rule without default: " + rule.name());
            helper.assertTrue(!rule.categories().isEmpty(), "rule without category: " + rule.name());
            checked++;
        }
        helper.assertTrue(checked > 50, "checked only " + checked + " rules");
        helper.succeed();
    }

    private static void settingsNumericRule(final GameTestHelper helper)
    {
        setRule(helper, "pushLimit", "5");
        helper.assertTrue(CarpetSettings.pushLimit == 5, "pushLimit should be 5, got " + CarpetSettings.pushLimit);
        setRule(helper, "pushLimit", "12");
        helper.assertTrue(CarpetSettings.pushLimit == 12, "pushLimit should be reset to 12");
        helper.succeed();
    }

    private static void scarpetBoolean(final GameTestHelper helper)
    {
        Value value = eval(helper, "1 < 2");
        helper.assertTrue(value.getBoolean(), "1 < 2 should be true");
        helper.succeed();
    }

    private static void pistonPushesBlock(final GameTestHelper helper)
    {
        BlockState piston = Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        helper.setBlock(new BlockPos(1, 1, 1), piston);
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(0, 1, 1), Blocks.REDSTONE_BLOCK);

        helper.runAfterDelay(20, () -> {
            helper.assertBlockPresent(Blocks.STONE, 3, 1, 1);
            helper.succeed();
        });
    }

    private static void loggerCount(final GameTestHelper helper)
    {
        helper.assertTrue(LoggerRegistry.getLoggerNames().size() >= 5,
                "expected at least 5 loggers, got " + LoggerRegistry.getLoggerNames().size());
        helper.succeed();
    }

    private static void optimizedTnt(final GameTestHelper helper)
    {
        setRule(helper, "optimizedTNT", "true");
        helper.setBlock(new BlockPos(3, 1, 1), Blocks.OAK_PLANKS);
        PrimedTnt tnt = helper.spawn(EntityType.TNT, new BlockPos(2, 1, 1));
        tnt.setFuse(1);

        helper.runAfterDelay(40, () -> {
            helper.assertBlockNotPresent(Blocks.OAK_PLANKS, 3, 1, 1);
            setRule(helper, "optimizedTNT", "false");
            helper.succeed();
        });
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private static net.minecraft.commands.CommandSourceStack source(final GameTestHelper helper)
    {
        return helper.getLevel().getServer().createCommandSourceStack();
    }

    private static void setRule(final GameTestHelper helper, final String ruleName, final String value)
    {
        CarpetRule<?> rule = CarpetServer.settingsManager.getCarpetRule(ruleName);
        if (rule == null)
        {
            helper.fail("missing rule: " + ruleName);
            return;
        }
        try
        {
            rule.set(source(helper), value);
        }
        catch (InvalidRuleValueException e)
        {
            helper.fail("failed to set " + ruleName + " to " + value + ": " + e.getMessage());
        }
    }

    /**
     * A code-registered {@link GameTestInstance}; the data-driven registry in 26.1 does not
     * require a datapack JSON entry for instances that are added through
     * {@link RegisterGameTestsEvent#registerTest}.
     */
    public static final class CarpetTestInstance extends GameTestInstance
    {
        private final Consumer<GameTestHelper> action;

        public CarpetTestInstance(final TestData<Holder<TestEnvironmentDefinition<?>>> data,
                                  final Consumer<GameTestHelper> action)
        {
            super(data);
            this.action = action;
        }

        @Override
        public void run(final GameTestHelper helper)
        {
            this.action.accept(helper);
        }

        @Override
        public MapCodec<? extends GameTestInstance> codec()
        {
            return MapCodec.unit(this);
        }

        @Override
        protected MutableComponent typeDescription()
        {
            return Component.literal("carpet");
        }
    }
}





