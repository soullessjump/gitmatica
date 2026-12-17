package me.arnavpmr.lvc.litematica.gui;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import me.arnavpmr.lvc.core.compare.LvcComparePlan;
import me.arnavpmr.lvc.core.compare.LvcVersionPair;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.litematica.compare.LvcVersionCompare;

import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;

final class LvcVersionCompareActions
{
    private LvcVersionCompareActions()
    {
    }

    static void withWorld(GuiLvcProjectController controller, LvcCommitInfo commit)
    {
        start(() -> Optional.of(LvcComparePlan.withWorld(controller.gui.repositoryDirectory, commit.id())));
    }

    static void withPrevious(GuiLvcProjectController controller, LvcCommitInfo commit)
    {
        Path repository = controller.gui.repositoryDirectory;
        start(() ->
        {
            Optional<LvcVersionPair> pair = LvcVersionPair.withPrevious(repository, commit.id());
            return pair.isEmpty() ? Optional.empty() : Optional.of(LvcComparePlan.versions(repository, pair.get()));
        });
    }

    static void chooseOther(GuiLvcProjectController controller, LvcCommitInfo commit)
    {
        Path repository = controller.gui.repositoryDirectory;
        List<LvcCommitInfo> others = controller.gui.historyForLookup().stream().filter(other -> !other.id().equals(commit.id())).toList();

        if (others.isEmpty())
        {
            LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.version_compare.only_version");
            return;
        }

        GuiBase.openGui(new GuiLvcCompareVersionDialog(controller.gui, others, other -> start(() ->
                Optional.of(LvcComparePlan.versions(repository, LvcVersionPair.of(repository, commit.id(), other.id()))))));
    }

    private static void start(PlanSource source)
    {
        try
        {
            Optional<LvcComparePlan> plan = source.read();

            if (plan.isPresent())
            {
                GuiBase.openGui(null);
                LvcVersionCompare.start(plan.get());
            }
        }
        catch (Exception e)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.version_compare.failed", e.getMessage());
        }
    }

    @FunctionalInterface
    private interface PlanSource
    {
        Optional<LvcComparePlan> read() throws Exception;
    }
}
