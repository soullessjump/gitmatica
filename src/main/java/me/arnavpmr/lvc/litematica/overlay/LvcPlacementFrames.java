package me.arnavpmr.lvc.litematica.overlay;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.mc.world.LvcBlockPositions;
import me.arnavpmr.lvc.mc.world.LvcBlockTurns;

import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;

public final class LvcPlacementFrames
{
    private LvcPlacementFrames()
    {
    }

    public static LvcPlacementFrame of(SchematicPlacement placement)
    {
        BlockPos origin = placement.getOrigin();
        return new LvcPlacementFrame(new LvcIntPosition(origin.getX(), origin.getY(), origin.getZ()),
                LvcBlockTurns.turn(placement.getRotation(), placement.getMirror()));
    }

    /** The project lock only applies to registered placements, so turn a new one before adding it to the manager. */
    public static SchematicPlacement createPlacement(LitematicaSchematic schematic, LvcPlacementFrame frame, String name)
    {
        SchematicPlacement placement = SchematicPlacement.createFor(schematic, LvcBlockPositions.of(frame.origin()), name, true, true);
        placement.setRotation(LvcBlockTurns.rotation(frame.turn()), null);
        placement.setMirror(LvcBlockTurns.mirror(frame.turn()), null);
        return placement;
    }

    public static SchematicPlacement createPlacement(LitematicaSchematic schematic, LvcSitePlacement placement, String name)
    {
        return createPlacement(schematic, placement.frame(), name);
    }

    public static BlockState shownState(BlockState projectState, LvcTurn turn)
    {
        try
        {
            return LvcBlockTurns.toWorld(projectState, turn);
        }
        catch (LvcUserActionException e)
        {
            return projectState;
        }
    }
}
