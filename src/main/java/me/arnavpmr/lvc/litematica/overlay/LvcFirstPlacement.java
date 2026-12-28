package me.arnavpmr.lvc.litematica.overlay;

import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.litematica.gui.LvcGuiMessages;
import me.arnavpmr.lvc.litematica.integration.placement.LvcPlacementLockGuard;
import me.arnavpmr.lvc.litematica.project.LvcProjectSelectionStorage;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.position.PositionUtils;

final class LvcFirstPlacement
{
    private LvcFirstPlacement()
    {
    }

    static LvcSitePlacement rememberedOrAtPlayer(Path repositoryDirectory, String dimension) throws IOException
    {
        LvcSitePlacement remembered = LvcRememberedPlacements.find(repositoryDirectory, dimension);

        if (remembered != null)
        {
            return remembered;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null)
        {
            throw new IOException("Open the Gitmatica project while a player is loaded to place it at the current position");
        }

        BlockPos origin = PositionUtils.getEntityBlockPos(minecraft.player);
        LvcSitePlacement atPlayer = LvcProjectSelectionStorage.createSitePlacement(origin, dimension);
        LvcRememberedPlacements.remember(repositoryDirectory, atPlayer);
        LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.first_placement",
                origin.getX(), origin.getY(), origin.getZ());
        return atPlayer;
    }

    static void prepareToClose(Path repositoryDirectory)
    {
        LvcPlacementLockGuard.lock(repositoryDirectory);
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft == null || minecraft.level == null)
        {
            return;
        }

        SchematicPlacement placement = LvcTrackingOverlayService.findTrackingPlacement(repositoryDirectory);

        if (placement != null)
        {
            LvcRememberedPlacements.rememberIfNew(repositoryDirectory, LvcSitePlacement.of(
                    LvcMinecraftWorldReader.dimensionId(minecraft.level), LvcPlacementFrames.of(placement)));
        }
    }
}
