package me.arnavpmr.lvc.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import me.arnavpmr.lvc.mc.world.LvcClientWorldOverride;

@Mixin(ClientLevel.class)
abstract class MixinClientLevel
{
    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"), cancellable = true)
    private void gitmatica$keepServerState(BlockPos pos, BlockState state, int flags, CallbackInfo callbackInfo)
    {
        if (LvcClientWorldOverride.covers(pos))
        {
            LvcClientWorldOverride.recordState(pos, state);
            callbackInfo.cancel();
        }
    }

    @Inject(method = "setBlock", at = @At("HEAD"), cancellable = true)
    private void gitmatica$refuseLocalChange(BlockPos pos, BlockState state, int flags, int recursion,
                                             CallbackInfoReturnable<Boolean> callbackInfo)
    {
        if (LvcClientWorldOverride.covers(pos))
        {
            callbackInfo.setReturnValue(false);
        }
    }
}
