package me.arnavpmr.lvc.litematica.gui;

import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcVersionSteps;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.core.semantic.LvcSemanticScanResult;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.LvcFriendlyErrors.Operation;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.litematica.task.LvcRemoteServerApplyTask;
import me.arnavpmr.lvc.litematica.task.LvcSemanticCheckoutTask;
import me.arnavpmr.lvc.litematica.task.LvcSemanticScanTask;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.task.LvcTaskScheduling;
import me.arnavpmr.lvc.mc.world.LvcWorldAccess;
import me.arnavpmr.lvc.litematica.world.LvcWorldBackend;
import me.arnavpmr.lvc.litematica.config.LvcConfigs;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.StringUtils;

final class LvcCheckoutWorkflow
{
    private LvcCheckoutWorkflow()
    {
    }

    static void promptCheckoutCommit(GuiLvcProjectController controller, LvcCommitInfo commit)
    {
        promptCheckoutCommit(controller, commit, false);
    }

    private static void promptCheckoutCommit(GuiLvcProjectController controller, LvcCommitInfo commit, boolean confirmed)
    {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
            return;
        }

        Optional<LvcOperationHandle> handle = LvcOperationCoordinator.acquire(controller, "LVC Checkout",
                () -> promptCheckoutCommit(controller, commit, confirmed));

        if (handle.isEmpty())
        {
            return;
        }

