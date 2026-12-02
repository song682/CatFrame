package decok.dfcdvadstf.catframe.adapter.vanilla.model;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.core.Direction;
import decok.dfcdvadstf.catframe.model.Models;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.property.BooleanFlagProperty;
import decok.dfcdvadstf.catframe.model.state.property.EnumMetaProperty;
import decok.dfcdvadstf.catframe.model.state.property.EnumProperty;
import decok.dfcdvadstf.catframe.model.state.property.MappedMetaProperty;
import decok.dfcdvadstf.catframe.model.state.property.Property;
import decok.dfcdvadstf.catframe.model.state.property.StateDefinitions;
import decok.dfcdvadstf.catframe.model.state.property.TableMetaProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.ComparatorMode;
import decok.dfcdvadstf.catframe.world.level.block.state.DoubleBlockHalf;
import decok.dfcdvadstf.catframe.world.level.block.state.DoorHingeSide;
import decok.dfcdvadstf.catframe.world.level.block.state.Half;
import decok.dfcdvadstf.catframe.world.level.block.state.PistonType;
import decok.dfcdvadstf.catframe.world.level.block.state.RailShape;
import decok.dfcdvadstf.catframe.world.level.block.state.SlabType;
import decok.dfcdvadstf.catframe.world.level.block.state.StairsShape;
import decok.dfcdvadstf.catframe.world.level.block.state.TorchFacing;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRotatedPillar;
import net.minecraft.block.BlockSlab;
import net.minecraft.block.BlockStairs;
import net.minecraft.init.Blocks;

import java.util.Arrays;

/**
 * Registration entry point for typed state definitions ({@link BlockStateDefinition}) of vanilla blocks.
 * <p>
 * Replaces the old {@code VanillaMetadataMapper} ({@code IMetadataMapper} lambda) and the redundant
 * {@code metadata_map.json}: the "metadata → property value → variant key" decoding layer is unified into
 * {@link Property} value domains + {@link BlockStateDefinition.MetaCodec}, aligning with the wiki / modern
 * {@code BlockStateModelDispatcher} "property + value-domain driven dispatch" model.
 *
 * <h3>Behavior preservation</h3>
 * Each def's {@code getStateFromMeta(meta)} reproduces the same {@code {property:value}} mapping emitted by the
 * old lambdas; variant matching uniformly goes through {@code RenderDispatcher.buildVariantKey} (alphabetical +
 * {@code toString()}),
 * so the final variant key is byte-identical to the old path. String-valued properties use
 * {@link StateDefinitions#stringProp}; dedicated state vocabularies use their enum types and
 * {@link EnumProperty} / {@link EnumMetaProperty}, with
 * {@link decok.dfcdvadstf.catframe.core.StringRepresentable} keeping serialized names aligned with
 * the variant key values in the blockstate JSON.
 *
 * <h3>World-computed properties</h3>
 * Stair {@code shape}, pane {@code north/east/south/west}, door cross-half fields and the other
 * connection flags are marked {@code .dynamic(...)} (excluded from meta decoding) and are resolved
 * from the world at render time by {@link VanillaStateUpdaters}.
 */
@SideOnly(Side.CLIENT)
public final class VanillaStateDefinitions {

        private VanillaStateDefinitions() {
        }

        // ==================== Shared / per-block property constants ====================

        // Logs / leaves
        public static final Property<String> LOG_WOOD = StateDefinitions.stringProp("wood", "oak", "spruce", "birch",
                        "jungle");
        public static final Property<String> LOG2_WOOD = StateDefinitions.stringProp("wood", "acacia", "dark_oak");

        // Single variant / wood (clamp decode)
        public static final Property<String> SAPLING_VARIANT = StateDefinitions.stringProp("variant", "oak", "spruce",
                        "birch", "jungle", "acacia", "dark_oak");
        public static final Property<String> EGG_VARIANT = StateDefinitions.stringProp("variant", "stone",
                        "cobblestone", "stone_brick",
                        "mossy_stone_brick", "cracked_stone_brick", "chiseled_stone_brick");
        public static final Property<String> PLANK_WOOD = StateDefinitions.stringProp("wood", "oak", "spruce", "birch",
                        "jungle", "acacia", "dark_oak");
        public static final Property<String> STONEBRICK_VARIANT = StateDefinitions.stringProp("variant", "stonebrick",
                        "mossy_stonebrick",
                        "cracked_stonebrick", "chiseled_stonebrick");
        public static final Property<String> SANDSTONE_VARIANT = StateDefinitions.stringProp("variant", "sandstone",
                        "chiseled_sandstone", "smooth_sandstone");
        public static final Property<String> SAND_VARIANT = StateDefinitions.stringProp("variant", "sand", "red_sand");
        public static final Property<String> DIRT_VARIANT = StateDefinitions.stringProp("variant", "dirt", "podzol");
        public static final Property<String> WALL_VARIANT = StateDefinitions.stringProp("variant", "cobblestone",
                        "mossy_cobblestone");

        // Flowers
        public static final Property<String> RED_FLOWER_VARIANT = StateDefinitions.stringProp("variant", "poppy",
                        "blue_orchid", "allium", "houstonia",
                        "tulip_red", "tulip_orange", "tulip_white", "tulip_pink", "oxeye_daisy");
        public static final Property<String> YELLOW_FLOWER_VARIANT = StateDefinitions.stringProp("variant",
                        "dandelion");

        // Tall grass (single block)
        public static final Property<String> TALLGRASS_VARIANT = StateDefinitions.stringProp("variant", "grass",
                        "fern");

        // Grass block snow overlay (dynamic; computed at runtime by the SNOWY updater from the block above)
        public static final Property<String> SNOWY = StateDefinitions.stringProp("snowy", "false", "true");

        // Double plants (2 blocks tall)
        public static final Property<String> DOUBLE_PLANT_VARIANT = StateDefinitions.stringProp("variant", "sunflower",
                        "lilac",
                        "double_grass", "double_fern", "rose_bush", "peony");
        // Double plants use lower/upper, distinct from slab bottom/top.
        public static final Property<DoubleBlockHalf> PLANT_HALF = EnumProperty.create("half",
                        DoubleBlockHalf.class, DoubleBlockHalf.LOWER, DoubleBlockHalf.UPPER);

        // Stone slab
        public static final Property<String> SLAB_VARIANT = StateDefinitions.stringProp("variant", "stone",
                        "sandstone", "wood", "cobblestone",
                        "brick", "stone_brick", "nether_brick", "quartz");

        // Anvil
        public static final Property<Direction> ANVIL_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
        public static final Property<String> ANVIL_DAMAGE = StateDefinitions.stringProp("damage", "0", "1", "2");

        // Crop age
        public static final Property<String> AGE = StateDefinitions.stringProp("age", "0", "1", "2", "3", "4", "5",
                        "6", "7");

