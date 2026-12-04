package com.iafenvoy.carpet.gametest;

import carpet.CarpetSettings;
import carpet.api.settings.CarpetRule;
import carpet.api.settings.InvalidRuleValueException;
import carpet.api.settings.RuleHelper;
import carpet.script.JavaScripts;
import carpet.script.utils.AppStoreManager;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.StructureBlockEntity;

import java.util.*;

final class CarpetRuleGameTests {
    private CarpetRuleGameTests() {
    }

    static void verify(GameTestHelper helper, CarpetRule<?> rule) {
        CommandSourceStack source = CarpetGameTests.source(helper);
        String query = "carpet " + rule.name();
        Object original = rule.value();
        PermissionSet originalScriptPermissions = CarpetSettings.runPermissionLevel;
        boolean randomRangeRule = rule.name().equals("tntRandomRange");
        CarpetRule<?> optimizedTnt = rule.settingsManager().getCarpetRule("optimizedTNT");
        boolean originallyOptimized = CarpetSettings.optimizedTNT;

        try {
            helper.assertTrue(CarpetGameTests.runCommand(source, query) == 1, "could not query /" + query);
            helper.assertTrue(rule.type().isInstance(rule.defaultValue()), "default value type does not match the rule");
            helper.assertTrue(!rule.categories().isEmpty(), "rule has no categories");

            if (randomRangeRule) {
                setByCommand(helper, source, optimizedTnt, "false");
                assertRejected(helper, source, rule, "0");
                setByCommand(helper, source, optimizedTnt, "true");
            }

            List<String> rejected = rejectedValues(source, rule);
            for (String input : rejected) {
                assertRejected(helper, source, rule, input);
            }
            if (!rejected.isEmpty()) {
                Object before = rule.value();
                CarpetGameTests.runCommand(source, query + " " + rejected.getFirst());
                helper.assertTrue(Objects.equals(rule.value(), before), "a rejected command changed the rule");
            }

            LinkedHashSet<String> accepted = new LinkedHashSet<>(rule.suggestions());
            accepted.addAll(extraValues(rule.name()));
            accepted.add(RuleHelper.toRuleString(rule.defaultValue()));
            helper.assertTrue(accepted.size() > 1, "add a non-default test value for " + rule.name());
            for (String input : accepted) {
                setByCommand(helper, source, rule, input);
                assertEffect(helper, source, rule);
            }
            if (rule.canBeToggledClientSide()) {
                assertLocalCommand(helper, source, rule, accepted);
            }
            setByCommand(helper, source, rule, RuleHelper.toRuleString(rule.defaultValue()));
            helper.assertTrue(Objects.equals(rule.value(), rule.defaultValue()), "could not restore the declared default");
        } finally {
            if (randomRangeRule && !CarpetSettings.optimizedTNT) {
                restore(source, optimizedTnt, true);
            }
            try {
                restore(source, rule, original);
            } finally {
                if (randomRangeRule) {
                    restore(source, optimizedTnt, originallyOptimized);
                }
                CarpetSettings.runPermissionLevel = originalScriptPermissions;
            }
        }
        helper.succeed();
    }

    private static List<String> extraValues(String rule) {
        return switch (rule) {
            case "creativeFlyDrag", "tntRandomRange" -> List.of("0", "0.5", "1");
            case "creativeFlySpeed" -> List.of("0", "2.5");
            case "customMOTD" -> List.of("Carpet GameTest server");
            case "forceloadLimit" -> List.of("1", "20000000");
            case "hardcodeTNTangle" -> List.of("0", "1.5707963267948966", "6.28");
            case "pushLimit", "railPowerLimit", "sculkSensorRange" -> List.of("1", "1024");
            case "quasiConnectivity" -> List.of("0", "2");
            case "scriptsAppStore" -> List.of("none", "gnembon/scarpet/contents/programs/");
            case "stackableShulkerBoxes" -> List.of("2", "64");
            case "structureBlockIgnored" -> List.of("minecraft:stone", "#minecraft:wool");
            default -> List.of();
        };
    }

    private static List<String> rejectedValues(CommandSourceStack source, CarpetRule<?> rule) {
        ArrayList<String> rejected = new ArrayList<>();
        if (rule.type() != String.class || rule.strict()) {
            rejected.add("invalid-value");
        }
        rejected.addAll(switch (rule.name()) {
            case "creativeFlyDrag" -> List.of("-0.01", "1.01");
            case "creativeFlySpeed", "maxEntityCollisions", "pingPlayerListLimit", "structureBlockOutlineDistance" ->
                    List.of("-1");
            case "forceloadLimit" -> List.of("0", "20000001");
            case "hardcodeTNTangle" -> List.of("-2", Double.toString(Math.TAU));
            case "pushLimit", "railPowerLimit", "sculkSensorRange" -> List.of("0", "1025");
            case "quasiConnectivity" ->
                    List.of("-1", Integer.toString(source.getServer().getAllLevels().iterator().next().getHeight() * 10));
            case "stackableShulkerBoxes" -> List.of("1", "65", "invalid-value");
            case "structureBlockIgnored" -> List.of("carpet:nonexistent_gametest_block", "#carpet:nonexistent_gametest_tag", "#");
            case "structureBlockLimit" -> List.of(Integer.toString(StructureBlockEntity.MAX_SIZE_PER_AXIS - 1));
            case "tntRandomRange", "updateSuppressionBlock" -> List.of("-2");
            case "viewDistance", "simulationDistance" -> List.of("-1", "33");
            default -> List.of();
        });
        return rejected;
    }

