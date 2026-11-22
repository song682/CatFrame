package decok.dfcdvadstf.catframe.utils;

/**
 * Parsing helpers for the {@code namespace:path} string form used by model, blockstate,
 * item-state and texture references.
 * <p>
 * A reference may be written bare ({@code block/stone}) or qualified
 * ({@code minecraft:block/stone}); the bare spelling always means the default namespace.
 * That single rule lives here so the loading paths never re-implement the split by hand.
 * <p>
 * These helpers deliberately work on plain strings: {@code ResourceLocation} cannot be used
 * as the carrier because a reference is frequently only a fragment of a resource path
 * ({@code models/<path>.json}), and the callers here run inside registry scans where an
 * allocation-free read of one segment is preferred over building an object.
 */
public final class ResourceIds {

    /** Namespace assumed for unqualified references. */
    public static final String MINECRAFT = "minecraft";

    private ResourceIds() {}

    /**
     * Whether the reference carries an explicit {@code ns:} prefix.
     * <p>
     * A leading colon counts as qualified with an empty namespace, matching
     * {@code ResourceLocation}; use {@link #namespace(String, String)} to recover a usable
     * namespace from such a malformed id.
     */
    public static boolean isQualified(String ref) {
        return ref != null && ref.indexOf(':') >= 0;
    }

    /**
     * @return the segment after the first colon, or the whole reference when unqualified
     *         ({@code null} in, {@code null} out)
     */
    public static String path(String ref) {
        if (ref == null) return null;
        int colon = ref.indexOf(':');
        return colon >= 0 ? ref.substring(colon + 1) : ref;
    }

    /**
     * Namespace of a reference, defaulting to {@link #MINECRAFT}.
     */
    public static String namespace(String ref) {
        return namespace(ref, MINECRAFT);
    }

    /**
     * Namespace of a reference.
     * <p>
     * An unqualified reference yields {@code defaultNamespace}; so does an empty prefix
     * ({@code ":name"}), because an empty namespace is not a valid id and would make
     * {@code ResourceLocation} throw instead of degrading.
     *
     * @param defaultNamespace used when the reference carries no namespace of its own
     */
    public static String namespace(String ref, String defaultNamespace) {
        if (ref == null) return defaultNamespace;
        int colon = ref.indexOf(':');
        if (colon < 0) return defaultNamespace;
        String ns = ref.substring(0, colon);
        return ns.isEmpty() ? defaultNamespace : ns;
    }

    /**
     * Splits a reference into its two segments in one pass over the string.
     *
     * @param defaultNamespace namespace reported for an unqualified reference
     * @return {@code [namespace, path]}
     */
    public static String[] split(String defaultNamespace, String ref) {
        return new String[]{namespace(ref, defaultNamespace), path(ref)};
    }

    /**
     * Qualifies a bare reference so it can be used where a full id is required.
     * <p>
     * Already-qualified references pass through unchanged, which makes the operation
     * idempotent; {@code null} is returned as is.
     */
    public static String qualify(String ref, String namespace) {
        if (ref == null || isQualified(ref)) return ref;
        return namespace + ":" + ref;
    }
}
