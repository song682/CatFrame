package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.model.core.ModelJson;
import decok.dfcdvadstf.catframe.model.core.TextureSlots;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;

/**
 * Unbaked model definition. Port of the {@code UnbakedModel} contract in 26.1.2.
 * <p>
 * An unbaked model only describes model-level data: lighting, ambient occlusion, display transforms,
 * texture slots, parent and geometry. It deliberately does not know how geometry is baked into
 * renderable quads; that responsibility belongs to {@link UnbakedGeometry} and {@link ModelBaker}.
 */
public interface UnbakedModel {

    String PARTICLE_TEXTURE_REFERENCE = "particle";

    @Nullable
    default Boolean ambientOcclusion() {
        return null;
    }

    @Nullable
    default GuiLight guiLight() {
        return null;
    }

    @Nullable
    default Map<String, ModelJson.DisplayTransform> transforms() {
        return null;
    }

    default TextureSlots.Data textureSlots() {
        return TextureSlots.Data.EMPTY;
    }

    @Nullable
    default UnbakedGeometry geometry() {
        return null;
    }

    @Nullable
    default String parent() {
        return null;
    }

    /**
     * Texture variable names flagged {@code force_translucent}; every element face referencing
     * one of them is baked as translucent.
     * <p>
     * A CatFrame extension (26.1.2 has no equivalent) and it is inheritance-friendly: the set is
     * chain-expanded by ModelResolver, so a model that only declares the flag on a parent still
     * reports it.
     *
     * @return the flagged texture variable names, may be null or empty when none are declared
     */
    @Nullable
    default Set<String> forceTranslucentTextureVars() {
        return null;
    }

    enum GuiLight {
        FRONT("front"),
        SIDE("side");

        private final String name;

        GuiLight(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }

        public static GuiLight getByName(String name) {
            for (GuiLight target : values()) {
                if (target.name.equals(name)) {
                    return target;
                }
            }
            throw new IllegalArgumentException("Invalid gui light: " + name);
        }

        public boolean lightLikeBlock() {
            return this == SIDE;
        }
    }
}
