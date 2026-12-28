package me.arnavpmr.lvc.litematica.gui;

import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.LvcFriendlyErrors.Operation;
import me.arnavpmr.lvc.litematica.integration.selection.LvcSubRegionEditSession;
import me.arnavpmr.lvc.litematica.overlay.LvcManualOriginMarkerRegistry;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.litematica.task.LvcRemoteServerApplyTask;
import me.arnavpmr.lvc.litematica.task.LvcSemanticClearTask;
import me.arnavpmr.lvc.litematica.task.LvcSemanticDiscardTask;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.task.LvcTaskScheduling;
import me.arnavpmr.lvc.mc.world.LvcWorldAccess;
import me.arnavpmr.lvc.litematica.world.LvcWorldBackend;
import me.arnavpmr.lvc.litematica.config.LvcConfigs;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;

final class LvcAreaWorkflow
{
    private LvcAreaWorkflow()
    {
    }

    static void promptClearArea(GuiLvcProjectController controller)
    {
        Minecraft minecraft = Minecraft.getInstance();
        Level world = minecraft.level;

        if (world == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
            return;
        }

        Optional<LvcOperationHandle> handle = LvcOperationCoordinator.acquire(controller, "LVC Clear Area", () -> promptClearArea(controller));

        if (handle.isEmpty())
        {
            return;
        }

        try
        {
            LvcWorldBackend backend = LvcWorldBackend.resolve(world);

            if (backend != LvcWorldBackend.DIRECT)
            {
                LvcDiagnostics.debug("LVC Clear Area using remote backend={} repo='{}'",
                        backend.id(), controller.gui.repositoryDirectory);
                openRemoteClearAreaConfirm(controller, handle.get(), world);
                return;
            }

            Level restoreWorld = LvcWorldAccess.resolveSemanticRestoreWorld(world);
            LvcDiagnostics.debug("LVC Clear Area starting without preflight scan repo='{}'",
                    controller.gui.repositoryDirectory);
            openClearAreaConfirm(controller, handle.get(), restoreWorld);
        }
        catch (Exception e)
        {
            LvcTaskRegistry.release(handle.get());
            LvcGuiMessages.showTaskError(Operation.CLEAR_AREA, "gitmatica.error.lvc_project.clear_area_failed", e);
        }
    }

    static void discardChanges(GuiLvcProjectController controller)
    {
        discardChanges(controller, null);
    }

    static void discardWithoutConfirming(GuiLvcProjectController controller, Runnable afterDiscard)
    {
        discardChanges(controller, afterDiscard);
    }

    private static void discardChanges(GuiLvcProjectController controller, @Nullable Runnable afterDiscard)
    {
        Minecraft minecraft = Minecraft.getInstance();
        Level world = minecraft.level;

        if (world == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
            return;
        }

        if (LvcBusyOperation.blocks(() -> discardChanges(controller, afterDiscard)))
        {
            return;
        }

        try
        {
            LvcWorldBackend backend = LvcWorldBackend.resolve(world);

            if (backend != LvcWorldBackend.DIRECT)
            {
                confirmDiscard(controller, afterDiscard, () -> scheduleRemoteDiscard(controller, world, afterDiscard));
                return;
            }

            Level restoreWorld = LvcWorldAccess.resolveSemanticRestoreWorld(world);
            confirmDiscard(controller, afterDiscard, () -> scheduleDiscard(controller, restoreWorld, afterDiscard));
        }
        catch (Exception e)
        {
            LvcGuiMessages.showTaskError(Operation.DISCARD_CHANGES, "gitmatica.error.lvc_project.discard_failed", e);
        }
    }

