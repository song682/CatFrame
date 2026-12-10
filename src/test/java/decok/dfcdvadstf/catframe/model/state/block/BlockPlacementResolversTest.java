package decok.dfcdvadstf.catframe.model.state;

import decok.dfcdvadstf.catframe.model.state.block.BlockPlacementResolvers;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateDefinition;
import decok.dfcdvadstf.catframe.world.level.block.state.property.StateDefinitions;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Vanilla placement write-back contracts for the first registered families: colors, logs, stairs
 * and slabs. Synthetic block instances go through the same package-private family registrations
 * used by {@code registerVanilla()}; this keeps the test independent of Forge's LaunchClassLoader
 * and the vanilla block registry while exercising the production definitions and resolvers.
 * <p>
 * The resolver runs after vanilla's {@code onBlockPlaced}; these tests feed it the vanilla result
 * and assert the final metadata that the ItemBlock redirect will hand to {@code placeBlockAt}.
 */
public class BlockPlacementResolversTest {

    private static Block newBlock() {
        return new Block(Material.rock) {
        };
    }

    private static int resolve(Block block, int side, float hitY, int vanillaMeta) {
        return BlockPlacementResolvers.resolveMeta(block, null, 0, 0, 0, side,
                0.5F, hitY, 0.5F, vanillaMeta);
    }

    @Test
    public void colorBlocksPreserveEveryMeta() {
        Block block = newBlock();
        BlockPlacementResolvers.registerColor(block);
        for (int meta = 0; meta < 16; meta++) {
            assertEquals("meta " + meta, meta, resolve(block, 1, 0.5F, meta));
        }
    }

    @Test
    public void logPlacementDerivesAxisFromSideAndPreservesWood() {
        Block log = newBlock();
        Block log2 = newBlock();
        BlockPlacementResolvers.registerLog(log, false);
        BlockPlacementResolvers.registerLog(log2, true);

        int[] axisBits = {0, 0, 8, 8, 4, 4};
        for (int side = 0; side < 6; side++) {
            for (int wood = 0; wood < 4; wood++) {
                assertEquals("log side " + side + " wood " + wood,
                        wood | axisBits[side], resolve(log, side, 0.5F, wood));
            }
            for (int wood = 0; wood < 2; wood++) {
                assertEquals("log2 side " + side + " wood " + wood,
                        wood | axisBits[side], resolve(log2, side, 0.5F, wood));
            }
        }
    }

    @Test
    public void stairPlacementPreservesFacingAndDerivesHalf() {
        Block stair = newBlock();
        BlockPlacementResolvers.registerStairs(stair);
        assertEquals(3, resolve(stair, 1, 0.9F, 3)); // top face is always bottom
        assertEquals(3, resolve(stair, 2, 0.5F, 3)); // wall, lower half
        assertEquals(7, resolve(stair, 2, 0.6F, 3)); // wall, upper half
        assertEquals(7, resolve(stair, 0, 0.1F, 3)); // underside is always top
    }

    @Test
    public void slabPlacementPreservesVariantAndDerivesHalf() {
        Block stoneSlab = newBlock();
        Block woodenSlab = newBlock();
        BlockPlacementResolvers.registerSlab(stoneSlab, false, false);
        BlockPlacementResolvers.registerSlab(woodenSlab, true, false);
        assertEquals(5, resolve(stoneSlab, 1, 0.9F, 5));
        assertEquals(5, resolve(stoneSlab, 2, 0.5F, 5));
        assertEquals(13, resolve(stoneSlab, 2, 0.6F, 5));
        assertEquals(12, resolve(woodenSlab, 0, 0.1F, 4));
    }

    @Test
    public void doubleSlabsPreserveTheirVariant() {
        Block stoneSlab = newBlock();
        Block woodenSlab = newBlock();
        BlockPlacementResolvers.registerSlab(stoneSlab, false, true);
        BlockPlacementResolvers.registerSlab(woodenSlab, true, true);
        assertEquals(7, resolve(stoneSlab, 2, 0.6F, 7));
        assertEquals(5, resolve(woodenSlab, 2, 0.6F, 5));
    }

    @Test
    public void unregisteredBlocksKeepVanillaMetadata() {
        assertEquals(11, resolve(newBlock(), 2, 0.6F, 11));
    }

    @Test
    public void abstainingResolverKeepsVanillaMetadata() {
        Block block = newBlock();
        BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(block)
                .add(StateDefinitions.COLOR)
                .create();
        BlockPlacementResolvers.register(block, def,
                (base, world, x, y, z, side, hitX, hitY, hitZ, meta) -> null);
        assertEquals(9, resolve(block, 1, 0.5F, 9));
    }
}
