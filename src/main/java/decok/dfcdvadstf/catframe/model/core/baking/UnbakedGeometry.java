package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.model.core.TextureSlots;

import java.util.Collections;
import java.util.List;

/**
 * Unbaked geometry contract. Port of {@code UnbakedGeometry} in 26.1.2.
 * <p>
 * Geometry owns element traversal and quad construction. Model-level data such as particle
 * textures, display transforms and default lighting is applied by {@link ModelBaker} afterwards.
 * <p>
 * The 1.7.10 backend returns a flat quad list; directional grouping remains part of
 * {@code BlockStateModelPart} assembly in {@link ModelBaker}.
 */
@FunctionalInterface
public interface UnbakedGeometry {

    UnbakedGeometry EMPTY = (textures, context, state, name) -> Collections.emptyList();

    List<JsonModelBake.BakedQuad> bake(TextureSlots textures, BakingContext context,
                                       ModelState state, String name);
}
