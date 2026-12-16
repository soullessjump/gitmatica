package me.arnavpmr.lvc.litematica.gui;

import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import java.util.List;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.StringUtils;

final class LvcBranchActions
{
    private final GuiLvcProjectController controller;

    LvcBranchActions(GuiLvcProjectController controller)
    {
        this.controller = controller;
    }

    void handleBranchMenuAction(LvcBranchMenuAction action)
    {
        this.controller.gui.closeActionMenu();

        if (this.controller.promptPendingInterruptedOperationIfNeeded())
        {
            return;
        }

        LvcDiagnostics.debug("GuiLvcProjectManager: branch action selected repo='{}' action='{}'", this.controller.gui.repositoryDirectory, action);

        switch (action)
        {
            case CREATE -> this.promptCreateBranch();
            case DELETE -> this.promptDeleteBranch();
            case RENAME -> this.promptRenameBranch();
            case MERGE -> this.promptMergeBranch();
        }
    }

    void promptCreateBranchAt(LvcCommitInfo commit)
    {
        this.controller.gui.blurBranchOverlayInputs();
        GuiBase.openGui(new GuiLvcTextInputDialog(
                256,
                "gitmatica.gui.title.lvc_project.create_branch_at",
                "",
                this.controller.gui,
                this::validateCreateBranchName,
                (java.util.function.Consumer<String>) name -> this.createBranchAt(commit, name),
                -1
        ));
    }

