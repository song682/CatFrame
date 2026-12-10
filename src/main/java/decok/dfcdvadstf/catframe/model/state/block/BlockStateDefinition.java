package decok.dfcdvadstf.catframe.model.state.block;

import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.world.level.block.state.property.MetaBlockProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.Property;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Block state definition manager. Similar to 26.1's {@code StateDefinition<Block, BlockState>}.
 *
 * <p>Manages all the properties and state combinations of an owner (usually a Block).
 * Built via the {@link Builder} pattern:
 * <ol>
 *   <li>Define properties ({@link Builder#add(Property[])})</li>
 *   <li>Create the cartesian product of all states and precompute the neighbor jump table ({@link Builder#create()})</li>
 *   <li>Perform O(1) state transitions at runtime via {@link BlockState#setValue}</li>
 * </ol>
 *
 * <h3>Construction algorithm</h3>
 * <ul>
 *   <li><b>No properties</b>: 1 state (singleton)</li>
 *   <li><b>1 property with N values</b>: N states, neighbor jump table size 1×N</li>
 *   <li><b>Multiple properties</b>: cartesian product, neighbor jump table size N_(props)×N_(values_each)</li>
 * </ul>
 *
 * @param <O> the owner type (usually Block)
 */
public class BlockStateDefinition<O> {

    private final O owner;
    private final Property<?>[] properties;
    private final BlockState[] allStates;
    private final Map<Property<?>, Integer> propertyIndex;
    private final BlockState defaultState;

    // Meta encode/decode related fields backfilled by Builder.create()
    // dynamicFlags[i]: whether property i is a dynamic property (computed at runtime from the world, not involved in meta decoding)
    private boolean[] dynamicFlags;
    // Static properties (involved in meta decoding), kept in declaration order
    private Property<?>[] staticProperties;
    // Meta codec; when null, uses the natural cartesian-product encoding of the static properties
    private MetaCodec metaCodec;
    // When true, every static property is a MetaBlockProperty and decodes its own metadata bit
    // field (distributed byte mapping). When false, the definition falls back to metaCodec or the
    // natural cartesian-product defaultDecode. Backfilled by Builder.create().
    private boolean usesMetaProperties;
    // Resident table: resolvedByMeta[meta] directly yields the CatBlockState for that meta (length 16)
    private BlockState[] resolvedByMeta;
    // Reverse resident table: state -> smallest meta whose resident decode yields it. Backfilled by
    // Builder.create() right after resolvedByMeta; identity semantics because BlockState instances
    // are singletons and equals/hashCode are identity-based. A state missing from this map cannot be
    // expressed as metadata: no meta decodes to it (a dynamic property off its first value, or a
    // cartesian combination outside the 0..15 reach).
    private IdentityHashMap<BlockState, Integer> metaByState;
    // Property name → property handle (backfilled by Builder.create(); name uniqueness is enforced
    // by Builder.add). Lets typed value writers resolve a property by the same name the string-domain
    // props use, without assuming constant identity across inherited/merged definitions.
    private Map<String, Property<?>> byName;

    // Render-time typed state updater (meta-decoded base state → world-resolved state); null when
    // every property decodes from meta and no world-dependent update is needed. Aligned with 26.x
    // BlockBehaviour#updateShape. Backfilled by Builder.create().
    @Nullable
    private StateUpdater updater;
    // Independent render veto (whether to draw the resolved state); null means always render.
    // Aligned with 26.x BlockBehaviour#skipRendering. Backfilled by Builder.create().
    @Nullable
    private RenderPredicate renderPredicate;

    /**
     * Meta codec. Only responsible for decoding metadata into the value array of the
     * "static properties" (in static property declaration order); dynamic properties do
     * not participate.
     */
    @FunctionalInterface
    public interface MetaCodec {
        /**
         * Decodes the static property values from metadata.
         *
         * @param meta the block metadata (0-15)
         * @return the value array ordered by static property declaration order
         */
        Comparable<?>[] decode(int meta);
    }

    // Called by Builder.create()
    BlockStateDefinition(O owner, Property<?>[] properties,
                         BlockState[] allStates,
                         Map<Property<?>, Integer> propertyIndex,
                         BlockState defaultState) {
        this.owner = owner;
        this.properties = properties;
        this.allStates = allStates;
        this.propertyIndex = propertyIndex;
        this.defaultState = defaultState;
    }

    // ==================== Queries ====================

    /**
     * Returns the owner.
     */
    public O getOwner() {
        return owner;
    }

    /**
     * Returns the array of all defined properties.
     */
    public Property<?>[] getProperties() {
        return properties;
    }

    /**
     * Returns the property registered under the given name, or {@code null} when this
     * definition does not define it.
     */
    @Nullable
    public Property<?> getPropertyByName(String name) {
        return byName == null ? null : byName.get(name);
    }

    /**
     * Returns the index of the given property in the property array.
     */
    public int getPropertyIndex(Property<?> prop) {
        Integer idx = propertyIndex.get(prop);
        if (idx == null) {
            throw new IllegalArgumentException("Property " + prop.getName() + " is not in this definition");
        }
        return idx;
    }

    /**
     * Returns the default state (the first state, with all properties at their first value).
     */
    public BlockState any() {
        return defaultState;
    }

    /**
     * Returns all pre-created state instances (unmodifiable).
     */
    public List<BlockState> getAllStates() {
        return Collections.unmodifiableList(Arrays.asList(allStates));
    }

    /**
     * Returns the total state count.
     */
    public int getStateCount() {
        return allStates.length;
    }

    /**
     * Checks whether there is any defined property.
     */
    public boolean hasProperties() {
        return properties.length > 0;
    }

    /**
     * Checks whether there is only one state (no properties or a single value).
     */
    public boolean isSingletonState() {
        return allStates.length == 1;
    }

    /**
     * Returns the property count.
     */
    public int getPropertyCount() {
        return properties.length;
    }

    /**
     * Finds the corresponding CatBlockState by a combination of property values.
     *
     * @param values the values corresponding to the property array order
     * @return the matching CatBlockState
     * @throws IllegalArgumentException if no matching state is found
     */
    @SuppressWarnings("unchecked")
    public BlockState findState(Comparable<?>... values) {
        if (values.length != properties.length) {
            throw new IllegalArgumentException("Expected " + properties.length + " values, got " + values.length);
        }

        int idx = findStateIndex(values);
        return allStates[idx];
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private int findStateIndex(Comparable<?>[] values) {
        int idx = 0;
        int stride = 1;
        for (int i = properties.length - 1; i >= 0; i--) {
            Property prop = properties[i];
            int valIdx = prop.getInternalIndex(values[i]);
            idx += valIdx * stride;
            stride *= prop.getValueCount();
        }
        return idx;
    }

    /**
     * Encodes a full property-name/value map (serialized string domain, same as
     * {@link BlockState#getValueNames()} / {@code Property.getName(value)}) into the cartesian-product
     * state index of this definition — the same mixed-radix numbering used by {@link #findStateIndex},
     * so the index doubles as a discrete "virtual palette" code for memoization.
     * <p>
     * Takes <b>all</b> properties, not just the dynamic ones: typed state updaters may override static
     * properties too (e.g. double plant's variant/half), and a code that omitted them would alias
     * different states onto one cached model.
     *
     * @param propsByName property name → serialized value name, as written by propsFromState and
     *                    typed state updaters
     * @return the state index in {@code 0..getStateCount()-1}, or {@code -1} when any defined
     *         property is missing from the map or its value is outside the property's value domain
     *         (callers must then bypass the code and take the uncached slow path)
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public int stateIndexOf(Map<String, String> propsByName) {
        int idx = 0;
        int stride = 1;
        for (int i = properties.length - 1; i >= 0; i--) {
            Property prop = properties[i];
            String valueName = (propsByName == null) ? null : propsByName.get(prop.getName());
            if (valueName == null) return -1;
            Comparable<?> value = prop.getValueByName(valueName);
            if (value == null) return -1;
            idx += prop.getInternalIndex(value) * stride;
            stride *= prop.getValueCount();
        }
        return idx;
    }

    // ==================== meta encode/decode / resident table ====================

    /**
     * Returns whether the given property is a dynamic property (computed at runtime from
     * the world, not involved in meta decoding).
     */
    public boolean isDynamic(Property<?> prop) {
        Integer idx = propertyIndex.get(prop);
        return idx != null && dynamicFlags != null && dynamicFlags[idx];
    }

    /**
     * Returns the array of static properties involved in meta decoding (declaration order).
     */
    public Property<?>[] getStaticProperties() {
        return staticProperties;
    }

    /**
     * Returns the meta codec; {@code null} when unset (uses the natural cartesian-product
     * encoding of the static properties).
     * <p>
     * Used by {@link BlockStateInheritance} to extract a fragment codec: when a subclass
     * inherits a superclass state definition, the codecs of the fragments must be spliced
     * and combined by bit field.
     *
     * @return the meta codec, or {@code null}
     */
    @Nullable
    public MetaCodec getMetaCodec() {
        return metaCodec;
    }

    /**
     * Returns the render-time typed state updater, or {@code null} when this definition needs no
     * world-dependent update (every property decodes from meta). The render side applies it once
     * per resolution: {@code state = updater.update(ctx, def.getStateFromMeta(meta))}.
     *
     * @return the state updater, or {@code null}
     */
    @Nullable
    public StateUpdater getUpdater() {
        return updater;
    }

    /**
     * Returns the independent render predicate, or {@code null} when the state always renders.
     * The render side consults it with the resolved state to decide whether to emit geometry.
     *
     * @return the render predicate, or {@code null}
     */
    @Nullable
    public RenderPredicate getRenderPredicate() {
        return renderPredicate;
    }

    /**
     * Looks up the corresponding resident CatBlockState by metadata.
     * <p>Dynamic properties take their default values (first value) and can be jumped to at
     * runtime in O(1) via {@link BlockState#setValue}.
     *
     * @param meta the block metadata (0-15)
     * @return the resident state corresponding to that meta
     */
    public BlockState getStateFromMeta(int meta) {
        if (resolvedByMeta != null) {
            return resolvedByMeta[meta & 15];
        }
        return computeStateFromMeta(meta);
    }

    /**
     * Encodes a state of this definition back into block metadata: the smallest meta whose
     * resident decode ({@link #getStateFromMeta(int)}) yields that exact state instance.
     * <p>The resident reverse table is the single encoding source of truth, so an encode/decode
     * round trip is exact for every encodable state regardless of which decode path the definition
     * uses ({@code metaCodec}, per-property byte mapping or the cartesian-product default). When
     * several metas decode to the same state (clamping, wrapping and table fallbacks all collapse
     * values) the smallest one is returned — the same first-wins rule the resident table is built
     * with.
     * <p><b>Physical limit:</b> 1.7.10 metadata is a 4-bit nibble (16 values), and dynamic
     * properties never occupy meta bits ({@link #computeStateFromMeta(int)} always decodes them at
     * their first value). A state with a dynamic property off that value, a state that belongs to
     * another definition, or a cartesian combination unreachable within 0..15 therefore has no
     * metadata form; such states return {@code -1} and must be resolved at render time by an
     * {@link StateUpdater} instead.
     *
     * @param state the state to encode
     * @return the metadata in {@code 0..15}, or {@code -1} when the state is not encodable
     */
    public int getMetaFromState(BlockState state) {
        if (state == null || state.definition != (BlockStateDefinition<?>) this || metaByState == null) {
            return -1;
        }
        Integer meta = metaByState.get(state);
        return meta != null ? meta.intValue() : -1;
    }

    /**
     * Whether {@link #getMetaFromState(BlockState)} can express the given state as metadata.
     *
     * @param state the state to test
     * @return {@code true} when the state has a metadata form
     * @see #getMetaFromState(BlockState)
     */
    public boolean canEncode(BlockState state) {
        return getMetaFromState(state) >= 0;
    }

    private BlockState computeStateFromMeta(int meta) {
        Comparable<?>[] staticValues;
        if (metaCodec != null) {
            // Legacy positional codec (kept until the vanilla definitions are restated with
            // per-property meta mapping); takes precedence over per-property decoding.
            staticValues = metaCodec.decode(meta);
        } else if (usesMetaProperties) {
            // Distributed byte mapping: each static property decodes its own bit field.
            staticValues = decodePerProperty(meta);
        } else {
            staticValues = defaultDecode(meta);
        }

        // Assemble the full property value array: static properties take decoded values, dynamic properties take default values
        Comparable<?>[] full = new Comparable<?>[properties.length];
        int si = 0;
        for (int i = 0; i < properties.length; i++) {
            if (dynamicFlags != null && dynamicFlags[i]) {
                full[i] = properties[i].getValues().get(0);
            } else {
                full[i] = staticValues[si++];
            }
        }
        return findState(full);
    }

    /**
     * Per-property meta decoding: each static {@link MetaBlockProperty} extracts its own value
     * from the raw meta, touching only its bit field. This replaces the whole-definition
     * positional {@code MetaCodec} with a distributed byte mapping that a mod developer can
     * express per property.
     */
    private Comparable<?>[] decodePerProperty(int meta) {
        Property<?>[] statics = staticProperties;
        Comparable<?>[] result = new Comparable<?>[statics.length];
        for (int i = 0; i < statics.length; i++) {
            result[i] = ((MetaBlockProperty<?>) statics[i]).decode(meta);
        }
        return result;
    }

    /**
     * Per-property meta encoding: accumulates the bit field written by each static
     * {@link MetaBlockProperty} in declaration order, threading the partially written meta through
     * {@link MetaBlockProperty#getMeta(Comparable, int)} so every property preserves the bits of the
     * ones before it. Only used to cross-check the resident reverse table, never for the actual
     * world/item write.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private int encodePerProperty(BlockState state) {
        int meta = 0;
        for (Property<?> prop : staticProperties) {
            Comparable value = state.values[propertyIndex.get(prop)];
            meta = ((MetaBlockProperty) prop).getMeta(value, meta);
        }
        return meta;
    }

    /**
     * Consistency check between the two encoding paths: the resident reverse table (the single
     * source of truth used for writes) and the per-property {@link MetaBlockProperty#getMeta}
     * accumulation. Mismatches are reported at warn level and never change the table, so a
     * property whose encoder disagrees with its decoder cannot corrupt world writes.
     * <p>Skipped for definitions on the {@code metaCodec} / {@code defaultDecode} paths: those have
     * no per-property encoder to compare against.
     */
    private void verifyPerPropertyEncoding() {
        if (!usesMetaProperties || metaByState == null) return;
        int mismatches = 0;
        String firstDetail = null;
        for (Map.Entry<BlockState, Integer> entry : metaByState.entrySet()) {
            int tableMeta = entry.getValue().intValue();
            int encoded = encodePerProperty(entry.getKey());
            if (encoded == tableMeta) continue;
            mismatches++;
            if (firstDetail == null) {
                firstDetail = entry.getKey().toVariantKey()
                        + " (resident meta=" + tableMeta + ", per-property meta=" + encoded + ")";
            }
        }
        if (mismatches > 0) {
            CatFrame.logger.warn(
                    "[BlockStateDefinition] {} state(s) of owner {} encode differently through the "
                            + "MetaBlockProperty#getMeta chain than through the resident reverse table; the table wins. "
                            + "First mismatch: {}",
                    Integer.valueOf(mismatches), String.valueOf(owner), firstDetail);
        }
    }

    /**
     * Default meta decoding: treats meta as the natural cartesian-product index of the
     * static properties (the last property changes fastest).
     */
    private Comparable<?>[] defaultDecode(int meta) {
        Property<?>[] statics = staticProperties;
        Comparable<?>[] result = new Comparable<?>[statics.length];
        int remaining = meta;
        for (int i = statics.length - 1; i >= 0; i--) {
            Property<?> prop = statics[i];
            int count = prop.getValueCount();
            int valIdx = remaining % count;
            remaining /= count;
            result[i] = prop.getValues().get(valIdx);
        }
        return result;
    }

    // ==================== Builder ====================

    /**
     * Builder for BlockStateDefinition. Use
     * <pre>{@code
     * BlockStateDefinition<Block> def = new BlockStateDefinition.Builder<>(myBlock)
     *     .add(TYPE, WATERLOGGED)
     *     .create();
     * }</pre>
     *
     * @param <O> the owner type
     */
    public static class Builder<O> {

        private final O owner;
        private final List<Property<?>> props = new ArrayList<>();
        private final Set<String> usedNames = new HashSet<>();
        private final Set<Property<?>> dynamicProps = new HashSet<>();
        private MetaCodec metaCodec;
        @Nullable
        private StateUpdater updater;
        @Nullable
        private RenderPredicate renderPredicate;

        /**
         * @param owner the owner of the state definition (e.g. a Block instance)
         */
        public Builder(O owner) {
            if (owner == null) {
                throw new IllegalArgumentException("Owner must not be null");
            }
            this.owner = owner;
        }

        /**
         * Adds one or more properties. Property names must not be duplicated.
         *
         * @param properties the properties to add
         * @return this Builder instance (chainable)
         * @throws IllegalArgumentException if a property name is duplicated
         */
        public Builder<O> add(Property<?>... properties) {
            for (Property<?> prop : properties) {
                if (!usedNames.add(prop.getName())) {
                    throw new IllegalArgumentException("Duplicate property name: " + prop.getName());
                }
                props.add(prop);
            }
            return this;
        }

        /**
         * Marks one or more properties as "dynamic properties" (computed at runtime from the
         * world, not involved in meta decoding).
         * <p>Dynamic properties must still be added first via {@link #add(Property[])} so that
         * they participate in the cartesian product and jump table. Typical use cases: a
         * stair's {@code shape}, a pane's {@code north/east/south/west}.
         *
         * @param properties the properties to mark as dynamic
         * @return this Builder instance (chainable)
         */
        public Builder<O> dynamic(Property<?>... properties) {
            Collections.addAll(dynamicProps, properties);
            return this;
        }

        /**
         * Sets the decoder for non-regular meta encoding (e.g. a log's wood+axis, a slab's
         * half+variant). When unset, defaults to the natural cartesian-product encoding of
         * the static properties.
         *
         * @param codec the meta decoder
         * @return this Builder instance (chainable)
         */
        public Builder<O> metaCodec(MetaCodec codec) {
            this.metaCodec = codec;
            return this;
        }

        /**
         * Sets the render-time typed state updater (meta-decoded base state → world-resolved
         * state), aligned with 26.x {@code BlockBehaviour#updateShape}. The updater reads the
         * values it needs from the base state and from the {@link StateUpdateContext}, then
         * returns the world-resolved state through O(1) {@link BlockState#setValue} jumps.
         *
         * @param updater the state updater, or {@code null} to clear
         * @return this Builder instance (chainable)
         */
        public Builder<O> updater(@Nullable StateUpdater updater) {
            this.updater = updater;
            return this;
        }

        /**
         * Sets the independent render predicate, aligned with 26.x
         * {@code BlockBehaviour#skipRendering}. Kept separate from the updater: computing the
         * state and deciding whether to draw it are distinct concerns.
         *
         * @param predicate the render predicate, or {@code null} to clear
         * @return this Builder instance (chainable)
         */
        public Builder<O> renderWhen(@Nullable RenderPredicate predicate) {
            this.renderPredicate = predicate;
            return this;
        }

        /**
         * Builds the BlockStateDefinition. Computes the cartesian product of all state
         * combinations and builds the neighbor jump table.
         *
         * @return a new BlockStateDefinition instance
         */
        public BlockStateDefinition<O> create() {
            int propCount = props.size();
            Property<?>[] properties = props.toArray(new Property<?>[0]);

            // Compute the property index mapping
            Map<Property<?>, Integer> propIndexMap = new HashMap<>();
            for (int i = 0; i < propCount; i++) {
                propIndexMap.put(properties[i], i);
            }

            // Compute the value count of each property
            int[] valueCounts = new int[propCount];
            for (int i = 0; i < propCount; i++) {
                valueCounts[i] = properties[i].getValueCount();
            }

            // Total state count = product of each property's value count
            int totalStates = 1;
            for (int c : valueCounts) {
                totalStates *= c;
            }

            // Create all states
            BlockState[] states = new BlockState[Math.max(totalStates, 1)];
            Comparable<?>[][] allValues = new Comparable<?>[states.length][propCount];

            if (propCount == 0) {
                // No properties: singleton
                states[0] = new BlockState(null, new Comparable<?>[0]);
            } else {
                // Use counters to generate all value combinations (the last property changes fastest)
                int[] counters = new int[propCount];
                for (int stateIdx = 0; stateIdx < totalStates; stateIdx++) {
                    for (int p = 0; p < propCount; p++) {
                        allValues[stateIdx][p] = properties[p].getValues().get(counters[p]);
                    }
                    states[stateIdx] = new BlockState(null, allValues[stateIdx]);

                    // Increment the counters
                    for (int p = propCount - 1; p >= 0; p--) {
                        counters[p]++;
                        if (counters[p] < valueCounts[p]) break;
                        counters[p] = 0;
                    }
                }
            }

            // Compute strides (for O(1) neighbor location)
            int[] strides = new int[propCount];
            if (propCount > 0) {
                strides[propCount - 1] = 1;
                for (int i = propCount - 2; i >= 0; i--) {
                    strides[i] = strides[i + 1] * valueCounts[i + 1];
                }
            }

            // Build the neighbor jump table
            BlockStateDefinition<O> definition = new BlockStateDefinition<>(owner, properties, states, propIndexMap, states[0]);

            // Backfill meta encode/decode related fields
            definition.metaCodec = this.metaCodec;
            definition.dynamicFlags = new boolean[propCount];
            List<Property<?>> staticList = new ArrayList<>(propCount);
            for (int i = 0; i < propCount; i++) {
                if (dynamicProps.contains(properties[i])) {
                    definition.dynamicFlags[i] = true;
                } else {
                    staticList.add(properties[i]);
                }
            }
            definition.staticProperties = staticList.toArray(new Property<?>[0]);

            // Property name → handle index (names are unique, enforced by Builder.add)
            Map<String, Property<?>> nameMap = new HashMap<>();
            for (Property<?> p : properties) {
                nameMap.put(p.getName(), p);
            }
            definition.byName = nameMap;

            // Render-time typed hooks (null when unset: no world-dependent update / always render)
            definition.updater = this.updater;
            definition.renderPredicate = this.renderPredicate;

            // Detect per-property byte mapping: enabled only when there is at least one static
            // property and every static property carries its own decode(int). A positional
            // metaCodec, when present, still takes precedence at decode time.
            boolean allMeta = !staticList.isEmpty();
            for (Property<?> p : staticList) {
                if (!(p instanceof MetaBlockProperty)) {
                    allMeta = false;
                    break;
                }
            }
            definition.usesMetaProperties = allMeta;

            // [C2 fix] Backfill the definition into all CatBlockState instances
            // (definition is null when the CatBlockState is created, because the definition is not yet built)
            for (BlockState s : states) {
                s.definition = definition;
            }

            for (int stateIdx = 0; stateIdx < states.length; stateIdx++) {
                BlockState state = states[stateIdx];
                state.neighbors = new BlockState[propCount][];

                for (int p = 0; p < propCount; p++) {
                    int valCount = valueCounts[p];
                    state.neighbors[p] = new BlockState[valCount];

                    // Decode the counter value of the current state on this property
                    int currentCounter = 0;
                    int remaining = stateIdx;
                    for (int i = propCount - 1; i >= 0; i--) {
                        int valAtI = remaining % valueCounts[i];
                        remaining /= valueCounts[i];
                        if (i == p) currentCounter = valAtI;
                    }

                    for (int v = 0; v < valCount; v++) {
                        // O(1) computation of the target state index
                        int delta = (v - currentCounter) * strides[p];
                        state.neighbors[p][v] = states[stateIdx + delta];
                    }
                }
            }

            // Prefill the resident table resolvedByMeta[0..15]
            definition.resolvedByMeta = new BlockState[16];
            for (int meta = 0; meta < 16; meta++) {
                definition.resolvedByMeta[meta] = definition.computeStateFromMeta(meta);
            }

            // Backfill the reverse resident table: metas are offered in ascending order, so a state
            // reachable from several metas keeps the smallest one (first-wins, like the putIfAbsent
            // registration order of 26.x BlockStateData).
            definition.metaByState = new IdentityHashMap<>(Math.max(16, states.length * 2));
            for (int meta = 0; meta < 16; meta++) {
                BlockState state = definition.resolvedByMeta[meta];
                if (state != null && !definition.metaByState.containsKey(state)) {
                    definition.metaByState.put(state, Integer.valueOf(meta));
                }
            }
            definition.verifyPerPropertyEncoding();

            return definition;
        }
    }
}
