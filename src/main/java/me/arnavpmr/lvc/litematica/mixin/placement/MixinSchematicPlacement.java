package me.arnavpmr.lvc.litematica.mixin.placement;

import java.nio.file.Path;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.interfaces.IMessageConsumer;
import fi.dy.masa.malilib.interfaces.IStringConsumer;
import me.arnavpmr.lvc.litematica.gui.LvcGuiMessages;
import me.arnavpmr.lvc.litematica.integration.placement.LvcPlacementLockGuard;

/** Puts Gitmatica projects under the project lock instead of Litematica's saved per-placement lock. */
@Mixin(SchematicPlacement.class)
abstract class MixinSchematicPlacement
{
    @Inject(method = "isLocked", at = @At("HEAD"), cancellable = true)
    private void gitmatica$useProjectLock(CallbackInfoReturnable<Boolean> callbackInfo)
    {
        Path project = this.gitmatica$project();

        if (project != null)
        {
            callbackInfo.setReturnValue(LvcPlacementLockGuard.isLocked(project));
        }
    }

    @Inject(method = "toggleLocked", at = @At("HEAD"), cancellable = true)
    private void gitmatica$toggleProjectLock(CallbackInfo callbackInfo)
    {
        Path project = this.gitmatica$project();

        if (project != null)
        {
            LvcPlacementLockGuard.toggle(project);
            callbackInfo.cancel();
        }
    }

    @Inject(method = "setOrigin", at = @At("HEAD"), cancellable = true)
    private void gitmatica$refuseMoveWhileLocked(
            BlockPos origin,
            IStringConsumer feedback,
            CallbackInfoReturnable<SchematicPlacement> callbackInfo)
    {
        Path project = this.gitmatica$project();

        if (project != null && LvcPlacementLockGuard.refuseMove(project))
        {
            callbackInfo.setReturnValue((SchematicPlacement) (Object) this);
        }
    }

    @Inject(method = "setRotation", at = @At("HEAD"), cancellable = true)
    private void gitmatica$refuseRotationWhileLocked(
            Rotation rotation,
            IMessageConsumer feedback,
            CallbackInfoReturnable<SchematicPlacement> callbackInfo)
    {
        Path project = this.gitmatica$project();

        if (project != null && LvcPlacementLockGuard.refuseMove(project))
        {
            callbackInfo.setReturnValue((SchematicPlacement) (Object) this);
        }
    }

    @Inject(method = "setMirror", at = @At("HEAD"), cancellable = true)
    private void gitmatica$refuseMirrorWhileLocked(
            Mirror mirror,
            IMessageConsumer feedback,
            CallbackInfoReturnable<SchematicPlacement> callbackInfo)
    {
        Path project = this.gitmatica$project();

        if (project != null && LvcPlacementLockGuard.refuseMove(project))
        {
            callbackInfo.setReturnValue((SchematicPlacement) (Object) this);
        }
    }

    @Inject(method = "moveSubRegionTo", at = @At("HEAD"), cancellable = true)
    private void gitmatica$refuseSubRegionMove(
            String regionName,
            BlockPos position,
            IStringConsumer feedback,
            CallbackInfo callbackInfo)
    {
        if (this.gitmatica$refuse("gitmatica.message.placement_lock.no_sub_regions"))
        {
            callbackInfo.cancel();
        }
    }

    @Inject(method = {"setSubRegionRotation", "setSubRegionMirror"}, at = @At("HEAD"), cancellable = true)
    private void gitmatica$refuseSubRegionTurn(CallbackInfo callbackInfo)
    {
        if (this.gitmatica$refuse("gitmatica.message.placement_lock.no_sub_regions"))
        {
            callbackInfo.cancel();
        }
    }

    private boolean gitmatica$refuse(String messageKey)
    {
        if (this.gitmatica$project() == null)
        {
            return false;
        }

        LvcGuiMessages.show(MessageType.WARNING, messageKey);
        return true;
    }

    private Path gitmatica$project()
    {
        return LvcPlacementLockGuard.lockableProject((SchematicPlacement) (Object) this);
    }
}
