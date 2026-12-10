package decok.dfcdvadstf.catframe.model.state.block;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * One resolved block state addressed for baking — the input a blockstate root needs in order to
 * produce render geometry for a single state.
 * <p>
 * 26.1.2 addresses a state by its {@link BlockState} instance; this repository has to serve three
 * property sources (see {@code ResidentStateModel}), so the address carries the strongest handle
 * each lane can supply:
 * <ul>
 *   <li>{@link #canonical()} — the interned {@link BlockState} after the world-dependent state
 *       updater ran. Identity is the state identity, so it is the only memo key that cannot alias
 *       two different states.</li>
 *   <li>{@link #props()} — an already-resolved property table for the lanes that have no typed
 *       definition ({@code IBlockStateProvider} blocks). Such a table is computed per position from
 *       the world, so callers must not expect it to repeat.</li>
 *   <li>neither — the metadata lane: the root falls back to the legacy key chain and to
 *       {@code metadata * 31} as the selection seed.</li>
 * </ul>
 *
 * <h3>Two seeds, not one</h3>
 * The variants lane seeds weighted arrays with {@code metadata * 31} unless a world-derived state
 * updater is in play, while the multipart lane always seeds with the position hash. Keeping both
 * candidates on the address lets each root pick the one that reproduces its lane exactly, instead
 * of a single "seed" field silently changing one of them.
 */
public final class StateAddress {

    /** Seed multiplier for the coordinate-free metadata lane (resident-model convention). */
    private static final int METADATA_SEED_MULTIPLIER = 31;

    private final int metadata;
    private final int positionSeed;
    private final boolean worldSeeded;
    @Nullable
    private final BlockState canonical;
    @Nullable
    private final Map<String, String> props;

    private StateAddress(int metadata, int positionSeed, boolean worldSeeded,
                         @Nullable BlockState canonical, @Nullable Map<String, String> props) {
        this.metadata = metadata;
        this.positionSeed = positionSeed;
        this.worldSeeded = worldSeeded;
        this.canonical = canonical;
        this.props = props;
    }

    /**
     * Coordinate-free address for one metadata value — the particle lane, which resolves after the
     * block may already be gone (no world, no position).
     *
     * @param metadata block metadata
     * @return the address with a zero position seed and no canonical state
     */
    public static StateAddress ofMeta(int metadata) {
        return new StateAddress(metadata, 0, false, null, null);
    }

    /**
     * Metadata lane that still needs a position-derived seed: an explicit world-dependent updater
     * is bound but no typed definition exists, so there is no property table to hand over while the
     * selection seed must still vary per position.
     *
     * @param metadata     block metadata
     * @param positionSeed {@code MultipartSelector.positionSeed(x, y, z)}
     * @param worldSeeded  whether the seed must be position-derived
     * @return the address
     */
    public static StateAddress ofMeta(int metadata, int positionSeed, boolean worldSeeded) {
        return new StateAddress(metadata, positionSeed, worldSeeded, null, null);
    }

    /**
     * Typed lane: the state an updater resolved for this position.
     *
     * @param canonical    the interned state after the updater
     * @param metadata     block metadata
     * @param positionSeed {@code MultipartSelector.positionSeed(x, y, z)}
     * @param worldSeeded  true when the state came from a world-dependent updater
     * @return the address
     */
    public static StateAddress ofState(BlockState canonical, int metadata, int positionSeed,
                                       boolean worldSeeded) {
        return new StateAddress(metadata, positionSeed, worldSeeded, canonical, null);
    }

    /**
     * Provider lane: a property table resolved by {@code IBlockStateProvider} (no typed definition).
     *
     * @param props        the provider's property table (non-null, read-only convention)
     * @param metadata     block metadata
     * @param positionSeed {@code MultipartSelector.positionSeed(x, y, z)}
     * @param worldSeeded  whether the seed must be position-derived
     * @return the address
     */
    public static StateAddress ofProps(Map<String, String> props, int metadata, int positionSeed,
                                       boolean worldSeeded) {
        return new StateAddress(metadata, positionSeed, worldSeeded, null, props);
    }

    public int metadata() {
        return metadata;
    }

    public int positionSeed() {
        return positionSeed;
    }

    public boolean worldSeeded() {
        return worldSeeded;
    }

    @Nullable
    public BlockState canonical() {
        return canonical;
    }

    @Nullable
    public Map<String, String> props() {
        return props;
    }

    /**
     * Seed for weighted variant selection on the variants lane: the position hash only when the
     * state is world-derived, otherwise the historical {@code metadata * 31}.
     *
     * @return the variants-lane seed
     */
    public int variantsSeed() {
        return worldSeeded ? positionSeed : metadata * METADATA_SEED_MULTIPLIER;
    }

    /**
     * Property table for condition matching / variant keys, falling back from the explicit table to
     * the canonical state and finally to the definition's metadata decode.
     * <p>
     * Derived on demand (never stored) so a memo hit costs no map allocation.
     *
     * @param definition the block's typed definition, or null when it has none
     * @return the property table, or null when no source can supply one
     */
    @Nullable
    public Map<String, String> propsFor(@Nullable BlockStateDefinition<?> definition) {
        if (props != null) return props;
        BlockState state = canonical;
        if (state == null && definition != null) state = definition.getStateFromMeta(metadata);
        return state == null ? null : VariantSelector.propsFromState(state);
    }
}
