package me.arnavpmr.lvc.mc.semantic;

import java.util.List;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.mc.world.LvcBlockPositions;

public record LvcProjectEditorState(
        String projectName,
        LvcPlacementFrame frame,
        BlockPos manualOrigin,
        List<LvcManifest.Region> regions)
{
    public LvcProjectEditorState
    {
        regions = List.copyOf(regions);
    }

    public BlockPos placementOrigin()
    {
        return LvcBlockPositions.of(this.frame.origin());
    }
}
