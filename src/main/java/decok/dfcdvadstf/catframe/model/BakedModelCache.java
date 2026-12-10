package decok.dfcdvadstf.catframe.model;

import com.google.common.base.Optional;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.model.core.baking.BakingCore;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import net.minecraft.util.IIcon;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Thread-safe baked model cache managing all model baking caches.
 * <p>
 * Based on Guava {@link LoadingCache} (replacing hand-written {@code StampedLock} + {@code LinkedHashMap} LRU):
 * <ul>
 *   <li>{@code maximumSize} — per-segment approximate LRU eviction, auto-removes LRU entry when over capacity</li>
 *   <li>per-key load lock — concurrent miss for same key bakes only once, avoiding race-condition duplicate bakes</li>
 *   <li>{@code recordStats} — vanilla hit/miss/load count stats</li>
 *   <li>Cache miss triggers lazy bake (CacheLoader) — bake on-demand during render and cache</li>
 * </ul>
 * <p>
 * Cache entries carry their generation so a lazy load that overlaps a reload cannot be served
 * from the new generation. Reloads stage results locally and atomically replace the whole
 * {@link CacheState}; the previous generation stays live until publication succeeds.
 */
public class BakedModelCache {

/** Global singleton (capacity covers one reload's worth of pre-bake results including Z-axis rotation combos,
 *  headroom prevents LRU eviction causing lazy bakes during render — see ItemBlock-ItemRender-UV-Mismatch-Diagnosis.md). */
    public static final BakedModelCache INSTANCE = new BakedModelCache(4800);

    private final int maxSize;
    private volatile CacheState state;
    private long reloadEpoch;

    /** Identifies one staged reload; a newer staged reload invalidates this token. */
    public static final class ReloadToken {
        private final long epoch;
        private final long generation;

        private ReloadToken(long epoch, long generation) {
            this.epoch = epoch;
            this.generation = generation;
        }

        public long getGeneration() {
            return generation;
        }
    }

    private static final class CacheState {
        final long generation;
        final Map<String, IIcon> iconMap;
        final LoadingCache<String, CacheEntry> cache;

        CacheState(long generation, Map<String, IIcon> iconMap,
                   LoadingCache<String, CacheEntry> cache) {
            this.generation = generation;
            this.iconMap = iconMap;
            this.cache = cache;
        }
    }

    private static final class CacheEntry {
        final long generation;
        final Optional<BlockStateModelPart> part;

        CacheEntry(long generation, @Nullable BlockStateModelPart part) {
            this.generation = generation;
            this.part = Optional.fromNullable(part);
        }
    }

    public BakedModelCache(int maxSize) {
        this.maxSize = maxSize;
        this.state = createState(0L, Collections.<String, IIcon>emptyMap(),
                Collections.<String, BlockStateModelPart>emptyMap());
    }

    private LoadingCache<String, CacheEntry> createCache() {
        return CacheBuilder.newBuilder()
                .maximumSize(maxSize)
                .recordStats()
                .build(new CacheLoader<String, CacheEntry>() {
                    @Override
                    public CacheEntry load(String key) {
                        // Capture the generation and immutable icon snapshot used by this load. If a
                        // reload publishes while baking, the entry is stored only in the old cache and
                        // can never be served as part of the new generation.
                        CacheState snapshot = state;
                        boolean uvlock = key.endsWith(UVLOCK_SUFFIX);
                        String rawKey = uvlock ? key.substring(0, key.length() - UVLOCK_SUFFIX.length()) : key;
                        String[] parts = parseCacheKey(rawKey);
                        if (parts == null) return new CacheEntry(snapshot.generation, null);
                        float rotX, rotY, rotZ;
                        try {
                            rotX = Float.parseFloat(parts[1]);
                            rotY = Float.parseFloat(parts[2]);
                            rotZ = parts.length > 3 ? Float.parseFloat(parts[3]) : 0f;
                        } catch (NumberFormatException e) {
                            return new CacheEntry(snapshot.generation, null);
                        }
                        BlockStateModelPart result = BakingCore.bake(parts[0], rotX, rotY, rotZ,
                                uvlock, snapshot.iconMap);
                        if (result != null) {
                            CatFrame.logger.debug("[BakedModelCache] lazy bake: {} | quads={}",
                                    key, result.isEmpty() ? 0 : result.getAllQuads().size());
                        }
                        return new CacheEntry(snapshot.generation, result);
                    }
                });
    }

