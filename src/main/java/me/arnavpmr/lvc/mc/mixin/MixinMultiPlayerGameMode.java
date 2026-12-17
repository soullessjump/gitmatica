package me.arnavpmr.lvc.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import me.arnavpmr.lvc.mc.world.LvcClientWorldOverride;

@Mixin(MultiPlayerGameMode.class)
abstract class MixinMultiPlayerGameMode
{
    @Inject(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At("HEAD"), cancellable = true)
    private void gitmatica$refuseBreaking(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> callbackInfo)
    {
        if (LvcClientWorldOverride.blocksInteraction(pos))
        {
            callbackInfo.setReturnValue(false);
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void gitmatica$refuseUse(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                     CallbackInfoReturnable<InteractionResult> callbackInfo)
    {
        if (LvcClientWorldOverride.blocksInteraction(hit.getBlockPos()) ||
                LvcClientWorldOverride.blocksInteraction(hit.getBlockPos().relative(hit.getDirection())))
        {
            callbackInfo.setReturnValue(InteractionResult.FAIL);
        }
    }
}
