package decok.dfcdvadstf.catframe.adapter.vanilla;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import decok.dfcdvadstf.catframe.CatFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraftforge.common.MinecraftForge;

/**
 * Shared registration entry for {@link IResourceManagerReloadListener} implementations.
 * <p>
 * During mod pre-init Minecraft's resource manager does not exist yet, so a listener cannot be
 * attached directly. This helper attaches it immediately when the manager is already a
 * {@link IReloadableResourceManager} and otherwise installs a one-shot client-tick hook that
 * performs the attachment on the first tick end where the manager has become available.
 */
public final class ReloadListenerRegistrar {

    private ReloadListenerRegistrar() {}

    /**
     * Attaches the listener, deferring through a one-shot client tick when required.
     *
     * @param listener the listener instance to attach (created once, never reused across labels)
     * @param label    name used in the log lines, typically the listener's simple class name
     */
    public static void register(final IResourceManagerReloadListener listener, final String label) {
        if (attach(listener)) {
            CatFrame.logger.info("{}: registered with resource manager", label);
            return;
        }
        // Resource manager not ready yet - defer via one-shot client tick
        CatFrame.logger.debug("{}: resource manager not ready, deferring registration", label);
        MinecraftForge.EVENT_BUS.register(new Object() {
            @SubscribeEvent
            public void onClientTick(TickEvent.ClientTickEvent event) {
                if (event.phase == TickEvent.Phase.END && attach(listener)) {
                    CatFrame.logger.info("{}: registered (deferred)", label);
                    MinecraftForge.EVENT_BUS.unregister(this);
                }
            }
        });
    }

    /**
     * @return true when the listener was attached; false while the resource manager is still
     *         unavailable (the caller keeps waiting for the next tick)
     */
    private static boolean attach(IResourceManagerReloadListener listener) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !(mc.getResourceManager() instanceof IReloadableResourceManager)) {
            return false;
        }
        ((IReloadableResourceManager) mc.getResourceManager()).registerReloadListener(listener);
        return true;
    }
}
