package decok.dfcdvadstf.catframe.model;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.IMetadataBlockstateRedirect;
import decok.dfcdvadstf.catframe.model.state.block.ResidentStateModel;
import decok.dfcdvadstf.catframe.model.state.unbaked.BlockstateUnbaked;
import net.minecraft.block.Block;

import javax.annotation.Nullable;
import java.util.*;

/**
 * {@link Models} registered block model spec (data holder).
 * <p>
 * Collected during preInit by {@link Models} chainable API, materialized at runtime
 * ({@code registerAllModels}, after blockstate JSON loaded) via
 * {@link #buildBlockModel(BlockstateJson)}
 * into {@link ResidentStateModel}.
 * <p>
 * This solves the "blockstate not yet async-loaded during preInit" timing issue:
 * spec only records declarative intent; actual materialization needing bs is deferred
 * to bake registration phase.
 */
@SideOnly(Side.CLIENT)
public final class ModelSpec {

    public final Block block;
    @Nullable
    public BlockStateDefinition<?> def;
    @Nullable
    public IMetadataBlockstateRedirect redirect;
    @Nullable
    public String redirectNamespace;
    public boolean connectionMultipart = false;
    public boolean fullModel = true;

    public ModelSpec(Block block) {
        this.block = block;
    }

    // ==================== Materialization ====================

    /**
     * Materialize into resident block model using loaded blockstate JSON.
     *
     * @param bs block's blockstate JSON (nullable in redirect mode, resolved at runtime by meta)
     * @return resident block model
     */
    public ResidentStateModel buildBlockModel(@Nullable BlockstateJson bs) {
        ResidentStateModel.Builder b = ResidentStateModel.builder(block);
        if (bs != null) {
            b.blockstate(bs);
            // The unbaked root holds the same JSON instance, so the validator's in-place repairs
            // (invalid key → builtin/missing) stay visible to both lanes.
            b.unbaked(BlockstateUnbaked.from(bs, def));
        }
        if (def != null) b.stateDefinition(def);
        if (redirect != null) b.redirect(redirect, redirectNamespace);
        if (connectionMultipart) {
            b.connectionMultipart();
        } else {
            b.fullModel(fullModel);
        }
        return b.build();
    }
}
