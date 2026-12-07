package decok.dfcdvadstf.catframe.ui;

import cpw.mods.fml.common.eventhandler.Event;

/**
 * GUI atlas lifecycle notifications around the native {@code TextureMap} reload.
 * <p>
 * {@link Pre} is fired before registered definition-backed maps are reloaded;
 * {@link Post} is fired after the final vanilla atlas stitch. The native map owns
 * collection, stitching, upload and sprite publication, so there is no custom
 * stitch phase.
 */
public class GuiTextureStitchEvent extends Event {

    /** Lookup invalidation phase, fired before definition-backed texture maps reload. */
    public static class Pre extends GuiTextureStitchEvent {
    }

    /** Publish phase, fired after vanilla blocks/items stitching has completed. */
    public static class Post extends GuiTextureStitchEvent {
    }
}
