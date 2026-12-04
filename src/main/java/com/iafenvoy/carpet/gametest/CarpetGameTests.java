package com.iafenvoy.carpet.gametest;

import carpet.CarpetExtension;
import carpet.CarpetServer;
import carpet.CarpetSettings;
import carpet.api.settings.CarpetRule;
import carpet.api.settings.InvalidRuleValueException;
import carpet.api.settings.RuleHelper;
import carpet.api.settings.SettingsManager;
import carpet.helpers.HopperCounter;
import carpet.logging.LoggerRegistry;
import carpet.network.CarpetClient;
import carpet.patches.EntityPlayerMPFake;
import carpet.patches.FakeClientConnection;
import carpet.script.CarpetExpression;
import carpet.script.CarpetScriptHost;
import carpet.script.exception.CarpetExpressionException;
import carpet.script.value.NumericValue;
import carpet.script.value.StringValue;
import carpet.script.value.Value;
import carpet.utils.Translations;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.MapCodec;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInstance;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.server.loading.ServerModLoader;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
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
        add(event, environment, "settings_rule_suggestions", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsRuleSuggestions);
        add(event, environment, "settings_rule_observer", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsRuleObserver);
        add(event, environment, "settings_defaults", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsDefaults);
        add(event, environment, "settings_all_rules_valid", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsAllRulesValid);
        add(event, environment, "settings_numeric_rule", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsNumericRule);
        add(event, environment, "settings_command_permissions", 1, EMPTY_STRUCTURE, CarpetGameTests::settingsCommandPermissions);
        add(event, environment, "commands_registered", 1, EMPTY_STRUCTURE, CarpetGameTests::commandsRegistered);
        CarpetServer.settingsManager.getCarpetRules().stream()
                .sorted(Comparator.comparing(CarpetRule::name))
                .forEach(rule -> add(event, environment, "rules/" + rule.name().toLowerCase(Locale.ROOT),
                        1, EMPTY_STRUCTURE, helper -> CarpetRuleGameTests.verify(helper, rule)));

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
        add(event, environment, "scarpet_scheduled_world_edit", 20, WORLD_STRUCTURE, CarpetGameTests::scarpetScheduledWorldEdit);
        add(event, environment, "scarpet_entity_load_handler", 1, WORLD_STRUCTURE, CarpetGameTests::scarpetEntityLoadHandler);
        add(event, environment, "scarpet_horse_inventory", 1, WORLD_STRUCTURE, CarpetGameTests::scarpetHorseInventory);

        // Rules / world behavior
        add(event, environment, "stackable_shulker_boxes", 1, EMPTY_STRUCTURE, CarpetGameTests::stackableShulkerBoxes);
        add(event, environment, "movable_block_entities", 40, WORLD_STRUCTURE, CarpetGameTests::movableBlockEntities);
        add(event, environment, "piston_push_limit", 1, WORLD_STRUCTURE, CarpetGameTests::pistonPushLimit);
        add(event, environment, "piston_pushes_block", 40, WORLD_STRUCTURE, CarpetGameTests::pistonPushesBlock);
        add(event, environment, "optimized_tnt", 1, WORLD_STRUCTURE, CarpetGameTests::optimizedTnt);
        add(event, environment, "tnt_primer_momentum", 1, WORLD_STRUCTURE, CarpetGameTests::tntPrimerMomentum);
        add(event, environment, "explosion_no_block_damage", 1, WORLD_STRUCTURE, CarpetGameTests::explosionNoBlockDamage);
        add(event, environment, "fill_updates", 1, WORLD_STRUCTURE, CarpetGameTests::fillUpdates);
        add(event, environment, "hopper_counters", 1, WORLD_STRUCTURE, CarpetGameTests::hopperCounters);
        add(event, environment, "xp_no_cooldown", 1, WORLD_STRUCTURE, CarpetGameTests::xpNoCooldown);
        add(event, environment, "behavior/anti_cheat_disabled", 1, EMPTY_STRUCTURE, CarpetRuleBehaviorGameTests::antiCheatDisabled);
        add(event, environment, "behavior/chain_stone", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::chainStone);
        add(event, environment, "behavior/fast_redstone_dust", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::fastRedstoneDust);
        add(event, environment, "behavior/flippin_cactus", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::flippinCactus);
        add(event, environment, "behavior/forceload_limit", 1, EMPTY_STRUCTURE, CarpetRuleBehaviorGameTests::forceloadLimit);
        add(event, environment, "behavior/hardcode_tnt_angle", 1, EMPTY_STRUCTURE, CarpetRuleBehaviorGameTests::hardcodeTntAngle);
        add(event, environment, "behavior/lightning_kills_drops_fix", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::lightningKillsDropsFix);
        add(event, environment, "behavior/liquid_damage_disabled", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::liquidDamageDisabled);
        add(event, environment, "behavior/missing_tools", 1, EMPTY_STRUCTURE, CarpetRuleBehaviorGameTests::missingTools);
        add(event, environment, "behavior/movable_amethyst", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::movableAmethyst);
        add(event, environment, "behavior/quasi_connectivity", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::quasiConnectivity);
        add(event, environment, "behavior/rail_power_limit", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::railPowerLimit);
        add(event, environment, "behavior/renewable_blackstone", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::renewableBlackstone);
        add(event, environment, "behavior/renewable_coral", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::renewableCoral);
        add(event, environment, "behavior/renewable_deepslate", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::renewableDeepslate);
        add(event, environment, "behavior/renewable_sponges", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::renewableSponges);
        add(event, environment, "behavior/rotator_block", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::rotatorBlock);
        add(event, environment, "behavior/sculk_sensor_range", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::sculkSensorRange);
        add(event, environment, "behavior/silverfish_drop_gravel", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::silverfishDropGravel);
        add(event, environment, "behavior/structure_block_limit", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::structureBlockLimit);
        add(event, environment, "behavior/tnt_do_not_update", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::tntDoNotUpdate);
        add(event, environment, "behavior/xp_from_explosions", 1, WORLD_STRUCTURE, CarpetRuleBehaviorGameTests::xpFromExplosions);

        // Player commands
        add(event, environment, "fake_player_lifecycle", 120, WORLD_STRUCTURE, CarpetGameTests::fakePlayerLifecycle);

        // Networking
        add(event, environment, "payload_roundtrip", 1, EMPTY_STRUCTURE, CarpetGameTests::payloadRoundtrip);
        add(event, environment, "payload_type_id", 1, EMPTY_STRUCTURE, CarpetGameTests::payloadTypeId);

        // Misc subsystems
        add(event, environment, "extensions_manage", 1, EMPTY_STRUCTURE, CarpetGameTests::extensionsManage);
        add(event, environment, "logger_registry", 1, EMPTY_STRUCTURE, CarpetGameTests::loggerRegistry);
        add(event, environment, "logger_count", 1, EMPTY_STRUCTURE, CarpetGameTests::loggerCount);
        add(event, environment, "logger_subscription", 1, EMPTY_STRUCTURE, CarpetGameTests::loggerSubscription);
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
        withRule(helper, "fillUpdates", "false", () -> {
            helper.assertTrue(!CarpetSettings.fillUpdates, "fillUpdates should be false");
            setRule(helper, "fillUpdates", "true");
            helper.assertTrue(CarpetSettings.fillUpdates, "fillUpdates should be true");
        });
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
        withRule(helper, "fillUpdates", "true", () -> {
            helper.assertTrue(runCommand(source(helper), "carpet fillUpdates false") == 1,
                    "/carpet did not accept the new value");
            helper.assertTrue(!CarpetSettings.fillUpdates, "rule was not updated by command");
        });
        helper.succeed();
    }

    private static void settingsCommandPermissions(final GameTestHelper helper)
    {
        withRule(helper, "carpetCommandPermissionLevel", "ops", () -> {
            withRule(helper, "fillUpdates", "true", () -> {
                CommandSourceStack unprivileged = source(helper).withPermission(PermissionSet.NO_PERMISSIONS);
                helper.assertTrue(runCommand(unprivileged, "carpet fillUpdates false") == 0,
                        "a source without permissions changed a rule");
                helper.assertTrue(CarpetSettings.fillUpdates, "the rejected command changed fillUpdates");
            });
        });
        helper.succeed();
    }

    private static void settingsRuleSuggestions(final GameTestHelper helper)
    {
        CommandSourceStack source = source(helper);
        var dispatcher = source.getServer().getCommands().getDispatcher();
        for (String prefix : List.of("carpet ", "carpet setDefault ", "carpet removeDefault "))
        {
            String middle = prefix + "lUpD";
            var middleMatches = dispatcher.getCompletionSuggestions(dispatcher.parse(middle, source)).join().getList();
            helper.assertTrue(middleMatches.stream().anyMatch(suggestion -> suggestion.apply(middle).equals(prefix + "fillUpdates")),
                    "missing canonical completion for /" + middle);

            String query = prefix + "uPdAtE";
            var matches = dispatcher.getCompletionSuggestions(dispatcher.parse(query, source)).join().getList();
            var names = matches.stream().map(suggestion -> suggestion.getText()).toList();
            helper.assertTrue(names.containsAll(List.of("fillUpdates", "tntDoNotUpdate", "updateSuppressionBlock")),
                    "prefix and substring matches should both be suggested for /" + query + ": " + names);
            helper.assertTrue(!names.contains("pushLimit"), "unrelated rule suggested for /" + query);
        }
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
        ServerPlayer player = connectTestPlayer(helper);
        try
        {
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
        }
        finally
        {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void commandsRegistered(final GameTestHelper helper)
    {
        var root = helper.getLevel().getServer().getCommands().getDispatcher().getRoot();
        for (String command : List.of(
                "carpet", "script", "log", "counter", "spawn", "draw",
                "info", "distance", "perimeterinfo", "profile", "track", "player"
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
            eval(helper, "1 % 0");
        }
        catch (CarpetExpressionException expected)
        {
            helper.succeed();
            return;
        }
        helper.fail("expected Scarpet to reject modulo by zero");
    }

    private static void scarpetScheduledWorldEdit(final GameTestHelper helper)
    {
        BlockPos target = new BlockPos(3, 1, 3);
        BlockPos absolute = helper.absolutePos(target);
        String command = "script run schedule(2, _() -> set(%d, %d, %d, 'gold_block'))"
                .formatted(absolute.getX(), absolute.getY(), absolute.getZ());
        runCommand(source(helper), command);
        helper.assertBlockPresent(Blocks.AIR, target);
        helper.succeedWhen(() -> helper.assertBlockPresent(Blocks.GOLD_BLOCK, target));
    }

    private static void scarpetEntityLoadHandler(final GameTestHelper helper)
    {
        Value resultKey = StringValue.of("carpet_gametest_entity_load");
        try
        {
            try
            {
                eval(helper, "entity_load_handler('bat', _(entity) -> null)");
                helper.fail("the legacy one-argument callback was accepted");
            }
            catch (CarpetExpressionException expected)
            {
                helper.assertTrue(expected.getMessage().contains("requires 2"), "unexpected callback error: " + expected.getMessage());
            }
            eval(helper, "entity_load_handler('bat', _(entity, created) -> if(created, "
                    + "system_variable_set('carpet_gametest_entity_load', query(entity, 'uuid'))))");
            var bat = helper.spawn(EntityType.BAT, new BlockPos(3, 2, 3));
            helper.assertTrue(StringValue.of(bat.getStringUUID()).equals(CarpetServer.scriptServer.systemGlobals.get(resultKey)),
                    "the two-argument callback did not receive the newly spawned entity");
            bat.discard();
        }
        finally
        {
            eval(helper, "entity_load_handler('bat', null)");
            CarpetServer.scriptServer.systemGlobals.remove(resultKey);
        }
        helper.succeed();
    }

    private static void scarpetHorseInventory(final GameTestHelper helper)
    {
        var donkey = helper.spawn(EntityType.DONKEY, new BlockPos(3, 2, 3));
        var chestSlot = donkey.getSlot(AbstractHorse.CHEST_SLOT_OFFSET);
        helper.assertTrue(chestSlot != null && chestSlot.set(new ItemStack(Items.CHEST)), "could not equip the donkey with a chest");
        donkey.getInventory().setItem(0, new ItemStack(Items.APPLE, 3));
        String inventory = "inventory_get(entity_id('" + donkey.getStringUUID() + "'), 0)";
        Value result = eval(helper, "get(" + inventory + ", 1)");
        helper.assertTrue(result instanceof NumericValue count && count.getInt() == 3,
                "Scarpet did not read the chest-equipped donkey's inventory: " + result.getString());
        donkey.discard();
        helper.succeed();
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
        ItemStack empty = new ItemStack(Items.BLUE_SHULKER_BOX);
        ItemStack filled = new ItemStack(Items.SHULKER_BOX);
        filled.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND))));
        withRule(helper, "stackableShulkerBoxes", "false", () -> {
            helper.assertTrue(empty.getMaxStackSize() == 1, "empty shulker box should be unstackable when disabled");
            setRule(helper, "stackableShulkerBoxes", "true");
            helper.assertTrue(empty.getMaxStackSize() == 64, "empty dyed shulker box should stack to 64");
            helper.assertTrue(filled.getMaxStackSize() == 1, "a shulker box with contents must remain unstackable");
            setRule(helper, "stackableShulkerBoxes", "16");
            helper.assertTrue(empty.getMaxStackSize() == 16, "empty shulker box should use the custom stack limit");
        });
        helper.succeed();
    }

    private static void movableBlockEntities(final GameTestHelper helper)
    {
        BlockPos pistonPos = new BlockPos(1, 1, 1);
        BlockPos chestPos = pistonPos.east();
        BlockState piston = Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        helper.setBlock(pistonPos, piston);
        helper.setBlock(chestPos, Blocks.CHEST);
        helper.getBlockEntity(chestPos, ChestBlockEntity.class).setItem(4, new ItemStack(Items.DIAMOND, 7));
        BlockPos absolutePiston = helper.absolutePos(pistonPos);
        withRule(helper, "movableBlockEntities", "false", () ->
                helper.assertTrue(!new PistonStructureResolver(helper.getLevel(), absolutePiston, Direction.EAST, true).resolve(),
                        "a chest should block the piston when the rule is disabled"));

        String previous = RuleHelper.toRuleString(CarpetServer.settingsManager.getCarpetRule("movableBlockEntities").value());
        helper.runAfterDelay(8, () -> {
            try
            {
                helper.assertBlockPresent(Blocks.PISTON_HEAD, chestPos);
                ItemStack moved = helper.getBlockEntity(chestPos.east(), ChestBlockEntity.class).getItem(4);
                helper.assertTrue(moved.is(Items.DIAMOND) && moved.getCount() == 7,
                        "the piston did not preserve the chest inventory");
            }
            finally
            {
                setRule(helper, "movableBlockEntities", previous);
            }
            helper.succeed();
        });
        setRule(helper, "movableBlockEntities", "true");
        helper.setBlock(pistonPos.west(), Blocks.REDSTONE_BLOCK);
    }

    private static void pistonPushLimit(final GameTestHelper helper)
    {
        BlockPos pistonPos = new BlockPos(1, 1, 1);
        helper.setBlock(pistonPos, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        for (int x = 2; x <= 4; x++)
        {
            helper.setBlock(new BlockPos(x, 1, 1), Blocks.STONE);
        }

        BlockPos absolutePiston = helper.absolutePos(pistonPos);
        withRule(helper, "pushLimit", "2", () -> {
            var overLimit = new PistonStructureResolver(helper.getLevel(), absolutePiston, Direction.EAST, true);
            helper.assertTrue(!overLimit.resolve(), "the piston accepted three blocks with a push limit of two");
            setRule(helper, "pushLimit", "3");
            var atLimit = new PistonStructureResolver(helper.getLevel(), absolutePiston, Direction.EAST, true);
            helper.assertTrue(atLimit.resolve(), "the piston rejected a line at the push limit");
            helper.assertTrue(atLimit.getToPush().size() == 3, "the piston did not select all three blocks");
        });
        helper.succeed();
    }

    // ---------------------------------------------------------------------
    // Networking
    // ---------------------------------------------------------------------

    private static void payloadRoundtrip(final GameTestHelper helper)
    {
        CompoundTag tag = new CompoundTag();
        tag.putString("hello", "carpet");
        tag.putInt("answer", 42);

        CompoundTag rule = new CompoundTag();
        rule.putString("Value", "false");
        rule.putString("Manager", "carpet");
        rule.putString("Rule", "fillUpdates");
        CompoundTag rules = new CompoundTag();
        rules.put("fillUpdates", rule);
        tag.put("Rules", rules);

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try
        {
            CarpetClient.CarpetPayload.STREAM_CODEC.encode(buffer, new CarpetClient.CarpetPayload(tag));
            CarpetClient.CarpetPayload decoded = CarpetClient.CarpetPayload.STREAM_CODEC.decode(buffer);
            helper.assertTrue(tag.equals(decoded.data()), "payload changed during the round trip: " + decoded.data());
            helper.assertTrue(!buffer.isReadable(), "the payload codec left unread bytes");
        }
        finally
        {
            buffer.release();
        }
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
        var settings = CarpetServer.settingsManager;
        helper.assertTrue(Boolean.TRUE.equals(settings.getCarpetRule("fillUpdates").defaultValue()), "fillUpdates default should be true");
        helper.assertTrue(Boolean.FALSE.equals(settings.getCarpetRule("movableBlockEntities").defaultValue()), "movableBlockEntities default should be false");
        helper.assertTrue(Boolean.FALSE.equals(settings.getCarpetRule("fastRedstoneDust").defaultValue()), "fastRedstoneDust default should be false");
        helper.assertTrue(Boolean.FALSE.equals(settings.getCarpetRule("xpNoCooldown").defaultValue()), "xpNoCooldown default should be false");
        helper.assertTrue(Integer.valueOf(12).equals(settings.getCarpetRule("pushLimit").defaultValue()), "pushLimit default should be 12");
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
        withRule(helper, "pushLimit", "5", () -> {
            helper.assertTrue(CarpetSettings.pushLimit == 5, "pushLimit should be 5");
            runCommand(source(helper), "carpet pushLimit 0");
            helper.assertTrue(CarpetSettings.pushLimit == 5, "pushLimit accepted zero");
            runCommand(source(helper), "carpet pushLimit 1025");
            helper.assertTrue(CarpetSettings.pushLimit == 5, "pushLimit accepted a value above 1024");
            setRule(helper, "pushLimit", "1024");
            helper.assertTrue(CarpetSettings.pushLimit == 1024, "pushLimit rejected its upper boundary");
        });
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

    private static void loggerSubscription(final GameTestHelper helper)
    {
        ServerPlayer player = connectTestPlayer(helper);
        String name = player.getGameProfile().name();
        CommandSourceStack commandSource = player.createCommandSourceStack().withSuppressedOutput();
        try
        {
            helper.assertTrue(runCommand(commandSource, "log tnt full") == 1, "the TNT logger subscription failed");
            var subscriptions = LoggerRegistry.getPlayerSubscriptions(name);
            helper.assertTrue(subscriptions != null && "full".equals(subscriptions.get("tnt")),
                    "the TNT logger did not store the selected option");
            helper.assertTrue(runCommand(commandSource, "log tnt unknown") == 0, "the logger accepted an invalid option");
            helper.assertTrue("full".equals(subscriptions.get("tnt")), "an invalid option changed the subscription");
            helper.assertTrue(runCommand(commandSource, "log tnt clear") == 1, "the TNT logger unsubscribe command failed");
            helper.assertTrue(!subscriptions.containsKey("tnt"), "the TNT logger subscription was not cleared");
        }
        finally
        {
            LoggerRegistry.unsubscribePlayer(name, "tnt");
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void optimizedTnt(final GameTestHelper helper)
    {
        BlockPos target = new BlockPos(4, 2, 4);
        helper.setBlock(target, Blocks.OAK_PLANKS);
        withRule(helper, "optimizedTNT", "true", () -> {
            igniteTnt(helper, target.west());
            helper.assertBlockPresent(Blocks.AIR, target);
        });
        helper.succeed();
    }

    private static void tntPrimerMomentum(final GameTestHelper helper)
    {
        Vec3 pos = helper.absoluteVec(new Vec3(4.5, 2, 4.5));
        withRule(helper, "tntPrimerMomentumRemoved", "false", () -> {
            PrimedTnt vanilla = new PrimedTnt(helper.getLevel(), pos.x, pos.y, pos.z, null);
            helper.assertTrue(vanilla.getDeltaMovement().horizontalDistanceSqr() > 0,
                    "primed TNT should receive horizontal momentum by default");
            setRule(helper, "tntPrimerMomentumRemoved", "true");
            PrimedTnt stationary = new PrimedTnt(helper.getLevel(), pos.x, pos.y, pos.z, null);
            helper.assertTrue(stationary.getDeltaMovement().horizontalDistanceSqr() == 0,
                    "primed TNT still received horizontal momentum");
            helper.assertTrue(stationary.getDeltaMovement().y > 0, "primed TNT lost its initial vertical motion");
        });
        helper.succeed();
    }

    private static void explosionNoBlockDamage(final GameTestHelper helper)
    {
        BlockPos target = new BlockPos(4, 2, 4);
        helper.setBlock(target, Blocks.OAK_PLANKS);
        withRule(helper, "explosionNoBlockDamage", "true", () -> {
            igniteTnt(helper, target.west());
            helper.assertBlockPresent(Blocks.OAK_PLANKS, target);
            setRule(helper, "explosionNoBlockDamage", "false");
            igniteTnt(helper, target.west());
            helper.assertBlockPresent(Blocks.AIR, target);
        });
        helper.succeed();
    }

    private static void igniteTnt(final GameTestHelper helper, final BlockPos pos)
    {
        PrimedTnt tnt = helper.spawn(EntityType.TNT, pos);
        tnt.setFuse(1);
        tnt.tick();
        helper.assertTrue(tnt.isRemoved(), "TNT did not detonate");
    }

    private static void fillUpdates(final GameTestHelper helper)
    {
        BlockPos support = new BlockPos(3, 1, 3);
        helper.setBlock(support, Blocks.STONE);
        helper.setBlock(support.above(), Blocks.TORCH);
        CommandSourceStack commandSource = source(helper).withPosition(Vec3.atCenterOf(helper.absolutePos(support)));
        withRule(helper, "fillUpdates", "false", () -> {
            helper.assertTrue(runCommand(commandSource, "setblock ~ ~ ~ air") == 1, "/setblock did not remove support");
            helper.assertBlockPresent(Blocks.AIR, support);
            helper.assertBlockPresent(Blocks.TORCH, support.above());
            setRule(helper, "fillUpdates", "true");
            helper.setBlock(support, Blocks.STONE);
            helper.assertTrue(runCommand(commandSource, "setblock ~ ~ ~ air") == 1, "/setblock did not remove support");
            helper.assertBlockPresent(Blocks.AIR, support.above());
        });
        helper.succeed();
    }

    private static void hopperCounters(final GameTestHelper helper)
    {
        BlockPos hopperPos = new BlockPos(3, 1, 3);
        BlockState facingWool = Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST);
        helper.setBlock(hopperPos, facingWool);
        helper.setBlock(hopperPos.east(), Blocks.MAGENTA_WOOL);
        HopperBlockEntity hopper = helper.getBlockEntity(hopperPos, HopperBlockEntity.class);
        hopper.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        hopper.setItem(4, new ItemStack(Items.GOLD_INGOT, 5));
        HopperCounter counter = HopperCounter.getCounter(DyeColor.MAGENTA);
        BlockPos absoluteHopper = helper.absolutePos(hopperPos);
        counter.reset(helper.getLevel().getServer());
        try
        {
            withRule(helper, "hopperCounters", "false", () -> {
                HopperBlockEntity.pushItemsTick(helper.getLevel(), absoluteHopper, facingWool, hopper);
                helper.assertTrue(hopper.getItem(0).getCount() == 3 && hopper.getItem(4).getCount() == 5,
                        "the disabled counter consumed hopper items");
                helper.assertTrue(counter.getTotalItems() == 0, "the disabled counter recorded items");

                setRule(helper, "hopperCounters", "true");
                HopperBlockEntity.pushItemsTick(helper.getLevel(), absoluteHopper, facingWool, hopper);
                helper.assertTrue(hopper.isEmpty(), "the enabled counter did not consume both hopper stacks");
                helper.assertTrue(counter.getTotalItems() == 8, "the wool counter should contain eight items");
                helper.assertTrue(runCommand(source(helper), "counter magenta reset") == 1, "the counter reset command failed");
                helper.assertTrue(counter.getTotalItems() == 0, "the counter reset command did not clear the counter");
            });
        }
        finally
        {
            counter.reset(helper.getLevel().getServer());
        }
        helper.succeed();
    }

    private static void xpNoCooldown(final GameTestHelper helper)
    {
        ServerPlayer player = connectTestPlayer(helper);
        Vec3 pos = helper.absoluteVec(new Vec3(4.5, 2, 4.5));
        ExperienceOrb first = new ExperienceOrb(helper.getLevel(), pos, Vec3.ZERO, 1);
        ExperienceOrb second = new ExperienceOrb(helper.getLevel(), pos, Vec3.ZERO, 3);
        int startingExperience = player.totalExperience;
        try
        {
            withRule(helper, "xpNoCooldown", "false", () -> {
                player.takeXpDelay = 0;
                first.playerTouch(player);
                second.playerTouch(player);
                helper.assertTrue(first.isRemoved() && !second.isRemoved() && player.totalExperience == startingExperience + 1,
                        "vanilla XP pickup should block the second orb during the cooldown");

                setRule(helper, "xpNoCooldown", "true");
                second.playerTouch(player);
                helper.assertTrue(second.isRemoved() && player.totalExperience == startingExperience + 4,
                        "the remaining orb did not award XP during the cooldown");
            });
        }
        finally
        {
            player.level().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void fakePlayerLifecycle(final GameTestHelper helper)
    {
        String playerName = "CTBot" + Integer.toUnsignedString(helper.absolutePos(BlockPos.ZERO).hashCode(), 36);
        var players = helper.getLevel().getServer().getPlayerList();
        BlockPos pos = new BlockPos(4, 2, 4);
        helper.setBlock(pos.below(), Blocks.STONE);
        Vec3 spawnPosition = Vec3.atBottomCenterOf(helper.absolutePos(pos));
        CommandSourceStack commandSource = source(helper).withPosition(spawnPosition);
        String playerCommand = "player " + playerName + " ";
        withRule(helper, "allowSpawningOfflinePlayers", "false", () -> {
            helper.assertTrue(runCommand(commandSource, playerCommand + "spawn") == 0, "an unknown account spawned with offline players disabled");
            helper.assertTrue(!EntityPlayerMPFake.isSpawningPlayer(playerName), "a rejected offline player started logging in");
            setRule(helper, "allowSpawningOfflinePlayers", "true");
            helper.assertTrue(runCommand(commandSource, playerCommand + "spawn") == 1, "fake player spawn command failed");
        });

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(players.getPlayerByName(playerName) instanceof EntityPlayerMPFake,
                        "fake player did not finish logging in"))
                .thenExecute(() -> {
                    ServerPlayer player = players.getPlayerByName(playerName);
                    try
                    {
                        helper.assertTrue(player.level() == helper.getLevel() && player.position().distanceToSqr(spawnPosition) < 0.01,
                                "fake player did not spawn at the command source");
                        helper.assertTrue(runCommand(commandSource, playerCommand + "spawn") == 0, "duplicate fake player spawn was accepted");
                        helper.assertTrue(players.getPlayerByName(playerName) == player, "duplicate spawn replaced the existing fake player");
                        helper.assertTrue(runCommand(commandSource, playerCommand + "look east") == 1, "fake player look command failed");
                        helper.assertTrue(player.getDirection() == Direction.EAST, "fake player did not look east");
                        withRule(helper, "allowListingFakePlayers", "false", () -> {
                            helper.assertTrue(!player.allowsListing(), "the fake player is listed with the listing rule disabled");
                            setRule(helper, "allowListingFakePlayers", "true");
                            helper.assertTrue(player.allowsListing(), "the fake player is hidden with the listing rule enabled");
                        });
                        player.getInventory().setItem(4, new ItemStack(Items.DIAMOND, 7));
                    }
                    finally
                    {
                        helper.assertTrue(runCommand(commandSource, playerCommand + "kill") == 1, "fake player kill command failed");
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(players.getPlayerByName(playerName) == null, "fake player did not log out"))
                .thenExecute(() -> withRule(helper, "allowSpawningOfflinePlayers", "true", () -> helper.assertTrue(
                        runCommand(commandSource, playerCommand + "spawn") == 1, "fake player could not spawn again")))
                .thenWaitUntil(() -> helper.assertTrue(players.getPlayerByName(playerName) instanceof EntityPlayerMPFake,
                        "the second fake player login did not complete"))
                .thenExecute(() -> {
                    ItemStack saved = players.getPlayerByName(playerName).getInventory().getItem(4);
                    helper.assertTrue(runCommand(commandSource, playerCommand + "kill") == 1, "the second fake player kill command failed");
                    helper.assertTrue(saved.is(Items.DIAMOND) && saved.getCount() == 7, "the fake player did not reload its inventory");
                })
                .thenWaitUntil(() -> helper.assertTrue(players.getPlayerByName(playerName) == null, "the second fake player did not log out"))
                .thenSucceed();
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private static ServerPlayer connectTestPlayer(final GameTestHelper helper)
    {
        var level = helper.getLevel();
        var server = level.getServer();
        UUID id = UUID.randomUUID();
        GameProfile profile = new GameProfile(id, "CT" + id.toString().substring(0, 8));
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        server.getPlayerList().placeNewPlayer(new FakeClientConnection(PacketFlow.SERVERBOUND), player, cookie);
        return player;
    }

    static CommandSourceStack source(final GameTestHelper helper)
    {
        return helper.getLevel().getServer().createCommandSourceStack().withLevel(helper.getLevel()).withSuppressedOutput();
    }

    static int runCommand(final CommandSourceStack source, final String command)
    {
        AtomicInteger result = new AtomicInteger();
        source.getServer().getCommands().performPrefixedCommand(
                source.withCallback((success, value) -> result.set(success ? value : 0)), command);
        return result.get();
    }

    static void withRule(final GameTestHelper helper, final String ruleName, final String value, final Runnable action)
    {
        String previous = RuleHelper.toRuleString(CarpetServer.settingsManager.getCarpetRule(ruleName).value());
        try
        {
            setRule(helper, ruleName, value);
            action.run();
        }
        finally
        {
            setRule(helper, ruleName, previous);
        }
    }

    static void setRule(final GameTestHelper helper, final String ruleName, final String value)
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
