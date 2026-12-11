package decok.dfcdvadstf.catframe.model.core.async;

import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.model.*;
import decok.dfcdvadstf.catframe.model.core.ModelResolver;
import decok.dfcdvadstf.catframe.model.core.baking.BakingCore;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.block.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.block.unbaked.BlockstateUnbaked;
import decok.dfcdvadstf.catframe.model.state.item.ItemStateNode;
import decok.dfcdvadstf.catframe.utils.ResourceIds;
import net.minecraft.util.IIcon;

import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Asynchronous pre-bake pipeline, orchestrated with Guava {@link ListenableFuture}.
 * <p>
 * Architecture (Fork-Join pattern, replacing the original Akka Actor Per-Stage):
 * <pre>
 *   triggerBakeBlocking()
 *   ├── collect model paths for the requested bake scope
 *   ├── topological sort (ModelResolver.topologicalSort)
 *   ├── generate BakeTasks (each model × common rotation combinations)
 *   ├── submit each task as a ListenableFuture (RenderExecutors shared pool runs BakingCore.bake in parallel)
 *   └── return an unpublished result snapshot; the reload coordinator publishes it once
 * </pre>
 * <p>
 * Triggered in {@link VanillaTextureTracker#onTextureStitchPost}, at which point the iconMap has
 * already been passed in as a parameter so baking can resolve texture references correctly.
 * <p>
 * {@link BakingCore#bake} is a pure, stateless function and is naturally safe to call concurrently
 * from a thread pool.
 */
public class AsyncBakePipeline {

    // ==================== Task/result carriers (plain POJOs) ====================

    /** A bake task: one model + rotation combination. */
    public static class BakeTask {
        public final String modelPath;
        public final float rotX;
        public final float rotY;
        public final float rotZ;
        @Nullable
        public final Map<String, IIcon> iconMap;

        public BakeTask(String modelPath, float rotX, float rotY, float rotZ, @Nullable Map<String, IIcon> iconMap) {
            this.modelPath = modelPath;
            this.rotX = rotX;
            this.rotY = rotY;
            this.rotZ = rotZ;
            this.iconMap = iconMap;
        }
    }

    /** Bake result: cacheKey → baked part (part may be null, meaning the bake failed). */
    public static class BakeResult {
        public final String cacheKey;
        @Nullable
        public final BlockStateModelPart part;

        public BakeResult(String cacheKey, @Nullable BlockStateModelPart part) {
            this.cacheKey = cacheKey;
            this.part = part;
        }
    }

    /** Selects which dependency lane is prepared during the current atlas stage. */
    public enum BakeScope {
        BLOCKS,
        ITEMS,
        ALL
    }

    /** Unpublished result of one bounded bake round. */
    public static final class BakeRound {
        private final Map<String, BlockStateModelPart> results;
        private final boolean complete;
        private final long elapsedMillis;
        private final int taskCount;

        private BakeRound(Map<String, BlockStateModelPart> results, boolean complete,
                          long elapsedMillis, int taskCount) {
            this.results = Collections.unmodifiableMap(new HashMap<>(results));
            this.complete = complete;
            this.elapsedMillis = elapsedMillis;
            this.taskCount = taskCount;
        }

        public Map<String, BlockStateModelPart> getResults() {
            return results;
        }

        public boolean isComplete() {
            return complete;
        }

        public long getElapsedMillis() {
            return elapsedMillis;
        }

        public int getTaskCount() {
            return taskCount;
        }
    }

    // ==================== Public API ====================

    /** Barrier wait timeout (seconds); incomplete rounds are cancelled and never published. */
    private static final long BAKE_BARRIER_TIMEOUT_SECONDS = 60L;

    /**
     * Prepares one atlas stage and blocks until its bounded bake round finishes.
     * Results remain local and unpublished; timeout/interruption cancels the tasks and returns
     * an incomplete round, so an old round can never mutate the live cache later.
     *
     * @param iconMap immutable IIcon snapshot for the current reload
     * @param scope block or item dependency lane to prepare
     * @return the unpublished result snapshot
     */
    public static BakeRound triggerBakeBlocking(@Nullable final Map<String, IIcon> iconMap,
                                                final BakeScope scope) {
        final Map<String, IIcon> icons = iconMap != null
                ? Collections.unmodifiableMap(new HashMap<>(iconMap))
                : Collections.<String, IIcon>emptyMap();
        final Plan plan = plan(icons, scope);
        if (plan == null) {
            return new BakeRound(Collections.<String, BlockStateModelPart>emptyMap(), true, 0L, 0);
        }
        final int totalTasks = plan.tasks.size();

        final BakeProgressReporter progress = new BakeProgressReporter();
        progress.begin(3); // 3 phases: search blocks, search items, baking
        progress.stepPhase("Searching BlockState Models");
        progress.stepPhase("Searching Item Models");
        progress.beginBaking(totalTasks);

        final List<ListenableFuture<BakeResult>> futures =
                submitTasks(plan.tasks, progress::reportBakeComplete);
        ListenableFuture<List<BakeResult>> allFuture = Futures.allAsList(futures);
        long deadline = System.nanoTime() + BAKE_BARRIER_TIMEOUT_SECONDS * 1_000_000_000L;
        while (!progress.pollAndStep()) {
            if (System.nanoTime() > deadline) {
                CatFrame.logger.warn("[AsyncBake] {} progress timed out after {}s ({}/{} done)",
                        scope, BAKE_BARRIER_TIMEOUT_SECONDS,
                        progress.getDetailStepped(), progress.getDetailTotal());
                progress.finishForcefully("timeout");
                cancelAll(futures, allFuture);
                break;
            }
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                progress.finishForcefully("interrupted");
                cancelAll(futures, allFuture);
                break;
            }
        }
        if (progress.isActive()) {
            progress.finish();
        }

        try {
            List<BakeResult> results = allFuture.get(5, TimeUnit.SECONDS);
            Map<String, BlockStateModelPart> resultMap = collectResults(results);
            long elapsed = (System.nanoTime() - plan.startTime) / 1_000_000;
            CatFrame.logger.info("[AsyncBake] {} round prepared: {} models in {}ms (unpublished)",
                    scope, resultMap.size(), elapsed);
            return new BakeRound(resultMap, true, elapsed, totalTasks);
        } catch (TimeoutException te) {
            CatFrame.logger.warn("[AsyncBake] {} result collection timed out; discarding round", scope);
            cancelAll(futures, allFuture);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            CatFrame.logger.warn("[AsyncBake] {} barrier interrupted; discarding round", scope);
            cancelAll(futures, allFuture);
        } catch (ExecutionException ee) {
            CatFrame.logger.error("[AsyncBake] {} barrier failed: {}", scope, ee.getMessage(), ee);
        }
        return new BakeRound(Collections.<String, BlockStateModelPart>emptyMap(), false,
                (System.nanoTime() - plan.startTime) / 1_000_000, totalTasks);
    }

    private static void cancelAll(List<ListenableFuture<BakeResult>> futures,
                                  ListenableFuture<List<BakeResult>> allFuture) {
        for (ListenableFuture<?> future : futures) {
            future.cancel(true);
        }
        allFuture.cancel(true);
    }

    /**
     * Planning result of one pre-bake round: the expanded rotation tasks and the planning
     * timestamp (elapsed-time basis for the completion log).
     */
    private static final class Plan {
        final List<BakeTask> tasks;
        final long startTime;

        Plan(List<BakeTask> tasks, long startTime) {
            this.tasks = tasks;
            this.startTime = startTime;
        }
    }

    /**
     * Collect every model path, topologically sort them and expand each into the common
     * rotation combinations. Used by the blocking barrier.
     *
     * @return the planned tasks, or {@code null} when there is nothing to bake
     */
    @Nullable
    private static Plan plan(@Nullable Map<String, IIcon> iconMap, BakeScope scope) {
        // Blockstate variants may request any common Y rotation; item models never rotate.
        Set<String> blockPaths = new LinkedHashSet<>();
        Set<String> itemPaths = new LinkedHashSet<>();
        if (scope == BakeScope.BLOCKS || scope == BakeScope.ALL) {
            blockPaths.addAll(collectBlockModelPaths());
        }
        if (scope == BakeScope.ITEMS || scope == BakeScope.ALL) {
            itemPaths.addAll(collectItemModelPaths());
        }
        if (blockPaths.isEmpty() && itemPaths.isEmpty()) {
            CatFrame.logger.info("[AsyncBake] no models to bake, skip");
            return null;
        }

        List<BakeTask> tasks = new ArrayList<>();
        if (!blockPaths.isEmpty()) {
            tasks.addAll(generateTasks(ModelResolver.topologicalSort(blockPaths), iconMap, true));
        }
        if (!itemPaths.isEmpty()) {
            tasks.addAll(generateTasks(ModelResolver.topologicalSort(itemPaths), iconMap, false));
        }

        CatFrame.logger.info("[AsyncBake] dispatching {} {} bake tasks for {} block / {} item models",
                tasks.size(), scope, blockPaths.size(), itemPaths.size());

        return new Plan(tasks, System.nanoTime());
    }

    /**
     * Submit every bake task to the shared pool as a {@link ListenableFuture}.
     * <p>
     * {@link BakingCore#bake} is a pure function, so the tasks are safe to run concurrently.
     *
     * @param tasks      planned bake tasks (topological order)
     * @param onTaskDone invoked with the model path once a task settles (success or failure),
     *                   used by the barrier to feed its progress reporter
     * @return the per-task futures, index-aligned with {@code tasks}
     */
    private static List<ListenableFuture<BakeResult>> submitTasks(List<BakeTask> tasks,
                                                                  final Consumer<String> onTaskDone) {
        List<ListenableFuture<BakeResult>> futures = new ArrayList<>(tasks.size());
        for (final BakeTask task : tasks) {
            ListenableFuture<BakeResult> f = RenderExecutors.get().submit(new Callable<BakeResult>() {
                @Override
                public BakeResult call() {
                    String cacheKey = BakedModelCache.buildKey(task.modelPath, task.rotX, task.rotY, task.rotZ);
                    BlockStateModelPart part;
                    try {
                        part = BakingCore.bake(task.modelPath, task.rotX, task.rotY, task.rotZ, task.iconMap);
                    } catch (Throwable t) {
                        // [FIX] Per-task isolation: a single model throwing must not fail the
                        //     fail-fast aggregate and discard the whole round (item models would
                        //     vanish). A failed model yields a null part; the render path lazily retries it.
                        CatFrame.logger.error("[AsyncBake] bake task failed for '{}' @{}@{}@{}: {}",
                                task.modelPath, task.rotX, task.rotY, task.rotZ, t.toString());
                        part = null;
                    }
                    return new BakeResult(cacheKey, part);
                }
            });
            // Completion callback (either outcome) → push into the reporter queue
            Futures.addCallback(f, new FutureCallback<BakeResult>() {
                @Override
                public void onSuccess(BakeResult r) {
                    onTaskDone.accept(task.modelPath);
                }

                @Override
                public void onFailure(Throwable t) {
                    onTaskDone.accept(task.modelPath);
                }
            });
            futures.add(f);
        }
        return futures;
    }

    /** Converts completed task results into an unpublished map. */
    private static Map<String, BlockStateModelPart> collectResults(List<BakeResult> results) {
        Map<String, BlockStateModelPart> resultMap = new HashMap<>();
        for (BakeResult r : results) {
            if (r != null && r.part != null) {
                resultMap.put(r.cacheKey, r.part);
            }
        }
        return resultMap;
    }

    // ==================== Internal: task collection and generation ====================

    /**
     * Collects block model paths (from blockstates + model_mappings.blocks).
     * All paths carry a namespace prefix (e.g. "minecraft:block/stone").
     */
    private static Set<String> collectBlockModelPaths() {
        Set<String> paths = new LinkedHashSet<>();

        // Collect from blockstates (namespace is the outer key)
        for (Map.Entry<String, Map<String, BlockstateJson>> nsEntry : ModelManagerDataLoader.loadedBlockstates.entrySet()) {
            String namespace = nsEntry.getKey();
            for (BlockstateJson bs : nsEntry.getValue().values()) {
                collectPathsFromBlockstate(bs, paths, namespace);
            }
        }

        // Collect from model_mappings.blocks (skip state_mapping mode: values are blockstate
        // names, their models are already covered by the loadedBlockstates branch above)
        for (Map.Entry<String, VanillaModelManager.ModelMappings> entry : ModelManagerDataLoader.loadedMappings.entrySet()) {
            String namespace = entry.getKey();
            VanillaModelManager.ModelMappings mappings = entry.getValue();
            if (mappings.state_mapping) continue;
            if (mappings.blocks != null) {
                for (String path : mappings.blocks.values()) {
                    paths.add(ensureNamespace(path, namespace));
                }
            }
        }

        return paths;
    }

    /**
     * Collects item model paths (from loadedItemStates + interfaceItemStates + model_mappings.items).
     * All paths carry a namespace prefix.
     */
    private static Set<String> collectItemModelPaths() {
        Set<String> paths = new LinkedHashSet<>();

        // Collect from model_mappings.items (skip state_mapping mode: values are ItemState
        // names, their models are already covered by the loadedItemStates branch below)
        for (Map.Entry<String, VanillaModelManager.ModelMappings> entry : ModelManagerDataLoader.loadedMappings.entrySet()) {
            String namespace = entry.getKey();
            VanillaModelManager.ModelMappings mappings = entry.getValue();
            if (mappings.state_mapping) continue;
            if (mappings.items != null) {
                for (String path : mappings.items.values()) {
                    paths.add(ensureNamespace(path, namespace));
                }
            }
        }

        // Collect all model paths referenced by the ItemState decision trees
        for (Map.Entry<String, Map<String, ItemStateNode>> nsEntry : ModelManagerDataLoader.loadedItemStates.entrySet()) {
            String namespace = nsEntry.getKey();
            for (ItemStateNode root : nsEntry.getValue().values()) {
                Set<String> raw = new LinkedHashSet<>();
                root.collectModelPaths(raw);
                for (String path : raw) {
                    paths.add(ensureNamespace(path, namespace));
                }
            }
        }

        // Collect model paths that interface-delivered trees declare (IItemStateProvider.getDeclaredModelPaths)
        for (IItemStateProvider provider : ModelManagerDataLoader.interfaceItemStates.values()) {
            paths.addAll(provider.getDeclaredModelPaths());
        }

        return paths;
    }

    /**
     * Ensures a model path carries a namespace prefix.
     * Paths already containing ":" are returned unchanged; otherwise the owning namespace is prepended.
     */
    private static String ensureNamespace(String path, String namespace) {
        if (path == null) return namespace + ":";
        return ResourceIds.qualify(path, namespace);
    }

    private static void collectPathsFromBlockstate(BlockstateJson bs, Set<String> paths, String namespace) {
        BlockstateUnbaked.resolveDependencies(bs, modelPath -> paths.add(ensureNamespace(modelPath, namespace)));
    }

    /**
     * Generates bake tasks. Block models get the common blockstate Y rotations; item models are
     * only ever addressed with an identity rotation and therefore get one task each.
     */
    private static List<BakeTask> generateTasks(List<String> sortedPaths,
                                                @Nullable Map<String, IIcon> iconMap,
                                                boolean blockRotations) {
        List<BakeTask> tasks = new ArrayList<>();
        float[] rotations = {0, 90, 180, 270};

        for (String path : sortedPaths) {
            tasks.add(new BakeTask(path, 0, 0, 0, iconMap));
            if (!blockRotations) continue;
            for (float rotY : rotations) {
                if (rotY != 0) {
                    tasks.add(new BakeTask(path, 0, rotY, 0, iconMap));
                }
            }
        }
        return tasks;
    }
}
