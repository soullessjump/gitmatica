package me.arnavpmr.lvc.litematica.gui;

import me.arnavpmr.lvc.mc.git.LvcMinecraftBranchMerge;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcGitRemoteOps;
import me.arnavpmr.lvc.core.git.LvcBranchMergeResult;
import me.arnavpmr.lvc.core.git.LvcBranchMergeStatus;
import me.arnavpmr.lvc.core.semantic.LvcSemanticScanResult;
import java.io.IOException;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.LvcFriendlyErrors.Operation;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;
import me.arnavpmr.lvc.core.git.LvcMergeConflictException;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.core.task.LvcOperationJournal;
import me.arnavpmr.lvc.litematica.merge.LvcMergeSession;
import me.arnavpmr.lvc.litematica.task.LvcRemoteServerApplyTask;
import me.arnavpmr.lvc.litematica.task.LvcSemanticDiscardTask;
import me.arnavpmr.lvc.litematica.task.LvcSemanticScanTask;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.task.LvcTaskScheduling;
import me.arnavpmr.lvc.mc.world.LvcWorldAccess;
import me.arnavpmr.lvc.litematica.world.LvcWorldBackend;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.StringUtils;

final class LvcMergeWorkflow
{
    private LvcMergeWorkflow()
    {
    }

    static void pull(GuiLvcProjectController controller)
    {
        if (LvcOperationCoordinator.refuseForEditDraft(controller, "LVC Pull"))
        {
            return;
        }

        try
        {
            if (!LvcGitRemoteOps.hasRemote(controller.gui.repositoryDirectory))
            {
                LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.pull_failed",
                        StringUtils.translate("gitmatica.error.lvc_project.pull_no_remote"));
                return;
            }

            LvcRemoteJob.start("LVC Pull", "gitmatica.gui.title.remote_progress.pull", controller.gui.repositoryDirectory, controller.gui,
                    monitor -> LvcGitRemoteOps.fetchCurrentBranch(controller.gui.repositoryDirectory, monitor),
                    trackingBranch -> mergeBranch(controller, trackingBranch),
                    e -> LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.pull_failed",
                            LvcGitRemoteOps.describeRemoteFailure(e)));
        }
        catch (Exception e)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.pull_failed",
                    LvcGitRemoteOps.describeRemoteFailure(e));
        }
    }

    static void mergeBranch(GuiLvcProjectController controller, String sourceBranch)
    {
        if (LvcBusyOperation.blocks(() -> mergeBranch(controller, sourceBranch)))
        {
            return;
        }

        if (sourceBranch == null || sourceBranch.isBlank())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.merge_branch_required");
            return;
        }

        if (controller.gui.detachedHead)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.merge_branch_detached");
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        Level world = minecraft.level;

        if (player == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_player");
            return;
        }

        if (world == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
            return;
        }

        Optional<LvcOperationHandle> handle = LvcOperationCoordinator.acquire(controller, "LVC Merge Branch",
                () -> mergeBranch(controller, sourceBranch));

        if (handle.isEmpty())
        {
            return;
        }

        try
        {
            Level restoreWorld = LvcWorldBackend.resolve(world) == LvcWorldBackend.DIRECT ?
                    LvcWorldAccess.resolveSemanticRestoreWorld(world) : world;
            LvcPlayerIdentity identity = new LvcPlayerIdentity(player.getName().getString(), player.getUUID());
            String branch = sourceBranch.trim();
            scanThenMerge(controller, handle.get(), world, restoreWorld, branch, () ->
                            LvcMinecraftBranchMerge.mergeBranch(controller.gui.repositoryDirectory, branch, identity),
                    () -> openConflicts(controller, handle.get(), world, restoreWorld, branch, identity));
        }
        catch (Exception e)
        {
            failMerge(controller, handle.get(), e);
        }
    }

    private static void scanThenMerge(GuiLvcProjectController controller, LvcOperationHandle handle, Level world,
                                      Level restoreWorld, String sourceBranch, MergeStep merge, Runnable onConflicts)
    {
        try
        {
            Level scanWorld = LvcWorldAccess.resolveSemanticCaptureWorld(world);
            LvcSemanticScanTask task = new LvcSemanticScanTask(
                    handle,
                    controller.gui.repositoryDirectory,
                    scanWorld,
                    LvcTaskCallbacks.of(
                            scan -> mergeAfterScan(controller, handle, restoreWorld, sourceBranch, scan, merge, onConflicts),
                            e -> LvcGuiMessages.showTaskError(Operation.MERGE_BRANCH,
                                    "gitmatica.error.lvc_project.merge_branch_failed", e),
                            () -> LvcGuiMessages.show(MessageType.INFO,
                                    "gitmatica.message.lvc_project.task_aborted", "LVC Merge Branch")
                    ),
                    false
            );
            LvcOperationCoordinator.scheduleStarted(scanWorld, task, "LVC Merge Branch");
        }
        catch (Exception e)
        {
            failMerge(controller, handle, e);
        }
    }

    private static void mergeAfterScan(GuiLvcProjectController controller, LvcOperationHandle handle, Level restoreWorld,
                                       String sourceBranch, LvcSemanticScanResult scan, MergeStep merge, Runnable onConflicts)
    {
        try
        {
            if (scan.unknownChunks() > 0)
            {
                LvcTaskRegistry.release(handle);
                LvcGuiMessages.showUnloadedTrackedChunks(Operation.MERGE_BRANCH,
                        "gitmatica.error.lvc_project.merge_branch_failed", scan.unknownChunks());
                return;
            }

            boolean gitDirty = LvcGitBranchOps.hasUncommittedChanges(controller.gui.repositoryDirectory);

            if (!scan.clean() || gitDirty)
            {
                LvcTaskRegistry.release(handle);
                LvcDiagnostics.debug("LVC Merge Branch preflight dirty repo='{}' changedChunks={} addedChunks={} removedChunks={} gitDirty={}",
                        controller.gui.repositoryDirectory, scan.changedChunks(), scan.addedChunks(), scan.removedChunks(),
                        gitDirty);
                LvcUnsavedChanges.ask(controller, "LVC Merge Branch",
                        StringUtils.translate("gitmatica.gui.label.lvc_project.next_step.merge_branch", sourceBranch),
                        () -> mergeBranch(controller, sourceBranch));
                return;
            }

            validateRemoteMergeApplyReady(restoreWorld);
            LvcBranchMergeResult result = merge.run();
            LvcMergeSession.forgetChoices();

            if (result.status() == LvcBranchMergeStatus.UP_TO_DATE)
            {
                LvcTaskRegistry.release(handle);
                controller.focusTrackingOverlay();
                controller.refreshRepositoryState();
                controller.gui.refreshHistory();
                controller.gui.initGui();
                LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.merge_branch_up_to_date",
                        result.sourceBranch(), result.targetBranch());
                return;
            }

            scheduleMergeRestore(controller, handle, restoreWorld, result);
        }
        catch (LvcMergeConflictException e)
        {
            if (e.conflicts().isEmpty())
            {
                failMerge(controller, handle, e);
                return;
            }

            LvcDiagnostics.debug("LVC merge needs choices repo='{}' conflicts={} first='{}'",
                    controller.gui.repositoryDirectory, e.conflicts().size(), e.getMessage());
            onConflicts.run();
        }
        catch (Exception e)
        {
            failMerge(controller, handle, e);
        }
    }

    private static void openConflicts(GuiLvcProjectController controller, LvcOperationHandle handle, Level world,
                                      Level restoreWorld, String sourceBranch, LvcPlayerIdentity identity)
    {
        // The player may take minutes to choose, so the world is scanned again before anything is written.
        GuiBase.openGui(new GuiLvcMergeConflicts(
                LvcOperationCoordinator.confirmParent(controller),
                controller.gui.repositoryDirectory,
                sourceBranch,
                (report, choices) -> scanThenMerge(controller, handle, world, restoreWorld, sourceBranch, () ->
                                LvcMinecraftBranchMerge.mergeBranch(controller.gui.repositoryDirectory, report, identity, choices),
                        () -> openConflicts(controller, handle, world, restoreWorld, sourceBranch, identity)),
                () ->
                {
                    LvcTaskRegistry.release(handle);
                    LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_merge.cancelled");
                }
        ));
    }

    private static void failMerge(GuiLvcProjectController controller, LvcOperationHandle handle, Exception error)
    {
        LvcTaskRegistry.release(handle);
        LvcDiagnostics.debug("LVC merge failed repo='{}' error='{}'", controller.gui.repositoryDirectory, error.getMessage());

        if (error instanceof LvcMergeConflictException conflict && conflict.reason() == LvcMergeConflictException.Reason.NO_MERGE_BASE)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_merge.no_common_version");
            return;
        }

        LvcGuiMessages.showTaskError(Operation.MERGE_BRANCH, "gitmatica.error.lvc_project.merge_branch_failed", error);
    }

    private static void scheduleMergeRestore(GuiLvcProjectController controller, LvcOperationHandle handle,
                                             Level restoreWorld, LvcBranchMergeResult merge) throws IOException
    {
        if (LvcWorldBackend.resolve(restoreWorld) != LvcWorldBackend.DIRECT)
        {
            scheduleRemoteMergeRestore(controller, handle, restoreWorld, merge);
            return;
        }

        controller.removeTrackingOverlay();
        LvcSemanticDiscardTask task = new LvcSemanticDiscardTask(
                handle,
                controller.gui.repositoryDirectory,
                restoreWorld,
                merge.commitId(),
                LvcTaskCallbacks.of(
                        result ->
                        {
                            controller.loadTrackingOverlay();
                            controller.refreshRepositoryState();
                            controller.gui.focusHistoryCommitAfterNextRefresh(merge.commitId());
                            controller.gui.refreshHistory();
                            controller.gui.initGui();
                            LvcGuiMessages.show(MessageType.SUCCESS,
                                    merge.status() == LvcBranchMergeStatus.FAST_FORWARD ?
                                            "gitmatica.message.lvc_project.merge_branch_fast_forward" :
                                            "gitmatica.message.lvc_project.merge_branch_merged",
                                    merge.sourceBranch(), merge.targetBranch(),
                                    LvcOperationCoordinator.regionCountText(result.restoredRegionCount()));
                        },
                        e -> LvcGuiMessages.showTaskError(Operation.MERGE_BRANCH,
                                "gitmatica.error.lvc_project.merge_branch_failed", e, true),
                        () -> LvcGuiMessages.show(MessageType.INFO,
                                "gitmatica.message.lvc_project.task_aborted", "LVC Merge Branch")
                ),
                "LVC Merge Branch",
                LvcOperationJournal.Operation.MERGE,
                merge.targetBranch(),
                merge.sourceBranch(),
                merge.previousHead()
        );
        LvcTaskScheduling.scheduleForWorld(restoreWorld, task);
    }

    private static void scheduleRemoteMergeRestore(GuiLvcProjectController controller, LvcOperationHandle handle,
                                                   Level restoreWorld, LvcBranchMergeResult merge)
    {
        try
        {
            controller.removeTrackingOverlay();
            LvcRemoteServerApplyTask task = LvcRemoteServerApplyTask.merge(
                    handle,
                    controller.gui.repositoryDirectory,
                    restoreWorld,
                    merge.commitId(),
                    merge.targetBranch(),
                    merge.sourceBranch(),
                    merge.previousHead(),
                    LvcTaskCallbacks.of(
                            result ->
                            {
                                controller.loadTrackingOverlay();
                                controller.refreshRepositoryState();
                                controller.gui.focusHistoryCommitAfterNextRefresh(merge.commitId());
                                controller.gui.refreshHistory();
                                controller.gui.initGui();
                                LvcGuiMessages.show(MessageType.SUCCESS,
                                        merge.status() == LvcBranchMergeStatus.FAST_FORWARD ?
                                                "gitmatica.message.lvc_project.merge_branch_fast_forward" :
                                                "gitmatica.message.lvc_project.merge_branch_merged",
                                        merge.sourceBranch(), merge.targetBranch(),
                                        LvcOperationCoordinator.regionCountText(result.regionCount()));
                                showLossyRemoteWarning(result);
                            },
                            e -> LvcGuiMessages.showTaskError(Operation.MERGE_BRANCH,
                                    "gitmatica.error.lvc_project.merge_branch_failed", e, true),
                            () -> LvcGuiMessages.show(MessageType.INFO,
                                    "gitmatica.message.lvc_project.task_aborted", "LVC Merge Branch")
                    )
            );
            LvcTaskScheduling.scheduleClient(task);
            LvcDiagnostics.debug("LVC remote merge restore scheduled repo='{}' source='{}' target='{}' commit='{}' previousHead='{}'",
                    controller.gui.repositoryDirectory, merge.sourceBranch(), merge.targetBranch(), merge.commitId(),
                    merge.previousHead());
        }
        catch (Exception e)
        {
            LvcTaskRegistry.release(handle);
            LvcGuiMessages.showTaskError(Operation.MERGE_BRANCH, "gitmatica.error.lvc_project.merge_branch_failed", e);
        }
    }

    private static void validateRemoteMergeApplyReady(Level restoreWorld) throws Exception
    {
        if (LvcWorldBackend.resolve(restoreWorld) != LvcWorldBackend.DIRECT)
        {
            LvcRemoteServerApplyTask.validateRemoteApplyReady(restoreWorld);
        }
    }

    private static void showLossyRemoteWarning(LvcRemoteServerApplyTask.Result result)
    {
        if (result.lossy())
        {
            LvcGuiMessages.show(MessageType.WARNING, "gitmatica.message.lvc_project.lossy_command_apply");
        }
    }

    @FunctionalInterface
    private interface MergeStep
    {
        LvcBranchMergeResult run() throws Exception;
    }
}
