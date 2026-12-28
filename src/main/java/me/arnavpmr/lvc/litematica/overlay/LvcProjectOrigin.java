package me.arnavpmr.lvc.litematica.overlay;

import java.nio.file.Path;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.litematica.project.LvcProjectPositions;

public final class LvcProjectOrigin
{
    private LvcProjectOrigin()
    {
    }

    @Nullable
    public static BlockPos known(Path repositoryDirectory)
    {
        BlockPos origin = LvcTrackingOverlayService.trackingOverlayOrigin(repositoryDirectory);

        if (origin == null)
        {
            origin = LvcTrackingOverlayRegistry.origin(repositoryDirectory);
        }

        if (origin != null)
        {
            return origin;
        }

        LvcSitePlacement remembered = LvcRememberedPlacements.findInCurrentDimension(repositoryDirectory);
        return remembered == null ? null : LvcProjectPositions.blockPosFromList(remembered.origin());
    }
}
