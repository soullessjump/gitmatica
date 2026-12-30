package me.arnavpmr.lvc.litematica.integration.selection;

import java.util.List;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcBlockBox;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.mc.world.LvcBlockPositions;
import me.arnavpmr.lvc.mc.world.LvcBlockTurns;

import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;

final class LvcTransientSubRegionSelection
{
    private LvcTransientSubRegionSelection()
    {
    }

    static AreaSelection create(
            String projectName,
            LvcManifest.Region region,
            LvcPlacementFrame frame)
    {
        WorldBounds bounds = worldBounds(region, frame);
        AreaSelection selection = new AreaSelection();
        selection.setName(projectName + " / " + region.name());
        selection.addSubRegionBox(new Box(bounds.min(), bounds.max(), region.name()), false);
        selection.setSelectedSubRegionBox(region.name());
        return selection;
    }

    static WorldBounds worldBounds(LvcManifest.Region region, LvcPlacementFrame frame)
    {
        LvcBlockBox box = frame.toWorld(region);
        return new WorldBounds(LvcBlockPositions.of(box.min()), LvcBlockPositions.of(box.max()));
    }

    static Bounds relativeBounds(AreaSelection selection, LvcPlacementFrame frame)
    {
        List<Box> boxes = selection.getAllSubRegionBoxes();

        if (boxes.size() != 1)
        {
            throw new IllegalStateException("Gitmatica subregion edit selection must contain one box");
        }

        Box box = boxes.getFirst();
        BlockPos first = box.getPos1();
        BlockPos second = box.getPos2();

        if (first == null || second == null)
        {
            throw new IllegalStateException("Gitmatica subregion edit selection has an incomplete box");
        }

        return relativeBounds(first, second, frame);
    }

    static Bounds relativeBounds(BlockPos first, BlockPos second, LvcPlacementFrame frame)
    {
        LvcBlockBox box = LvcBlockBox.between(position(LvcBlockTurns.toProject(first, frame)), position(LvcBlockTurns.toProject(second, frame)));
        return new Bounds(LvcBlockPositions.of(box.min()), LvcBlockPositions.of(box.size()));
    }

    static List<BlockPos> normalizedCorners(BlockPos first, BlockPos second)
    {
        Bounds bounds = relativeBounds(first, second, LvcPlacementFrame.at(new LvcIntPosition(0, 0, 0)));
        return List.of(bounds.min(), bounds.size());
    }

    private static LvcIntPosition position(BlockPos position)
    {
        return new LvcIntPosition(position.getX(), position.getY(), position.getZ());
    }

    record Bounds(BlockPos min, BlockPos size)
    {
    }

    record WorldBounds(BlockPos min, BlockPos max)
    {
    }
}