    private CacheState createState(long generation, Map<String, IIcon> iconMap,
                                   Map<String, BlockStateModelPart> results) {
        LoadingCache<String, CacheEntry> cache = createCache();
        for (Map.Entry<String, BlockStateModelPart> entry : results.entrySet()) {
            if (entry.getValue() != null) {
                cache.put(entry.getKey(), new CacheEntry(generation, entry.getValue()));
            }
        }
        return new CacheState(generation, Collections.unmodifiableMap(new HashMap<>(iconMap)), cache);
    }

    /**
     * Get baked result. Cache hit returns directly; miss triggers lazy bake (CacheLoader).
     * <p>
     * Render thread call path:
     * <pre>
     *   BlockStateModelPart part = BakedModelCache.INSTANCE.get("block/stone@0@0");
     *   if (part != null) UniformRenderPipeline.renderBlockQuads(part, ...);
     * </pre>
     *
     * @param cacheKey format: "modelPath@rotX@rotY" or "modelPath@rotX@rotY@rotZ"
     * @return baked model part, or null on parse failure
     */
    @Nullable
    public BlockStateModelPart get(String cacheKey) {
        if (cacheKey == null) return null;
        CacheState snapshot = state;
        try {
            CacheEntry entry = snapshot.cache.getUnchecked(cacheKey);
            if (entry.generation != snapshot.generation) {
                snapshot.cache.invalidate(cacheKey);
                return null;
            }
            if (!entry.part.isPresent()) {
                // Bake failure not cached long-term; retry next time (e.g. iconMap not ready yet)
                snapshot.cache.invalidate(cacheKey);
                return null;
            }
            return entry.part.get();
        } catch (Exception e) {
            CatFrame.logger.warn("[BakedModelCache] get('{}') failed: {}", cacheKey, e.getMessage());
            snapshot.cache.invalidate(cacheKey);
            return null;
        }
    }

    /**
     * Directly write pre-baked results into the current generation.
     *
     * @deprecated Reload publishing must use
     * {@link #publishIfCurrent(ReloadToken, Map, Map)} so stale rounds cannot overwrite new state.
     */
    @Deprecated
    public void bulkPut(Map<String, BlockStateModelPart> results) {
        CacheState snapshot = state;
        for (Map.Entry<String, BlockStateModelPart> entry : results.entrySet()) {
            if (entry.getValue() != null) {
                snapshot.cache.put(entry.getKey(), new CacheEntry(snapshot.generation, entry.getValue()));
            }
        }
    }

    /**
     * Starts staging a reload without disturbing the currently published generation.
     * The returned token is invalidated by the next call to this method.
     */
    public synchronized ReloadToken beginReload() {
        reloadEpoch++;
        return new ReloadToken(reloadEpoch, state.generation + 1L);
    }

    /**
     * Atomically publishes a completed reload. Returns false when a newer reload has started,
     * in which case the staged results are discarded.
     */
    public synchronized boolean publishIfCurrent(ReloadToken token, @Nullable Map<String, IIcon> iconMap,
                                                 Map<String, BlockStateModelPart> results) {
        if (token == null || token.epoch != reloadEpoch) {
            return false;
        }
        Map<String, IIcon> icons = iconMap != null ? iconMap : Collections.<String, IIcon>emptyMap();
        state = createState(token.generation, icons, results);
        reloadEpoch++;
        CatFrame.logger.info("[BakedModelCache] published generation {} | icons={} models={}",
                token.generation, icons.size(), results.size());
        return true;
    }