        try
        {
            CheckoutTarget target = CheckoutTarget.commit(commit, confirmed, () -> promptCheckoutCommit(controller, commit, true));

            if (rejectAlreadyLoaded(controller, handle.get(), target))
            {
                return;
            }

            LvcWorldBackend backend = LvcWorldBackend.resolve(minecraft.level);

            if (backend != LvcWorldBackend.DIRECT)
            {
                scheduleRemoteCheckoutPreflight(controller, handle.get(), minecraft.level, target);
                return;
            }

            Level restoreWorld = LvcWorldAccess.resolveSemanticRestoreWorld(minecraft.level);
            scheduleCheckoutPreflight(controller, handle.get(), restoreWorld, target);
        }
        catch (Exception e)
        {
            LvcTaskRegistry.release(handle.get());
            LvcGuiMessages.showTaskError(Operation.CHECKOUT, "gitmatica.error.lvc_project.checkout_failed", e);
        }
    }

    static void checkoutCommit(GuiLvcProjectController controller, LvcCommitInfo commit)
    {
        promptCheckoutCommit(controller, commit);
    }

    static void promptCheckoutBranch(GuiLvcProjectController controller, String branchName)
    {
        promptCheckoutBranch(controller, branchName, false);
    }

    private static void promptCheckoutBranch(GuiLvcProjectController controller, String branchName, boolean confirmed)
    {
        if (LvcBusyOperation.blocks(() -> promptCheckoutBranch(controller, branchName, confirmed)))
        {
            controller.gui.syncBranchDropdownSelection();
            return;
        }

        if (branchName == null || branchName.isBlank())
        {
            controller.gui.syncBranchDropdownSelection();
            return;
        }

        String trimmedBranchName = branchName.trim();

        try
        {
            String targetCommitId = LvcGitBranchOps.localBranchTipCommitId(controller.gui.repositoryDirectory, trimmedBranchName);
            CheckoutTarget target = CheckoutTarget.branch(trimmedBranchName, targetCommitId, confirmed,
                    () -> promptCheckoutBranch(controller, branchName, true));

            if (target.isAlreadyLoaded(controller))
            {
                controller.gui.syncBranchDropdownSelection();
                controller.showAlreadyAtVersion(targetCommitId);
                return;
            }

            if (LvcGitBranchOps.headMatchesCommit(controller.gui.repositoryDirectory, targetCommitId))
            {
                checkoutBranchWithoutRestore(controller, trimmedBranchName);
                return;
            }

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.level == null)
            {
                controller.gui.syncBranchDropdownSelection();
                LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
                return;
            }

            Optional<LvcOperationHandle> handle = LvcOperationCoordinator.acquire(controller, "LVC Checkout Branch",
                    () -> promptCheckoutBranch(controller, branchName, confirmed));

            if (handle.isEmpty())
            {
                controller.gui.syncBranchDropdownSelection();
                return;
            }

            LvcWorldBackend backend = LvcWorldBackend.resolve(minecraft.level);

            if (backend != LvcWorldBackend.DIRECT)
            {
                scheduleRemoteCheckoutPreflight(controller, handle.get(), minecraft.level, target);
                return;
            }

            Level restoreWorld = LvcWorldAccess.resolveSemanticRestoreWorld(minecraft.level);
            scheduleCheckoutPreflight(controller, handle.get(), restoreWorld, target);
        }
        catch (Exception e)
        {
            controller.gui.syncBranchDropdownSelection();
            LvcGuiMessages.showTaskError(Operation.CHECKOUT_BRANCH, "gitmatica.error.lvc_project.checkout_failed", e);
            LvcDiagnostics.debug("LVC branch checkout failed before preflight branch='{}' error='{}'",
                    trimmedBranchName, e.getMessage());
        }
    }

    private static void checkoutBranchWithoutRestore(GuiLvcProjectController controller, String branchName)
    {
        try
        {
            LvcGitBranchOps.checkoutBranchToWorkingTree(controller.gui.repositoryDirectory, branchName);

            if (LvcTrackingOverlayService.isCurrentTrackingOverlayLoaded(controller.gui.repositoryDirectory))
            {
                controller.focusTrackingOverlay();
            }
            else
            {
                controller.loadTrackingOverlay();
            }

            controller.refreshRepositoryState();
            controller.gui.refreshHistory();
            controller.gui.initGui();
            showLoaded(controller);
            LvcDiagnostics.debug("LVC branch checkout completed without restore repo='{}' branch='{}'",
                    controller.gui.repositoryDirectory, branchName);
        }
        catch (Exception e)
        {
            controller.gui.syncBranchDropdownSelection();
            LvcGuiMessages.showTaskError(Operation.CHECKOUT_BRANCH, "gitmatica.error.lvc_project.checkout_failed", e);
            LvcDiagnostics.debug("LVC branch checkout without restore failed repo='{}' branch='{}' error='{}'",
                    controller.gui.repositoryDirectory, branchName, e.getMessage());
        }
    }

    private static void scheduleCheckoutPreflight(GuiLvcProjectController controller, LvcOperationHandle handle,
                                                  Level restoreWorld, CheckoutTarget target)
    {
        LvcSemanticCheckoutTask.Preflight task = new LvcSemanticCheckoutTask.Preflight(
                handle,
                controller.gui.repositoryDirectory,
                restoreWorld,
                target.commitId(),
                LvcTaskCallbacks.of(
                        result -> handleCheckoutPreflight(controller, handle, target, result),
                        e ->
                        {
                            target.syncBranchDropdownIfNeeded(controller);
                            LvcGuiMessages.showTaskError(target.operation(), "gitmatica.error.lvc_project.checkout_failed", e);
                        },
                        () ->
                        {
                            target.syncBranchDropdownIfNeeded(controller);
                            LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted", target.taskName());
                        }
                )
        );
        LvcOperationCoordinator.scheduleStarted(restoreWorld, task, target.taskName());
    }

    private static void scheduleRemoteCheckoutPreflight(GuiLvcProjectController controller, LvcOperationHandle handle,
                                                        Level world, CheckoutTarget target)
    {
        LvcSemanticScanTask[] taskRef = new LvcSemanticScanTask[1];
        LvcSemanticScanTask task = new LvcSemanticScanTask(
                handle,
                controller.gui.repositoryDirectory,
                world,
                LvcTaskCallbacks.of(
                        result -> handleRemoteCheckoutPreflight(controller, handle, world, target, result,
                                taskRef[0].furnaceXpCleanupCandidates()),
                        e ->
                        {
                            target.syncBranchDropdownIfNeeded(controller);
                            LvcGuiMessages.showTaskError(target.operation(), "gitmatica.error.lvc_project.checkout_failed", e);
                        },
                        () ->
                        {
                            target.syncBranchDropdownIfNeeded(controller);
                            LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted", target.taskName());
                        }
                ),
                false,
                true
        );
        taskRef[0] = task;
        LvcTaskScheduling.scheduleClient(task);
    }

    private static void handleRemoteCheckoutPreflight(GuiLvcProjectController controller, LvcOperationHandle handle,
                                                      Level world, CheckoutTarget target,
                                                      LvcSemanticScanResult scan,
                                                      List<BlockPos> furnaceXpCleanupCandidates)
    {
        try
        {
            if (scan.unknownChunks() > 0)
            {
                LvcTaskRegistry.release(handle);
                target.syncBranchDropdownIfNeeded(controller);
                LvcGuiMessages.showUnloadedTrackedChunks(target.operation(),
                        "gitmatica.error.lvc_project.checkout_failed", scan.unknownChunks());
                return;
            }

            boolean gitDirty = LvcGitBranchOps.hasUncommittedChanges(controller.gui.repositoryDirectory);

            if (!scan.clean() || gitDirty)
            {
                LvcTaskRegistry.release(handle);
                target.syncBranchDropdownIfNeeded(controller);
                LvcDiagnostics.debug("LVC remote checkout preflight dirty repo='{}' changedChunks={} addedChunks={} removedChunks={} gitDirty={}",
                        controller.gui.repositoryDirectory, scan.changedChunks(), scan.addedChunks(),
                        scan.removedChunks(), gitDirty);
                LvcUnsavedChanges.ask(controller, target.taskName(), target.nextStep(), target.proceed());
                return;
            }

            openRemoteCheckoutConfirm(controller, handle, world, target, furnaceXpCleanupCandidates);
        }
        catch (Exception e)
        {
            LvcTaskRegistry.release(handle);
            target.syncBranchDropdownIfNeeded(controller);
            LvcGuiMessages.showTaskError(target.operation(), "gitmatica.error.lvc_project.checkout_failed", e);
        }
    }

    private static void handleCheckoutPreflight(GuiLvcProjectController controller, LvcOperationHandle handle,
                                                CheckoutTarget target,
                                                LvcSemanticCheckoutTask.PreflightResult result)
    {
        LvcDiagnostics.debug("LVC Checkout preflight result commit={} branch='{}' gitDirty={} currentChangedBlocks={} currentChangedChunks={} targetChangedBlocks={} targetChangedChunks={}",
                target.commitId(), target.branchName() == null ? "<none>" : target.branchName(),
                result.gitChanges(), result.currentDiff().changedBlocks(), result.currentDiff().changedChunks(),
                result.targetDiff().changedBlocks(), result.targetDiff().changedChunks());

        if (result.hasUncommittedChanges())
        {
            result.prepared().close();
            LvcTaskRegistry.release(handle);
            target.syncBranchDropdownIfNeeded(controller);
            LvcUnsavedChanges.ask(controller, target.taskName(), target.nextStep(), target.proceed());
            return;
        }

        openCheckoutConfirm(controller, handle, result.prepared(), target);
    }

    private static boolean rejectAlreadyLoaded(GuiLvcProjectController controller, LvcOperationHandle handle,
                                               CheckoutTarget target) throws IOException
    {
        if (!target.isAlreadyLoaded(controller))
        {
            return false;
        }

        LvcTaskRegistry.release(handle);
        target.syncBranchDropdownIfNeeded(controller);
        controller.showAlreadyAtVersion(target.commitId());
        return true;
    }

    private static void openCheckoutConfirm(GuiLvcProjectController controller, LvcOperationHandle handle,
                                            LvcSemanticCheckoutTask.PreparedCheckout prepared, CheckoutTarget target)
    {
        if (target.confirmed() || !LvcConfigs.Generic.SHOW_CHECKOUT_WARNING.getBooleanValue())
        {
            LvcDiagnostics.debug("LVC Checkout confirmation skipped repo='{}' target='{}'",
                    controller.gui.repositoryDirectory, target.displayName());
            schedulePreparedCheckout(controller, handle, prepared, target);
            return;
        }

        GuiBase.openGui(new GuiLvcWarningConfirmDialog(
                LvcOperationCoordinator.confirmParent(controller),
                "gitmatica.gui.title.lvc_project.confirm_checkout",
                "gitmatica.gui.message.lvc_project.confirm_checkout",
                LvcConfigs.Generic.SHOW_CHECKOUT_WARNING,
                target.taskName(),
                () -> schedulePreparedCheckout(controller, handle, prepared, target),
                () ->
                {
                    prepared.close();
                    LvcTaskRegistry.release(handle);
                    target.syncBranchDropdownIfNeeded(controller);
                }
        ));
    }

    private static void openRemoteCheckoutConfirm(GuiLvcProjectController controller, LvcOperationHandle handle,
                                                  Level world, CheckoutTarget target,
                                                  List<BlockPos> furnaceXpCleanupCandidates)
    {
        if (target.confirmed() || !LvcConfigs.Generic.SHOW_CHECKOUT_WARNING.getBooleanValue())
        {
            LvcDiagnostics.debug("LVC remote Checkout confirmation skipped repo='{}' target='{}'",
                    controller.gui.repositoryDirectory, target.displayName());
            scheduleRemoteCheckout(controller, handle, world, target, furnaceXpCleanupCandidates);
            return;
        }

        GuiBase.openGui(new GuiLvcWarningConfirmDialog(
                LvcOperationCoordinator.confirmParent(controller),
                "gitmatica.gui.title.lvc_project.confirm_checkout",
                "gitmatica.gui.message.lvc_project.confirm_checkout",
                LvcConfigs.Generic.SHOW_CHECKOUT_WARNING,
                target.taskName(),
                () -> scheduleRemoteCheckout(controller, handle, world, target, furnaceXpCleanupCandidates),
                () ->
                {
                    LvcTaskRegistry.release(handle);
                    target.syncBranchDropdownIfNeeded(controller);
                }
        ));
    }

    private static void schedulePreparedCheckout(GuiLvcProjectController controller, LvcOperationHandle handle,
                                                 LvcSemanticCheckoutTask.PreparedCheckout prepared,
                                                 CheckoutTarget target)
    {
        try
        {
            controller.removeTrackingOverlay();
            LvcSemanticCheckoutTask.Apply task = new LvcSemanticCheckoutTask.Apply(
                    handle,
                    prepared,
                    target.branchName(),
                    LvcTaskCallbacks.of(
                            result ->
                            {
                                controller.loadTrackingOverlay();
                                if (!target.reattachIfNeeded(controller))
                                {
                                    return;
                                }

                                controller.gui.initGui();
                                target.showSuccess(controller);
                            },
                            e ->
                            {
                                target.syncBranchDropdownIfNeeded(controller);
                                LvcGuiMessages.showTaskError(target.operation(), "gitmatica.error.lvc_project.checkout_failed", e, true);
                            },
                            () ->
                            {
                                target.syncBranchDropdownIfNeeded(controller);
                                LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted", target.taskName());
                            }
                    )
            );
            LvcTaskScheduling.scheduleForWorld(prepared.world(), task);
        }
        catch (Exception e)
        {
            prepared.close();
            LvcTaskRegistry.release(handle);
            target.syncBranchDropdownIfNeeded(controller);
            LvcGuiMessages.showTaskError(target.operation(), "gitmatica.error.lvc_project.checkout_failed", e);
        }
    }

    private static void scheduleRemoteCheckout(GuiLvcProjectController controller, LvcOperationHandle handle,
                                               Level world, CheckoutTarget target,
                                               List<BlockPos> furnaceXpCleanupCandidates)
    {
        try
        {
            controller.removeTrackingOverlay();
            LvcRemoteServerApplyTask task = LvcRemoteServerApplyTask.checkout(
                    handle,
                    controller.gui.repositoryDirectory,
                    world,
                    target.commitId(),
                    target.branchName(),
                    furnaceXpCleanupCandidates,
                    LvcTaskCallbacks.of(
                            result ->
                            {
                                controller.loadTrackingOverlay();
                                if (!target.reattachIfNeeded(controller))
                                {
                                    return;
                                }

                                controller.gui.initGui();
                                target.showSuccess(controller);
                                showLossyRemoteWarning(result);
                            },
                            e ->
                            {
                                target.syncBranchDropdownIfNeeded(controller);
                                LvcGuiMessages.showTaskError(target.operation(), "gitmatica.error.lvc_project.checkout_failed", e, true);
                            },
                            () ->
                            {
                                target.syncBranchDropdownIfNeeded(controller);
                                LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted", target.taskName());
                            }
                    )
            );
            LvcTaskScheduling.scheduleClient(task);
        }
        catch (Exception e)
        {
            LvcTaskRegistry.release(handle);
            target.syncBranchDropdownIfNeeded(controller);
            LvcGuiMessages.showTaskError(target.operation(), "gitmatica.error.lvc_project.checkout_failed", e);
        }
    }

    private static void showLossyRemoteWarning(LvcRemoteServerApplyTask.Result result)
    {
        if (result.lossy())
        {
            LvcGuiMessages.show(MessageType.WARNING, "gitmatica.message.lvc_project.lossy_command_apply");
        }
    }

    private static void showLoaded(GuiLvcProjectController controller) throws IOException
    {
        LvcVersionSteps.Loaded loaded = LvcVersionSteps.loaded(controller.gui.repositoryDirectory);
        LvcCommitInfo version = loaded.version();

        if (loaded.branch() == null)
        {
            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.loaded_elsewhere", version.shortId(), version.message());
            return;
        }

        LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.loaded", loaded.branch(), version.shortId(), version.message());
    }

    private record CheckoutTarget(String commitId, String displayName, @Nullable String branchName, boolean branchSwitch,
                                  String nextStep, boolean confirmed, Runnable proceed)
    {
        private static CheckoutTarget commit(LvcCommitInfo commit, boolean confirmed, Runnable proceed)
        {
            return new CheckoutTarget(commit.id(), commit.shortId(), null, false,
                    StringUtils.translate("gitmatica.gui.label.lvc_project.next_step.load_version", commit.shortId(), commit.message()),
                    confirmed, proceed);
        }

        private static CheckoutTarget branch(String branchName, String commitId, boolean confirmed, Runnable proceed)
        {
            return new CheckoutTarget(commitId, branchName, branchName, true,
                    StringUtils.translate("gitmatica.gui.label.lvc_project.next_step.switch_branch", branchName),
                    confirmed, proceed);
        }

        private String taskName()
        {
            return this.branchSwitch ? "LVC Checkout Branch" : "LVC Checkout";
        }

        private Operation operation()
        {
            return this.branchSwitch ? Operation.CHECKOUT_BRANCH : Operation.CHECKOUT;
        }

        private boolean isAlreadyLoaded(GuiLvcProjectController controller) throws IOException
        {
            return this.branchSwitch ?
                    controller.isBranchAlreadyLoaded(this.branchName, this.commitId) :
                    controller.isVersionAlreadyLoaded(this.commitId);
        }

        private boolean reattachIfNeeded(GuiLvcProjectController controller)
        {
            if (this.branchSwitch)
            {
                return true;
            }

            try
            {
                LvcGitBranchOps.reattachHeadToBranchIfAtTip(controller.gui.repositoryDirectory,
                        controller.gui.checkoutBranchName);
                return true;
            }
            catch (Exception e)
            {
                LvcGuiMessages.showTaskError(this.operation(), "gitmatica.error.lvc_project.checkout_failed", e);
                return false;
            }
        }

        private void showSuccess(GuiLvcProjectController controller)
        {
            try
            {
                showLoaded(controller);
            }
            catch (IOException e)
            {
                LvcGuiMessages.showTaskError(this.operation(), "gitmatica.error.lvc_project.history_failed", e);
            }
        }

        private void syncBranchDropdownIfNeeded(GuiLvcProjectController controller)
        {
            if (this.branchSwitch)
            {
                controller.gui.syncBranchDropdownSelection();
            }
        }
    }
}
