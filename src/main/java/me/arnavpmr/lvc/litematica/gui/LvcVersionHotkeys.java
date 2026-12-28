package me.arnavpmr.lvc.litematica.gui;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.LvcFriendlyErrors.Operation;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.core.git.LvcVersionSteps;
import me.arnavpmr.lvc.litematica.config.LvcHotkeys;

import fi.dy.masa.malilib.config.options.ConfigHotkey;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.hotkeys.IKeybind;

final class LvcVersionHotkeys
{
    private static final Map<ConfigHotkey, Consumer<GuiLvcProjectController>> ACTIONS = Map.of(
            LvcHotkeys.PREVIOUS_VERSION, controller -> stepVersion(controller, true),
            LvcHotkeys.NEXT_VERSION, controller -> stepVersion(controller, false),
            LvcHotkeys.PREVIOUS_BRANCH, controller -> stepBranch(controller, true),
            LvcHotkeys.NEXT_BRANCH, controller -> stepBranch(controller, false),
            LvcHotkeys.CREATE_BRANCH, controller -> controller.branchActions.promptCreateBranch()
    );

    private LvcVersionHotkeys()
    {
    }

    @Nullable
    static Consumer<GuiLvcProjectController> actionOf(IKeybind keybind)
    {
        return ACTIONS.entrySet().stream()
                .filter(entry -> entry.getKey().getKeybind() == keybind)
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    private static void stepVersion(GuiLvcProjectController controller, boolean older)
    {
        try
        {
            Optional<LvcCommitInfo> target = LvcVersionSteps.neighbor(controller.gui.repositoryDirectory, older);

            if (target.isEmpty())
            {
                LvcGuiMessages.show(MessageType.INFO, older ? "gitmatica.message.lvc_project.no_older_version" :
                        "gitmatica.message.lvc_project.no_newer_version", controller.gui.checkoutBranchName);
                return;
            }

            controller.checkoutCommit(target.get());
        }
        catch (IOException e)
        {
            LvcGuiMessages.showTaskError(Operation.CHECKOUT, "gitmatica.error.lvc_project.checkout_failed", e);
        }
    }

    private static void stepBranch(GuiLvcProjectController controller, boolean previous)
    {
        if (controller.promptPendingInterruptedOperationIfNeeded())
        {
            return;
        }

        String current = controller.gui.currentBranchDropdownName();
        LvcVersionSteps.neighborBranch(controller.gui.branchNames, current, previous).ifPresentOrElse(
                branch -> LvcCheckoutWorkflow.promptCheckoutBranch(controller, branch),
                () -> LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.only_one_branch", current));
    }
}
