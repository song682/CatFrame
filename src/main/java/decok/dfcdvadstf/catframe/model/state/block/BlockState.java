package decok.dfcdvadstf.catframe.model.state.block;

import decok.dfcdvadstf.catframe.world.level.block.state.property.Property;
import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Blockstate holder. Similar to 1.21.5's {@code BlockState} (which internally extends {@code StateHolder}).
 *
 * <p>Each CatBlockState instance corresponds to a definite combination of property values,
 * pre-created as a singleton at build time via {@link BlockStateDefinition.Builder}. All runtime
 * state transitions are completed in O(1) through the neighbor jump table, with no new object allocation.
 *
 * <p><b>Neighbor jump table mechanism</b>:
 * <pre>
 *              neighbor[0] (TYPE dimension)
 *              ┌────────┬────────┬────────┐
 *              │ BOTTOM │  TOP   │ DOUBLE │
 * neighbor[1]  ┼────────┼────────┼────────┤
 * (WATERLOGGED)│ state0 │ state1 │ state2 │  ← true
 *              │ state3 │ state4 │ state5 │  ← false
 *              └────────┴────────┴────────┘
 *
 * state0.setValue(TYPE, TOP)    → state1  (neighbor[0][1])
 * state0.setValue(WATERLOGGED, true) → state3  (neighbor[1][0])
 * </pre>
 */
public class BlockState {

    // [C2 fix] non-final; back-filled by BlockStateDefinition.Builder.create()
    BlockStateDefinition<?> definition;

    /**
     * The property value array of the current state. Indices correspond to positions in definition's properties array.
     */
    final Comparable<?>[] values; // package-private

    /**
     * Neighbor jump table. neighbors[p][v] is the target state reached by setting property p to value v (internal index).
     */
    BlockState[][] neighbors; // package-private

    // Called only by BlockStateDefinition.Builder.create()
    BlockState(BlockStateDefinition<?> definition, Comparable<?>[] values) {
        this.definition = definition;
        this.values = values;
    }

    // ==================== Query ====================

    /**
     * Gets the current value of the specified property.
     *
     * @param prop the property to query
     * @param <T>  the value type
     * @return the current property value
     */
    @SuppressWarnings("unchecked")
    public <T extends Comparable<T>> T getValue(Property<T> prop) {
        int idx = definition.getPropertyIndex(prop);
        return (T) values[idx];
    }

    /**
     * O(1) state transition: sets the specified property to a new value and returns the target
     * state through the neighbor jump table. The current state instance is not modified.
     *
     * @param prop  the property to set
     * @param value the new value
     * @param <T>   the value type
     * @return the target CatBlockState after the property is set
     */
    @SuppressWarnings("unchecked")
    public <T extends Comparable<T>> BlockState setValue(Property<T> prop, T value) {
        int propIdx = definition.getPropertyIndex(prop);
        int valIdx = prop.getInternalIndex(value);
        return neighbors[propIdx][valIdx];
    }

    /**
     * Returns the definition of this CatBlockState.
     */
    public BlockStateDefinition<?> getDefinition() {
        return definition;
    }

    // ==================== World / ItemStack write-back ====================

    /**
     * Writes this state into the world, aligned with GTNHLib/OKCore's {@code state.place(...)}.
     *
     * <p>The state is encoded to metadata through the definition's resident reverse table
     * ({@link BlockStateDefinition#getMetaFromState}) — no property-level encoding is re-run here.
     * When the owner is a {@link Block} and the world holds a different block at the position, the
     * block is placed ({@link World#setBlock}); otherwise only the metadata is written
     * ({@link World#setBlockMetadataWithNotify}). Calls on an unencodable state (dynamic property
     * off its first value, foreign definition, unreachable combination) leave the world untouched
     * and return {@code false}.
     *
     * @param world the target world
     * @param x     block X coordinate
     * @param y     block Y coordinate
     * @param z     block Z coordinate
     * @param flags the {@link World#setBlock} flags (3 = notify neighbours + sync to clients)
     * @return {@code true} when the world was modified
     */
    public boolean place(World world, int x, int y, int z, int flags) {
        int meta = definition.getMetaFromState(this);
        if (meta < 0) return false;
        Object owner = definition.getOwner();
        if (owner instanceof Block) {
            Block block = (Block) owner;
            if (world.getBlock(x, y, z) != block) {
                return world.setBlock(x, y, z, block, meta, flags);
            }
        }
        return world.setBlockMetadataWithNotify(x, y, z, meta, flags);
    }

    /**
     * Convenience overload of {@link #place(World, int, int, int, int)} using flags 3
     * (notify neighbours + sync to clients).
     *
     * @param world the target world
     * @param x     block X coordinate
     * @param y     block Y coordinate
     * @param z     block Z coordinate
     * @return {@code true} when the world was modified
     */
    public boolean place(World world, int x, int y, int z) {
        return place(world, x, y, z, 3);
    }

