package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.model.core.ModelJson;
import decok.dfcdvadstf.catframe.model.core.TextureSlots;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;

/**
 * Adapts {@link ModelJson} to the 26.1.2-style {@link UnbakedModel} contract.
 * <p>
 * The adapter only exposes model-level metadata and a geometry factory. All quad construction
 * lives in {@link ModelJsonUnbakedGeometry}, while final assembly is handled by {@link ModelBaker}.
 */
public final class ModelJsonUnbakedAdapter implements UnbakedModel {

    private final ModelJson json;

    public ModelJsonUnbakedAdapter(ModelJson json) {
        this.json = json;
    }

    @Override
    public Boolean ambientOcclusion() {
        return json.ambientocclusion;
    }

    @Nullable
    @Override
    public GuiLight guiLight() {
        return json.guiLight == null ? null : GuiLight.getByName(json.guiLight);
    }

    @Nullable
    @Override
    public Map<String, ModelJson.DisplayTransform> transforms() {
        return json.display;
    }

    @Override
    public TextureSlots.Data textureSlots() {
        return json.textures == null ? TextureSlots.Data.EMPTY : new TextureSlots.Data(json.textures);
    }

    @Override
    public UnbakedGeometry geometry() {
        return new ModelJsonUnbakedGeometry(json, forceTranslucentTextureVars());
    }

    @Nullable
    @Override
    public String parent() {
        return json.parent;
    }

    @Nullable
    @Override
    public Set<String> forceTranslucentTextureVars() {
        return json.textureForceTranslucent == null ? null : json.textureForceTranslucent.keySet();
    }
}
