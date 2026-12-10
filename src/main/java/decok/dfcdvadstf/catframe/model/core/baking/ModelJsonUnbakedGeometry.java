package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.model.ItemModelGenerator;
import decok.dfcdvadstf.catframe.model.core.ModelJson;
import decok.dfcdvadstf.catframe.model.core.TextureSlots;
import decok.dfcdvadstf.catframe.model.core.baking.JsonModelBake.BakedQuad;
import net.minecraft.util.IIcon;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Geometry implementation for resolved {@link ModelJson} cuboid models.
 * <p>
 * This is the CatFrame counterpart of 26.1.2's {@code UnbakedCuboidGeometry}. It owns element
 * baking, generated-item side faces and blockstate transforms; model-level metadata stays in
 * {@link ModelJsonUnbakedAdapter} and is applied by {@link ModelBaker}.
 */
public final class ModelJsonUnbakedGeometry implements UnbakedGeometry {

    private final ModelJson json;
    private final Set<String> forceTranslucentVars;

    public ModelJsonUnbakedGeometry(ModelJson json, @Nullable Set<String> forceTranslucentVars) {
        this.json = json;
        this.forceTranslucentVars = forceTranslucentVars;
    }

    @Override
    public List<BakedQuad> bake(TextureSlots textures, BakingContext context, ModelState state, String name) {
        int[] texSize = json.texture_size;
        Map<String, IIcon> iconMap = textures.toIconMap();
        List<ModelJson.Element> elements = json.elements;
        if (elements == null || elements.isEmpty()) {
            CatFrame.logger.warn("[ModelJsonUnbakedGeometry] bake: model '{}' has no elements", name);
            return new ArrayList<>();
        }

        List<BakedQuad> quads = new ArrayList<>();
        for (ModelJson.Element element : elements) {
            List<BakedQuad> elementQuads = JsonModelBake.bakeElement(
                    element, iconMap, texSize, forceTranslucentVars);
            if (elementQuads != null) {
                quads.addAll(elementQuads);
            }
        }

        if (json.builtinGenerated && !iconMap.isEmpty()) {
            int totalSideQuads = 0;
            for (Map.Entry<String, IIcon> texEntry : iconMap.entrySet()) {
                int layerTint = -1;
                String texKey = texEntry.getKey();
                if (texKey.startsWith("layer")) {
                    try {
                        layerTint = Integer.parseInt(texKey.substring(5));
                    } catch (NumberFormatException ignored) {
                    }
                }
                List<BakedQuad> sideQuads = ItemModelGenerator.bakeSideFaces(texEntry.getValue(), layerTint);
                if (sideQuads != null) {
                    quads.addAll(sideQuads);
                    totalSideQuads += sideQuads.size();
                }
            }
            if (totalSideQuads > 0) {
                CatFrame.logger.debug("[ModelJsonUnbakedGeometry] bake: generated {} side quads for '{}'",
                        totalSideQuads, name);
            }
        }

        if (state.rotationX() != 0.0F) {
            quads = JsonModelBake.applyXRotation(quads, state.rotationX());
        }
        if (state.rotationY() != 0.0F) {
            quads = JsonModelBake.applyYRotation(quads, state.rotationY());
        }
        if (state.rotationZ() != 0.0F) {
            quads = JsonModelBake.applyZRotation(quads, state.rotationZ());
        }
        if (state.uvlock() && state.hasRotation()) {
            quads = JsonModelBake.applyUvLock(quads);
        }

        CatFrame.logger.debug("[ModelJsonUnbakedGeometry] bake: '{}' | elements={} | quads={} | rotX={} rotY={} rotZ={}",
                name, elements.size(), quads.size(), state.rotationX(), state.rotationY(), state.rotationZ());
        return quads;
    }
}
