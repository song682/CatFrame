package decok.dfcdvadstf.catframe.resources.atlas;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.resources.atlas.source.SpriteRef;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.TextureStitchEvent;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A vanilla {@link TextureMap} backed by an {@code atlases/<id>.json} definition.
 * <p>
 * The definition sources are expanded before each stitch and published as
 * {@link TextureAtlasSprite} entries. Vanilla remains responsible for layout,
 * mipmaps, UV assignment, GL upload, missing-image substitution and animation.
 * This class only adapts definition ids and transformed sources to the vanilla
 * sprite-loading contract; it does not implement a stitcher.
 * <p>
 * Non-square sources are deliberately kept out of the atlas: 1.7.10's stitcher gives them a
 * transposed slot ({@code Holder.rotate()}) but neither {@code TextureAtlasSprite.initSprite} nor
 * the GL upload consume that flag, so such a sprite writes past its own slot and the overflow is
 * overwritten by later uploads. An id that is never declared resolves to {@code null}, which sends
 * {@code GuiGraphicsExtractor} down its plain texture-bind path instead of an atlas UV window that
 * does not match the pixels behind it.
 */
@SideOnly(Side.CLIENT)
public final class DefinitionTextureMap extends TextureMap {

    /** Kept outside the vanilla block/item type range so registerIcons() collects nothing implicitly. */
    private static final int CUSTOM_TEXTURE_TYPE = Integer.MAX_VALUE;
    private static final String BASE_PATH = "textures/atlas/definition";

    private final String atlasId;
    private final Set<String> declaredSprites = new LinkedHashSet<>();
    private volatile boolean ready;

    public DefinitionTextureMap(String atlasId) {
        super(CUSTOM_TEXTURE_TYPE, BASE_PATH);
        this.atlasId = atlasId;
    }

    public String getAtlasId() {
        return this.atlasId;
    }

    public boolean isReady() {
        return this.ready;
    }

    /** Invalidates lookups after a failed resource reload. */
    public void markFailed() {
        this.ready = false;
    }

    /** Returns a declared sprite, including the native missing image when its source failed to load. */
    public TextureAtlasSprite findDeclaredSprite(String spriteId) {
        return this.ready && this.declaredSprites.contains(spriteId)
                ? getAtlasSprite(spriteId) : null;
    }

    @SubscribeEvent
    public void onTextureStitchPre(TextureStitchEvent.Pre event) {
        if (event.map != this) {
            return;
        }
        this.ready = false;
        this.declaredSprites.clear();
        List<SpriteRef> refs = AtlasDefinitionLoader.collectRefs(this.atlasId);
        int loaded = 0;
        int missing = 0;
        int nonSquare = 0;
        for (SpriteRef ref : refs) {
            String spriteId = ref.spriteId().toString();
            TextureAtlasSprite sprite = DefinitionSpriteLoader.load(ref);
            if (sprite == null) {
                // Keep the declaration so lookups resolve to the native missing image.
                this.declaredSprites.add(spriteId);
                missing++;
                continue;
            }
            if (sprite.getIconWidth() != sprite.getIconHeight()) {
                // Undeclared on purpose: the id then resolves to null and the UI draws the texture
                // through the plain bind path, which is immune to the 1.7.10 rotation defect.
                nonSquare++;
                continue;
            }
            this.declaredSprites.add(spriteId);
            setTextureEntry(spriteId, sprite);
            loaded++;
        }
        CatFrame.logger.info("[DefinitionTextureMap] '{}' prepared {} sprites ({} missing, {} non-square kept off the atlas)",
                this.atlasId, loaded, missing, nonSquare);
    }

    @SubscribeEvent
    public void onTextureStitchPost(TextureStitchEvent.Post event) {
        if (event.map == this) {
            this.ready = true;
            CatFrame.logger.info("[DefinitionTextureMap] '{}' published {} declarations",
                    this.atlasId, this.declaredSprites.size());
        }
    }

    /**
     * A preloaded sprite. Returning false from load() tells the vanilla stitch
     * loop to add the prepared frames to the stitcher instead of reading BASE_PATH.
     */
    static final class DefinitionAtlasSprite extends TextureAtlasSprite {

        DefinitionAtlasSprite(String iconName) {
            super(iconName);
        }

        @Override
        public boolean hasCustomLoader(IResourceManager manager, ResourceLocation location) {
            return true;
        }

        @Override
        public boolean load(IResourceManager manager, ResourceLocation location) {
            return false;
        }
    }
}
