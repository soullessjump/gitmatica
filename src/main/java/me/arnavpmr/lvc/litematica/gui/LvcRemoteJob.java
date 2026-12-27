package me.arnavpmr.lvc.litematica.gui;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.eclipse.jgit.lib.ProgressMonitor;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.git.LvcRemoteProgress;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;

import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.gui.Message.MessageType;

final class LvcRemoteJob
{
    private LvcRemoteJob()
    {
    }

    // Runs a network step off the game thread; callbacks run on the game thread once the progress screen is gone.
    static <T> void start(String operationName, String titleKey, Path lockDirectory, Screen returnScreen,
                          Work<T> work, Consumer<T> onSuccess, Consumer<Exception> onFailure)
    {
        Optional<LvcOperationHandle> acquired = LvcTaskRegistry.tryAcquireBackground(operationName, lockDirectory);

        if (acquired.isEmpty())
        {
            LvcBusyOperation.ask(() -> start(operationName, titleKey, lockDirectory, returnScreen, work, onSuccess, onFailure));
            return;
        }

        LvcOperationHandle handle = acquired.get();
        LvcRemoteProgress progress = new LvcRemoteProgress();
        LvcTaskRegistry.allowEnding(handle, progress::cancel);
        GuiLvcRemoteProgressDialog dialog = new GuiLvcRemoteProgressDialog(returnScreen, titleKey, progress);
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.schedule(() -> GuiBase.openGui(dialog));

        Thread thread = new Thread(() ->
        {
            T result = null;
            Exception failure = null;

            try
            {
                result = work.run(progress);
            }
            catch (Exception e)
            {
                failure = e;
            }
            finally
            {
                LvcTaskRegistry.release(handle);
            }

            T finalResult = result;
            Exception finalFailure = failure;
            minecraft.schedule(() -> finish(dialog, returnScreen, progress, finalResult, finalFailure, onSuccess, onFailure));
        }, "Gitmatica " + operationName);
        thread.setDaemon(true);
        thread.start();
    }

    private static <T> void finish(GuiLvcRemoteProgressDialog dialog, Screen returnScreen, LvcRemoteProgress progress,
                                   T result, Exception failure, Consumer<T> onSuccess, Consumer<Exception> onFailure)
    {
        if (GuiUtils.getCurrentScreen() == dialog)
        {
            GuiBase.openGui(returnScreen);
        }

        if (failure != null && progress.isCancelled())
        {
            LvcDiagnostics.debug("remote job cancelled: {}", failure.getMessage());
            LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.remote_progress.cancelled");
            return;
        }

        if (failure != null)
        {
            onFailure.accept(failure);
            return;
        }

        onSuccess.accept(result);
    }

    @FunctionalInterface
    interface Work<T>
    {
        T run(ProgressMonitor monitor) throws Exception;
    }
}
