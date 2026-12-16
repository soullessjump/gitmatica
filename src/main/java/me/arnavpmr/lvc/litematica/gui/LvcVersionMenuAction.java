package me.arnavpmr.lvc.litematica.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcActionMenu;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;

import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.StringUtils;

enum LvcVersionMenuAction
{
    LOAD("gitmatica.gui.button.lvc_project.version_menu.load", false),
    SOFT_LOAD("gitmatica.gui.button.lvc_project.version_menu.soft_load", false),
    EXPORT("gitmatica.gui.button.lvc_project.version_menu.export", false),
    BRANCH_HERE("gitmatica.gui.button.lvc_project.version_menu.branch_here", false),
    COPY_ID("gitmatica.gui.button.lvc_project.version_menu.copy_id", false),
    DELETE_LATEST("gitmatica.gui.button.lvc_project.version_menu.delete_latest", true);

    private final String translationKey;
    private final boolean warning;

    LvcVersionMenuAction(String translationKey, boolean warning)
    {
        this.translationKey = translationKey;
        this.warning = warning;
    }

    static List<WidgetLvcActionMenu.Entry<LvcVersionMenuAction>> entries(boolean canDeleteLatest)
    {
        List<WidgetLvcActionMenu.Entry<LvcVersionMenuAction>> entries = new ArrayList<>();

        for (LvcVersionMenuAction action : values())
        {
            if (action != DELETE_LATEST || canDeleteLatest)
            {
                entries.add(new WidgetLvcActionMenu.Entry<>(action, StringUtils.translate(action.translationKey), action.warning));
            }
        }

        return entries;
    }

    void run(GuiLvcProjectController controller, LvcCommitInfo commit)
    {
        if (this == COPY_ID)
        {
            Minecraft.getInstance().keyboardHandler.setClipboard(commit.id());
            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project.version_id_copied", commit.shortId());
            return;
        }

        if (LvcTaskRegistry.hasActiveOperation())
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running", LvcTaskRegistry.activeOperationName());
            return;
        }

        if (controller.promptPendingInterruptedOperationIfNeeded())
        {
            return;
        }

        switch (this)
        {
            case LOAD -> controller.promptCheckoutSelectedCommit();
            case SOFT_LOAD -> controller.softLoadSelectedCommit();
            case EXPORT -> controller.exportSelectedCommit();
            case BRANCH_HERE -> controller.branchActions.promptCreateBranchAt(commit);
            case DELETE_LATEST -> controller.promptDeleteLatestVersion(commit);
            case COPY_ID ->
            {
            }
        }
    }
}
