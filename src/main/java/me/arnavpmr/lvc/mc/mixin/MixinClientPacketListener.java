package me.arnavpmr.lvc.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import me.arnavpmr.lvc.mc.world.LvcClientWorldOverride;

@Mixin(ClientPacketListener.class)
abstract class MixinClientPacketListener
{
    private static final String ON_MAIN_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

    @Inject(method = "handleBlockEntityData", at = @At(value = "INVOKE", target = ON_MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void gitmatica$keepServerBlockEntity(ClientboundBlockEntityDataPacket packet, CallbackInfo callbackInfo)
    {
        if (LvcClientWorldOverride.covers(packet.getPos()))
        {
            LvcClientWorldOverride.recordBlockEntity(packet.getPos(), packet.getTag());
            callbackInfo.cancel();
        }
    }

    @Inject(method = "handleBlockEvent", at = @At(value = "INVOKE", target = ON_MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void gitmatica$dropBlockEvent(ClientboundBlockEventPacket packet, CallbackInfo callbackInfo)
    {
        if (LvcClientWorldOverride.covers(packet.getPos()))
        {
            callbackInfo.cancel();
        }
    }
}
