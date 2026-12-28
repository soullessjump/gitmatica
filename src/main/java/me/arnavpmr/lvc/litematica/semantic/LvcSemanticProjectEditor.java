package me.arnavpmr.lvc.litematica.semantic;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.semantic.LvcSemanticProjectEdits;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.mc.semantic.LvcProjectEditorState;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import fi.dy.masa.malilib.util.StringUtils;

public final class LvcSemanticProjectEditor
{
    private static final LvcSemanticProjectEdits EDITS = new LvcSemanticProjectEdits(LvcTrackingOverlayService::requireSitePlacement);

    private LvcSemanticProjectEditor()
    {
    }

    public static LvcProjectEditorState readState(Path repositoryDirectory) throws IOException
    {
        LvcSemanticProjectEdits.EditorState state = EDITS.readState(repositoryDirectory);
        return new LvcProjectEditorState(state.projectName(), blockPos(state.placementOrigin()),
                blockPos(state.manualOrigin()), state.regions());
    }

    public static void updateProjectName(Path repositoryDirectory, String projectName) throws IOException
    {
        EDITS.updateProjectName(repositoryDirectory, projectName);
    }

    public static boolean updatePlacementOrigin(Path repositoryDirectory, BlockPos origin) throws IOException
    {
        Objects.requireNonNull(origin, "origin");

        if (LvcTaskRegistry.hasActiveOperation())
        {
            throw new IOException(StringUtils.translate("gitmatica.message.placement_lock.busy", LvcTaskRegistry.activeOperationName()));
        }

        if (!LvcTrackingOverlayService.updateTrackingOverlayOrigin(repositoryDirectory, origin))
        {
            throw new LvcUserActionException(LvcUserActionException.Reason.MISSING_PLACEMENT,
                    "Load the Gitmatica project placement before editing its origin");
        }

        return true;
    }

    public static boolean updateManualOrigin(Path repositoryDirectory, BlockPos relativeOrigin) throws IOException
    {
        return EDITS.updateManualOrigin(repositoryDirectory, position(relativeOrigin, "relativeOrigin"));
    }

    public static boolean updateManualOriginFromWorld(Path repositoryDirectory, BlockPos worldOrigin) throws IOException
    {
        return EDITS.updateManualOriginFromWorld(repositoryDirectory, position(worldOrigin, "worldOrigin"));
    }

    public static void updateRegionDefinition(Path repositoryDirectory, String currentName,
                                              String name, BlockPos min, BlockPos size) throws IOException
    {
        EDITS.updateRegionDefinition(repositoryDirectory, currentName, name, position(min, "min"), position(size, "size"));
    }

    public static LvcManifest.Region createRegion(Path repositoryDirectory, String name, BlockPos min, BlockPos size) throws IOException
    {
        return EDITS.createRegion(repositoryDirectory, name, position(min, "min"), position(size, "size"));
    }

    public static void deleteRegion(Path repositoryDirectory, String name) throws IOException
    {
        EDITS.deleteRegion(repositoryDirectory, name);
    }

    private static LvcIntPosition position(BlockPos pos, String name)
    {
        Objects.requireNonNull(pos, name);
        return new LvcIntPosition(pos.getX(), pos.getY(), pos.getZ());
    }

    private static BlockPos blockPos(LvcIntPosition pos)
    {
        return new BlockPos(pos.x(), pos.y(), pos.z());
    }
}
