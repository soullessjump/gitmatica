package me.arnavpmr.lvc.mc.export;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.model.LvcManifest;

public enum LvcExportOriginPolicy
{
    AUTOMATIC,
    MANUAL,
    PROJECT;

    public static LvcExportOriginPolicy of(boolean useManualOrigin)
    {
        return useManualOrigin ? MANUAL : AUTOMATIC;
    }

    @Nullable
    public BlockPos schematicOrigin(LvcManifest.Site site, BlockPos placementOrigin)
    {
        if (this == AUTOMATIC)
        {
            return null;
        }

        if (this == PROJECT)
        {
            return placementOrigin;
        }

        List<Integer> manualOrigin = site.manualOrigin();
        return placementOrigin.offset(manualOrigin.get(0), manualOrigin.get(1), manualOrigin.get(2));
    }
}