    private void createBranchAt(LvcCommitInfo commit, String branchName)
    {
        try
        {
            String created = LvcGitBranchOps.createBranchAt(this.controller.gui.repositoryDirectory, branchName, commit.id());
            this.controller.refreshRepositoryState();
            this.controller.gui.initGui();
            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.branch_created_at", created, commit.shortId());
        }
        catch (Exception e)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.create_branch_failed", e.getMessage());
        }
    }

    private void promptCreateBranch()
    {
        if (LvcTaskRegistry.hasActiveOperation())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running", LvcTaskRegistry.activeOperationName());
            return;
        }

        this.controller.gui.blurBranchOverlayInputs();
        GuiBase.openGui(new GuiLvcTextInputDialog(
                256,
                "gitmatica.gui.title.lvc_project.create_branch",
                "",
                this.controller.gui,
                this::validateCreateBranchName,
                (java.util.function.Consumer<String>) this::createBranch,
                -1
        ));
    }

    private void promptDeleteBranch()
    {
        if (LvcTaskRegistry.hasActiveOperation())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running", LvcTaskRegistry.activeOperationName());
            return;
        }

        List<String> branches = this.deletableBranchNames();

        if (branches.isEmpty())
        {
            LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.delete_branch_no_candidates");
            return;
        }

        LvcDiagnostics.debug("GuiLvcProjectManager: opening delete branch dialog repo='{}' candidates={}", this.controller.gui.repositoryDirectory, branches.size());
        this.controller.gui.blurBranchOverlayInputs();
        GuiBase.openGui(new GuiLvcDeleteBranchDialog(this.controller, branches));
    }

    private void promptRenameBranch()
    {
        if (LvcTaskRegistry.hasActiveOperation())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running", LvcTaskRegistry.activeOperationName());
            return;
        }

        List<String> branches = this.renameableBranchNames();

        if (branches.isEmpty())
        {
            LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.rename_branch_no_candidates");
            return;
        }

        LvcDiagnostics.debug("GuiLvcProjectManager: opening rename branch dialog repo='{}' candidates={}", this.controller.gui.repositoryDirectory, branches.size());
        this.controller.gui.blurBranchOverlayInputs();
        GuiBase.openGui(new GuiLvcRenameBranchDialog(this.controller, branches, this.attachedHeadBranchName()));
    }

    private void promptMergeBranch()
    {
        if (LvcTaskRegistry.hasActiveOperation())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running", LvcTaskRegistry.activeOperationName());
            return;
        }

        if (this.controller.gui.detachedHead)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.merge_branch_detached");
            return;
        }

        List<String> branches = this.mergeableBranchNames();

        if (branches.isEmpty())
        {
            LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.merge_branch_no_candidates");
            return;
        }

        LvcDiagnostics.debug("GuiLvcProjectManager: opening merge branch dialog repo='{}' candidates={}", this.controller.gui.repositoryDirectory, branches.size());
        this.controller.gui.blurBranchOverlayInputs();
        GuiBase.openGui(new GuiLvcMergeBranchDialog(this.controller, branches));
    }

    boolean createBranch(String branchName)
    {
        try
        {
            String normalizedBranchName = LvcGitBranchOps.createAndCheckoutBranch(this.controller.gui.repositoryDirectory, branchName);

            this.controller.refreshRepositoryState();
            this.controller.gui.refreshHistory();
            this.controller.gui.initGui();
            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.branch_created", normalizedBranchName);
            LvcDiagnostics.debug("GuiLvcProjectManager: created branch repo='{}' branch='{}'", this.controller.gui.repositoryDirectory, normalizedBranchName);
            return true;
        }
        catch (Exception e)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.create_branch_failed", e.getMessage());
            LvcDiagnostics.debug("GuiLvcProjectManager: create branch failed repo='{}' input='{}' error='{}'", this.controller.gui.repositoryDirectory, branchName, e.getMessage());
            return false;
        }
    }

    @Nullable
    String validateCreateBranchName(String branchName)
    {
        if (branchName == null || branchName.isBlank())
        {
            LvcDiagnostics.debug("GuiLvcProjectManager: create branch validation failed repo='{}' input='{}' error='missing name'",
                    this.controller.gui.repositoryDirectory, branchName);
            return StringUtils.translate("gitmatica.error.lvc_project.branch_name_required");
        }

        try
        {
            LvcGitBranchOps.validateNewBranchName(this.controller.gui.repositoryDirectory, branchName);
            return null;
        }
        catch (IllegalArgumentException e)
        {
            LvcDiagnostics.debug("GuiLvcProjectManager: create branch validation failed repo='{}' input='{}' error='{}'",
                    this.controller.gui.repositoryDirectory, branchName, e.getMessage());
            return e.getMessage();
        }
        catch (Exception e)
        {
            LvcDiagnostics.debug("GuiLvcProjectManager: create branch validation deferred to runtime repo='{}' input='{}' error='{}'",
                    this.controller.gui.repositoryDirectory, branchName, e.getMessage());
            return null;
        }
    }

    @Nullable
    String deleteBranch(@Nullable String branchName)
    {
        if (LvcTaskRegistry.hasActiveOperation())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running", LvcTaskRegistry.activeOperationName());
            return null;
        }

        if (branchName == null || branchName.isBlank())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.delete_branch_required");
            return null;
        }

        try
        {
            String deletedBranchName = LvcGitBranchOps.deleteBranch(this.controller.gui.repositoryDirectory, branchName);

            this.controller.refreshRepositoryState();
            this.controller.gui.refreshHistory();
            this.controller.gui.initGui();
            LvcDiagnostics.debug("GuiLvcProjectManager: deleted branch repo='{}' branch='{}'", this.controller.gui.repositoryDirectory, deletedBranchName);
            return deletedBranchName;
        }
        catch (Exception e)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.delete_branch_failed", e.getMessage());
            LvcDiagnostics.debug("GuiLvcProjectManager: delete branch failed repo='{}' input='{}' error='{}'", this.controller.gui.repositoryDirectory, branchName, e.getMessage());
            return null;
        }
    }

    boolean renameBranch(@Nullable String oldBranchName, String newBranchName)
    {
        if (LvcTaskRegistry.hasActiveOperation())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running", LvcTaskRegistry.activeOperationName());
            return false;
        }

        if (oldBranchName == null || oldBranchName.isBlank())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.rename_branch_required");
            return false;
        }

        if (newBranchName == null || newBranchName.isBlank())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.rename_branch_name_required");
            return false;
        }

        try
        {
            String renamedBranchName = LvcGitBranchOps.renameBranch(this.controller.gui.repositoryDirectory, oldBranchName, newBranchName);

            this.controller.refreshRepositoryState();
            this.controller.gui.refreshHistory();
            this.controller.gui.initGui();
            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.branch_renamed", oldBranchName, renamedBranchName);
            LvcDiagnostics.debug("GuiLvcProjectManager: renamed branch repo='{}' old='{}' new='{}'", this.controller.gui.repositoryDirectory, oldBranchName, renamedBranchName);
            return true;
        }
        catch (Exception e)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.rename_branch_failed", e.getMessage());
            LvcDiagnostics.debug("GuiLvcProjectManager: rename branch failed repo='{}' old='{}' new='{}' error='{}'", this.controller.gui.repositoryDirectory, oldBranchName, newBranchName, e.getMessage());
            return false;
        }
    }

    @Nullable
    String validateRenameBranchInputs(@Nullable String oldBranchName, String newBranchName)
    {
        if (oldBranchName == null || oldBranchName.isBlank())
        {
            LvcDiagnostics.debug("GuiLvcProjectManager: rename branch validation failed repo='{}' old='{}' new='{}' error='missing source'",
                    this.controller.gui.repositoryDirectory, oldBranchName, newBranchName);
            return StringUtils.translate("gitmatica.error.lvc_project.rename_branch_required");
        }

        if (newBranchName == null || newBranchName.isBlank())
        {
            LvcDiagnostics.debug("GuiLvcProjectManager: rename branch validation failed repo='{}' old='{}' new='{}' error='missing target'",
                    this.controller.gui.repositoryDirectory, oldBranchName, newBranchName);
            return StringUtils.translate("gitmatica.error.lvc_project.rename_branch_name_required");
        }

        if (oldBranchName.trim().equals(newBranchName.trim()))
        {
            LvcDiagnostics.debug("GuiLvcProjectManager: rename branch validation failed repo='{}' old='{}' new='{}' error='same name'",
                    this.controller.gui.repositoryDirectory, oldBranchName, newBranchName);
            return StringUtils.translate("gitmatica.error.lvc_project.rename_branch_same_name");
        }

        try
        {
            LvcGitBranchOps.validateNewBranchName(this.controller.gui.repositoryDirectory, newBranchName);
            return null;
        }
        catch (IllegalArgumentException e)
        {
            LvcDiagnostics.debug("GuiLvcProjectManager: rename branch validation failed repo='{}' old='{}' new='{}' error='{}'",
                    this.controller.gui.repositoryDirectory, oldBranchName, newBranchName, e.getMessage());
            return e.getMessage();
        }
        catch (Exception e)
        {
            LvcDiagnostics.debug("GuiLvcProjectManager: rename branch validation deferred to runtime repo='{}' old='{}' new='{}' error='{}'",
                    this.controller.gui.repositoryDirectory, oldBranchName, newBranchName, e.getMessage());
            return null;
        }
    }

    boolean mergeBranch(@Nullable String sourceBranchName)
    {
        if (sourceBranchName == null || sourceBranchName.isBlank())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.merge_branch_required");
            return false;
        }

        LvcMergeWorkflow.mergeBranch(this.controller, sourceBranchName);
        return true;
    }

    private List<String> deletableBranchNames()
    {
        String protectedBranch = this.controller.gui.detachedHead ? null : this.controller.gui.headPointerName;
        List<String> branches = new java.util.ArrayList<>();

        for (String branchName : this.controller.gui.branchNames)
        {
            if (branchName != null && !branchName.isBlank() && !branchName.equals(protectedBranch) && !branches.contains(branchName))
            {
                branches.add(branchName);
            }
        }

        return List.copyOf(branches);
    }

    private List<String> renameableBranchNames()
    {
        List<String> branches = new java.util.ArrayList<>();

        for (String branchName : this.controller.gui.branchNames)
        {
            if (branchName != null && !branchName.isBlank() && !branches.contains(branchName))
            {
                branches.add(branchName);
            }
        }

        return List.copyOf(branches);
    }

    private List<String> mergeableBranchNames()
    {
        String protectedBranch = this.controller.gui.detachedHead ? null : this.controller.gui.headPointerName;
        List<String> branches = new java.util.ArrayList<>();

        for (String branchName : this.controller.gui.branchNames)
        {
            if (branchName != null && !branchName.isBlank() && !branchName.equals(protectedBranch) && !branches.contains(branchName))
            {
                branches.add(branchName);
            }
        }

        return List.copyOf(branches);
    }

    @Nullable
    private String attachedHeadBranchName()
    {
        if (this.controller.gui.detachedHead || this.controller.gui.headPointerName == null || this.controller.gui.headPointerName.isBlank())
        {
            return null;
        }

        return this.controller.gui.headPointerName;
    }
}
