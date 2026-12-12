package decok.dfcdvadstf.catframe.adapter.vanilla;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import net.minecraftforge.client.event.GuiScreenEvent.DrawScreenEvent;

/**
 * <p>
 * Frame-start driver for {@link GuiGraphicsExtractor} (pure Forge). Uses Forge's
 * {@link DrawScreenEvent} to reset the deferred render state before each screen draw.
 * </p>
 * <p>
 * <b>Why switch to Forge events:</b> {@code GuiContainer} (inventory, chests, furnaces, creative, etc.)
 * <b>overrides {@code drawScreen} without calling {@code super}</b>,
 * so mixin injections on {@code GuiScreen.drawScreen} HEAD/RETURN never fired in container screens.
 * Forge's {@link DrawScreenEvent.Pre}/{@link DrawScreenEvent.Post} wrap
 * {@code currentScreen.drawScreen} and fire for <b>all</b> screens (including {@code GuiContainer}
 * subclasses), enabling a reliable frame lifecycle.
 * </p>
 * <p>
 * The end-of-frame pass itself lives in {@code ClientOverlayHandler} at {@code LOWEST} priority, so
 * that screen-context overlays collected after the screen content are rendered in the same pass.
 * </p>
 */
@SideOnly(Side.CLIENT)
public class ClientScreenGraphicsHandler {

    /**
     * Frame start: reset the deferred render state before the screen draws.
     * <p>Mirrors the original {@code MixinGuiScreen} {@code drawScreen} HEAD injection.</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onDrawScreenPre(DrawScreenEvent.Pre event) {
        GuiGraphicsExtractor.getInstance().resetForNewFrame();
    }
}
