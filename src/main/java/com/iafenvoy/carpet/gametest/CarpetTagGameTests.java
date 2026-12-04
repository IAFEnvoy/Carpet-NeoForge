package com.iafenvoy.carpet.gametest;

import carpet.helpers.HopperCounter;
import carpet.utils.CarpetTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.iafenvoy.carpet.gametest.CarpetGameTests.setRule;
import static com.iafenvoy.carpet.gametest.CarpetGameTests.withRule;

final class CarpetTagGameTests {
    private CarpetTagGameTests() {}

    static void blackstoneCatalyst(GameTestHelper helper) {
        BlockPos lava = new BlockPos(3, 2, 3);
        helper.setBlock(lava.east(), Blocks.PACKED_ICE);
        helper.setBlock(lava.below(), Blocks.STONE);
        withRule(helper, "renewableBlackstone", "true", () -> {
            helper.setBlock(lava, Blocks.LAVA);
            helper.assertBlockPresent(Blocks.LAVA, lava);
            helper.setBlock(lava, Blocks.AIR);
            withBlocks(helper, Map.of(CarpetTags.RENEWABLE_BLACKSTONE_CATALYSTS, Blocks.PACKED_ICE), () -> {
                helper.setBlock(lava, Blocks.LAVA);
                helper.assertBlockPresent(Blocks.BLACKSTONE, lava);
            });
            helper.setBlock(lava, Blocks.AIR);
            helper.setBlock(lava, Blocks.LAVA);
            helper.assertBlockPresent(Blocks.LAVA, lava);
        });
        helper.succeed();
    }

