package decok.dfcdvadstf.catframe.adapter.vanilla;

import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.adapter.forge.language.LanguageRegister;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;

/**
 * Reloads CatFrame's JSON language translations whenever Minecraft's
 * resource manager reloads (initial startup, language switch, resource
 * pack changes). Reads JSON lang files via {@link IResourceManager} so
 * resource pack overrides are picked up automatically.
 * <p>
 * Registration is deferred via a one-shot client tick because the
 * resource manager is not available during mod init.
 */
public class LanguageReloadListener implements IResourceManagerReloadListener {

    @Override
    public void onResourceManagerReload(IResourceManager manager) {
        CatFrame.logger.debug("LanguageReloadListener: resource manager reloaded");
        LanguageRegister.reloadFromResourceManager(manager);
    }

    /**
     * Registers this listener with Minecraft's resource manager.
     * Safe to call from mod init — if the resource manager isn't ready yet,
     * registration is deferred via a one-shot client tick event; both branches are
     * implemented once in {@link ReloadListenerRegistrar}.
     */
    public static void register() {
        ReloadListenerRegistrar.register(new LanguageReloadListener(), "LanguageReloadListener");
    }
}
