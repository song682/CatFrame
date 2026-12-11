package decok.dfcdvadstf.catframe.mixin.middle.render;

import net.minecraft.client.renderer.texture.TextureMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes vanilla's first-atlas-pass flag so model baking can skip the startup pass that
 * deliberately registers icons without uploading any textures.
 */
@Mixin(TextureMap.class)
public interface MixinTextureMapAccessor {

    @Accessor(value = "skipFirst", remap = false)
    boolean getSkipFirst();
}
