package decok.dfcdvadstf.catframe.ui.render;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenArea;
import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;
import decok.dfcdvadstf.catframe.ui.render.pip.PictureInPictureRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.GuiElementRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.ItemRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.TextRenderState;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * GUI Render State Collector — mirrors 26.1.2 {@code GuiRenderState}.
 *
 * <h3>Core Architecture</h3>
 * <p>Uses a <b>Strata + Node tree</b> layered structure to manage GUI element render order:</p>
 * <ul>
 *   <li><b>Stratum (layer)</b>: Frame-level render layers, iterated in addition order.
 *       Create new layer via {@link #nextStratum()} to separate background, content, foreground, etc.</li>
 *   <li><b>Node</b>: Each stratum contains a Node tree with {@code parent → up} pointers
 *       forming hierarchy. Child nodes render on top of parent nodes.</li>
 *   <li><b>Auto-layering</b>: {@link #findAppropriateNode} automatically decides which
 *       level of the Node tree a new element belongs to based on bounds intersection/
 *       containment. Contained elements automatically enter child nodes (render on top).</li>
 * </ul>
 *
 * <h3>Correspondence with 26.1.2</h3>
 * <table>
 *   <tr><th>26.1.2</th><th>CatFrame 1.7.10</th></tr>
 *   <tr><td>{@code GuiRenderState.strata}</td><td>{@code strata} (List&lt;Node&gt;)</td></tr>
 *   <tr><td>{@code GuiRenderState.current}</td><td>{@code current} (Node)</td></tr>
 *   <tr><td>{@code GuiItemRenderState}</td><td>{@link ItemRenderState}</td></tr>
 *   <tr><td>{@code GuiElementRenderState}</td><td>{@link GuiElementRenderState}</td></tr>
 *   <tr><td>{@code GuiTextRenderState}</td><td>{@link TextRenderState}</td></tr>
 *   <tr><td>{@code PictureInPictureRenderState}</td><td>{@link PictureInPictureRenderState}</td></tr>
 *   <tr><td>{@code forEachItem/Element/Text/PictureInPicture}</td>
 *       <td>{@link #forEachItem}/{@link #forEachElement}/{@link #forEachText}/{@link #forEachPictureInPicture}</td></tr>
 *   <tr><td>{@code nextStratum()}</td><td>{@link #nextStratum()}</td></tr>
 *   <tr><td>{@code blurBeforeThisStratum()}</td><td>{@link #blurBeforeThisStratum()}</td></tr>
 * </table>
 *
 * <h3>1.7.10 Adaptation</h3>
 * <p>26.1.2's GuiRenderState feeds a deferred GPU pipeline. The 1.7.10 port keeps the same
 * collection contract: states carry their full draw payload and are submitted by
 * {@link GuiRenderer} at the end of the frame.</p>
 */
public class GuiRenderState {

    /** All stratum root nodes (in addition order) */
    private final List<Node> strata = new ArrayList<>();

    /** Blur effect divider: content before this stratum renders before blur */
    private int firstStratumAfterBlur = Integer.MAX_VALUE;

    /** Current write node — new elements added here by default */
    private Node current;

    /** Previous element bounds — used for auto-layering decision */
    @Nullable
    private ScreenRectangle lastElementBounds;

    /** Item states rendered this frame — the item atlas sizes itself from this set. */
    private final Set<Object> itemModelIdentities = new HashSet<>();

    public GuiRenderState() {
        nextStratum();
    }

    // ==================== Stratum management ====================

    /**
     * Create a new render layer.
     * <p>
     * Mirrors 26.1.2 {@code GuiRenderState.nextStratum()}.
     * New layer renders after all existing layers (more front/top).
     */
    public void nextStratum() {
        current = new Node(null);
        strata.add(current);
    }

    /**
     * Mark blur effect divider before current layer.
     * <p>
     * Mirrors 26.1.2 {@code GuiRenderState.blurBeforeThisStratum()}.
     * Render divider for container background blur (frosted glass):
     * content before divider renders first, then blur, then content after.
     * <p>Can only be called once per frame.</p>
     *
     * @throws IllegalStateException if already called this frame
     */
    public void blurBeforeThisStratum() {
        if (firstStratumAfterBlur != Integer.MAX_VALUE) {
            throw new IllegalStateException("Can only blur once per frame");
        }
        firstStratumAfterBlur = strata.size() - 1;
    }

    // ==================== Node navigation ====================

    /**
     * Move up to current node's parent.
     * <p>
     * Mirrors 26.1.2 {@code GuiRenderState.up()}.
     * If current node has no parent, one is created automatically.
     * Effect: subsequent elements render on a higher layer.
     */
    public void up() {
        if (current.up == null) {
            current.up = new Node(current);
        }
        current = current.up;
    }

    // ==================== Element adding ====================

    /**
     * Add a GUI element render state (blit, rectangle fill, replayed text, wrapped PiP content).
     * <p>Mirrors 26.1.2 {@code GuiRenderState.addGuiElement(GuiElementRenderState)}.</p>
     *
     * @return true if successfully added (bounds non-null)
     */
    public boolean addElement(GuiElementRenderState elementState) {
        if (!findAppropriateNode(elementState)) return false;
        current.addElement(elementState);
        return true;
    }

    /**
     * Add an item render state.
     * <p>
     * Auto-layering: decides target node based on bounds intersection/containment.
     * Mirrors 26.1.2 {@code GuiRenderState.addItem(GuiItemRenderState)}.
     *
     * @return true if successfully added (bounds non-null)
     */
    public boolean addItem(ItemRenderState itemState) {
        if (!findAppropriateNode(itemState)) return false;
        // The atlas identity key is finalised together with the item atlas; until then the state
        // object itself is the (conservative, never-merging) key.
        itemModelIdentities.add(itemState);
        current.addItem(itemState);
        return true;
    }

    /**
     * Add a text render state.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.addText(GuiTextRenderState)}.</p>
     *
     * @return true if successfully added
     */
    public boolean addText(TextRenderState textState) {
        if (!findAppropriateNode(textState)) return false;
        current.addText(textState);
        return true;
    }

    /**
     * Add a picture-in-picture render state.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.addPicturesInPictureState(...)}.</p>
     *
     * @return true if successfully added
     */
    public boolean addPicturesInPictureState(PictureInPictureRenderState pipState) {
        if (!findAppropriateNode(pipState)) return false;
        current.addPicturesInPictureState(pipState);
        return true;
    }

    /**
     * Add element directly to current node (skip auto-layering).
     * <p>Mirrors 26.1.2 {@code GuiRenderState.addBlitToCurrentLayer()}.</p>
     */
    public void addElementToCurrentLayer(GuiElementRenderState elementState) {
        current.addElement(elementState);
    }

    /**
     * Removes and returns every picture-in-picture state matching {@code filter}, in node order.
     * <p>
     * Used by the early oversized-item drain: a state drawn ahead of the end-of-frame pass has to
     * leave the tree, otherwise the frame renderer would draw it a second time.
     * </p>
     *
     * @param filter predicate selecting the states to drain
     * @return the drained states, in traversal order
     */
    public List<PictureInPictureRenderState> drainPicturesInPicture(
            Predicate<PictureInPictureRenderState> filter) {
        List<PictureInPictureRenderState> drained = new ArrayList<>();
        traverse(node -> {
            if (node.picturesInPictureStates != null) {
                for (Iterator<PictureInPictureRenderState> it = node.picturesInPictureStates.iterator(); it.hasNext(); ) {
                    PictureInPictureRenderState state = it.next();
                    if (filter.test(state)) {
                        it.remove();
                        drained.add(state);
                    }
                }
            }
        }, TraverseRange.ALL);
        return drained;
    }

    // ==================== Auto-layering ====================

    /**
     * Find appropriate Node based on element bounds.
     * <p>
     * Mirrors 26.1.2 {@code GuiRenderState.findAppropriateNode(ScreenArea)}.
     * Layering logic:
     * <ol>
     *   <li>If previous element bounds fully contains new element bounds → {@link #up()} (enter child layer)</li>
     *   <li>Otherwise search down from stratum root for highest node intersecting new bounds,
     *       then {@link #up()} to its parent (above intersecting elements)</li>
     * </ol>
     *
     * @return true if element has valid bounds and node found
     */
    private boolean findAppropriateNode(ScreenArea area) {
        ScreenRectangle bounds = area.bounds();
        if (bounds == null) return false;

        if (lastElementBounds != null && lastElementBounds.encompasses(bounds)) {
            // New element fully contained by the previous element → enter the child layer
            up();
        } else {
            // Search from the stratum root for the highest node intersecting the new element's bounds
            navigateToAboveHighestIntersecting(bounds);
        }

        lastElementBounds = bounds;
        return true;
    }

    /**
     * Starting from current stratum's deepest node, search up for node intersecting new bounds.
     * <p>
     * Mirrors 26.1.2 {@code navigateToAboveHighestElementWithIntersectingBounds()}.
     * On finding intersecting node, {@link #up()} to its parent (ensures new element
     * renders above intersecting elements).
     */
    private void navigateToAboveHighestIntersecting(ScreenRectangle bounds) {
        // Start from the deepest node of the stratum
        Node node = strata.get(strata.size() - 1);
        while (node.up != null) {
            node = node.up;
        }

        boolean found = false;
        while (!found) {
            found = hasIntersection(bounds, node.elementStates)
                    || hasIntersection(bounds, node.itemStates)
                    || hasIntersection(bounds, node.textStates)
                    || hasIntersection(bounds, node.picturesInPictureStates);
            if (node.parent == null) break;
            if (!found) {
                node = node.parent;
            }
        }

        current = node;
        if (found) {
            up();
        }
    }

    /**
     * Check if any element in bounds list intersects given bounds.
     */
    private boolean hasIntersection(ScreenRectangle bounds,
                                    @Nullable List<? extends ScreenArea> states) {
        if (states != null) {
            for (ScreenArea area : states) {
                ScreenRectangle existing = area.bounds();
                if (existing != null && existing.intersects(bounds)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ==================== Traversal ====================

    /**
     * Iterate all element render states in Node tree order.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.forEachElement()}.</p>
     * <p>
     * The write node follows the visited node while the consumer runs, so states appended through
     * {@link #addElementToCurrentLayer(GuiElementRenderState)} land in the node being visited.
     */
    public void forEachElement(Consumer<GuiElementRenderState> consumer, TraverseRange range) {
        Node backup = current;
        traverse(node -> {
            if (node.elementStates != null) {
                current = node;
                for (GuiElementRenderState state : node.elementStates) {
                    consumer.accept(state);
                }
            }
        }, range);
        current = backup;
    }

    /**
     * Iterate all item render states in Node tree order.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.forEachItem()}.</p>
     */
    public void forEachItem(Consumer<ItemRenderState> consumer) {
        Node backup = current;
        traverse(node -> {
            if (node.itemStates != null) {
                current = node;
                for (ItemRenderState state : node.itemStates) {
                    consumer.accept(state);
                }
            }
        }, TraverseRange.ALL);
        current = backup;
    }

    /**
     * Iterate all text render states in Node tree order.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.forEachText()}.</p>
     */
    public void forEachText(Consumer<TextRenderState> consumer) {
        Node backup = current;
        traverse(node -> {
            if (node.textStates != null) {
                current = node;
                for (TextRenderState state : node.textStates) {
                    consumer.accept(state);
                }
            }
        }, TraverseRange.ALL);
        current = backup;
    }

    /**
     * Iterate all picture-in-picture render states in Node tree order.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.forEachPictureInPicture()}.</p>
     */
    public void forEachPictureInPicture(Consumer<PictureInPictureRenderState> consumer) {
        Node backup = current;
        traverse(node -> {
            if (node.picturesInPictureStates != null) {
                current = node;
                for (PictureInPictureRenderState state : node.picturesInPictureStates) {
                    consumer.accept(state);
                }
            }
        }, TraverseRange.ALL);
        current = backup;
    }

    /**
     * Sort element list of every node.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.sortElements()}.</p>
     */
    public void sortElements(Comparator<GuiElementRenderState> comparator) {
        traverse(node -> {
            if (node.elementStates != null) {
                node.elementStates.sort(comparator);
            }
        }, TraverseRange.ALL);
    }

    /**
     * Traverse Node tree in stratum order.
     * Each stratum starts at root, recursively visits child nodes.
     */
    private void traverse(Consumer<Node> consumer, TraverseRange range) {
        int start = 0;
        int end = strata.size();
        if (range == TraverseRange.BEFORE_BLUR) {
            end = Math.min(firstStratumAfterBlur, strata.size());
        } else if (range == TraverseRange.AFTER_BLUR) {
            start = firstStratumAfterBlur;
        }
        for (int i = start; i < end; i++) {
            traverseNode(strata.get(i), consumer);
        }
    }

    /** Recursively traverse Node and its children. */
    private void traverseNode(Node node, Consumer<Node> consumer) {
        consumer.accept(node);
        if (node.up != null) {
            traverseNode(node.up, consumer);
        }
    }

    // ==================== Queries ====================

    /** Gets all item states rendered this frame. */
    public Set<Object> getItemModelIdentities() {
        return itemModelIdentities;
    }

    /** Gets current write node. */
    public Node getCurrentNode() {
        return current;
    }

    /** True when nothing was collected this frame. */
    public boolean isEmpty() {
        for (Node node : strata) {
            if (node.hasStates()) {
                return false;
            }
        }
        return true;
    }

    // ==================== Frame lifecycle ====================

    /**
     * Reset all state at frame start.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.reset()}.</p>
     */
    public void reset() {
        itemModelIdentities.clear();
        strata.clear();
        firstStratumAfterBlur = Integer.MAX_VALUE;
        lastElementBounds = null;
        nextStratum();
    }

    // ==================== Traversal range ====================

    /**
     * Traversal range — distinguishes rendering before/after blur effect.
     * <p>Mirrors 26.1.2 {@code GuiRenderState.TraverseRange}.</p>
     */
    public enum TraverseRange {
        /** Traverse all strata */
        ALL,
        /** Traverse only strata before blur divider */
        BEFORE_BLUR,
        /** Traverse only strata after blur divider */
        AFTER_BLUR
    }

    // ==================== Node tree node ====================

    /**
     * Node tree node — each node holds multiple render state lists.
     * <p>
     * Mirrors 26.1.2 {@code GuiRenderState.Node}.
     * <ul>
     *   <li>{@code parent}: parent node (points down to lower layer)</li>
     *   <li>{@code up}: child node (points up to higher layer)</li>
     *   <li>Traversal order: parent → up (bottom layer first, then top)</li>
     * </ul>
     */
    public static class Node {
        @Nullable
        public final Node parent;
        @Nullable
        public Node up;

        @Nullable
        public List<GuiElementRenderState> elementStates;
        @Nullable
        public List<ItemRenderState> itemStates;
        @Nullable
        public List<TextRenderState> textStates;
        @Nullable
        public List<PictureInPictureRenderState> picturesInPictureStates;

        public Node(@Nullable Node parent) {
            this.parent = parent;
        }

        public void addItem(ItemRenderState state) {
            if (itemStates == null) itemStates = new ArrayList<>();
            itemStates.add(state);
        }

        public void addElement(GuiElementRenderState state) {
            if (elementStates == null) elementStates = new ArrayList<>();
            elementStates.add(state);
        }

        public void addText(TextRenderState state) {
            if (textStates == null) textStates = new ArrayList<>();
            textStates.add(state);
        }

        public void addPicturesInPictureState(PictureInPictureRenderState state) {
            if (picturesInPictureStates == null) picturesInPictureStates = new ArrayList<>();
            picturesInPictureStates.add(state);
        }

        boolean hasStates() {
            return elementStates != null || itemStates != null
                    || textStates != null || picturesInPictureStates != null;
        }
    }
}
