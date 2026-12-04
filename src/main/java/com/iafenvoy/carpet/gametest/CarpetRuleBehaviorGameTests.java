package com.iafenvoy.carpet.gametest;

import carpet.CarpetSettings;
import carpet.fakes.PistonBlockInterface;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.SculkSensorBlockEntity;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static com.iafenvoy.carpet.gametest.CarpetGameTests.*;

final class CarpetRuleBehaviorGameTests {
    private CarpetRuleBehaviorGameTests() {
    }

    static void antiCheatDisabled(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        player.setPos(Vec3.atBottomCenterOf(origin));
        withRule(helper, "antiCheatDisabled", "false", () -> {
            helper.assertTrue(!player.isWithinBlockInteractionRange(origin.east(20), 0), "vanilla block reach exceeded 20 blocks");
            setRule(helper, "antiCheatDisabled", "true");
            helper.assertTrue(player.isWithinBlockInteractionRange(origin.east(20), 0), "the rule did not extend block reach");
            helper.assertTrue(!player.isWithinBlockInteractionRange(origin.east(33), 0), "extended block reach exceeded 32 blocks");
        });
        helper.succeed();
    }

    static void chainStone(GameTestHelper helper) {
        BlockPos piston = new BlockPos(2, 1, 2);
        BlockPos chain = piston.east();
        BlockPos neighbor = chain.above();
        helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(chain, Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        helper.setBlock(neighbor, Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        withRule(helper, "chainStone", "false", () -> {
            PistonStructureResolver resolver = pistonResolver(helper, piston);
            helper.assertTrue(resolver.resolve() && resolver.getToPush().size() == 1, "unmodified chain pulled its neighbor");
            for (String mode : new String[]{"true", "stick_to_all"}) {
                setRule(helper, "chainStone", mode);
                resolver = pistonResolver(helper, piston);
                helper.assertTrue(resolver.resolve() && resolver.getToPush().contains(helper.absolutePos(neighbor)),
                        "the piston did not pull the connected chain in " + mode);
            }
        });
        helper.succeed();
    }

    static void fastRedstoneDust(GameTestHelper helper) {
        BlockPos power = new BlockPos(2, 2, 3);
        for (int distance = 1; distance <= 3; distance++) {
            BlockPos wire = power.east(distance);
            helper.setBlock(wire.below(), Blocks.STONE);
            helper.setBlock(wire, Blocks.REDSTONE_WIRE);
        }
        withRule(helper, "fastRedstoneDust", "false", () -> {
            for (String mode : new String[]{"false", "true"}) {
                setRule(helper, "fastRedstoneDust", mode);
                helper.setBlock(power, Blocks.REDSTONE_BLOCK);
                for (int distance = 1; distance <= 3; distance++) {
                    helper.assertBlockProperty(power.east(distance), BlockStateProperties.POWER, 16 - distance);
                }
                helper.setBlock(power, Blocks.AIR);
                helper.assertBlockProperty(power.east(3), BlockStateProperties.POWER, 0);
            }
        });
        helper.succeed();
    }

    static void flippinCactus(GameTestHelper helper) {
        var player = connectTestPlayer(helper);
        player.setGameMode(GameType.CREATIVE);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CACTUS));
        BlockPos pos = new BlockPos(3, 2, 3);
        BlockPos absolute = helper.absolutePos(pos);
        BlockState observer = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH);
        helper.setBlock(pos, observer);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false);
        try {
            withRule(helper, "flippinCactus", "false", () -> {
                player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                helper.assertBlockProperty(pos, BlockStateProperties.FACING, Direction.NORTH);
                setRule(helper, "flippinCactus", "true");
                InteractionResult result = player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                helper.assertTrue(result == InteractionResult.SUCCESS, "the NeoForge block interaction did not accept the cactus");
                helper.assertBlockProperty(pos, BlockStateProperties.FACING, Direction.SOUTH);
            });
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    static void forceloadLimit(GameTestHelper helper) {
        BlockPos start = helper.absolutePos(BlockPos.ZERO).offset(384, 0, 384);
        String columns = "%d %d %d %d".formatted(start.getX(), start.getZ(), start.getX() + 16, start.getZ());
        CommandSourceStack source = source(helper);
        withRule(helper, "forceloadLimit", "1", () -> {
            try {
                helper.assertTrue(runCommand(source, "forceload add " + columns) == 0, "the command accepted two chunks with a limit of one");
                setRule(helper, "forceloadLimit", "2");
                helper.assertTrue(runCommand(source, "forceload add " + columns) == 2, "the command rejected two chunks at the limit");
            } finally {
                runCommand(source, "forceload remove " + columns);
            }
        });
        helper.succeed();
    }

    static void hardcodeTntAngle(GameTestHelper helper) {
        Vec3 pos = helper.absoluteVec(Vec3.ZERO);
        withRule(helper, "hardcodeTNTangle", "0", () -> {
            Vec3 north = new PrimedTnt(helper.getLevel(), pos.x, pos.y, pos.z, null).getDeltaMovement();
            helper.assertTrue(Math.abs(north.x) < 1e-8 && Math.abs(north.z + 0.02) < 1e-8,
                    "angle 0 did not launch the TNT toward negative Z");
            setRule(helper, "hardcodeTNTangle", Double.toString(Math.PI / 2));
            Vec3 west = new PrimedTnt(helper.getLevel(), pos.x, pos.y, pos.z, null).getDeltaMovement();
            helper.assertTrue(Math.abs(west.x + 0.02) < 1e-8 && Math.abs(west.z) < 1e-8,
                    "angle pi/2 did not launch the TNT toward negative X");
        });
        helper.succeed();
    }

    static void lightningKillsDropsFix(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 2, 3);
        ItemEntity vanillaDrop = helper.spawnItem(Items.STICK, pos);
        withRule(helper, "lightningKillsDropsFix", "false", () -> {
            strikeWithLightning(helper, vanillaDrop.position());
            helper.assertTrue(vanillaDrop.isRemoved(), "lightning should destroy the unprotected drop");
            setRule(helper, "lightningKillsDropsFix", "true");
            ItemEntity protectedDrop = helper.spawnItem(Items.BONE, pos.east());
            strikeWithLightning(helper, protectedDrop.position());
            helper.assertTrue(!protectedDrop.isRemoved(), "lightning destroyed a fresh drop with the fix enabled");
        });
        helper.succeed();
    }

    static void liquidDamageDisabled(GameTestHelper helper) {
        BlockPos water = new BlockPos(4, 2, 4);
        BlockPos flower = water.east();
        helper.setBlock(water.below(), Blocks.STONE);
        helper.setBlock(flower.below(), Blocks.DIRT);
        for (Direction direction : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST}) {
            helper.setBlock(water.relative(direction), Blocks.STONE);
        }
        helper.setBlock(flower, Blocks.DANDELION);
        helper.setBlock(water, Blocks.WATER);
        BlockPos absolute = helper.absolutePos(water);
        BlockState state = helper.getBlockState(water);
        withRule(helper, "liquidDamageDisabled", "true", () -> {
            state.getFluidState().tick(helper.getLevel(), absolute, state);
            helper.assertBlockPresent(Blocks.DANDELION, flower);
            setRule(helper, "liquidDamageDisabled", "false");
            state.getFluidState().tick(helper.getLevel(), absolute, state);
            helper.assertBlockPresent(Blocks.WATER, flower);
        });
        helper.succeed();
    }

    static void missingTools(GameTestHelper helper) {
        ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
        BlockState glass = Blocks.GLASS.defaultBlockState();
        float stoneSpeed = pickaxe.getDestroySpeed(Blocks.STONE.defaultBlockState());
        withRule(helper, "missingTools", "false", () -> {
            helper.assertTrue(pickaxe.getDestroySpeed(glass) < stoneSpeed, "glass mined at stone speed with the rule disabled");
            setRule(helper, "missingTools", "true");
            helper.assertTrue(pickaxe.getDestroySpeed(glass) == stoneSpeed, "a pickaxe did not mine glass at stone speed");
        });
        helper.succeed();
    }

    static void movableAmethyst(GameTestHelper helper) {
        BlockPos piston = new BlockPos(2, 1, 2);
        helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(piston.east(), Blocks.BUDDING_AMETHYST);
        withRule(helper, "movableAmethyst", "false", () -> {
            BlockPos absoluteAmethyst = helper.absolutePos(piston.east());
            PistonStructureResolver vanilla = pistonResolver(helper, piston);
            helper.assertTrue(vanilla.resolve() && vanilla.getToDestroy().contains(absoluteAmethyst)
                            && !vanilla.getToPush().contains(absoluteAmethyst),
                    "a piston should break budding amethyst with the rule disabled");
            setRule(helper, "movableAmethyst", "true");
            PistonStructureResolver resolver = pistonResolver(helper, piston);
            helper.assertTrue(resolver.resolve() && resolver.getToPush().contains(absoluteAmethyst)
                            && !resolver.getToDestroy().contains(absoluteAmethyst),
                    "the piston could not push budding amethyst");
        });
        helper.succeed();
    }

    static void quasiConnectivity(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        BlockPos absolute = helper.absolutePos(pos);
        helper.setBlock(pos, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(pos.above(3), Blocks.REDSTONE_BLOCK);
        PistonBlockInterface piston = (PistonBlockInterface) Blocks.PISTON;
        withRule(helper, "quasiConnectivity", "1", () -> {
            helper.assertTrue(!piston.publicShouldExtend(helper.getLevel(), absolute, Direction.EAST),
                    "a piston detected quasi power above its configured range");
            setRule(helper, "quasiConnectivity", "2");
            helper.assertTrue(piston.publicShouldExtend(helper.getLevel(), absolute, Direction.EAST),
                    "a piston did not detect quasi power within range");
            setRule(helper, "quasiConnectivity", "0");
            helper.assertTrue(!piston.publicShouldExtend(helper.getLevel(), absolute, Direction.EAST),
                    "quasi power was detected with the mechanic disabled");
        });
        helper.succeed();
    }

    static void railPowerLimit(GameTestHelper helper) {
        BlockPos first = new BlockPos(2, 2, 3);
        BlockState rail = Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE, RailShape.EAST_WEST);
        for (int distance = 0; distance < 4; distance++) {
            helper.setBlock(first.east(distance).below(), Blocks.STONE);
            helper.setBlock(first.east(distance), rail);
        }
        withRule(helper, "railPowerLimit", "1", () -> {
            helper.setBlock(first.below(), Blocks.REDSTONE_BLOCK);
            helper.assertBlockProperty(first, PoweredRailBlock.POWERED, true);
            helper.assertBlockProperty(first.east(), PoweredRailBlock.POWERED, false);
            helper.setBlock(first.below(), Blocks.STONE);
            setRule(helper, "railPowerLimit", "3");
            helper.setBlock(first.below(), Blocks.REDSTONE_BLOCK);
            helper.assertBlockProperty(first.east(2), PoweredRailBlock.POWERED, true);
            helper.assertBlockProperty(first.east(3), PoweredRailBlock.POWERED, false);
        });
        helper.succeed();
    }

    static void renewableBlackstone(GameTestHelper helper) {
        BlockPos lava = new BlockPos(3, 2, 3);
        helper.setBlock(lava.east(), Blocks.BLUE_ICE);
        helper.setBlock(lava.below(), Blocks.STONE);
        withRule(helper, "renewableBlackstone", "false", () -> {
            helper.setBlock(lava, Blocks.LAVA);
            helper.assertBlockPresent(Blocks.LAVA, lava);
            helper.setBlock(lava, Blocks.AIR);
            setRule(helper, "renewableBlackstone", "true");
            helper.setBlock(lava, Blocks.LAVA);
            helper.assertBlockPresent(Blocks.BLACKSTONE, lava);
        });
        helper.succeed();
    }

    static void renewableCoral(GameTestHelper helper) {
        BlockPos plantPos = new BlockPos(2, 2, 3);
        BlockPos fanPos = plantPos.east(3);
        BlockState plant = Blocks.TUBE_CORAL.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        BlockState fan = Blocks.TUBE_CORAL_FAN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        helper.setBlock(plantPos.below(), Blocks.TUBE_CORAL_BLOCK);
        helper.setBlock(plantPos, plant);
        helper.setBlock(plantPos.above(), Blocks.WATER);
        helper.setBlock(fanPos.below(), Blocks.TUBE_CORAL_BLOCK);
        helper.setBlock(fanPos, fan);
        helper.setBlock(fanPos.above(), Blocks.WATER);
        withRule(helper, "renewableCoral", "false", () -> {
            assertBonemealTarget(helper, plantPos, false);
            assertBonemealTarget(helper, fanPos, false);
            setRule(helper, "renewableCoral", "true");
            assertBonemealTarget(helper, plantPos, true);
            assertBonemealTarget(helper, fanPos, false);
            setRule(helper, "renewableCoral", "expanded");
            assertBonemealTarget(helper, plantPos, true);
            assertBonemealTarget(helper, fanPos, true);
        });
        helper.succeed();
    }

    static void renewableDeepslate(GameTestHelper helper) {
        BlockPos lava = new BlockPos(3, 2, 3);
        helper.assertTrue(helper.absolutePos(lava).getY() < 0, "this fixture must be placed below Y=0");
        helper.setBlock(lava.east(), Blocks.WATER);
        BlockState flow = Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL, 1);
        withRule(helper, "renewableDeepslate", "false", () -> {
            helper.setBlock(lava, flow);
            helper.assertBlockPresent(Blocks.COBBLESTONE, lava);
            setRule(helper, "renewableDeepslate", "true");
            helper.setBlock(lava, flow);
            helper.assertBlockPresent(Blocks.COBBLED_DEEPSLATE, lava);
        });
        helper.succeed();
    }

    static void renewableSponges(GameTestHelper helper) {
        BlockPos pos = new BlockPos(4, 2, 4);
        Guardian guardian = helper.spawn(EntityType.GUARDIAN, pos);
        guardian.setNoAi(true);
        guardian.setCustomName(Component.literal("GameTest guardian"));
        withRule(helper, "renewableSponges", "false", () -> {
            strikeWithLightning(helper, guardian.position());
            helper.assertEntityNotPresent(EntityType.ELDER_GUARDIAN);
            setRule(helper, "renewableSponges", "true");
            strikeWithLightning(helper, guardian.position());
            helper.assertTrue(guardian.isRemoved(), "the original guardian remained after conversion");
            ElderGuardian elder = helper.findOneEntity(EntityType.ELDER_GUARDIAN);
            helper.assertTrue(elder.isNoAi() && guardian.getCustomName().equals(elder.getCustomName()),
                    "conversion lost the guardian's name or AI state");
        });
        helper.succeed();
    }

    private static void strikeWithLightning(GameTestHelper helper, Vec3 position) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
        helper.assertTrue(bolt != null, "could not create lightning");
        bolt.setPos(position);
        bolt.tick();
    }

    static void rotatorBlock(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 2, 3);
        BlockPos target = pos.east();
        BlockPos absolute = helper.absolutePos(pos);
        BlockState dispenser = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST);
        BlockState observer = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
        helper.setBlock(pos, dispenser);
        helper.setBlock(target, observer);
        DispenserBlockEntity inventory = helper.getBlockEntity(pos, DispenserBlockEntity.class);
        ServerLevel level = helper.getLevel();
        withRule(helper, "rotatorBlock", "false", () -> {
            inventory.setItem(0, new ItemStack(Items.CACTUS));
            dispenser.tick(level, absolute, level.getRandom());
            helper.assertBlockProperty(target, BlockStateProperties.FACING, Direction.UP);
            helper.assertTrue(inventory.isEmpty(), "the dispenser did not eject the cactus");
            setRule(helper, "rotatorBlock", "true");
            inventory.setItem(0, new ItemStack(Items.CACTUS));
            dispenser.tick(level, absolute, level.getRandom());
            Direction rotated = Direction.UP.getClockWise(Direction.Axis.X);
            helper.assertBlockProperty(target, BlockStateProperties.FACING, rotated);
            helper.assertTrue(inventory.getItem(0).is(Items.CACTUS), "the dispenser consumed its cactus while rotating");
        });
        helper.succeed();
    }

    static void sculkSensorRange(GameTestHelper helper) {
        BlockPos pos = new BlockPos(4, 2, 4);
        helper.setBlock(pos, Blocks.SCULK_SENSOR);
        VibrationSystem.User listener = helper.getBlockEntity(pos, SculkSensorBlockEntity.class).getVibrationUser();
        withRule(helper, "sculkSensorRange", "8", () -> {
            helper.assertTrue(listener.getListenerRadius() == 8, "unexpected vanilla sculk sensor range");
            setRule(helper, "sculkSensorRange", "16");
            helper.assertTrue(listener.getListenerRadius() == 16, "the sculk sensor listener did not use the configured range");
        });
        helper.succeed();
    }

    static void silverfishDropGravel(GameTestHelper helper) {
        BlockPos first = new BlockPos(2, 2, 3);
        BlockPos second = first.east(3);
        helper.setBlock(first, Blocks.INFESTED_STONE);
        helper.setBlock(second, Blocks.INFESTED_STONE);
        withRule(helper, "silverFishDropGravel", "false", () -> {
            helper.getLevel().destroyBlock(helper.absolutePos(first), true);
            helper.assertEntityPresent(EntityType.SILVERFISH, first);
            helper.assertItemEntityNotPresent(Items.GRAVEL);
            setRule(helper, "silverFishDropGravel", "true");
            helper.getLevel().destroyBlock(helper.absolutePos(second), true);
            helper.assertEntityPresent(EntityType.SILVERFISH, second);
            helper.assertItemEntityCountIs(Items.GRAVEL, second, 1, 1);
        });
        helper.succeed();
    }

    static void structureBlockLimit(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 2, 3);
        BlockPos absolute = helper.absolutePos(pos);
        helper.setBlock(pos, Blocks.STRUCTURE_BLOCK);
        StructureBlockEntity structure = helper.getBlockEntity(pos, StructureBlockEntity.class);
        String command = "data merge block %d %d %d {sizeX:80,posX:-80}"
                .formatted(absolute.getX(), absolute.getY(), absolute.getZ());
        int vanillaLimit = StructureBlockEntity.MAX_SIZE_PER_AXIS;
        withRule(helper, "structureBlockLimit", Integer.toString(vanillaLimit), () -> {
            helper.assertTrue(runCommand(source(helper), command) == 1, "could not load structure block data");
            helper.assertTrue(structure.getStructureSize().getX() == vanillaLimit
                            && structure.getStructurePos().getX() == -vanillaLimit,
                    "vanilla structure block limits did not clamp size and offset");
            setRule(helper, "structureBlockLimit", "96");
            helper.assertTrue(runCommand(source(helper), command) == 1, "could not load structure block data at the higher limit");
            helper.assertTrue(structure.getStructureSize().getX() == 80 && structure.getStructurePos().getX() == -80,
                    "the new structure block limit did not allow the larger size and offset");
        });
        helper.succeed();
    }

    static void tntDoNotUpdate(GameTestHelper helper) {
        BlockPos tnt = new BlockPos(3, 2, 3);
        helper.setBlock(tnt.east(), Blocks.REDSTONE_BLOCK);
        withRule(helper, "tntDoNotUpdate", "false", () -> {
            helper.setBlock(tnt, Blocks.TNT);
            helper.assertBlockPresent(Blocks.AIR, tnt);
            helper.findOneEntity(EntityType.TNT).discard();
            setRule(helper, "tntDoNotUpdate", "true");
            helper.setBlock(tnt, Blocks.TNT);
            helper.assertBlockPresent(Blocks.TNT, tnt);
            helper.assertEntityNotPresent(EntityType.TNT);
        });
        helper.succeed();
    }

    static void xpFromExplosions(GameTestHelper helper) {
        BlockPos ore = new BlockPos(4, 2, 4);
        Vec3 blast = Vec3.atCenterOf(helper.absolutePos(ore.west()));
        withRule(helper, "xpFromExplosions", "false", () -> {
            helper.setBlock(ore, Blocks.DIAMOND_ORE);
            helper.getLevel().explode(null, blast.x, blast.y, blast.z, 4, Level.ExplosionInteraction.TNT);
            helper.assertBlockPresent(Blocks.AIR, ore);
            helper.assertEntityNotPresent(EntityType.EXPERIENCE_ORB);
            setRule(helper, "xpFromExplosions", "true");
            helper.setBlock(ore, Blocks.DIAMOND_ORE);
            helper.getLevel().explode(null, blast.x, blast.y, blast.z, 4, Level.ExplosionInteraction.TNT);
            helper.assertBlockPresent(Blocks.AIR, ore);
            helper.assertEntityPresent(EntityType.EXPERIENCE_ORB);
        });
        helper.succeed();
    }

    private static PistonStructureResolver pistonResolver(GameTestHelper helper, BlockPos piston) {
        return new PistonStructureResolver(helper.getLevel(), helper.absolutePos(piston), Direction.EAST, true);
    }

    private static void assertBonemealTarget(GameTestHelper helper, BlockPos pos, boolean expected) {
        BlockState state = helper.getBlockState(pos);
        helper.assertTrue(state.getBlock() instanceof BonemealableBlock coral
                        && coral.isValidBonemealTarget(helper.getLevel(), helper.absolutePos(pos), state) == expected,
                "unexpected bonemeal eligibility for " + state.getBlock() + " with " + CarpetSettings.renewableCoral);
    }
}