        // Hopper
        public static final Property<Direction> HOPPER_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);
        public static final Property<String> POWERED = StateDefinitions.stringProp("powered", "false", "true");

        // Quartz block
        public static final Property<String> QUARTZ_TYPE = StateDefinitions.stringProp("type", "quartz_block",
                        "chiseled_quartz_block", "quartz_pillar");

        // Stairs
        public static final Property<Direction> STAIR_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH);
        public static final Property<StairsShape> STAIR_SHAPE = EnumProperty.create("shape", StairsShape.class,
                        StairsShape.STRAIGHT, StairsShape.INNER_LEFT, StairsShape.INNER_RIGHT,
                        StairsShape.OUTER_LEFT, StairsShape.OUTER_RIGHT);

        // Pane connections
        public static final Property<String> PANE_NORTH = StateDefinitions.stringProp("north", "false", "true");
        public static final Property<String> PANE_EAST = StateDefinitions.stringProp("east", "false", "true");
        public static final Property<String> PANE_SOUTH = StateDefinitions.stringProp("south", "false", "true");
        public static final Property<String> PANE_WEST = StateDefinitions.stringProp("west", "false", "true");

        // Wooden slab variants (double_wooden_slab / wooden_slab: 6 in total via BlockWoodSlab.field_150005_b)
        public static final Property<String> WOOD_SLAB_VARIANT = StateDefinitions.stringProp("variant", "oak",
                        "spruce", "birch", "jungle", "acacia", "big_oak");

        // Torch facing (east/west/south/north wall-mounted, standing on the ground)
        public static final Property<TorchFacing> TORCH_FACING = EnumProperty.create("facing", TorchFacing.class,
                        TorchFacing.EAST, TorchFacing.WEST, TorchFacing.SOUTH, TorchFacing.NORTH, TorchFacing.STANDING);

        // Trapdoor
        public static final Property<Direction> TRAPDOOR_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);
        public static final Property<String> OPEN = StateDefinitions.stringProp("open", "false", "true");

        // Doors (iron + wooden): the facing values align with the DOOR updater's 1.8 mapping table (east/south/west/north)
        public static final Property<Direction> DOOR_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH);
        public static final Property<DoubleBlockHalf> DOOR_HALF = EnumProperty.create("half",
                        DoubleBlockHalf.class, DoubleBlockHalf.LOWER, DoubleBlockHalf.UPPER);
        public static final Property<DoorHingeSide> DOOR_HINGE = EnumProperty.create("hinge", DoorHingeSide.class,
                        DoorHingeSide.LEFT, DoorHingeSide.RIGHT);

        // Cauldron water level
        public static final Property<String> LEVEL = StateDefinitions.stringProp("level", "0", "1", "2", "3");

        // Redstone wire signal strength
        public static final Property<String> POWER = StateDefinitions.stringProp("power", "0", "1", "2", "3", "4", "5",
                        "6", "7",
                        "8", "9", "10", "11", "12", "13", "14", "15");

        // Redstone wire climbing (1.7.10 renderBlockRedstoneWire's four independent ramp faces)
        public static final Property<String> REDSTONE_UP_NORTH = StateDefinitions.stringProp("up_north", "false",
                        "true");
        public static final Property<String> REDSTONE_UP_EAST = StateDefinitions.stringProp("up_east", "false",
                        "true");
        public static final Property<String> REDSTONE_UP_SOUTH = StateDefinitions.stringProp("up_south", "false",
                        "true");
        public static final Property<String> REDSTONE_UP_WEST = StateDefinitions.stringProp("up_west", "false",
                        "true");

        // Repeater / comparator facing (output direction)
        public static final Property<Direction> DIODE_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
        public static final Property<String> DELAY = StateDefinitions.stringProp("delay", "1", "2", "3", "4");
        public static final Property<ComparatorMode> COMPARATOR_MODE = EnumProperty.create("mode", ComparatorMode.class,
                        ComparatorMode.COMPARE, ComparatorMode.SUBTRACT);

        // Piston facing (down/up/north/south/west/east - EnumFacing order) plus the extended flag.
        // Piston heads use PistonType for the same bit-3 position.
        public static final Property<Direction> PISTON_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);
        public static final Property<String> EXTENDED = StateDefinitions.stringProp("extended", "false", "true");
        // Legacy 1.7.10 sticky vocabulary retained for external compatibility.
        public static final Property<String> STICKY = StateDefinitions.stringProp("sticky", "false", "true");
        public static final Property<PistonType> PISTON_TYPE = EnumProperty.create("type", PistonType.class);

        // ==================== Group four: ladder / lever / fence gate, etc. ====================

        // Ladder facing (north/south/west/east)
        public static final Property<Direction> LADDER_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);

        // Lever facing (east/west/south/north/up/down)
        public static final Property<Direction> LEVER_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH, Direction.UP, Direction.DOWN);

        // Fence gate facing (south/west/north/east - BlockDirectional order)
        public static final Property<Direction> FENCE_GATE_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST);

        // Pumpkin facing (south/east/north/west - special order)
        public static final Property<Direction> PUMPKIN_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.SOUTH, Direction.EAST, Direction.NORTH, Direction.WEST);

        // Dispenser/dropper facing (down/up/north/south/west/east - EnumFacing order)
        public static final Property<Direction> DISPENSER_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);

        // Button facing (east/west/south/north - wall-mounted only)
        public static final Property<Direction> BUTTON_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH);

        // Furnace facing (north/south/west/east)
        public static final Property<Direction> FURNACE_FACING = EnumProperty.create("facing", Direction.class,
                        Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);

        // ==================== Property-level metadata byte mapping (per-property decode) ====================
        //
        // These replace the former whole-definition positional MetaCodec lambdas for the linear /
        // bit-field / clamp cases: each property owns the metadata bit field it decodes, so
        // BlockStateDefinition resolves meta by calling each static property's decode() directly
        // (see BlockStateDefinition per-property decoding). The remaining non-linear switch blocks
        // (torch/lever/ladder/hopper/dispenser/button/furnace/quartz and the constant-value ones)
        // still use a positional MetaCodec, which takes precedence when present.

        /** Convenience: build a String-valued linear/clamp meta property (mask>>shift indexes the value list). */
        private static MappedMetaProperty<String> smeta(String name, int mask, int shift, boolean wrap, String... values) {
                return MappedMetaProperty.of(name, Arrays.asList(values), mask, shift, wrap);
        }

        // Axis: raw = (meta & 0xC) >> 2, wraps into {y, x, z} (vanilla (meta>>2)%3).
        public static final EnumMetaProperty<Direction.Axis> AXIS_META = EnumMetaProperty.create("axis",
                        Direction.Axis.class,
                        Arrays.asList(Direction.Axis.Y, Direction.Axis.X, Direction.Axis.Z), 0xC, 2, true);

        // Log / log2 wood type fields.
        public static final MappedMetaProperty<String> LOG_WOOD_META = smeta("wood", 3, 0, false,
                        "oak", "spruce", "birch", "jungle");
        public static final MappedMetaProperty<String> LOG2_WOOD_META = smeta("wood", 1, 0, false,
                        "acacia", "dark_oak");

        // Slab/stairs half bit fields: half lives on bit 3 for most blocks, bit 2 for stairs.
        // Metadata encodes 0=bottom, 1=top for slabs/stairs and 0=lower, 1=upper for double blocks.
        public static final EnumMetaProperty<SlabType> SLAB_HALF_B3 = EnumMetaProperty.create("half",
                        SlabType.class, Arrays.asList(SlabType.BOTTOM, SlabType.TOP), 8, 3, false);
        public static final EnumMetaProperty<Half> HALF_BOTTOM_TOP_B3 = EnumMetaProperty.create("half",
                        Half.class, Arrays.asList(Half.BOTTOM, Half.TOP), 8, 3, false);
        public static final EnumMetaProperty<Half> HALF_BOTTOM_TOP_B2 = EnumMetaProperty.create("half",
                        Half.class, Arrays.asList(Half.BOTTOM, Half.TOP), 4, 2, false);
        public static final EnumMetaProperty<DoubleBlockHalf> HALF_LOWER_UPPER_B3 = EnumMetaProperty.create("half",
                        DoubleBlockHalf.class, Arrays.asList(DoubleBlockHalf.LOWER, DoubleBlockHalf.UPPER), 8, 3, false);

        // Rail shape is already computed by vanilla and stored in metadata; powered rails use bit 3.
        public static final TableMetaProperty<RailShape> RAIL_SHAPE_META = TableMetaProperty.of("shape",
                        Arrays.asList(RailShape.NORTH_SOUTH, RailShape.EAST_WEST, RailShape.ASCENDING_EAST,
                                        RailShape.ASCENDING_WEST, RailShape.ASCENDING_NORTH, RailShape.ASCENDING_SOUTH,
                                        RailShape.SOUTH_EAST, RailShape.SOUTH_WEST, RailShape.NORTH_WEST,
                                        RailShape.NORTH_EAST),
                        0xF, 0, RailShape.NORTH_SOUTH,
                        RailShape.NORTH_SOUTH, RailShape.EAST_WEST, RailShape.ASCENDING_EAST,
                        RailShape.ASCENDING_WEST, RailShape.ASCENDING_NORTH, RailShape.ASCENDING_SOUTH,
                        RailShape.SOUTH_EAST, RailShape.SOUTH_WEST, RailShape.NORTH_WEST, RailShape.NORTH_EAST);
        public static final TableMetaProperty<RailShape> POWERED_RAIL_SHAPE_META = TableMetaProperty.of("shape",
                        Arrays.asList(RailShape.NORTH_SOUTH, RailShape.EAST_WEST, RailShape.ASCENDING_EAST,
                                        RailShape.ASCENDING_WEST, RailShape.ASCENDING_NORTH, RailShape.ASCENDING_SOUTH),
                        7, 0, RailShape.NORTH_SOUTH,
                        RailShape.NORTH_SOUTH, RailShape.EAST_WEST, RailShape.ASCENDING_EAST,
                        RailShape.ASCENDING_WEST, RailShape.ASCENDING_NORTH, RailShape.ASCENDING_SOUTH);
        public static final MappedMetaProperty<Boolean> RAIL_POWERED_B3 = MappedMetaProperty.of("powered",
                        Arrays.asList(Boolean.FALSE, Boolean.TRUE), 8, 3, false);

        // Stairs / trapdoor facing (linear meta & 3, block-specific value order).
        public static final EnumMetaProperty<Direction> STAIR_FACING_META = EnumMetaProperty.create("facing",
                        Direction.class, Arrays.asList(Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH),
                        3, 0, false);
        public static final EnumMetaProperty<Direction> TRAPDOOR_FACING_META = EnumMetaProperty.create("facing",
                        Direction.class, Arrays.asList(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST),
                        3, 0, false);
        public static final EnumMetaProperty<Direction> FENCE_GATE_FACING_META = EnumMetaProperty.create("facing",
                        Direction.class, Arrays.asList(Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST),
                        3, 0, false);
        public static final EnumMetaProperty<Direction> PUMPKIN_FACING_META = EnumMetaProperty.create("facing",
                        Direction.class, Arrays.asList(Direction.SOUTH, Direction.EAST, Direction.NORTH, Direction.WEST),
                        3, 0, false);

        // Single-variant clamp fields (mask 0x7 or full nibble, clamped to the last value).
        public static final MappedMetaProperty<String> SAPLING_VARIANT_META = smeta("variant", 7, 0, false,
                        "oak", "spruce", "birch", "jungle", "acacia", "dark_oak");
        public static final MappedMetaProperty<String> EGG_VARIANT_META = smeta("variant", 7, 0, false,
                        "stone", "cobblestone", "stone_brick", "mossy_stone_brick", "cracked_stone_brick",
                        "chiseled_stone_brick");
        public static final MappedMetaProperty<String> PLANK_WOOD_META = smeta("wood", 0xF, 0, false,
                        "oak", "spruce", "birch", "jungle", "acacia", "dark_oak");
        public static final MappedMetaProperty<String> STONEBRICK_VARIANT_META = smeta("variant", 0xF, 0, false,
                        "stonebrick", "mossy_stonebrick", "cracked_stonebrick", "chiseled_stonebrick");
        public static final MappedMetaProperty<String> SANDSTONE_VARIANT_META = smeta("variant", 0xF, 0, false,
                        "sandstone", "chiseled_sandstone", "smooth_sandstone");
        public static final MappedMetaProperty<String> RED_FLOWER_VARIANT_META = smeta("variant", 0xF, 0, false,
                        "poppy", "blue_orchid", "allium", "houstonia", "tulip_red", "tulip_orange", "tulip_white",
                        "tulip_pink", "oxeye_daisy");

        // Slab / double-slab variant fields.
        public static final MappedMetaProperty<String> SLAB_VARIANT_META = smeta("variant", 7, 0, false,
                        "stone", "sandstone", "wood", "cobblestone", "brick", "stone_brick", "nether_brick", "quartz");
        public static final MappedMetaProperty<String> WOOD_SLAB_VARIANT_META = smeta("variant", 7, 0, false,
                        "oak", "spruce", "birch", "jungle", "acacia", "big_oak");
        public static final MappedMetaProperty<String> DOUBLE_PLANT_VARIANT_META = smeta("variant", 7, 0, false,
                        "sunflower", "lilac", "double_grass", "double_fern", "rose_bush", "peony");

        // Anvil facing + damage.
        public static final EnumMetaProperty<Direction> ANVIL_FACING_META = EnumMetaProperty.create("facing",
                        Direction.class, Arrays.asList(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST),
                        3, 0, false);
        public static final MappedMetaProperty<String> ANVIL_DAMAGE_META = smeta("damage", 0xC, 2, false, "0", "1", "2");

        // Cauldron level / redstone power / repeater delay + facing.
        public static final MappedMetaProperty<String> LEVEL_META = smeta("level", 3, 0, false, "0", "1", "2", "3");
        public static final MappedMetaProperty<String> POWER_META = smeta("power", 0xF, 0, false,
                        "0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15");
        public static final EnumMetaProperty<Direction> DIODE_FACING_META = EnumMetaProperty.create("facing",
                        Direction.class, Arrays.asList(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST),
                        3, 0, false);
        public static final MappedMetaProperty<String> DELAY_META = smeta("delay", 0xC, 2, false, "1", "2", "3", "4");

        // Piston facing (meta & 7 clamped to the six EnumFacing values) + extended flag (bit 3).
        public static final EnumMetaProperty<Direction> PISTON_FACING_META = EnumMetaProperty.create("facing",
                        Direction.class,
                        Arrays.asList(Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST,
                                        Direction.EAST),
                        7, 0, false);
        public static final BooleanFlagProperty EXTENDED_FLAG = BooleanFlagProperty.flag("extended", 8);
        // Legacy 1.7.10 sticky flag retained for external compatibility.
        public static final BooleanFlagProperty STICKY_FLAG = BooleanFlagProperty.flag("sticky", 8);
        public static final EnumMetaProperty<PistonType> PISTON_TYPE_B3 = EnumMetaProperty.create("type",
                        PistonType.class, Arrays.asList(PistonType.DEFAULT, PistonType.STICKY), 8, 3, false);

        // Trapdoor open flag (bit 2).
        public static final BooleanFlagProperty OPEN_B2 = BooleanFlagProperty.flag("open", 4);

        // Lever / button / hopper powered flag (bit 3).
        public static final BooleanFlagProperty POWERED_B3 = BooleanFlagProperty.flag("powered", 8);

        // Non-linear facing tables (raw = meta & 7): EnumMetaProperty table mode replaces the former
        // switch lambdas. Each entry maps a raw meta field value to a Direction / TorchFacing whose
        // serialized name matches the blockstate variant-key value; the fallback covers out-of-range raws.
        public static final EnumMetaProperty<Direction> SWITCH_NSWE = EnumMetaProperty.withTable("facing", 7, 0,
                        Direction.NORTH,
                        Direction.NORTH, Direction.NORTH, Direction.NORTH, Direction.SOUTH, Direction.WEST,
                        Direction.EAST, Direction.NORTH, Direction.NORTH);
        public static final EnumMetaProperty<Direction> LEVER_FACING_TABLE = EnumMetaProperty.withTable("facing", 7, 0,
                        Direction.DOWN,
                        Direction.DOWN, Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH,
                        Direction.UP, Direction.UP, Direction.DOWN);
        public static final EnumMetaProperty<Direction> DISPENSER_FACING_TABLE = EnumMetaProperty.withTable("facing", 7, 0,
                        Direction.NORTH,
                        Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST,
                        Direction.EAST, Direction.NORTH, Direction.NORTH);
        public static final EnumMetaProperty<Direction> BUTTON_FACING_TABLE = EnumMetaProperty.withTable("facing", 7, 0,
                        Direction.EAST,
                        Direction.EAST, Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH,
                        Direction.EAST, Direction.EAST, Direction.EAST);
        public static final EnumMetaProperty<Direction> HOPPER_FACING_TABLE = EnumMetaProperty.withTable("facing", 7, 0,
                        Direction.DOWN,
                        Direction.DOWN, Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST,
                        Direction.EAST, Direction.DOWN, Direction.DOWN);
        public static final EnumMetaProperty<TorchFacing> TORCH_FACING_TABLE = EnumMetaProperty.withTable("facing", 7, 0,
                        TorchFacing.STANDING,
                        TorchFacing.STANDING, TorchFacing.EAST, TorchFacing.WEST, TorchFacing.SOUTH, TorchFacing.NORTH,
                        TorchFacing.STANDING, TorchFacing.STANDING, TorchFacing.STANDING);

        // Non-linear single-variant String tables (raw = full meta & 0xF). These replace the former
        // positional MetaCodec for sand/dirt/tallgrass/quartz, where the meta field is not a contiguous
        // ordinal range (e.g. dirt only becomes podzol at raw 2, tallgrass becomes grass only at raw 1).
        public static final MappedMetaProperty<String> SAND_VARIANT_META = smeta("variant", 0xF, 0, false,
                        "sand", "red_sand");
        public static final MappedMetaProperty<String> WALL_VARIANT_META = smeta("variant", 0xF, 0, false,
                        "cobblestone", "mossy_cobblestone");
        // yellow_flower: dandelion only (constant). Mask 0 -> raw always 0 -> the single value.
        public static final MappedMetaProperty<String> YELLOW_FLOWER_VARIANT_META = smeta("variant", 0, 0, false,
                        "dandelion");
        public static final TableMetaProperty<String> DIRT_VARIANT_META = TableMetaProperty.of("variant",
                        Arrays.asList("dirt", "podzol"), 0xF, 0, "dirt",
                        null, null, "podzol");
        public static final TableMetaProperty<String> TALLGRASS_VARIANT_META = TableMetaProperty.of("variant",
                        Arrays.asList("grass", "fern"), 0xF, 0, "fern",
                        null, "grass");
        // quartz_block: type and axis are each a pure function of the full meta (0-4), so the former
        // joint switch decomposes into two independent raw tables.
        public static final TableMetaProperty<String> QUARTZ_TYPE_META = TableMetaProperty.of("type",
                        Arrays.asList("quartz_block", "chiseled_quartz_block", "quartz_pillar"), 0xF, 0, "quartz_block",
                        "quartz_block", "chiseled_quartz_block", "quartz_pillar", "quartz_pillar", "quartz_pillar");
        public static final TableMetaProperty<Direction.Axis> QUARTZ_AXIS_META = TableMetaProperty.of("axis",
                        Arrays.asList(Direction.Axis.Y, Direction.Axis.X, Direction.Axis.Z), 0xF, 0, Direction.Axis.Y,
                        null, null, null, Direction.Axis.X, Direction.Axis.Z);

        // Comparator mode / powered bit fields. The lit comparator always reports powered=true, so its
        // powered property is a constant one-value field (mask 0 -> raw 0 regardless of meta).
        public static final EnumMetaProperty<ComparatorMode> COMPARATOR_MODE_META = EnumMetaProperty.create("mode",
                        ComparatorMode.class, Arrays.asList(ComparatorMode.COMPARE, ComparatorMode.SUBTRACT), 4, 2, false);
        public static final MappedMetaProperty<String> COMPARATOR_POWERED_LIT = smeta("powered", 0, 0, false, "true");
        public static final MappedMetaProperty<String> COMPARATOR_POWERED_B3 = smeta("powered", 8, 3, false,
                        "false", "true");

        // ==================== Registration entry points ====================

        /**
         * Registers the typed state definitions of all vanilla blocks. Called during preInit (earlier than the
         * texture-stitching-time {@code ModelManagerDataLoader.init()} triggered by {@code TexturesStitch}).
         */
        @SideOnly(Side.CLIENT)
        public static void registerVanillaStateDefinitions() {
                registerVanillaBaseClasses();
                registerColorBlocks();
                registerLogsAndLeaves();
                registerSingleVariantBlocks();
                registerSlabAndAnvil();
                registerCrops();
                registerHopper();
                registerQuartzBlock();
                registerStairs();
                registerWall();
                registerPanes();
                registerGrass();
                registerFlowersAndGrass();
                registerDoubleSlabs();
                registerWoodenSlab();
                registerTorches();
                registerRails();
                registerTrapdoor();
                registerDoors();
                registerCauldron();
                registerRedstoneWire();
                registerRepeaters();
                registerComparators();
                registerLadder();
                registerLever();
                registerFenceGate();
                registerPumpkins();
                registerDispenserAndDropper();
                registerButtons();
                registerFurnaces();
                registerPistons();
        }

        // ==================== Vanilla base-class state definition fragments (automatic BlockState
        // inheritance) ====================

        /**
         * Registers state definition fragments of vanilla block base classes so that custom subclasses
         * automatically inherit properties and meta decoding along the inheritance chain.
         * <p>
         * Subclasses (such as a mod's {@code PillarBlock} extension) need not declare properties manually: calling
         * {@code Models.register(block).register()} or {@code ModernBlock.register(block)} during preInit
         * automatically merges the parent fragments (see {@code CatStateInheritance}).
         * <p>
         * Note: the codec must be safe for all 16 meta values (Builder.create() pre-fills
         * resolvedByMeta[0..15]), so indices are always clamped into the value domain.
         */
        private static void registerVanillaBaseClasses() {
                // BlockRotatedPillar (1.7.10's PillarBlock): axis is encoded in meta bit2-3
                // (0=y,1=x,2=z), with the low 2 bits reserved for subclasses (e.g. a log's wood type) -
                // aligned with the j1|b0 bit-field layout of onBlockPlaced. The AXIS_META property owns
                // that bit field, so no whole-definition codec is needed.
                BlockStateDefinition<Class<?>> pillarDef = new BlockStateDefinition.Builder<Class<?>>(
                                BlockRotatedPillar.class)
                                .add(AXIS_META)
                                .create();
                Models.registerBase(BlockRotatedPillar.class).states(pillarDef).register();

                // BlockStairs: facing[meta&3: 0=east,1=west,2=south,3=north] +
                // half[bit2: 0=bottom,1=top] + shape (corner computed at runtime by the STAIRS updater).
                BlockStateDefinition<Class<?>> stairsDef = new BlockStateDefinition.Builder<Class<?>>(
                                BlockStairs.class)
                                .add(STAIR_FACING_META, HALF_BOTTOM_TOP_B2, STAIR_SHAPE)
                                .dynamic(STAIR_SHAPE)
                                .updater(VanillaStateUpdaters.STAIRS)
                                .create();
                Models.registerBase(BlockStairs.class)
                                .states(stairsDef)
                                .register();

                // BlockSlab: half is encoded in meta bit3 (0=bottom,1=top), with the low 3 bits reserved for subclass variants.
                BlockStateDefinition<Class<?>> slabDef = new BlockStateDefinition.Builder<Class<?>>(BlockSlab.class)
                                .add(SLAB_HALF_B3)
                                .create();
                Models.registerBase(BlockSlab.class).states(slabDef).register();
        }

        // ==================== Pure 16-color blocks (single COLOR, default cartesian decode of meta&15) ====================

        private static void registerColorBlocks() {
                colorBlock(Blocks.wool);
                colorBlock(Blocks.carpet);
                colorBlock(Blocks.stained_glass);
                colorBlock(Blocks.stained_hardened_clay);
        }

        private static void colorBlock(Block block) {
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<>(block)
                                .add(StateDefinitions.COLOR)
                                .create();
                Models.register(block).states(def).register();
        }

        // ==================== Logs (wood+axis) / leaves (wood) ====================

        private static void registerLogsAndLeaves() {
                // log: wood={oak,spruce,birch,jungle}[meta&3], axis={y,x,z}[(meta>>2)%3] - each property owns its bit field
                BlockStateDefinition<Block> logDef = new BlockStateDefinition.Builder<Block>(Blocks.log)
                                .add(LOG_WOOD_META, AXIS_META)
                                .create();
                Models.register(Blocks.log).states(logDef).register();

                // log2: wood={acacia,dark_oak}[meta&1], axis as above
                BlockStateDefinition<Block> log2Def = new BlockStateDefinition.Builder<Block>(Blocks.log2)
                                .add(LOG2_WOOD_META, AXIS_META)
                                .create();
                Models.register(Blocks.log2).states(log2Def).register();

                // leaves: wood[meta&3] (single property, default decode meta%4 == meta&3)
                BlockStateDefinition<Block> leavesDef = new BlockStateDefinition.Builder<Block>(Blocks.leaves)
                                .add(LOG_WOOD)
                                .create();
                Models.register(Blocks.leaves).states(leavesDef).register();

                // leaves2: wood[meta&1] (single property, default decode meta%2 == meta&1)
                BlockStateDefinition<Block> leaves2Def = new BlockStateDefinition.Builder<Block>(Blocks.leaves2)
                                .add(LOG2_WOOD)
                                .create();
                Models.register(Blocks.leaves2).states(leaves2Def).register();
        }

        // ==================== Single variant/wood (clamp / conditional decode) ====================

        private static void registerSingleVariantBlocks() {
                // clamp-style single variants: the property itself carries the mask/clamp byte mapping
                singleMeta(Blocks.sapling, SAPLING_VARIANT_META);
                singleMeta(Blocks.monster_egg, EGG_VARIANT_META);
                singleMeta(Blocks.planks, PLANK_WOOD_META);
                singleMeta(Blocks.stonebrick, STONEBRICK_VARIANT_META);
                singleMeta(Blocks.sandstone, SANDSTONE_VARIANT_META);

                // sand: meta==0 ? sand : red_sand (clamped: any non-zero meta resolves to red_sand)
                singleMeta(Blocks.sand, SAND_VARIANT_META);
                // dirt: podzol only at meta==2, everything else dirt (non-linear table)
                singleMeta(Blocks.dirt, DIRT_VARIANT_META);
        }

        /** Registers a block whose only property is a meta-backed property that decodes itself (no positional codec). */
        private static void singleMeta(Block block, Property<?> prop) {
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<>(block)
                                .add(prop)
                                .create();
                Models.register(block).states(def).register();
        }

        // ==================== Stone slab (half+variant) / anvil (facing+damage)
        // ====================

        private static void registerSlabAndAnvil() {
                // stone_slab: half=(meta&8)==0?bottom:top, variant=SLAB_TYPES[meta&7]
                BlockStateDefinition<Block> slabDef = new BlockStateDefinition.Builder<Block>(Blocks.stone_slab)
                                .add(SLAB_HALF_B3, SLAB_VARIANT_META)
                                .create();
                Models.register(Blocks.stone_slab).states(slabDef).register();

                // anvil: facing={north,east,south,west}[meta&3],
                // damage={0,1,2}[min((meta>>2)&3,2)]
                BlockStateDefinition<Block> anvilDef = new BlockStateDefinition.Builder<Block>(Blocks.anvil)
                                .add(ANVIL_FACING_META, ANVIL_DAMAGE_META)
                                .create();
                Models.register(Blocks.anvil).states(anvilDef).register();
        }

        // ==================== Crops (single age, meta&7; default decode meta%8 == meta&7)
        // ====================

        private static void registerCrops() {
                cropAge(Blocks.wheat);
                cropAge(Blocks.carrots);
                cropAge(Blocks.potatoes);
                cropAge(Blocks.melon_stem);
                cropAge(Blocks.pumpkin_stem);
                cropAge(Blocks.reeds);
        }

        private static void cropAge(Block block) {
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<>(block)
                                .add(AGE)
                                .create();
                Models.register(block).states(def).register();
        }

        // ==================== Hopper (facing+powered, custom codec) ====================

        private static void registerHopper() {
                // hopper: facing non-linear raw = meta & 7 (2=north,3=south,4=west,5=east, else down) + powered (bit 3)
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(Blocks.hopper)
                                .add(HOPPER_FACING_TABLE, POWERED_B3)
                                .create();
                Models.register(Blocks.hopper).states(def).register();
        }

        // ==================== Quartz block (type[+axis], custom codec) ====================

        private static void registerQuartzBlock() {
                // quartz_block: type + axis are both decoded from the full meta nibble; each is an
                // independent raw table, so the former joint switch is expressed per-property.
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(Blocks.quartz_block)
                                .add(QUARTZ_TYPE_META, QUARTZ_AXIS_META)
                                .create();
                Models.register(Blocks.quartz_block).states(def).register();
        }

        // ==================== Stairs (facing+half static, shape dynamic) ====================

        private static void registerStairs() {
                Block[] stairs = {
                                Blocks.oak_stairs, Blocks.stone_stairs, Blocks.brick_stairs, Blocks.stone_brick_stairs,
                                Blocks.nether_brick_stairs, Blocks.sandstone_stairs, Blocks.spruce_stairs,
                                Blocks.birch_stairs,
                                Blocks.jungle_stairs, Blocks.quartz_stairs, Blocks.acacia_stairs, Blocks.dark_oak_stairs
                };
                for (Block stair : stairs) {
                        // facing={east,west,south,north}[meta&3], half=(meta&4)==0?bottom:top,
                        // shape=world-computed by the STAIRS updater
                        BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(stair)
                                        .add(STAIR_FACING_META, HALF_BOTTOM_TOP_B2, STAIR_SHAPE)
                                        .dynamic(STAIR_SHAPE)
                                        .updater(VanillaStateUpdaters.STAIRS)
                                        .create();
                        Models.register(stair)
                                        .states(def)
                                        .register();
                }
        }

        // ==================== Cobblestone wall (variant static + connections fully dynamic) ====================

        private static void registerWall() {
                // cobblestone_wall: meta 0/1 statically decodes the material variant; connection states are computed
                // by the PANE updater.
                // 1.7.10 BlockWall is not a BlockPane, so it relies on the updater's canConnectWallTo special case;
                // the blockstate is a 10-case multipart (2 materials × post + 4-way sides, with when matching variant+direction).
                BlockStateDefinition<Block> wallDef = new BlockStateDefinition.Builder<Block>(Blocks.cobblestone_wall)
                                .add(WALL_VARIANT_META, PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .dynamic(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .updater(VanillaStateUpdaters.PANE)
                                .create();
                Models.register(Blocks.cobblestone_wall)
                                .states(wallDef)
                                .connectionMultipart()
                                .register();
        }

        // ==================== Pane / fence (connections fully dynamic) ====================

        private static void registerPanes() {
                // glass_pane: north/east/south/west fully dynamic (meta ignored, computed at runtime by the PANE updater)
                BlockStateDefinition<Block> paneDef = new BlockStateDefinition.Builder<Block>(Blocks.glass_pane)
                                .add(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .dynamic(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .updater(VanillaStateUpdaters.PANE)
                                .create();
                Models.register(Blocks.glass_pane)
                                .states(paneDef)
                                .connectionMultipart()
                                .register();

                // stained_glass_pane: same connections as above + color handled via per-color blockstate redirect
                BlockStateDefinition<Block> stainedPaneDef = new BlockStateDefinition.Builder<Block>(
                                Blocks.stained_glass_pane)
                                .add(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .dynamic(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .updater(VanillaStateUpdaters.PANE)
                                .create();
                Models.register(Blocks.stained_glass_pane)
                                .states(stainedPaneDef)
                                .connectionMultipart()
                                .redirect(meta -> StateDefinitions.COLORS[meta & 15] + "_stained_glass_pane",
                                                "minecraft")
                                .register();

                // fence: same connections as above (1.7.10 BlockFence is not a BlockPane, so it relies on the updater's canConnectFenceTo special case)
                BlockStateDefinition<Block> fenceDef = new BlockStateDefinition.Builder<Block>(Blocks.fence)
                                .add(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .dynamic(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .updater(VanillaStateUpdaters.PANE)
                                .create();
                Models.register(Blocks.fence)
                                .states(fenceDef)
                                .connectionMultipart()
                                .register();

                // iron_bars: a BlockPane instance (decided by canPaneConnectTo); the blockstate is a 10-case multipart
                // (post + 4-way sides + 4-way caps + fully connected post_ends)
                BlockStateDefinition<Block> barsDef = new BlockStateDefinition.Builder<Block>(Blocks.iron_bars)
                                .add(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .dynamic(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .updater(VanillaStateUpdaters.PANE)
                                .create();
                Models.register(Blocks.iron_bars)
                                .states(barsDef)
                                .connectionMultipart()
                                .register();

                // nether_brick_fence: a BlockFence instance (decided by canConnectFenceTo); the blockstate is a 5-case
                // multipart
                BlockStateDefinition<Block> nbfDef = new BlockStateDefinition.Builder<Block>(Blocks.nether_brick_fence)
                                .add(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .dynamic(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST)
                                .updater(VanillaStateUpdaters.PANE)
                                .create();
                Models.register(Blocks.nether_brick_fence)
                                .states(nbfDef)
                                .connectionMultipart()
                                .register();
        }

        // ==================== Grass block (snowy dynamic) ====================

        private static void registerGrass() {
                // grass: no meta (always 0 in vanilla); snowy is a dynamic property - when the block above uses a
                // snow / snow-block material it switches to the grass_block_snow model (matching 1.7.10 BlockGrass.getIcon's side-texture switch)
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(Blocks.grass)
                                .add(SNOWY)
                                .dynamic(SNOWY)
                                .updater(VanillaStateUpdaters.SNOWY)
                                .create();
                Models.register(Blocks.grass)
                                .states(def)
                                .register();
        }

        // ==================== Flowers / tall grass / double plants ====================

        private static void registerFlowersAndGrass() {
                // red_flower: meta%9 (9 flower kinds) - clamped single property, decode lives in the property
                singleMeta(Blocks.red_flower, RED_FLOWER_VARIANT_META);
                // yellow_flower: dandelion only (constant single-value property)
                singleMeta(Blocks.yellow_flower, YELLOW_FLOWER_VARIANT_META);
                // tallgrass: grass only at meta==1, everything else fern (non-linear table)
                singleMeta(Blocks.tallgrass, TALLGRASS_VARIANT_META);

                // double_plant: variant[min(meta&7, 5)] + half[(meta&8)==0?lower:upper]
                // Clamp to 5: only 6 variants exist but meta&7 ranges 0~7 (vanilla BlockDoublePlant clamps too)
                // The low 3 bits of the upper half are a facing residue written by onBlockPlacedBy rather than the variant;
                // the real variant is read from the block below by the DOUBLE_PLANT updater (matching vanilla func_149885_e)
                BlockStateDefinition<Block> doublePlantDef = new BlockStateDefinition.Builder<Block>(Blocks.double_plant)
                                .add(DOUBLE_PLANT_VARIANT_META, HALF_LOWER_UPPER_B3)
                                .updater(VanillaStateUpdaters.DOUBLE_PLANT)
                                .renderWhen(VanillaStateUpdaters.DOUBLE_PLANT_PREDICATE)
                                .create();
                Models.register(Blocks.double_plant).states(doublePlantDef).register();
        }

        // ==================== Double slabs (double_stone_slab / double_wooden_slab)
        // ====================

        private static void registerDoubleSlabs() {
                // double_stone_slab: variant[meta&7]
                singleMeta(Blocks.double_stone_slab, SLAB_VARIANT_META);

                // double_wooden_slab: variant[meta&7 clamped to 5] (BlockWoodSlab supports 6 kinds)
                singleMeta(Blocks.double_wooden_slab, WOOD_SLAB_VARIANT_META);
        }

        // ==================== Wooden slab (wooden_slab, half+variant) ====================

        private static void registerWoodenSlab() {
                // wooden_slab: variant[meta&7→clamp 5] + half[(meta&8)==0?bottom:top]
                // BlockWoodSlab supports 6 plank kinds (oak/spruce/birch/jungle/acacia/big_oak)
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(Blocks.wooden_slab)
                                .add(WOOD_SLAB_VARIANT_META, SLAB_HALF_B3)
                                .create();
                Models.register(Blocks.wooden_slab).states(def).register();
        }

        // ==================== Torches (torch / redstone_torch / unlit_redstone_torch)
        // ====================

        private static void registerTorches() {
                // torch: facing non-linear raw = meta & 7 (1=east,2=west,3=south,4=north, else standing)
                singleMeta(Blocks.torch, TORCH_FACING_TABLE);
                singleMeta(Blocks.redstone_torch, TORCH_FACING_TABLE);
                singleMeta(Blocks.unlit_redstone_torch, TORCH_FACING_TABLE);
        }

        // ==================== Rails (shape static, powered bit for powered/detector/activator) ====================

        private static void registerRails() {
                BlockStateDefinition<Block> railDef = new BlockStateDefinition.Builder<Block>(Blocks.rail)
                                .add(RAIL_SHAPE_META)
                                .create();
                Models.register(Blocks.rail).states(railDef).register();

                Block[] poweredRails = { Blocks.golden_rail, Blocks.detector_rail, Blocks.activator_rail };
                for (Block rail : poweredRails) {
                        BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(rail)
                                        .add(RAIL_POWERED_B3, POWERED_RAIL_SHAPE_META)
                                        .create();
                        Models.register(rail).states(def).register();
                }
        }

        // ==================== Trapdoor (facing+half+open) ====================

        private static void registerTrapdoor() {
                // trapdoor: facing[meta&3: 0=north,1=south,2=east,3=west]
                // open[(meta&4)!=0], half[(meta&8)!=0?top:bottom]
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(Blocks.trapdoor)
                                .add(TRAPDOOR_FACING_META, HALF_BOTTOM_TOP_B3, OPEN_B2)
                                .create();
                Models.register(Blocks.trapdoor).states(def).register();
        }

        // ==================== Doors (facing+hinge+open dynamic, half static) ====================

        private static void registerDoors() {
                // door: half[(meta&8)!=0?upper:lower] is statically decoded from its own meta;
                // facing/open live in the lower half's meta and hinge in the upper half's,
                // requiring a cross-block read of the other half → delegated to the runtime VanillaStateUpdaters.DOOR
                Block[] doors = { Blocks.wooden_door, Blocks.iron_door };
                for (Block door : doors) {
                        BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(door)
                                        .add(DOOR_FACING, HALF_LOWER_UPPER_B3, DOOR_HINGE, OPEN)
                                        .dynamic(DOOR_FACING, DOOR_HINGE, OPEN)
                                        .updater(VanillaStateUpdaters.DOOR)
                                        .create();
                        Models.register(door)
                                        .states(def)
                                        .register();
                }
        }

        // ==================== Cauldron (level) ====================

        private static void registerCauldron() {
                // cauldron: level[meta&3] 0-3
                singleMeta(Blocks.cauldron, LEVEL_META);
        }

        // ==================== Redstone wire (power + connection directions) ====================

        private static void registerRedstoneWire() {
                // redstone_wire: power[meta] 0-15 static; north/east/south/west connections + up_* climbing are
                // fully dynamic, computed at runtime by the REDSTONE_WIRE updater following 1.7.10
                // isPowerProviderOrWire and renderBlockRedstoneWire. metaCodec only decodes power.
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(Blocks.redstone_wire)
                                .add(POWER_META, PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST,
                                                REDSTONE_UP_NORTH, REDSTONE_UP_EAST, REDSTONE_UP_SOUTH,
                                                REDSTONE_UP_WEST)
                                .dynamic(PANE_NORTH, PANE_EAST, PANE_SOUTH, PANE_WEST,
                                                REDSTONE_UP_NORTH, REDSTONE_UP_EAST, REDSTONE_UP_SOUTH,
                                                REDSTONE_UP_WEST)
                                .updater(VanillaStateUpdaters.REDSTONE_WIRE)
                                .create();
                Models.register(Blocks.redstone_wire)
                                .states(def)
                                .connectionMultipart()
                                .register();
        }

        // ==================== Repeaters (facing+delay) ====================

        private static void registerRepeaters() {
                // repeater: facing={north,east,south,west}+delay={1,2,3,4}
                // meta&3=facing, (meta>>2)&3=delay - each property owns its bit field
                BlockStateDefinition<Block> poweredDef = new BlockStateDefinition.Builder<Block>(Blocks.powered_repeater)
                                .add(DIODE_FACING_META, DELAY_META)
                                .create();
                Models.register(Blocks.powered_repeater).states(poweredDef).register();

                BlockStateDefinition<Block> unpoweredDef = new BlockStateDefinition.Builder<Block>(
                                Blocks.unpowered_repeater)
                                .add(DIODE_FACING_META, DELAY_META)
                                .create();
                Models.register(Blocks.unpowered_repeater).states(unpoweredDef).register();
        }

        // ==================== Comparators (facing+mode+powered) ====================

        private static void registerComparators() {
                // comparator: facing={north,east,south,west}+mode={compare,subtract}+powered
                // meta&3=facing, (meta&4)!=0→subtract, (meta&8)!=0→powered(lit)
                // The lit state lives in meta bit 8 while the block stays
                // unpowered_comparator; the powered_comparator instance always
                // renders lit (isRepeaterPowered), so its powered field is a constant "true".
                BlockStateDefinition<Block> poweredDef = new BlockStateDefinition.Builder<Block>(Blocks.powered_comparator)
                                .add(DIODE_FACING_META, COMPARATOR_MODE_META, COMPARATOR_POWERED_LIT)
                                .create();
                Models.register(Blocks.powered_comparator).states(poweredDef).register();

                BlockStateDefinition<Block> unpoweredDef = new BlockStateDefinition.Builder<Block>(
                                Blocks.unpowered_comparator)
                                .add(DIODE_FACING_META, COMPARATOR_MODE_META, COMPARATOR_POWERED_B3)
                                .create();
                Models.register(Blocks.unpowered_comparator).states(unpoweredDef).register();
        }

        // ==================== Pistons (facing+extended / piston head facing+type)
        // ====================

        private static void registerPistons() {
                // piston / sticky_piston (BlockPistonBase): facing[meta&7] + extended[bit3]
                // 1.7.10 meta layout: meta[0:2] =
                // EnumFacing (0=down,1=up,2=north,3=south,4=west,5=east),
                // bit3 = extended (the extended state; the body retracts 1/4 block and exposes the piston_inner face).
                // meta 6/7 are invalid facings (EnumFacing is only 0-5), so the facing field clamps to the
                // six values; extended/sticky occupy bit 3 (owning properties decode their own bits).
                BlockStateDefinition<Block> pistonDef = new BlockStateDefinition.Builder<Block>(Blocks.piston)
                                .add(PISTON_FACING_META, EXTENDED_FLAG)
                                .create();
                Models.register(Blocks.piston).states(pistonDef).register();

                BlockStateDefinition<Block> stickyDef = new BlockStateDefinition.Builder<Block>(Blocks.sticky_piston)
                                .add(PISTON_FACING_META, EXTENDED_FLAG)
                                .create();
                Models.register(Blocks.sticky_piston).states(stickyDef).register();

                // piston_head (BlockPistonExtension): facing[meta&7] + type[bit3: 0=normal,1=sticky]
                // the stationary piston head block (piston_extension / BlockPistonMoving during movement is rendered via TileEntity and is not registered)
                BlockStateDefinition<Block> headDef = new BlockStateDefinition.Builder<Block>(Blocks.piston_head)
                                .add(PISTON_FACING_META, PISTON_TYPE_B3)
                                .create();
                Models.register(Blocks.piston_head).states(headDef).register();
        }

        // ==================== Ladder (single facing, custom decode) ====================

        private static void registerLadder() {
                // ladder: facing non-linear raw = meta & 7 (2=north,3=south,4=west,5=east, else north)
                singleMeta(Blocks.ladder, SWITCH_NSWE);
        }

        // ==================== Lever (facing+powered) ====================

        private static void registerLever() {
                // lever: facing non-linear raw = meta & 7 (1=east,2=west,3=south,4=north,5/6=up,0/7=down) + powered (bit 3)
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(Blocks.lever)
                                .add(LEVER_FACING_TABLE, POWERED_B3)
                                .create();
                Models.register(Blocks.lever).states(def).register();
        }

        // ==================== Fence gate (facing+open) ====================

        private static void registerFenceGate() {
                // fence_gate: facing={south,west,north,east}[meta&3] + open[bit2] - both decode their own bit fields
                BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(Blocks.fence_gate)
                                .add(FENCE_GATE_FACING_META,
                                                BooleanFlagProperty.flag("open", 4))
                                .create();
                Models.register(Blocks.fence_gate).states(def).register();
        }

        // ==================== Pumpkins / jack o'lanterns (single facing, special decode) ====================

        private static void registerPumpkins() {
                // pumpkin/lit_pumpkin: facing={south,east,north,west}[meta&3] - linear field, decode lives in the property
                Property<Direction> pumpkinFacing = PUMPKIN_FACING_META;
                singleMeta(Blocks.pumpkin, pumpkinFacing);
                singleMeta(Blocks.lit_pumpkin, pumpkinFacing);
        }

        // ==================== Dispensers / droppers (single facing, EnumFacing decode) ====================

        private static void registerDispenserAndDropper() {
                // dispenser/dropper: facing non-linear raw = meta & 7 (0=down,1=up,2=north,3=south,4=west,5=east, else north)
                singleMeta(Blocks.dispenser, DISPENSER_FACING_TABLE);
                singleMeta(Blocks.dropper, DISPENSER_FACING_TABLE);
        }

        // ==================== Buttons (facing+powered, wall-mounted only) ====================

        private static void registerButtons() {
                // stone_button/wooden_button: facing non-linear raw = meta & 7 (1=east,2=west,3=south,4=north, else east) + powered (bit 3)
                BlockStateDefinition<Block> stoneDef = new BlockStateDefinition.Builder<Block>(Blocks.stone_button)
                                .add(BUTTON_FACING_TABLE, POWERED_B3)
                                .create();
                Models.register(Blocks.stone_button).states(stoneDef).register();

                BlockStateDefinition<Block> woodDef = new BlockStateDefinition.Builder<Block>(Blocks.wooden_button)
                                .add(BUTTON_FACING_TABLE, POWERED_B3)
                                .create();
                Models.register(Blocks.wooden_button).states(woodDef).register();
        }

        // ==================== Furnaces / lit furnaces (single facing, custom decode) ====================

        private static void registerFurnaces() {
                // furnace/lit_furnace: facing non-linear raw = meta & 7 (2=north,3=south,4=west,5=east, else north)
                singleMeta(Blocks.furnace, SWITCH_NSWE);
                singleMeta(Blocks.lit_furnace, SWITCH_NSWE);
        }
}
