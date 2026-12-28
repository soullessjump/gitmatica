package me.arnavpmr.lvc.litematica.gui;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.litematica.export.LvcProjectPlacementFile;
import me.arnavpmr.lvc.litematica.overlay.LvcProjectOrigin;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.litematica.overlay.LvcPlacementFrames;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.data.SchematicHolder;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacementManager;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.position.PositionUtils;

final class LvcProjectPlacementLoader
{
    private static final Set<Path> LOADING = new HashSet<>();

    private LvcProjectPlacementLoader()
    {
    }

    static void load(Path repositoryDirectory, String projectName)
    {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;

        if (level == null || minecraft.player == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
            return;
        }

        Path key = repositoryDirectory.toAbsolutePath().normalize();

        if (!LOADING.add(key))
        {
            LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.placement_loading", projectName);
            return;
        }

        LvcPlacementFrame known = LvcProjectOrigin.known(key);
        BlockPos player = PositionUtils.getEntityBlockPos(minecraft.player);
        LvcPlacementFrame frame = known != null ? known :
                LvcPlacementFrame.at(new LvcIntPosition(player.getX(), player.getY(), player.getZ()));
        LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.placement_loading", projectName);

        Thread thread = new Thread(() ->
        {
            LvcProjectPlacementFile file = null;
            LitematicaSchematic schematic = null;
            Throwable failure = null;

            try
            {
                file = LvcProjectPlacementFile.prepare(key);
                schematic = read(file.path());
            }
            catch (Exception | LinkageError | OutOfMemoryError e)
            {
                failure = e;
            }

            LvcProjectPlacementFile loadedFile = file;
            LitematicaSchematic loaded = schematic;
            Throwable finalFailure = failure;
            minecraft.schedule(() ->
            {
                LOADING.remove(key);
                finish(level, projectName, loadedFile, loaded, frame, known != null, finalFailure);
            });
        }, "Gitmatica load placement");
        thread.setDaemon(true);
        thread.start();
    }

    private static LitematicaSchematic read(Path file) throws IOException
    {
        LitematicaSchematic schematic = LitematicaSchematic.createFromFile(file.getParent(), file.getFileName().toString());

        if (schematic == null)
        {
            throw new IOException("Could not read " + file.getFileName());
        }

        return schematic;
    }

    private static void finish(ClientLevel level, String projectName, @Nullable LvcProjectPlacementFile file,
                               @Nullable LitematicaSchematic schematic, LvcPlacementFrame frame, boolean originKnown,
                               @Nullable Throwable failure)
    {
        if (failure != null || file == null || schematic == null)
        {
            LvcDiagnostics.warn("LvcProjectPlacementLoader: load failed project='{}' error='{}'", projectName, String.valueOf(failure));
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.placement_load_failed", projectName,
                    failure != null ? failure.getMessage() : "");
            return;
        }

        if (Minecraft.getInstance().level != level)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.placement_world_changed", projectName);
            return;
        }

        SchematicPlacementManager manager = DataManager.getSchematicPlacementManager();

        for (SchematicPlacement existing : manager.getAllSchematicsPlacements())
        {
            if (file.path().equals(existing.getSchematicFile()))
            {
                manager.setSelectedSchematicPlacement(existing);
                LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.placement_already_loaded", file.displayName());
                return;
            }
        }

        LitematicaSchematic shared = loadedSchematic(file.path(), schematic);
        SchematicPlacement placement = LvcPlacementFrames.createPlacement(shared, frame, file.displayName());
        manager.addSchematicPlacement(placement, false);
        manager.setSelectedSchematicPlacement(placement);
        LvcGuiMessages.show(originKnown ? MessageType.SUCCESS : MessageType.WARNING,
                originKnown ? "gitmatica.message.lvc_project.placement_loaded" : "gitmatica.message.lvc_project.placement_loaded_at_player",
                file.displayName());
    }

    private static LitematicaSchematic loadedSchematic(Path file, LitematicaSchematic schematic)
    {
        SchematicHolder holder = SchematicHolder.getInstance();

        for (LitematicaSchematic loaded : holder.getAllSchematics())
        {
            if (file.equals(loaded.getFile()))
            {
                return loaded;
            }
        }

        holder.addSchematic(schematic, false);
        return schematic;
    }
}
