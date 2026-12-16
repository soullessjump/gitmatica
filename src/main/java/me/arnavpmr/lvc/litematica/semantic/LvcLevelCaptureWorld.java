package me.arnavpmr.lvc.litematica.semantic;

import java.util.Objects;
import net.minecraft.world.level.Level;
import me.arnavpmr.lvc.core.semantic.LvcSemanticCaptureWorld;
import me.arnavpmr.lvc.core.storage.LvcTrackedInventoryReader;
import me.arnavpmr.lvc.litematica.world.LvcWorldBackend;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import me.arnavpmr.lvc.mc.nbt.LvcMinecraftTrackedInventoryReader;
import me.arnavpmr.lvc.mc.world.LvcWorldAccess;

record LvcLevelCaptureWorld(Level captureWorld) implements LvcSemanticCaptureWorld
{
    LvcLevelCaptureWorld
    {
        Objects.requireNonNull(captureWorld, "captureWorld");
    }

    @Override
    public String dimensionId()
    {
        return LvcMinecraftWorldReader.dimensionId(this.captureWorld);
    }

    @Override
    public LvcTrackedInventoryReader trackedInventoryReader()
    {
        return LvcMinecraftTrackedInventoryReader.INSTANCE;
    }

    @Override
    public <T> T capture(CaptureAction<T> action) throws Exception
    {
        return LvcWorldAccess.runOnSemanticCaptureWorld(this.captureWorld, authoritativeWorld ->
        {
            LvcWorldBackend backend = LvcWorldBackend.resolve(authoritativeWorld);
            return action.run(backend.createReader(authoritativeWorld), backend.capturesBlockEntities());
        });
    }
}