    private static void setByCommand(GameTestHelper helper, CommandSourceStack source, CarpetRule<?> rule, String input) {
        String command = "carpet " + rule.name() + " " + input;
        helper.assertTrue(CarpetGameTests.runCommand(source, command) == 1, "could not run /" + command);
        String expected = expectedValue(source, rule, input);
        helper.assertTrue(expected.equals(RuleHelper.toRuleString(rule.value())),
                "/" + command + " should store " + expected + " but stored " + rule.value());
    }

    private static String expectedValue(CommandSourceStack source, CarpetRule<?> rule, String input) {
        if (rule.type() == Double.class) {
            return Double.toString(Double.parseDouble(input));
        }
        return switch (rule.name()) {
            // Vanilla's GameTestServer is not a DedicatedServer. These validators keep the override at 0.
            case "viewDistance", "simulationDistance" -> source.getServer().isDedicatedServer() ? input : "0";
            case "scriptsAppStore" -> input.endsWith("/") ? input.substring(0, input.length() - 1) : input;
            default -> input;
        };
    }

    private static void assertRejected(GameTestHelper helper, CommandSourceStack source, CarpetRule<?> rule, String input) {
        Object before = rule.value();
        try {
            rule.set(source, input);
        } catch (InvalidRuleValueException expected) {
            helper.assertTrue(Objects.equals(rule.value(), before), "rejected value " + input + " changed the rule");
            return;
        }
        helper.fail(rule.name() + " accepted invalid value " + input);
    }

    private static void assertLocalCommand(GameTestHelper helper, CommandSourceStack source, CarpetRule<?> rule, Iterable<String> values) {
        String defaultValue = RuleHelper.toRuleString(rule.defaultValue());
        setByCommand(helper, source, rule, defaultValue);
        for (String input : values) {
            String expected = expectedValue(source, rule, input);
            if (!expected.equals(defaultValue)) {
                rule.settingsManager().inspectClientsideCommand("/carpet " + rule.name() + " " + input);
                helper.assertTrue(expected.equals(RuleHelper.toRuleString(rule.value())), "local /carpet command did not change the client rule");
                return;
            }
        }
        helper.fail("add a non-default client value for " + rule.name());
    }

    private static void assertEffect(GameTestHelper helper, CommandSourceStack source, CarpetRule<?> rule) {
        String command = switch (rule.name()) {
            case "commandDistance" -> "distance";
            case "commandDraw" -> "draw";
            case "commandInfo" -> "info";
            case "commandLog" -> "log";
            case "commandPerimeterInfo" -> "perimeterinfo";
            case "commandPlayer" -> "player";
            case "commandProfile" -> "profile";
            case "commandScript" -> "script";
            case "commandSpawn" -> "spawn";
            case "commandTrackAI" -> "track";
            default -> null;
        };
        if (command != null && (!command.equals("script") || JavaScripts.isAvailable())) {
            assertCommandGate(helper, source, command, rule.value().toString());
        }
        switch (rule.name()) {
            case "commandScriptACE" -> {
                if (JavaScripts.isAvailable()) assertCommandGate(helper, source, "script run", rule.value().toString());
            }
            case "customMOTD" -> {
                ServerStatus status = new ServerStatus(Component.literal("Server properties"), Optional.empty(),
                        Optional.empty(), Optional.empty(), false);
                String expected = "_".equals(rule.value()) ? "Server properties" : rule.value().toString();
                helper.assertTrue(expected.equals(status.description().getString()), "server status did not use the expected MOTD");
            }
            case "perfPermissionLevel" -> {
                PermissionCheck expected = Integer.valueOf(2).equals(rule.value()) ? Commands.LEVEL_GAMEMASTERS : Commands.LEVEL_OWNERS;
                helper.assertTrue(CarpetSettings.perfPermissionCheck == expected, "profiling permission did not update");
            }
            case "scriptsAppStore" -> helper.assertTrue(AppStoreManager.enabled() != "none".equals(rule.value()),
                    "JavaScript app store did not update");
            case "structureBlockIgnored" -> {
                String selector = rule.value().toString();
                Block expected = switch (selector) {
                    case "minecraft:air" -> Blocks.AIR;
                    case "minecraft:stone" -> Blocks.STONE;
                    case "#minecraft:wool" -> Blocks.WHITE_WOOL;
                    default -> Blocks.STRUCTURE_VOID;
                };
                List<Block> ignored = CarpetSettings.resolveStructureIgnoredBlocks(source.registryAccess(), selector).orElseThrow();
                helper.assertTrue(ignored.contains(expected), "structure block ignore selection did not update");
            }
        }
    }

    private static void assertCommandGate(GameTestHelper helper, CommandSourceStack source, String path, String setting) {
        CommandNode<CommandSourceStack> node = source.getServer().getCommands().getDispatcher().findNode(List.of(path.split(" ")));
        helper.assertTrue(node != null, "missing command /" + path);
        CommandSourceStack guest = source.withPermission(PermissionSet.NO_PERMISSIONS);
        boolean guestAllowed = setting.equals("true") || setting.equals("0");
        helper.assertTrue(node.canUse(source) != setting.equals("false"), "unexpected operator access to /" + path + " with " + setting);
        helper.assertTrue(node.canUse(guest) == guestAllowed, "unexpected guest access to /" + path + " with " + setting);
    }

    private static void restore(CommandSourceStack source, CarpetRule<?> rule, Object original) {
        try {
            rule.set(source, RuleHelper.toRuleString(original));
        } catch (InvalidRuleValueException e) {
            throw new IllegalStateException("Could not restore " + rule.name() + " to " + original, e);
        }
    }
}
