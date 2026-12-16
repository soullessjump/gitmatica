package me.arnavpmr.lvc.litematica.mixin.network;

import javax.annotation.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fi.dy.masa.litematica.network.ServuxLitematicaHandler;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.data.tag.converter.DataConverterNbt;
import me.arnavpmr.lvc.mc.capture.LvcServuxBulkEntityCache;

@Mixin(ServuxLitematicaHandler.class)
abstract class MixinServuxLitematicaHandler
{
    @Inject(method = "handleBulkData", at = @At("HEAD"))
    private void gitmatica$captureBulkReply(
            @Nullable CompoundData data,
            int packetSize,
            CallbackInfo callbackInfo)
    {
        if (data != null && !data.isEmpty())
        {
            LvcServuxBulkEntityCache.recordBulkReply(DataConverterNbt.toVanillaCompound(data));
        }
    }
}
