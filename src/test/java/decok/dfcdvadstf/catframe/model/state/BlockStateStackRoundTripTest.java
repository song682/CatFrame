package decok.dfcdvadstf.catframe.model.state;

import decok.dfcdvadstf.catframe.model.state.block.BlockState;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateDefinition;
import decok.dfcdvadstf.catframe.world.level.block.state.property.BooleanProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.MappedMetaProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.Property;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

/**
 * Item-side write-back: {@link BlockState#applyToStack(ItemStack)} must close the loop
 * {@code state -> damageDropped(meta) -> ItemStack damage -> Item#getMetadata -> state}.
 * <p>
 * The paired item class mirrors the vanilla metadata carriers ({@code ItemColored},
 * {@code ItemCloth}, {@code ItemBlockWithMetadata}): a plain {@code ItemBlock} inherits
 * {@code Item#getMetadata} which returns 0 and therefore cannot carry a state.
 */
public class BlockStateStackRoundTripTest {

    /** Metadata-carrying block item: the stack damage is returned as the placement metadata. */
    private static final class MetaItemBlock extends ItemBlock {
        private MetaItemBlock(Block block) {
            super(block);
        }

        @Override
        public int getMetadata(int damage) {
            return damage;
        }
    }

    /** Block that keeps its metadata in the drop damage, like vanilla carpet/wool. */
    private static final class MetaBlock extends Block {
        private MetaBlock() {
            super(Material.rock);
        }

        @Override
        public int damageDropped(int meta) {
            return meta;
        }
    }

    @Test
    public void stateRoundTripsThroughTheItemStackDamage() {
        MetaBlock block = new MetaBlock();
        MetaItemBlock item = new MetaItemBlock(block);
        BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(block)
                .add(MappedMetaProperty.of("variant", Arrays.asList("a", "b", "c"), 0x7, 0, false))
                .create();

        for (BlockState state : def.getAllStates()) {
            ItemStack stack = new ItemStack(item);
            assertTrue(state.applyToStack(stack));
            int damage = stack.getItemDamage();
            assertEquals(def.getMetaFromState(state), damage);
            assertSame(state, def.getStateFromMeta(item.getMetadata(damage)));
        }
    }

    @Test
    public void nonBlockItemStacksAreRejected() {
        MetaBlock block = new MetaBlock();
        BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(block)
                .add(MappedMetaProperty.of("variant", Arrays.asList("a", "b"), 0x7, 0, false))
                .create();

        assertFalse(def.any().applyToStack(null));
        assertFalse(def.any().applyToStack(new ItemStack(new Item())));
    }

    @Test
    public void unencodableStateLeavesTheStackDamageUntouched() {
        MetaBlock block = new MetaBlock();
        Property<?> variant = MappedMetaProperty.of("variant", Arrays.asList("a", "b"), 0x7, 0, false);
        Property<Boolean> powered = BooleanProperty.create("powered");
        BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<Block>(block)
                .add(variant, powered)
                .dynamic(powered)
                .create();

        ItemStack stack = new ItemStack(new MetaItemBlock(block), 1, 2);
        // powered=false is not expressible as metadata, so the stack keeps its damage
        assertFalse(def.findState("a", Boolean.FALSE).applyToStack(stack));
        assertEquals(2, stack.getItemDamage());
    }
}
