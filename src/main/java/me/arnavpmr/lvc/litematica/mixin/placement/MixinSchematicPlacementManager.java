package me.arnavpmr.lvc.litematica.mixin.placement;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacementManager;
import fi.dy.masa.malilib.util.InfoUtils;
import me.arnavpmr.lvc.litematica.integration.placement.LvcPlacementLockGuard;
import me.arnavpmr.lvc.litematica.overlay.LvcSubRegionStructuralDiffRegistry;

/** Moves projects as a whole, and keeps retired-only structural chunks in Litematica's normal load lifecycle. */
@Mixin(SchematicPlacementManager.class)
abstract class MixinSchematicPlacementManager
{
    // With a sub-region selected Litematica would move only that sub-region, which a project cannot store.
    @Inject(method = "nudgePositionOfCurrentSelection", at = @At("HEAD"), cancellable = true)
    private void gitmatica$nudgeWholeProject(Direction direction, int amount, CallbackInfo callbackInfo)
    {
        SchematicPlacement placement = ((SchematicPlacementManager) (Object) this).getSelectedSchematicPlacement();

        if (placement != null && LvcPlacementLockGuard.lockableProject(placement) != null)
        {
            placement.setOrigin(placement.getOrigin().relative(direction, amount), InfoUtils.INFO_MESSAGE_CONSUMER);
            callbackInfo.cancel();
        }
    }

    @Inject(method = "setPositionOfCurrentSelectionTo", at = @At("HEAD"), cancellable = true)
    private void gitmatica$moveWholeProject(BlockPos position, Minecraft minecraft, CallbackInfo callbackInfo)
    {
        SchematicPlacement placement = ((SchematicPlacementManager) (Object) this).getSelectedSchematicPlacement();

        if (placement != null && LvcPlacementLockGuard.lockableProject(placement) != null)
        {
            placement.setOrigin(position, InfoUtils.INFO_MESSAGE_CONSUMER);
            callbackInfo.cancel();
        }
    }

    @Inject(method = "onClientChunkLoad", at = @At("TAIL"))
    private void gitmatica$loadRetiredStructuralChunk(
            int chunkX,
            int chunkZ,
            CallbackInfo callbackInfo)
    {
        if (LvcSubRegionStructuralDiffRegistry.hasRetiredBlocksInChunk(
                chunkX, chunkZ))
        {
            ((SchematicPlacementManager) (Object) this)
                    .markChunkForRebuild(chunkX, chunkZ);
        }
    }

    @Inject(method = "markChunkForUnload(II)V", at = @At("HEAD"), cancellable = true)
    private void gitmatica$keepRetiredStructuralChunkLoaded(
            int chunkX,
            int chunkZ,
            CallbackInfo callbackInfo)
    {
        if (LvcSubRegionStructuralDiffRegistry.hasRetiredBlocksInChunk(
                chunkX, chunkZ))
        {
            callbackInfo.cancel();
        }
    }
}
