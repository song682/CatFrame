package decok.dfcdvadstf.catframe.model;

import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Verification for the {@link BakedModelCache} generation counter: every clear (resource
 * reload / re-stitch cycle) must bump it so downstream memo caches (ResidentStateModel's
 * state-index part memo) can detect stale bake results.
 * <p>
 * Only touches cache bookkeeping (no bake calls): runs without booting the game.
 */
public class BakedModelCacheGenerationTest {

    @Test
    public void clearBumpsGeneration() {
        long before = BakedModelCache.INSTANCE.getGeneration();
        BakedModelCache.INSTANCE.clear();
        assertEquals(before + 1, BakedModelCache.INSTANCE.getGeneration());

        BakedModelCache.INSTANCE.clear(null);
        assertEquals(before + 2, BakedModelCache.INSTANCE.getGeneration());
        assertTrue("generation is monotonic", BakedModelCache.INSTANCE.getGeneration() > before);
    }

    @Test
    public void stagedReloadKeepsOldGenerationUntilPublish() {
        BakedModelCache cache = new BakedModelCache(8);
        long before = cache.getGeneration();
        BakedModelCache.ReloadToken token = cache.beginReload();

        assertEquals(before, cache.getGeneration());
        assertTrue(cache.publishIfCurrent(token, null, new HashMap<String, BlockStateModelPart>()));
        assertEquals(before + 1, cache.getGeneration());
    }

    @Test
    public void newerReloadRejectsStaleResultsWithoutRemovingPublishedModels() {
        BakedModelCache cache = new BakedModelCache(8);
        String key = "minecraft:block/stone@0@0";
        BlockStateModelPart published = BlockStateModelPart.empty();
        Map<String, BlockStateModelPart> results = new HashMap<>();
        results.put(key, published);

        BakedModelCache.ReloadToken first = cache.beginReload();
        assertTrue(cache.publishIfCurrent(first, null, results));
        assertFalse("a reload token is single-use", cache.publishIfCurrent(first, null, results));
        assertSame(published, cache.get(key));

        BakedModelCache.ReloadToken stale = cache.beginReload();
        BakedModelCache.ReloadToken current = cache.beginReload();
        assertFalse(cache.publishIfCurrent(stale, null, new HashMap<String, BlockStateModelPart>()));
        assertSame("stale publish must not disturb the live generation", published, cache.get(key));

        assertTrue(cache.publishIfCurrent(current, null, new HashMap<String, BlockStateModelPart>()));
        assertEquals(0, cache.size());
    }
}
