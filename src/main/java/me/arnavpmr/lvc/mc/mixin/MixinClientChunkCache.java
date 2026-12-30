package me.arnavpmr.lvc.mc.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import me.arnavpmr.lvc.mc.world.LvcClientWorldOverride;

@Mixin(ClientChunkCache.class)
abstract class MixinClientChunkCache
{
    @Shadow @Final private ClientLevel level;

    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void gitmatica$showOverrideInNewChunk(int x, int z, ClientboundLevelChunkPacketData data,
                                                  CallbackInfoReturnable<LevelChunk> callbackInfo)
    {
        if (callbackInfo.getReturnValue() != null)
        {
            LvcClientWorldOverride.onChunkReplaced(this.level, x, z);
        }
    }
}
