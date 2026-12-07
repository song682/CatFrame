package decok.dfcdvadstf.catframe.ui;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.resources.atlas.DefinitionTextureMap;
import decok.dfcdvadstf.catframe.resources.atlas.TextureMapRegistry;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;

/**
 * UI access facade for the definition-backed vanilla GUI texture map.
 * <p>
 * {@code TextureMapRegistry} reloads the map at the vanilla block-atlas stitch
 * boundary. The native map performs sprite loading, layout, mipmaps, GL upload,
 * missing-image substitution and animation ticking. This class only publishes
 * readiness and resolves UI texture paths to vanilla atlas sprites.
 * <p>
 * {@link GuiTextureStitchEvent.Pre} invalidates lookups before reload and
 * {@link GuiTextureStitchEvent.Post} runs after the final vanilla atlas stitch.
 */
@SideOnly(Side.CLIENT)
public final class UiTextureAtlasManager {

    /** UI atlas id ({@code assets/catframe/atlases/gui.json} → {@code catframe:gui}). */
    public static final String ATLAS_ID = "catframe:gui";
    /** UI atlas GL texture registration location (TextureManager key, used by render layer bindTexture). */
    public static final ResourceLocation ATLAS_LOCATION = new ResourceLocation("catframe", "atlas/gui");

    private static volatile boolean published;

    /** Registered to event bus on instantiation (GuiTextureStitchEvent subscriber); static lookup entry directly usable. */
    public UiTextureAtlasManager() {
    }

    @SubscribeEvent
    public void onPre(GuiTextureStitchEvent.Pre event) {
        published = false;
        DefinitionTextureMap map = getMap();
        if (map != null) {
            map.markFailed();
        }
    }

    @SubscribeEvent
    public void onPost(GuiTextureStitchEvent.Post event) {
        published = true;
        DefinitionTextureMap map = getMap();
        CatFrame.logger.info("[UiAtlas] '{}' published: ready={} | location={}",
                ATLAS_ID, map != null && map.isReady(), ATLAS_LOCATION);
    }

    @Nullable
    private static DefinitionTextureMap getMap() {
        return TextureMapRegistry.findByAtlasId(ATLAS_ID);
    }

    /** Post publish complete (lookup ready). */
    public static boolean isReady() {
        DefinitionTextureMap map = getMap();
        return published && map != null && map.isReady();
    }

    /**
     * Look up a declared UI sprite by publish key (e.g. {@code catframe:gui/sprites/widgets/button}).
     * Returns the native missing image for a declared source that failed to load, or null
     * when the atlas is not ready or the id was never declared.
     */
    @Nullable
    public static TextureAtlasSprite findSprite(String texturePath) {
        DefinitionTextureMap map = getMap();
        return isReady() && map != null ? map.findDeclaredSprite(texturePath) : null;
    }

    /** UI atlas built-in missing sprite (purple-black checkerboard fallback; non-null after stitch). */
    @Nullable
    public static TextureAtlasSprite getMissingSprite() {
        DefinitionTextureMap map = getMap();
        return map != null && map.isReady() ? map.getAtlasSprite("missingno") : null;
    }

    /** UI atlas GL texture registration location (render layer bindTexture). */
    public static ResourceLocation getAtlasLocation() {
        return ATLAS_LOCATION;
    }

    /**
     * Texture path → publish key: {@code <ns>:textures/gui/<path>.png} → {@code <ns>:gui/<path>}
     * (inverse of DirectorySource's sprite id generation). Paths without {@code textures/} prefix
     * or not ending in {@code .png} are returned as-is (caller handles fallback).
     */
    public static String toSpritePath(ResourceLocation texture) {
        if (texture == null) {
            return null;
        }
        String path = texture.getResourcePath();
        if (path.startsWith("textures/") && path.endsWith(".png")) {
            return texture.getResourceDomain() + ":" + path.substring("textures/".length(), path.length() - 4);
        }
        return texture.toString();
    }

    /**
     * Atlas lookup: texture path → UI sprite.
     * Returns null for textures not declared by the GUI atlas so vanilla and third-party
     * GUI textures stay on their original bind path.
     */
    @Nullable
    public static TextureAtlasSprite resolve(ResourceLocation texture) {
        if (!isReady() || texture == null) {
            return null;
        }
        return findSprite(toSpritePath(texture));
    }
}
