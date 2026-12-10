package decok.dfcdvadstf.catframe.model.state;

import decok.dfcdvadstf.catframe.core.Direction;
import decok.dfcdvadstf.catframe.model.IBlockStateProvider;
import decok.dfcdvadstf.catframe.model.state.property.EnumMetaProperty;
import decok.dfcdvadstf.catframe.model.state.property.EnumProperty;
import decok.dfcdvadstf.catframe.model.state.property.MappedMetaProperty;
import decok.dfcdvadstf.catframe.model.state.property.Property;
import decok.dfcdvadstf.catframe.model.state.property.StateDefinitions;
import decok.dfcdvadstf.catframe.world.level.block.state.Half;
import decok.dfcdvadstf.catframe.world.level.block.state.SlabType;
import decok.dfcdvadstf.catframe.world.level.block.state.StairsShape;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Common-side placement write-back registry.
 * <p>
 * The render pipeline discovers {@link BlockStateDefinition}s on the client, but placement is
 * authoritative on both logical sides. This registry therefore owns a small set of common-side
 * definitions for vanilla blocks whose placement rules are fully represented by metadata, instead
 * of looking them up in the client-only model registry. The definitions mirror the corresponding
 * render definitions; each one's resident reverse table remains the single encoding source of
 * truth ({@link BlockStateDefinition#getMetaFromState(BlockState)}).
 * <p>
 * A registration is consulted only after vanilla's own {@code onBlockPlaced} has run. The resolver
 * starts from that result, changes only the fields it owns, and the encoded value replaces the
 * placement metadata. Missing registrations, abstaining resolvers and unencodable results all
 * return the vanilla value unchanged.
 */
public final class BlockPlacementResolvers {

    private BlockPlacementResolvers() {
    }

    /**
     * Computes the placed state from vanilla's post-{@code onBlockPlaced} metadata.
     *
     * @param base the state decoded from vanilla's placement metadata
     * @param world the world being modified
     * @param x block X coordinate
     * @param y block Y coordinate
     * @param z block Z coordinate
     * @param side the clicked face (0-5)
     * @param hitX hit X coordinate inside the clicked block
     * @param hitY hit Y coordinate inside the clicked block
     * @param hitZ hit Z coordinate inside the clicked block
     * @param meta vanilla's post-placement metadata
     * @return the state to write, or {@code null} to keep vanilla's metadata
     */
    @FunctionalInterface
    public interface PlacementResolver {
        BlockState resolve(BlockState base, World world, int x, int y, int z, int side,
                           float hitX, float hitY, float hitZ, int meta);
    }

    private static final class Entry {
        private final BlockStateDefinition<?> definition;
        private final PlacementResolver resolver;

        private Entry(BlockStateDefinition<?> definition, PlacementResolver resolver) {
            this.definition = definition;
            this.resolver = resolver;
        }
    }

    private static final Map<Block, Entry> REGISTRY = new ConcurrentHashMap<>();

    /**
     * Registers a block's common-side placement definition and resolver. Re-registering the same
     * block replaces the previous entry.
     *
     * @param block the placed block
     * @param definition the definition used to decode the vanilla result and encode the resolved state
     * @param resolver the placement resolver
     */
    public static void register(Block block, BlockStateDefinition<?> definition, PlacementResolver resolver) {
        if (block == null || definition == null || resolver == null) {
            throw new IllegalArgumentException("block, definition and resolver must not be null");
        }
        REGISTRY.put(block, new Entry(definition, resolver));
    }

    /**
     * Resolves the final placement metadata for a block. {@link IBlockStateProvider} blocks are
     * left untouched here because {@code ModernBlock.onBlockPlaced} already applies their hook;
     * consulting both paths would run a third-party placement hook twice.
     *
     * @return the encoded metadata in {@code 0..15}, or {@code vanillaMeta} when this block does not
     *         participate in placement write-back
     */
    public static int resolveMeta(Block block, World world, int x, int y, int z, int side,
                                  float hitX, float hitY, float hitZ, int vanillaMeta) {
        if (block instanceof IBlockStateProvider) return vanillaMeta;
        Entry entry = REGISTRY.get(block);
        if (entry == null) return vanillaMeta;

        BlockState base = entry.definition.getStateFromMeta(vanillaMeta);
        BlockState placed = entry.resolver.resolve(base, world, x, y, z, side, hitX, hitY, hitZ, vanillaMeta);
        if (placed == null) return vanillaMeta;
        int encoded = entry.definition.getMetaFromState(placed);
        return encoded >= 0 ? encoded : vanillaMeta;
    }

    // ==================== Vanilla registrations ====================

    private static final Property<String> COLOR = StateDefinitions.COLOR;

    private static final EnumMetaProperty<Direction.Axis> AXIS = EnumMetaProperty.create(
            "axis", Direction.Axis.class, Arrays.asList(Direction.Axis.Y, Direction.Axis.X, Direction.Axis.Z),
            0xC, 2, true);
    private static final MappedMetaProperty<String> LOG_WOOD = MappedMetaProperty.of(
            "wood", Arrays.asList("oak", "spruce", "birch", "jungle"), 0x3, 0, false);
    private static final MappedMetaProperty<String> LOG2_WOOD = MappedMetaProperty.of(
            "wood", Arrays.asList("acacia", "dark_oak"), 0x1, 0, false);

    private static final EnumMetaProperty<Direction> STAIR_FACING = EnumMetaProperty.create(
            "facing", Direction.class, Arrays.asList(Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH),
            0x3, 0, false);
    private static final EnumMetaProperty<Half> STAIR_HALF = EnumMetaProperty.create(
            "half", Half.class, Arrays.asList(Half.BOTTOM, Half.TOP), 0x4, 2, false);
    private static final Property<StairsShape> STAIR_SHAPE = EnumProperty.create(
            "shape", StairsShape.class, StairsShape.STRAIGHT, StairsShape.INNER_LEFT, StairsShape.INNER_RIGHT,
            StairsShape.OUTER_LEFT, StairsShape.OUTER_RIGHT);

    private static final EnumMetaProperty<SlabType> SLAB_HALF = EnumMetaProperty.create(
            "half", SlabType.class, Arrays.asList(SlabType.BOTTOM, SlabType.TOP), 0x8, 3, false);
    private static final MappedMetaProperty<String> SLAB_VARIANT = MappedMetaProperty.of(
            "variant", Arrays.asList("stone", "sandstone", "wood", "cobblestone", "brick", "stone_brick",
                    "nether_brick", "quartz"), 0x7, 0, false);
    private static final MappedMetaProperty<String> WOOD_SLAB_VARIANT = MappedMetaProperty.of(
            "variant", Arrays.asList("oak", "spruce", "birch", "jungle", "acacia", "big_oak"), 0x7, 0, false);

    private static final PlacementResolver PASSTHROUGH =
            (base, world, x, y, z, side, hitX, hitY, hitZ, meta) -> base;

    private static final PlacementResolver PILLAR = (base, world, x, y, z, side, hitX, hitY, hitZ, meta) ->
            base.setValue(AXIS, axisForSide(side));

    private static final PlacementResolver STAIRS = (base, world, x, y, z, side, hitX, hitY, hitZ, meta) ->
            base.setValue(STAIR_HALF, halfForPlacement(side, hitY));

    private static final PlacementResolver SLAB = (base, world, x, y, z, side, hitX, hitY, hitZ, meta) ->
            base.setValue(SLAB_HALF, halfForPlacement(side, hitY) == Half.BOTTOM
                    ? SlabType.BOTTOM : SlabType.TOP);

    /**
     * Registers the first vanilla placement families: colors, logs, stairs and slabs. Blocks whose
     * metadata carries information outside the definition (for example leaf decay flags) are
     * deliberately not registered, because encoding their state would discard those bits.
     */
    public static void registerVanilla() {
        for (Block block : new Block[]{Blocks.wool, Blocks.carpet, Blocks.stained_glass,
                Blocks.stained_hardened_clay}) {
            registerColor(block);
        }

        registerLog(Blocks.log, false);
        registerLog(Blocks.log2, true);

        for (Block stair : new Block[]{Blocks.oak_stairs, Blocks.stone_stairs, Blocks.brick_stairs,
                Blocks.stone_brick_stairs, Blocks.nether_brick_stairs, Blocks.sandstone_stairs,
                Blocks.spruce_stairs, Blocks.birch_stairs, Blocks.jungle_stairs, Blocks.quartz_stairs,
                Blocks.acacia_stairs, Blocks.dark_oak_stairs}) {
            registerStairs(stair);
        }

        registerSlab(Blocks.stone_slab, false, false);
        registerSlab(Blocks.wooden_slab, true, false);
        registerSlab(Blocks.double_stone_slab, false, true);
        registerSlab(Blocks.double_wooden_slab, true, true);
    }

    static void registerColor(Block block) {
        register(block, definition(block, COLOR), PASSTHROUGH);
    }

    static void registerLog(Block block, boolean log2) {
        register(block, definition(block, log2 ? LOG2_WOOD : LOG_WOOD, AXIS), PILLAR);
    }

    static void registerStairs(Block block) {
        register(block, stairDefinition(block), STAIRS);
    }

    static void registerSlab(Block block, boolean wooden, boolean doubleSlab) {
        Property<?> variant = wooden ? WOOD_SLAB_VARIANT : SLAB_VARIANT;
        register(block, doubleSlab ? definition(block, variant) : definition(block, variant, SLAB_HALF),
                doubleSlab ? PASSTHROUGH : SLAB);
    }

    private static BlockStateDefinition<Block> definition(Block block, Property<?>... properties) {
        return new BlockStateDefinition.Builder<Block>(block).add(properties).create();
    }

    private static BlockStateDefinition<Block> stairDefinition(Block stair) {
        return new BlockStateDefinition.Builder<Block>(stair)
                .add(STAIR_FACING, STAIR_HALF, STAIR_SHAPE)
                .dynamic(STAIR_SHAPE)
                .create();
    }

    private static Direction.Axis axisForSide(int side) {
        if (side <= 1) return Direction.Axis.Y;
        return side <= 3 ? Direction.Axis.Z : Direction.Axis.X;
    }

    /** Exact vanilla slab/stair half rule: bottom unless placed on the lower face or above hitY 0.5. */
    private static Half halfForPlacement(int side, float hitY) {
        return side != 0 && (side == 1 || hitY <= 0.5F) ? Half.BOTTOM : Half.TOP;
    }
}
