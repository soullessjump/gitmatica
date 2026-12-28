package me.arnavpmr.lvc.litematica.integration.placement;

import java.nio.file.Path;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.placement.LvcPlacementLocks;
import me.arnavpmr.lvc.core.placement.LvcPlacementLocks.State;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.compare.LvcVersionCompare;
import me.arnavpmr.lvc.litematica.config.LvcHotkeys;
import me.arnavpmr.lvc.litematica.gui.LvcGuiMessages;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.util.InfoUtils;
import fi.dy.masa.malilib.util.StringUtils;

/** Decides when Litematica's own controls may move a Gitmatica project. Ordinary placements are never affected. */
public final class LvcPlacementLockGuard
{
    private static final int HUD_TOP = 4;
    private static final int HUD_PADDING = 4;
    private static final int HUD_BACKGROUND_COLOR = 0xA0000000;
    private static final int HUD_TEXT_COLOR = 0xFFFFD36A;
    private static final long HINT_INTERVAL_MILLIS = 3000;
    private static final LvcPlacementLocks LOCKS = new LvcPlacementLocks(LvcTaskRegistry::hasActiveOperation);
    private static long lastHintMillis;

    private LvcPlacementLockGuard()
    {
    }

    // Litematica fills in the sub-regions of a new placement through methods that refuse a locked one,
    // so the project lock only starts once the placement is in the list.
    @Nullable
    public static Path lockableProject(SchematicPlacement placement)
    {
        Path repositoryDirectory = LvcTrackingOverlayService.semanticTrackingRepositoryDirectory(placement.getSchematicFile());
        return repositoryDirectory != null &&
                DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().contains(placement) ? repositoryDirectory : null;
    }

    public static boolean isLocked(Path repositoryDirectory)
    {
        return LOCKS.state(repositoryDirectory) != State.UNLOCKED;
    }

    public static boolean refuseMove(Path repositoryDirectory)
    {
        State state = LOCKS.state(repositoryDirectory);

        if (state == State.UNLOCKED)
        {
            return false;
        }

        long now = System.currentTimeMillis();

        // Scrolling asks once per notch; one hint is enough.
        if (now - lastHintMillis < HINT_INTERVAL_MILLIS)
        {
            return true;
        }

        lastHintMillis = now;

        if (state == State.BUSY)
        {
            showBusy();
        }
        else
        {
            LvcGuiMessages.show(MessageType.WARNING, "gitmatica.message.placement_lock.locked_hint", keys());
        }

        return true;
    }

    public static void toggle(Path repositoryDirectory)
    {
        switch (LOCKS.toggle(repositoryDirectory))
        {
            case LOCKED -> LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.placement_lock.locked");
            case UNLOCKED -> LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.placement_lock.unlocked", keys());
            case BUSY -> showBusy();
        }
    }

    public static void lock(Path repositoryDirectory)
    {
        LOCKS.lock(repositoryDirectory);
    }

    public static void lockAll()
    {
        LOCKS.lockAll();
    }

    public static void setOrigin(SchematicPlacement placement, BlockPos origin)
    {
        LOCKS.moveDespiteLock(() -> placement.setOrigin(origin, InfoUtils.INFO_MESSAGE_CONSUMER));
    }

    public static void renderHud(GuiContext ctx)
    {
        if (LvcVersionCompare.current() != null || GuiUtils.getCurrentScreen() != null || ctx.mc().gui.hud.isHidden())
        {
            return;
        }

        SchematicPlacement unlocked = unlockedPlacement();

        if (unlocked == null)
        {
            return;
        }

        String text = StringUtils.translate("gitmatica.gui.label.placement_lock.unlocked", unlocked.getName(), keys());
        int width = StringUtils.getStringWidth(text) + HUD_PADDING * 2;
        int x = (GuiUtils.getScaledWindowWidth() - width) / 2;
        RenderUtils.drawRect(ctx, x, HUD_TOP, width, 9 + HUD_PADDING * 2, HUD_BACKGROUND_COLOR);
        StringUtils.drawString(ctx, x + HUD_PADDING, HUD_TOP + HUD_PADDING, HUD_TEXT_COLOR, text);
    }

    @Nullable
    private static SchematicPlacement unlockedPlacement()
    {
        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            Path repositoryDirectory = LvcTrackingOverlayService.semanticTrackingRepositoryDirectory(placement.getSchematicFile());

            if (repositoryDirectory != null && LOCKS.isUnlocked(repositoryDirectory))
            {
                return placement;
            }
        }

        return null;
    }

    private static void showBusy()
    {
        LvcGuiMessages.show(MessageType.WARNING, "gitmatica.message.placement_lock.busy", LvcTaskRegistry.activeOperationName());
    }

    private static String keys()
    {
        String keys = LvcHotkeys.TOGGLE_PLACEMENT_LOCK.getKeybind().getKeysDisplayString();
        return keys.isBlank() ? StringUtils.translate("gitmatica.gui.label.placement_lock.no_key") : keys;
    }
}
