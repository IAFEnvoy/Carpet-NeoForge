package carpet.utils;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

public final class CarpetTags {
    public static final TagKey<Block> RENEWABLE_BLACKSTONE_CATALYSTS = block("renewable_blackstone_catalysts");
    public static final TagKey<Block> LIQUID_DAMAGE_DISABLED_REPLACEABLE = block("liquid_damage_disabled_replaceable");
    public static final TagKey<Block> UPDATE_SUPPRESSION_RAILS = block("update_suppression_rails");
    public static final TagKey<Block> CHAIN_STONE_BLOCKS = block("chain_stone_blocks");
    public static final TagKey<Block> CHAIN_STONE_CONNECTORS = block("chain_stone_connectors");
    public static final TagKey<Block> IMMOVABLE_BLOCK_ENTITIES = block("immovable_block_entities");
    public static final TagKey<Block> MOVABLE_BLOCK_ENTITY_PUSH_OVERRIDES = block("movable_block_entity_push_overrides");
    public static final TagKey<Block> MOVABLE_AMETHYST = block("movable_amethyst");
    public static final TagKey<Block> ROTATOR_HOPPERS = block("rotator_hoppers");
    public static final TagKey<Block> HOPPER_COUNTER_BLOCKS = block("hopper_counter_blocks");
    public static final TagKey<Block> STRUCTURE_BLOCK_IGNORED = block("structure_block_ignored");
    public static final TagKey<Item> CACTUS_ROTATORS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("carpet", "cactus_rotators"));
    public static final Map<DyeColor, TagKey<Block>> HOPPER_COUNTER_COLORS = counterColors();

    private CarpetTags() {}

    public static boolean isChainStoneBlock(BlockState state) {
        return state.hasProperty(BlockStateProperties.AXIS)
                && (state.is(CHAIN_STONE_BLOCKS) || state.getBlock() instanceof ChainBlock);
    }

    public static boolean isMovableAmethystBlock(BlockState state) {
        return state.is(MOVABLE_AMETHYST) || state.getBlock() instanceof BuddingAmethystBlock;
    }

    private static TagKey<Block> block(String path) {
        return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("carpet", path));
    }

    private static Map<DyeColor, TagKey<Block>> counterColors() {
        Map<DyeColor, TagKey<Block>> tags = new EnumMap<>(DyeColor.class);
        for (DyeColor color : DyeColor.values()) {
            tags.put(color, block("hopper_counter/" + color.getSerializedName()));
        }
        return Collections.unmodifiableMap(tags);
    }
}
