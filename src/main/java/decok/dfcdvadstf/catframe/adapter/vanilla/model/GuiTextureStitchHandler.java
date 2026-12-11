package decok.dfcdvadstf.catframe.adapter.vanilla.model;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.mixin.middle.render.MixinTextureMapAccessor;
import decok.dfcdvadstf.catframe.resources.atlas.TextureMapRegistry;
import decok.dfcdvadstf.catframe.ui.GuiTextureStitchEvent;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.common.MinecraftForge;

/**
 * Bridges vanilla texture stitch boundaries to definition-backed custom maps.
 * <p>
 * On the blocks Pre boundary, GUI lookups are invalidated and every registered
 * custom {@code TextureMap} is reloaded through {@code TextureManager}. Each map
 * then receives its own Forge Pre/Post events while the vanilla stitcher runs.
 * The GUI Post notification waits for the items atlas, preserving the existing
 * guarantee that all vanilla textures are loaded before UI publication.
 */
@SideOnly(Side.CLIENT)
public class GuiTextureStitchHandler {

    @SubscribeEvent
    public void onTextureStitchPre(TextureStitchEvent.Pre event) {
        if (((MixinTextureMapAccessor) event.map).getSkipFirst() || event.map.getTextureType() != 0) {
            return;
        }
        MinecraftForge.EVENT_BUS.post(new GuiTextureStitchEvent.Pre());
        TextureMapRegistry.reloadAll();
    }

    @SubscribeEvent
    public void onTextureStitchPost(TextureStitchEvent.Post event) {
        if (((MixinTextureMapAccessor) event.map).getSkipFirst() || event.map.getTextureType() != 1) {
            return;
        }
        MinecraftForge.EVENT_BUS.post(new GuiTextureStitchEvent.Post());
    }
}