    /**
     * Writes this state into a block-item stack's damage value, the item-side counterpart of
     * {@link #place(World, int, int, int, int)}.
     *
     * <p>The encoded metadata passes through {@link Block#damageDropped(int)} — the same transform
     * vanilla applies when the block drops itself — so a block that overrides {@code damageDropped}
     * (carpet, wool, slabs…) keeps its own item damage convention. The paired decode is the block's
     * item class: {@code Item#getMetadata(damage)} feeding {@code Block#onBlockPlaced}. Note that a
     * plain {@code ItemBlock} inherits {@code Item#getMetadata} which returns 0; only metadata-aware
     * subclasses ({@code ItemColored}, {@code ItemCloth}, {@code ItemMultiTexture},
     * {@code ItemBlockWithMetadata}) return the damage as-is, so a state-carrying block needs one of
     * those (or the equivalent override) for the round trip to close.
     *
     * @param stack the target stack
     * @return {@code true} when the stack was updated; {@code false} when the stack is not an
     *         {@link ItemBlock} stack or the state is not encodable
     */
    public boolean applyToStack(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ItemBlock)) return false;
        int meta = definition.getMetaFromState(this);
        if (meta < 0) return false;
        Block block = ((ItemBlock) stack.getItem()).field_150939_a;
        stack.setItemDamage(block.damageDropped(meta));
        return true;
    }

    // ==================== Variant key matching ====================

    /**
     * Generates the variant matching key (same format as the variant key in blockstate JSON).
     *
     * <p>For example, for property "bites=3" → {@code "bites=3"},
     * and for multiple properties "facing=north,half=upper" → {@code "facing=north,half=upper"} (after sorting).
     *
     * @return the variant key string. Returns "normal" when there are no properties.
     */
    public String toVariantKey() {
        Property<?>[] properties = definition.getProperties();
        if (properties.length == 0) return "normal";

        // Collect non-default property values
        BlockState anyState = definition.any();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < properties.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(properties[i].getName()).append('=').append(valueName(properties[i], values[i]));
        }
        return sb.toString();
    }

    /**
     * Returns the serialized variant-key form of a property value, delegating to the property's
     * {@link Property#getName(Comparable)} so enum-backed values emit their
     * {@link decok.dfcdvadstf.catframe.core.StringRepresentable} name instead of the raw
     * {@code toString()}. Uses the raw type to bridge the property's captured value type.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String valueName(Property prop, Comparable value) {
        return prop.getName(value);
    }

    /**
     * Checks whether this state matches the given {@code Map<String, String>} property mapping
     * (used for multipart when-condition matching). Every key-value pair in the mapping must match
     * the corresponding property value of this state. This state may have properties not present
     * in the mapping.
     *
     * @param properties the property mapping to match (key = property name, value = string representation of the property value)
     * @return true if all specified property values match
     */
    public boolean matches(Map<String, String> properties) {
        if (properties == null || properties.isEmpty()) return true;
        Property<?>[] props = definition.getProperties();
        for (int i = 0; i < props.length; i++) {
            String expected = properties.get(props[i].getName());
            if (expected != null) {
                if (!valueName(props[i], values[i]).equals(expected)) return false;
            }
        }
        return true;
    }

    /**
     * Checks whether this state matches the value condition of a single property (OR, pipe-separated).
     *
     * @param propertyName the property name
     * @param allowedValues pipe-separated allowed values (e.g. "north|south")
     * @return true if the current property value is among allowedValues
     */
    public boolean matchesProperty(String propertyName, String allowedValues) {
        Property<?>[] props = definition.getProperties();
        String[] allowed = allowedValues.split("\\|");
        for (int i = 0; i < props.length; i++) {
            if (props[i].getName().equals(propertyName)) {
                String current = valueName(props[i], values[i]);
                for (String a : allowed) {
                    if (a.equals(current)) return true;
                }
                return false;
            }
        }
        return false;
    }

    // ==================== Value access ====================

    /**
     * Gets the list of string representations of all property values in the current state,
     * in index order. Used for debugging and serialization.
     */
    public List<String> getValueNames() {
        Property<?>[] props = definition.getProperties();
        List<String> names = new ArrayList<>(values.length);
        for (int i = 0; i < values.length; i++) {
            names.add(valueName(props[i], values[i]));
        }
        return names;
    }

    /**
     * Returns the number of property values in this state.
     */
    public int getValueCount() {
        return values.length;
    }

    // ==================== Object ====================

    @Override
    public String toString() {
        return "CatBlockState{" + toVariantKey() + "}";
    }

    @Override
    public int hashCode() {
        // Since all states are singletons, use the object reference directly
        return super.hashCode();
    }
}
