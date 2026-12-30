package me.arnavpmr.lvc.litematica.gui;

import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;

import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;

public final class LvcUnsavedChanges
{
    private LvcUnsavedChanges()
    {
    }

    /** Lets the person save or discard first; proceed then starts over, so it checks the world again. */
    static void ask(GuiLvcProjectController controller, String operationName, String nextStep, Runnable proceed)
    {
        LvcDiagnostics.debug("LVC world mutation blocked by unsaved changes operation='{}' repo='{}'",
                operationName, controller.gui.repositoryDirectory);
        Runnable next = inSameWorld(() -> Minecraft.getInstance().schedule(() -> LvcBusyOperation.resume(proceed)));
        GuiBase.openGui(new GuiLvcUnsavedChangesDialog(
                LvcOperationCoordinator.confirmParent(controller),
                nextStep,
                saveBlockedKey(controller),
                () -> controller.openCommitMessageDialog(next),
                () ->
                {
                    if (!controller.promptPendingInterruptedOperationIfNeeded())
                    {
                        LvcAreaWorkflow.discardWithoutConfirming(controller, next);
                    }
                }
        ));
    }

    static void afterSave(boolean lossy, @Nullable Runnable next)
    {
        if (next == null)
        {
            return;
        }

        // The version just saved lacks chest contents and entities, so replacing the world now would lose them.
        if (lossy)
        {
            LvcGuiMessages.show(MessageType.WARNING, "gitmatica.message.lvc_project.unsaved_changes.stopped_lossy");
            return;
        }

        next.run();
    }

    public static Runnable inSameWorld(Runnable action)
    {
        Objects.requireNonNull(action, "action");
        long epoch = LvcTaskRegistry.currentWorldEpoch();
        return () ->
        {
            if (LvcTaskRegistry.isCurrentWorldEpoch(epoch))
            {
                action.run();
            }
        };
    }

    @Nullable
    private static String saveBlockedKey(GuiLvcProjectController controller)
    {
        try
        {
            return LvcGitBranchOps.isDetachedHead(controller.gui.repositoryDirectory) ?
                    "gitmatica.gui.message.lvc_project.unsaved_changes.save_detached" : null;
        }
        catch (Exception e)
        {
            LvcDiagnostics.warn("Could not tell whether a version can be saved repo='{}' error='{}'",
                    controller.gui.repositoryDirectory, e.getMessage());
            return "gitmatica.gui.message.lvc_project.unsaved_changes.save_unknown";
        }
    }
}
