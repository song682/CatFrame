package decok.dfcdvadstf.catframe.model.state;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The one place a parsed blockstate file is turned into a {@link BlockstateView}.
 * <p>
 * Repair used to be an in-place mutation of the shared {@link BlockstateJson}: variant keys and
 * rotation angles were rewritten on the parsed object itself. That is wrong whenever one file
 * backs several blocks — a key invalid for one owner's typed property domain was rewritten for
 * every other owner as well, and the old identity-scoped {@code VALIDATED} set made the outcome
 * depend on which owner happened to reach the file first.
 * <p>
 * Repair therefore runs on a <em>copy</em> here, once per (file identity, definition identity)
 * pair, and the result is immutable. Every bake and every dependency walk reads that copy, so:
 * <ul>
 *   <li>two owners of one file get two independent views and cannot see each other's repairs;</li>
 *   <li>no consumer can capture an entry that a later repair pass replaces;</li>
 *   <li>the parsed file stays exactly as it was read, so the legacy read-only consumers
 *       (Path 1, texture collection) keep their previous behaviour.</li>
 * </ul>
 *
 * <p>The cache is rebuilt from scratch on every model registration pass
 * ({@link #clear()} is called at the start of it), because both the parsed files and the typed
 * definitions are replaced then.
 *
 * <p>Client main thread only; no synchronization.
 */
@SideOnly(Side.CLIENT)
public final class BlockstateRepair {

    /** Cache key: file identity + definition identity (a null definition is a legal owner). */
    private static final class ViewKey {
        private final BlockstateJson blockstate;
        @Nullable
        private final BlockStateDefinition<?> definition;

        private ViewKey(BlockstateJson blockstate, @Nullable BlockStateDefinition<?> definition) {
            this.blockstate = blockstate;
            this.definition = definition;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof ViewKey)) return false;
            ViewKey key = (ViewKey) other;
            return blockstate == key.blockstate && definition == key.definition;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(blockstate) * 31 + System.identityHashCode(definition);
        }
    }

    /** Repaired views, keyed by (file identity, definition identity). */
    private static final Map<ViewKey, BlockstateView> CACHE = new HashMap<>();

    /** The view handed out for a null file (nothing to render, nothing to repair). */
    private static final BlockstateView EMPTY = new BlockstateView(null, null);

    private BlockstateRepair() {
    }

    /**
     * Drops every repaired view. Must run before a registration pass re-materialises the typed
     * definitions, so a later bake can never reuse a view repaired against a previous definition.
     */
    public static void clear() {
        CACHE.clear();
    }

    /**
     * Returns the repaired, immutable view of a blockstate file for one owner.
     *
     * @param blockstate the parsed file (null yields an empty view)
     * @param definition the owner's typed definition, or null when it has none (then only the
     *                   definition-independent repair — rotation validation — applies)
     * @param owner      human-readable owner for log context
     * @return the repaired view, never null
     */
    public static BlockstateView repair(@Nullable BlockstateJson blockstate,
                                        @Nullable BlockStateDefinition<?> definition,
                                        String owner) {
        if (blockstate == null) return EMPTY;
        ViewKey key = new ViewKey(blockstate, definition);
        BlockstateView cached = CACHE.get(key);
        if (cached != null) return cached;
        BlockstateView view = build(blockstate, definition, owner);
        CACHE.put(key, view);
        return view;
    }

    /**
     * Builds the immutable copy: structural repair always, semantic repair only when a typed
     * definition is available.
     * <p>
     * The copy keeps declaration order ({@link LinkedHashMap} / {@link ArrayList}) so dependency
     * collection and the "first resolvable case" particle rule stay byte-for-byte identical to
     * the parsed file's order.
     */
    private static BlockstateView build(BlockstateJson blockstate,
                                        @Nullable BlockStateDefinition<?> definition,
                                        String owner) {
        Map<String, BlockstateJson.VariantEntry> variants = null;
        if (blockstate.variants != null) {
            variants = new LinkedHashMap<>(blockstate.variants);
            BlockstateKeyValidator.repairVariantRotations(variants, owner);
            if (definition != null) {
                BlockstateKeyValidator.repairVariantKeys(variants, definition, owner);
            }
            variants = Collections.unmodifiableMap(variants);
        }

        List<BlockstateJson.MultipartCase> multipart = null;
        if (blockstate.multipart != null) {
            multipart = new ArrayList<>(blockstate.multipart);
            BlockstateKeyValidator.repairMultipartRotations(multipart, owner);
            multipart = Collections.unmodifiableList(multipart);
        }

        return new BlockstateView(variants, multipart);
    }
}
