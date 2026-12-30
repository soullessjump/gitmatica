package me.arnavpmr.lvc.litematica.overlay;

import java.nio.file.Path;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;

import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;

public final class LvcProjectOrigin
{
    private LvcProjectOrigin()
    {
    }

    @Nullable
    public static LvcPlacementFrame known(Path repositoryDirectory)
    {
        SchematicPlacement placement = LvcTrackingOverlayService.findTrackingPlacement(repositoryDirectory);
        LvcPlacementFrame frame = placement != null ? LvcPlacementFrames.of(placement) :
                LvcTrackingOverlayRegistry.frame(repositoryDirectory);

        if (frame != null)
        {
            return frame;
        }

        LvcSitePlacement remembered = LvcRememberedPlacements.findInCurrentDimension(repositoryDirectory);
        return remembered == null ? null : remembered.frame();
    }
}
