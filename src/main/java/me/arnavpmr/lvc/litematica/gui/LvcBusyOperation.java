package me.arnavpmr.lvc.litematica.gui;

import java.util.Optional;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import net.minecraft.client.Minecraft;

import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.GuiUtils;

public final class LvcBusyOperation
{
    private static boolean resuming;

    private LvcBusyOperation()
    {
    }

    /** True when something else is running; the person is then asked, and retry runs once it is over. */
    public static boolean blocks(Runnable retry)
    {
        if (isFree())
        {
            return false;
        }

        open(retry);
        return true;
    }

    public static void ask(Runnable retry)
    {
        if (isFree())
        {
            Minecraft.getInstance().schedule(retry);
            return;
        }

        open(retry);
    }

    /** True when something else is running; the person is told, and what they pressed is dropped. */
    static boolean refuses()
    {
        if (isFree())
        {
            return false;
        }

        LvcTaskRegistry.blockingOperation().ifPresent(operation -> LvcGuiMessages.show(MessageType.INFO,
                "gitmatica.message.busy.ignored", GuiLvcBusyDialog.describe(operation)));
        return true;
    }

    /** Runs what a person already chose to continue with; if something new blocks it, waits without asking again. */
    static void resume(Runnable retry)
    {
        resuming = true;

        try
        {
            retry.run();
        }
        finally
        {
            resuming = false;
        }
    }

    private static boolean isFree()
    {
        LvcTaskRegistry.blockingOperation()
                .flatMap(LvcTaskRegistry::endingOf)
                .filter(LvcTaskRegistry.Ending::stepsAside)
                .ifPresent(ending -> ending.action().run());
        return !LvcTaskRegistry.hasActiveOperation();
    }

    // Opened a moment later, because the caller may still close its own dialog.
    private static void open(Runnable retry)
    {
        boolean waitAtOnce = resuming;
        Optional<LvcOperationHandle> blocking = LvcTaskRegistry.blockingOperation();
        blocking.ifPresent(operation -> Minecraft.getInstance().schedule(() ->
                GuiBase.openGui(new GuiLvcBusyDialog(GuiUtils.getCurrentScreen(), operation, retry, waitAtOnce))));
    }
}
