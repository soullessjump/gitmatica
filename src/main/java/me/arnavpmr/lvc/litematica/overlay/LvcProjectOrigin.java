package me.arnavpmr.lvc.litematica.overlay;

import java.nio.file.Path;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

public final class LvcProjectOrigin
{
    private LvcProjectOrigin()
    {
    }

    @Nullable
    public static BlockPos known(Path repositoryDirectory)
    {
        BlockPos origin = LvcTrackingOverlayService.trackingOverlayOrigin(repositoryDirectory);
        return origin != null ? origin : LvcTrackingOverlayRegistry.origin(repositoryDirectory);
    }
}
