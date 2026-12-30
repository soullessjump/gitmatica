package me.arnavpmr.lvc.litematica.gui;

import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import me.arnavpmr.lvc.core.importer.LvcLitematicImportException;
import me.arnavpmr.lvc.litematica.importer.LvcLitematicImportSource;
import me.arnavpmr.lvc.litematica.importer.LvcLitematicProjectImport;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.litematica.project.LvcProjectPaths;
import me.arnavpmr.lvc.litematica.project.LvcProjectSelectionStorage;
import me.arnavpmr.lvc.core.semantic.LvcProjectCreationResult;
import me.arnavpmr.lvc.mc.world.LvcWorldAccess;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;

public final class LvcImportProjectAction
{
    private static final int SHOWN_PROBLEM_LIMIT = 3;

    private LvcImportProjectAction()
    {
    }

    public static void promptFromLoadedSchematic(LitematicaSchematic schematic, @Nullable Screen parent)
    {
        prompt(schematic, placementOrigin(schematic), parent);
    }

    static void prompt(LitematicaSchematic schematic, @Nullable BlockPos origin, @Nullable Screen parent)
    {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null || minecraft.level == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
            return;
        }

        Path gameDirectory = minecraft.gameDirectory.toPath();
        GuiBase.openGui(new GuiLvcTextInputDialog(
                256,
                "gitmatica.gui.title.lvc_project_manager.create_project",
                suggestedName(schematic),
                parent,
                name -> LvcCreateProjectAction.validateProjectName(gameDirectory, name),
                (java.util.function.Consumer<String>) name -> start(schematic, origin, name.trim(), parent)));
    }

    private static void start(LitematicaSchematic schematic, @Nullable BlockPos requestedOrigin, String projectName,
                              @Nullable Screen parent)
    {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null || minecraft.level == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
            return;
        }

        Path gameDirectory = minecraft.gameDirectory.toPath();
        BlockPos origin = requestedOrigin != null ? requestedOrigin : BlockPos.containing(minecraft.player.position());
        String dimensionId = LvcMinecraftWorldReader.dimensionId(
                LvcWorldAccess.resolveSemanticCaptureWorld(minecraft.level));
        LvcPlayerIdentity identity = new LvcPlayerIdentity(
                minecraft.player.getName().getString(), minecraft.player.getUUID());
        String fileName = schematic.getFile() != null
                ? schematic.getFile().getFileName().toString()
                : schematic.getMetadata().getName();
        String commitMessage = LvcLitematicProjectImport.commitMessage(schematic, fileName);
        Screen returnScreen = parent != null ? parent : fi.dy.masa.malilib.util.GuiUtils.getCurrentScreen();

        LvcRemoteJob.start("LVC Import Schematic", "gitmatica.gui.title.remote_progress.import",
                LvcProjectPaths.reposDirectory(gameDirectory), returnScreen,
                monitor -> LvcLitematicProjectImport.importProject(gameDirectory, projectName,
                        LvcLitematicImportSource.read(schematic), commitMessage, origin, dimensionId, identity),
                result -> opened(gameDirectory, result, origin, dimensionId),
                LvcImportProjectAction::failed);
    }

    private static void opened(Path gameDirectory, LvcProjectCreationResult result, BlockPos origin, String dimensionId)
    {
        LvcTrackingOverlayService.seedTrackingOverlayOrigin(result.repositoryDirectory(),
                LvcProjectSelectionStorage.createSitePlacement(origin, dimensionId));
        String projectName = result.repositoryDirectory().getFileName().toString();
        GuiLvcProjectManager projectGui = new GuiLvcProjectManager(result.repositoryDirectory(), projectName);
        LvcScreens.open(projectGui);
        projectGui.addMessage(MessageType.SUCCESS, "gitmatica.message.lvc_project.created",
                LvcProjectPaths.minecraftDisplayPath(gameDirectory, result.repositoryDirectory()), result.commitId());
    }

    private static void failed(Exception e)
    {
        if (e instanceof LvcLitematicImportException rejected)
        {
            List<String> problems = rejected.problems();
            String shown = String.join("; ", problems.subList(0, Math.min(SHOWN_PROBLEM_LIMIT, problems.size())));

            if (problems.size() > SHOWN_PROBLEM_LIMIT)
            {
                shown += "; +" + (problems.size() - SHOWN_PROBLEM_LIMIT);
            }

            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.import_rejected", shown);
        }
        else if (e instanceof FileAlreadyExistsException)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project_manager.project_name_used");
        }
        else
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.create_failed", e.getMessage());
        }
    }

    @Nullable
    private static BlockPos placementOrigin(LitematicaSchematic schematic)
    {
        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllPlacementsOfSchematic(schematic))
        {
            if (placement.getRotation() == Rotation.NONE && placement.getMirror() == Mirror.NONE)
            {
                return placement.getOrigin();
            }
        }

        return null;
    }

    private static String suggestedName(LitematicaSchematic schematic)
    {
        String name = schematic.getMetadata().getName();

        if ((name == null || name.isBlank()) && schematic.getFile() != null)
        {
            String fileName = schematic.getFile().getFileName().toString();
            int extension = fileName.lastIndexOf('.');
            name = extension > 0 ? fileName.substring(0, extension) : fileName;
        }

        return name == null ? "" : name.trim();
    }
}