    /**
     * Clear all caches and set current stitch cycle's IIcon map.
     *
     * @param iconMap current stitch cycle's IIcon map
     */
    public void clear(@Nullable Map<String, IIcon> iconMap) {
        Map<String, IIcon> icons = iconMap != null ? iconMap : Collections.<String, IIcon>emptyMap();
        synchronized (this) {
            reloadEpoch++;
            state = createState(state.generation + 1L, icons, Collections.<String, BlockStateModelPart>emptyMap());
        }
        CatFrame.logger.info("[BakedModelCache] cache cleared | iconMap.size={}", icons.size());
    }

    /**
     * Clear all caches (without updating iconMap).
     */
    public void clear() {
        CacheState snapshot = state;
        clear(snapshot.iconMap);
    }

    /**
     * Current cache generation: changes whenever baked results are invalidated (reload / re-stitch).
     */
    public long getGeneration() {
        return state.generation;
    }

    /**
     * Get current cache entry count.
     */
    public int size() {
        return (int) state.cache.size();
    }

    /**
     * Parse cacheKey into [modelPath, rotX, rotY] or [modelPath, rotX, rotY, rotZ].
     * cacheKey format: "modelPath@rotX@rotY" or "modelPath@rotX@rotY@rotZ"
     * Backward compatible with old 3-segment format.
     */
    @Nullable
    private static String[] parseCacheKey(String cacheKey) {
        // Find all '@' separators from right to left
        int lastAt = cacheKey.lastIndexOf('@');
        if (lastAt < 0) return null;
        int secondLastAt = cacheKey.lastIndexOf('@', lastAt - 1);
        if (secondLastAt < 0) return null;

        // Check for third '@' (Z rotation)
        int thirdLastAt = cacheKey.lastIndexOf('@', secondLastAt - 1);
        if (thirdLastAt >= 0) {
            // 4-segment format: modelPath@rotX@rotY@rotZ
            String modelPath = cacheKey.substring(0, thirdLastAt);
            String rotX = cacheKey.substring(thirdLastAt + 1, secondLastAt);
            String rotY = cacheKey.substring(secondLastAt + 1, lastAt);
            String rotZ = cacheKey.substring(lastAt + 1);
            return new String[]{modelPath, rotX, rotY, rotZ};
        } else {
            // 3-segment format (backward compat): modelPath@rotX@rotY
            String modelPath = cacheKey.substring(0, secondLastAt);
            String rotX = cacheKey.substring(secondLastAt + 1, lastAt);
            String rotY = cacheKey.substring(lastAt + 1);
            return new String[]{modelPath, rotX, rotY};
        }
    }

    /**
     * Build cacheKey (no Z rotation, backward compat).
     */
    public static String buildKey(String modelPath, float rotX, float rotY) {
        return modelPath + "@" + formatRot(rotX) + "@" + formatRot(rotY);
    }

    /**
     * Build cacheKey (with Z rotation).
     * float formatting: integer angles output without decimal (e.g. 90), non-integers with decimal (e.g. 22.5).
     */
    public static String buildKey(String modelPath, float rotX, float rotY, float rotZ) {
        return modelPath + "@" + formatRot(rotX) + "@" + formatRot(rotY) + "@" + formatRot(rotZ);
    }

    /**
     * UV-lock cache-key suffix. Appended only when uvlock is true, so plain rotated keys keep
     * their historical format (and stay compatible with the async pre-bake path, which never
     * pre-bakes uvlock variants). Model paths and float rotations never contain '!'.
     */
    private static final String UVLOCK_SUFFIX = "!";

    /**
     * Build cacheKey (with Z rotation and blockstate UV-lock).
     * When {@code uvlock} is false the result is identical to {@link #buildKey(String, float, float, float)};
     * when true a trailing marker is appended so a UV-locked bake is cached under its own key.
     */
    public static String buildKey(String modelPath, float rotX, float rotY, float rotZ, boolean uvlock) {
        String base = buildKey(modelPath, rotX, rotY, rotZ);
        return uvlock ? base + UVLOCK_SUFFIX : base;
    }

    /**
     * Format rotation angle as compact string: integers without decimal, non-integers with significant digits.
     */
    private static String formatRot(float v) {
        if (v == Math.floor(v) && !Float.isInfinite(v)) {
            return Integer.toString((int) v);
        }
        return Float.toString(v);
    }
}
