package decok.dfcdvadstf.catframe.resources.atlas;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.CatFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registry for explicitly created definition-backed vanilla texture maps.
 * <p>
 * Registering a map does not load it. {@link #reloadAll()} runs at the vanilla
 * block-atlas stitch boundary so resource packs have already been selected.
 */
@SideOnly(Side.CLIENT)
public final class TextureMapRegistry {

    private static final Map<String, DefinitionTextureMap> BY_ATLAS_ID = new LinkedHashMap<>();
    private static final Map<ResourceLocation, DefinitionTextureMap> BY_LOCATION = new LinkedHashMap<>();

    private TextureMapRegistry() {
    }

    public static synchronized DefinitionTextureMap register(ResourceLocation location, String atlasId) {
        DefinitionTextureMap byLocation = BY_LOCATION.get(location);
        if (byLocation != null) {
            if (!byLocation.getAtlasId().equals(atlasId)) {
                throw new IllegalArgumentException("Texture location " + location + " already registered for "
                        + byLocation.getAtlasId());
            }
            return byLocation;
        }
        DefinitionTextureMap byId = BY_ATLAS_ID.get(atlasId);
        if (byId != null) {
            throw new IllegalArgumentException("Atlas id " + atlasId + " already registered at " + byId);
        }
        DefinitionTextureMap map = new DefinitionTextureMap(atlasId);
        BY_ATLAS_ID.put(atlasId, map);
        BY_LOCATION.put(location, map);
        MinecraftForge.EVENT_BUS.register(map);
        return map;
    }

    public static DefinitionTextureMap findByAtlasId(String atlasId) {
        return BY_ATLAS_ID.get(atlasId);
    }

    public static DefinitionTextureMap findByLocation(ResourceLocation location) {
        return BY_LOCATION.get(location);
    }

    /** Reloads every registered map through the vanilla TextureManager lifecycle. */
    public static void reloadAll() {
        TextureManager manager = Minecraft.getMinecraft().getTextureManager();
        for (Map.Entry<ResourceLocation, DefinitionTextureMap> entry : BY_LOCATION.entrySet()) {
            try {
                manager.loadTexture(entry.getKey(), entry.getValue());
            } catch (RuntimeException e) {
                entry.getValue().markFailed();
                CatFrame.logger.warn("[TextureMapRegistry] failed to reload '{}'", entry.getValue().getAtlasId(), e);
            }
        }
    }
}
