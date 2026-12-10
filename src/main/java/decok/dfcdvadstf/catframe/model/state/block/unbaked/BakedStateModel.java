package decok.dfcdvadstf.catframe.model.state.block.unbaked;

import decok.dfcdvadstf.catframe.model.ParticleIconResolver;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import javax.annotation.Nullable;

/**
 * A baked model whose geometry is already fixed by the root that produced it.
 * <p>
 * The roots memoise one instance per resolved state, so the model carries the part instead of
 * re-resolving the blockstate on every {@code collectParts} call. Particle material is derived
 * from that same part (26.1.2 {@code BlockStateModel#particleMaterial} on a merged model), which
 * keeps the icon consistent with the geometry without a second selection pass.
 */
final class BakedStateModel implements BlockStateModel {

    private final BlockStateModelPart part;
    private final boolean fullModel;

    /**
     * @param part      the resolved geometry (never null)
     * @param fullModel true when the part replaces the whole block render, false for an overlay
     *                  / merged layer
     */
    BakedStateModel(BlockStateModelPart part, boolean fullModel) {
        this.part = part;
        this.fullModel = fullModel;
    }

    @Override
    public BlockStateModelPart collectParts(IBlockAccess world, int x, int y, int z, int metadata) {
        return part;
    }

    @Override
    public boolean isFullModel() {
        return fullModel;
    }

    @Override
    @Nullable
    public IIcon particleIcon(int metadata) {
        return ParticleIconResolver.fromPart(part);
    }
}
