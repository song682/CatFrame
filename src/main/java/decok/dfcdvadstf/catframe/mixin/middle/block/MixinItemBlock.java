package decok.dfcdvadstf.catframe.mixin.middle.block;

import decok.dfcdvadstf.catframe.model.state.block.BlockPlacementResolvers;
import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Routes ItemBlock placement through the common-side placement write-back registry.
 * <p>
 * The single redirect wraps the {@code Block.onBlockPlaced} call inside {@code ItemBlock.onItemUse}.
 * Targeting the call rather than the base method covers vanilla subclasses that override
 * {@code onBlockPlaced} without calling {@code super} (logs, stairs, slabs). Vanilla still runs
 * first; its result is then resolved by {@link BlockPlacementResolvers}, which returns it unchanged
 * for every unregistered block.
 */
@Mixin(ItemBlock.class)
public abstract class MixinItemBlock {

    @Redirect(method = "onItemUse", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/Block;onBlockPlaced(Lnet/minecraft/world/World;IIIIFFFI)I"))
    private int catframe$resolvePlacementMeta(Block block, World world, int x, int y, int z, int side,
                                              float hitX, float hitY, float hitZ, int meta) {
        int vanillaMeta = block.onBlockPlaced(world, x, y, z, side, hitX, hitY, hitZ, meta);
        return BlockPlacementResolvers.resolveMeta(block, world, x, y, z, side,
                hitX, hitY, hitZ, vanillaMeta);
    }
}