    static void fluidReplacement(GameTestHelper helper) {
        BlockPos water = new BlockPos(4, 2, 4);
        BlockPos flower = water.east();
        helper.setBlock(water.below(), Blocks.STONE);
        helper.setBlock(flower.below(), Blocks.DIRT);
        for (Direction side : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST)) {
            helper.setBlock(water.relative(side), Blocks.STONE);
        }
        helper.setBlock(flower, Blocks.DANDELION);
        helper.setBlock(water, Blocks.WATER);
        var state = helper.getBlockState(water);
        Runnable flow = () -> state.getFluidState().tick(helper.getLevel(), helper.absolutePos(water), state);
        withRule(helper, "liquidDamageDisabled", "true", () -> {
            flow.run();
            helper.assertBlockPresent(Blocks.DANDELION, flower);
            withBlocks(helper, Map.of(CarpetTags.LIQUID_DAMAGE_DISABLED_REPLACEABLE, Blocks.DANDELION), () -> {
                flow.run();
                helper.assertBlockPresent(Blocks.WATER, flower);
            });
        });
        helper.succeed();
    }

    static void suppressionRails(GameTestHelper helper) {
        BlockPos barrier = new BlockPos(3, 1, 3);
        BlockPos rail = barrier.above();
        var level = helper.getLevel();
        withRule(helper, "updateSuppressionBlock", "-1", () -> {
            helper.setBlock(barrier, Blocks.BARRIER);
            helper.setBlock(rail, Blocks.POWERED_RAIL);
            setRule(helper, "updateSuppressionBlock", "1");
            Runnable tick = () -> helper.getBlockState(barrier).tick(level, helper.absolutePos(barrier), level.getRandom());
            tick.run();
            helper.assertBlockProperty(rail, BlockStateProperties.POWERED, false);
            withBlocks(helper, Map.of(CarpetTags.UPDATE_SUPPRESSION_RAILS, Blocks.POWERED_RAIL), () -> {
                tick.run();
                helper.assertBlockProperty(rail, BlockStateProperties.POWERED, true);
            });
            withBlocks(helper, Map.of(CarpetTags.UPDATE_SUPPRESSION_RAILS, Blocks.STONE), () -> {
                helper.setBlock(rail, Blocks.STONE);
                tick.run();
                helper.assertBlockPresent(Blocks.STONE, rail);
            });
        });
        helper.succeed();
    }

    static void pistonTags(GameTestHelper helper) {
        BlockPos chest = new BlockPos(3, 1, 3);
        helper.setBlock(chest, Blocks.CHEST);
        withRule(helper, "movableBlockEntities", "true", () -> {
            helper.assertTrue(canPush(helper, chest), "the default rule should move chests");
            withBlocks(helper, Map.of(CarpetTags.IMMOVABLE_BLOCK_ENTITIES, Blocks.CHEST), () ->
                    helper.assertTrue(!canPush(helper, chest), "the block entity exclusion tag did not stop the piston"));
            helper.assertTrue(canPush(helper, chest), "reloading the tag did not restore chest movement");
        });

        BlockPos piston = new BlockPos(2, 1, 5);
        BlockPos shaft = piston.east();
        BlockPos connector = shaft.above();
        helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(shaft, Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        helper.setBlock(connector, Blocks.LIGHTNING_ROD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        withRule(helper, "chainStone", "true", () -> {
            helper.assertTrue(!pulls(helper, piston, connector), "an untagged log acted as a chain");
            withBlocks(helper, Map.of(CarpetTags.CHAIN_STONE_BLOCKS, Blocks.OAK_LOG,
                    CarpetTags.CHAIN_STONE_CONNECTORS, Blocks.LIGHTNING_ROD), () -> {
                helper.assertTrue(pulls(helper, piston, connector), "the chain tag did not pull an aligned connector");
                helper.setBlock(connector, Blocks.LIGHTNING_ROD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
                helper.assertTrue(!pulls(helper, piston, connector), "the chain pulled a misaligned tagged connector");
                helper.setBlock(connector, Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
                helper.assertTrue(pulls(helper, piston, connector), "the tagged chain did not connect to an aligned vanilla chain");
                helper.setBlock(connector, Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
                helper.assertTrue(!pulls(helper, piston, connector), "the tagged chain pulled a misaligned vanilla chain");
            });
        });
        helper.succeed();
    }

    private static boolean canPush(GameTestHelper helper, BlockPos pos) {
        return PistonBaseBlock.isPushable(helper.getBlockState(pos), helper.getLevel(), helper.absolutePos(pos),
                Direction.EAST, false, Direction.EAST);
    }

    private static boolean pulls(GameTestHelper helper, BlockPos piston, BlockPos target) {
        var resolver = new PistonStructureResolver(helper.getLevel(), helper.absolutePos(piston), Direction.EAST, true);
        return resolver.resolve() && resolver.getToPush().contains(helper.absolutePos(target));
    }

    static void movableAmethystTag(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
        pickaxe.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        BlockPos dropPos = helper.absolutePos(new BlockPos(3, 2, 3));
        withRule(helper, "movableAmethyst", "true", () -> {
            helper.assertTrue(dropCount(level, dropPos, Blocks.BUDDING_AMETHYST, player, pickaxe) == 1,
                    "silk touch did not drop the default tagged budding amethyst");
            withBlocks(helper, Map.of(CarpetTags.MOVABLE_AMETHYST, Blocks.GLASS), () ->
                    helper.assertTrue(dropCount(level, dropPos, Blocks.GLASS, player, pickaxe) == 1,
                            "the tag duplicated a block already present in the loot"));
            withBlocks(helper, Map.of(CarpetTags.MOVABLE_AMETHYST, Blocks.SPAWNER), () -> {
                helper.assertTrue(Blocks.SPAWNER.defaultBlockState().getPistonPushReaction() == PushReaction.NORMAL,
                        "the tag did not change the configured block's piston reaction");
                helper.assertTrue(dropCount(level, dropPos, Blocks.SPAWNER, player, pickaxe) == 1,
                        "silk touch did not drop the newly tagged block");
            });
        });
        helper.succeed();
    }

    private static int dropCount(ServerLevel level, BlockPos pos, Block block, Player player, ItemStack tool) {
        Block.dropResources(block.defaultBlockState(), level, pos, null, player, tool);
        int total = 0;
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1))) {
            if (drop.getItem().is(block.asItem())) total += drop.getItem().getCount();
            drop.discard();
        }
        return total;
    }

    static void counterColorTags(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        BlockState state = Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST);
        helper.setBlock(pos, state);
        helper.setBlock(pos.east(), Blocks.CYAN_CONCRETE);
        var hopper = helper.getBlockEntity(pos, HopperBlockEntity.class);
        var counter = HopperCounter.getCounter(DyeColor.CYAN);
        var level = helper.getLevel();
        var server = level.getServer();
        counter.reset(server);
        try {
            withRule(helper, "hopperCounters", "true", () -> {
                hopper.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
                HopperBlockEntity.pushItemsTick(level, helper.absolutePos(pos), state, hopper);
                helper.assertTrue(counter.getTotalItems() == 0 && !hopper.isEmpty(), "an untagged block consumed items");
                withBlocks(helper, Map.of(CarpetTags.HOPPER_COUNTER_BLOCKS, Blocks.CYAN_CONCRETE,
                        CarpetTags.HOPPER_COUNTER_COLORS.get(DyeColor.CYAN), Blocks.CYAN_CONCRETE), () -> {
                    HopperBlockEntity.pushItemsTick(level, helper.absolutePos(pos), state, hopper);
                    helper.assertTrue(counter.getTotalItems() == 3 && hopper.isEmpty(), "the tagged block did not count items as cyan");
                });
            });
        } finally {
            counter.reset(server);
        }
        helper.succeed();
    }

    static void structureIgnoreTags(GameTestHelper helper) {
        BlockPos start = new BlockPos(2, 1, 2);
        helper.setBlock(start, Blocks.STONE);
        helper.setBlock(start.east(), Blocks.WHITE_WOOL);
        helper.setBlock(start.east(2), Blocks.RED_WOOL);
        helper.setBlock(start.east(3), Blocks.BEDROCK);
        BlockPos origin = helper.absolutePos(start);
        Identifier id = Identifier.fromNamespaceAndPath("carpet", "gametest_ignore_tag");
        var level = helper.getLevel();
        var manager = level.getStructureManager();
        var placement = new StructurePlaceSettings();
        Runnable save = () -> helper.assertTrue(StructureBlockEntity.saveStructure(level, id, origin,
                new Vec3i(4, 1, 1), true, "GameTest", false, List.of(Blocks.BEDROCK)), "could not save the test structure");
        try {
            withRule(helper, "structureBlockIgnored", "#minecraft:wool", () -> {
                save.run();
                var template = manager.getOrCreate(id);
                helper.assertTrue(template.filterBlocks(origin, placement, Blocks.WHITE_WOOL).isEmpty()
                        && template.filterBlocks(origin, placement, Blocks.RED_WOOL).isEmpty(), "the structure saved members of the ignore tag");
                helper.assertTrue(template.filterBlocks(origin, placement, Blocks.STONE).size() == 1, "the structure lost an untagged block");
                helper.assertTrue(template.filterBlocks(origin, placement, Blocks.BEDROCK).isEmpty(), "the original ignore list was lost");
                setRule(helper, "structureBlockIgnored", "minecraft:stone");
                save.run();
                helper.assertTrue(template.filterBlocks(origin, placement, Blocks.STONE).isEmpty()
                        && template.filterBlocks(origin, placement, Blocks.RED_WOOL).size() == 1, "the legacy block ID no longer works");
                setRule(helper, "structureBlockIgnored", "#carpet:structure_block_ignored");
                withBlocks(helper, Map.of(CarpetTags.STRUCTURE_BLOCK_IGNORED, Blocks.RED_WOOL), () -> {
                    save.run();
                    helper.assertTrue(template.filterBlocks(origin, placement, Blocks.RED_WOOL).isEmpty(), "the expanded tag was not read when saving");
                });
                save.run();
                helper.assertTrue(template.filterBlocks(origin, placement, Blocks.RED_WOOL).size() == 1, "the ignore tag was cached across a reload");
            });
        } finally {
            manager.remove(id);
        }
        helper.succeed();
    }

    static void dispenserItemTags(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 2, 3);
        BlockPos target = pos.east();
        BlockState dispenser = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST);
        helper.setBlock(pos, dispenser);
        helper.setBlock(target, Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        var inventory = helper.getBlockEntity(pos, DispenserBlockEntity.class);
        var level = helper.getLevel();
        var items = level.registryAccess().lookupOrThrow(Registries.ITEM);
        Runnable dispense = () -> {
            inventory.setItem(0, new ItemStack(Items.STICK));
            dispenser.tick(level, helper.absolutePos(pos), level.getRandom());
        };
        withRule(helper, "rotatorBlock", "true", () -> {
            dispense.run();
            helper.assertBlockProperty(target, BlockStateProperties.FACING, Direction.UP);
            withTagEntries(items, Map.of(CarpetTags.CACTUS_ROTATORS, Items.STICK), () -> {
                dispense.run();
                helper.assertBlockProperty(target, BlockStateProperties.FACING, Direction.UP.getClockWise(Direction.Axis.X));
                helper.assertTrue(inventory.getItem(0).is(Items.STICK), "the tagged rotator item was consumed");
                setRule(helper, "rotatorBlock", "false");
                dispense.run();
                helper.assertTrue(inventory.isEmpty(), "the disabled rotation rule intercepted normal dispensing");
            });
        });
        helper.succeed();
    }

    private static void withBlocks(GameTestHelper helper, Map<TagKey<Block>, Block> additions, Runnable action) {
        withTagEntries(helper.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK), additions, action);
    }

    private static <T> void withTagEntries(Registry<T> registry, Map<TagKey<T>, T> additions, Runnable action) {
        Map<TagKey<T>, List<Holder<T>>> original = new HashMap<>();
        registry.getTags().forEach(tag -> original.put(tag.key(), List.copyOf(tag.contents())));
        Map<TagKey<T>, List<Holder<T>>> expanded = new HashMap<>(original);
        additions.forEach((tag, value) -> {
            List<Holder<T>> entries = new ArrayList<>(expanded.getOrDefault(tag, List.of()));
            entries.add(registry.wrapAsHolder(value));
            expanded.put(tag, entries);
        });
        try {
            registry.prepareTagReload(new TagLoader.LoadResult<>(registry.key(), expanded)).apply();
            action.run();
        } finally {
            registry.prepareTagReload(new TagLoader.LoadResult<>(registry.key(), original)).apply();
        }
    }
}