    private static void scheduleRemoteClear(GuiLvcProjectController controller, LvcOperationHandle handle, Level world)
    {
        LvcRemoteServerApplyTask task = LvcRemoteServerApplyTask.clear(
                handle,
                controller.gui.repositoryDirectory,
                world,
                LvcTaskCallbacks.of(
                        result ->
                        {
                            controller.refreshTrackingOverlayAfterWorldMutation();
                            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.remote_clear_sent",
                                    LvcOperationCoordinator.regionCountText(result.regionCount()));
                            showLossyRemoteWarning(result);
                        },
                        e -> LvcGuiMessages.showTaskError(Operation.CLEAR_AREA, "gitmatica.error.lvc_project.clear_area_failed", e, true),
                        () -> LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted", "LVC Clear Area")
                )
        );
        LvcTaskScheduling.scheduleClient(task);
    }

    static void scheduleClear(GuiLvcProjectController controller, LvcOperationHandle handle, Level restoreWorld)
    {
        LvcSemanticClearTask task = new LvcSemanticClearTask(
                handle,
                controller.gui.repositoryDirectory,
                restoreWorld,
                LvcTaskCallbacks.of(
                        result ->
                        {
                            controller.refreshTrackingOverlayAfterWorldMutation();
                            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.clear_area_cleared",
                                    result.clearedBlocks(), LvcOperationCoordinator.regionCountText(result.regionCount()));
                        },
                        e -> LvcGuiMessages.showTaskError(Operation.CLEAR_AREA, "gitmatica.error.lvc_project.clear_area_failed", e, true),
                        () -> LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted", "LVC Clear Area")
                )
        );
        LvcTaskScheduling.scheduleForWorld(restoreWorld, task);
    }

    private static void scheduleDiscard(GuiLvcProjectController controller, Level restoreWorld, @Nullable Runnable afterDiscard)
    {
        Optional<LvcOperationHandle> handle = LvcOperationCoordinator.acquire(controller, "LVC Discard Changes",
                () -> scheduleDiscard(controller, restoreWorld, afterDiscard));

        if (handle.isEmpty())
        {
            return;
        }

        scheduleDiscard(controller, handle.get(), restoreWorld, null, afterDiscard);
    }

    private static void scheduleDiscard(GuiLvcProjectController controller, LvcOperationHandle handle,
                                        Level restoreWorld, String targetCommit, @Nullable Runnable afterDiscard)
    {
        LvcSemanticDiscardTask task = new LvcSemanticDiscardTask(
                handle,
                controller.gui.repositoryDirectory,
                restoreWorld,
                targetCommit,
                LvcTaskCallbacks.of(
                        result ->
                        {
                            refreshTrackingOverlayAfterDiscard(
                                    controller, result.regionDefinitionsChanged());

                            if (!result.discarded())
                            {
                                if (afterDiscard != null)
                                {
                                    afterDiscard.run();
                                    return;
                                }

                                LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_changes_to_discard");
                                return;
                            }

                            controller.gui.initGui();

                            if (result.restoredRegionCount() > 0)
                            {
                                LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.discarded_changes",
                                        LvcOperationCoordinator.regionCountText(result.restoredRegionCount()));
                            }
                            else
                            {
                                LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.discarded_changes_no_regions");
                            }

                            if (afterDiscard != null)
                            {
                                afterDiscard.run();
                            }
                        },
                        e -> LvcGuiMessages.showTaskError(Operation.DISCARD_CHANGES, "gitmatica.error.lvc_project.discard_failed", e, true),
                        () -> LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted", "LVC Discard Changes")
                )
        );
        LvcOperationCoordinator.scheduleStarted(restoreWorld, task, "LVC Discard Changes");
    }

    private static void scheduleRemoteDiscard(GuiLvcProjectController controller, Level world, @Nullable Runnable afterDiscard)
    {
        Optional<LvcOperationHandle> handle = LvcOperationCoordinator.acquire(controller, "LVC Discard Changes",
                () -> scheduleRemoteDiscard(controller, world, afterDiscard));

        if (handle.isEmpty())
        {
            return;
        }

        LvcRemoteServerApplyTask task = LvcRemoteServerApplyTask.discard(
                handle.get(),
                controller.gui.repositoryDirectory,
                world,
                null,
                LvcTaskCallbacks.of(
                        result ->
                        {
                            refreshTrackingOverlayAfterDiscard(
                                    controller, result.regionDefinitionsChanged());
                            controller.gui.initGui();
                            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.discarded_changes",
                                    LvcOperationCoordinator.regionCountText(result.regionCount()));
                            showLossyRemoteWarning(result);

                            if (afterDiscard != null)
                            {
                                afterDiscard.run();
                            }
                        },
                        e -> LvcGuiMessages.showTaskError(Operation.DISCARD_CHANGES, "gitmatica.error.lvc_project.discard_failed", e, true),
                        () -> LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted", "LVC Discard Changes")
                )
        );
        LvcTaskScheduling.scheduleClient(task);
    }

    private static void refreshTrackingOverlayAfterDiscard(
            GuiLvcProjectController controller, boolean regionDefinitionsChanged)
    {
        LvcSubRegionEditSession.discardManualOriginDraft(
                controller.gui.repositoryDirectory);

        if (regionDefinitionsChanged)
        {
            controller.loadTrackingOverlay();
        }
        else
        {
            controller.refreshTrackingOverlayAfterWorldMutation();
            LvcManualOriginMarkerRegistry.refresh(
                    controller.gui.repositoryDirectory);
        }
    }

    private static void confirmDiscard(GuiLvcProjectController controller, @Nullable Runnable afterDiscard, Runnable confirmed)
    {
        if (afterDiscard != null)
        {
            confirmed.run();
            return;
        }

        openDiscardConfirm(controller, confirmed);
    }

    private static void openDiscardConfirm(GuiLvcProjectController controller, Runnable confirmed)
    {
        if (!LvcConfigs.Generic.SHOW_DISCARD_CHANGES_WARNING.getBooleanValue())
        {
            LvcDiagnostics.debug("LVC Discard Changes confirmation skipped by global config repo='{}'",
                    controller.gui.repositoryDirectory);
            confirmed.run();
            return;
        }

        GuiBase.openGui(new GuiLvcWarningConfirmDialog(
                LvcOperationCoordinator.confirmParent(controller),
                "gitmatica.gui.title.lvc_project.confirm_discard_changes",
                "gitmatica.gui.message.lvc_project.confirm_discard_changes",
                LvcConfigs.Generic.SHOW_DISCARD_CHANGES_WARNING,
                "LVC Discard Changes",
                confirmed,
                () -> {}
        ));
    }

    private static void openClearAreaConfirm(GuiLvcProjectController controller, LvcOperationHandle handle, Level restoreWorld)
    {
        if (!LvcConfigs.Generic.SHOW_CLEAR_AREA_WARNING.getBooleanValue())
        {
            LvcDiagnostics.debug("LVC Clear Area confirmation skipped by global config repo='{}'",
                    controller.gui.repositoryDirectory);
            scheduleClear(controller, handle, restoreWorld);
            return;
        }

        LvcDiagnostics.debug("LVC Clear Area awaiting confirmation repo='{}'",
                controller.gui.repositoryDirectory);
        GuiBase.openGui(new GuiLvcWarningConfirmDialog(
                LvcOperationCoordinator.confirmParent(controller),
                "gitmatica.gui.title.lvc_project.confirm_clear_area",
                "gitmatica.gui.message.lvc_project.confirm_clear_area",
                LvcConfigs.Generic.SHOW_CLEAR_AREA_WARNING,
                "LVC Clear Area",
                () -> scheduleClear(controller, handle, restoreWorld),
                () -> LvcTaskRegistry.release(handle)
        ));
    }

    private static void openRemoteClearAreaConfirm(GuiLvcProjectController controller, LvcOperationHandle handle, Level world)
    {
        if (!LvcConfigs.Generic.SHOW_CLEAR_AREA_WARNING.getBooleanValue())
        {
            LvcDiagnostics.debug("LVC remote Clear Area confirmation skipped by global config repo='{}'",
                    controller.gui.repositoryDirectory);
            scheduleRemoteClear(controller, handle, world);
            return;
        }

        LvcDiagnostics.debug("LVC remote Clear Area awaiting confirmation repo='{}'",
                controller.gui.repositoryDirectory);
        GuiBase.openGui(new GuiLvcWarningConfirmDialog(
                LvcOperationCoordinator.confirmParent(controller),
                "gitmatica.gui.title.lvc_project.confirm_clear_area",
                "gitmatica.gui.message.lvc_project.confirm_clear_area",
                LvcConfigs.Generic.SHOW_CLEAR_AREA_WARNING,
                "LVC Clear Area",
                () -> scheduleRemoteClear(controller, handle, world),
                () -> LvcTaskRegistry.release(handle)
        ));
    }

    private static void showLossyRemoteWarning(LvcRemoteServerApplyTask.Result result)
    {
        if (result.lossy())
        {
            LvcGuiMessages.show(MessageType.WARNING, "gitmatica.message.lvc_project.lossy_command_apply");
        }
    }
}
