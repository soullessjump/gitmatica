package me.arnavpmr.lvc.litematica.semantic;

import java.util.List;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.model.LvcManifest;

public record LvcProjectEditorState(
        String projectName,
        BlockPos placementOrigin,
        BlockPos manualOrigin,
        List<LvcManifest.Region> regions)
{
    public LvcProjectEditorState
    {
        regions = List.copyOf(regions);
    }
}
