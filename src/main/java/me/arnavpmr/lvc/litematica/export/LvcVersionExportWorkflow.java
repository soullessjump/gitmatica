package me.arnavpmr.lvc.litematica.export;

import me.arnavpmr.lvc.litematica.task.LvcTaskScheduling;
import java.util.Optional;
import java.util.function.Consumer;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.semantic.LvcExportResult;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.litematica.task.LvcSemanticExportTask;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;

public final class LvcVersionExportWorkflow
{
    public static final String OPERATION_NAME = "LVC Export";

    private LvcVersionExportWorkflow()
    {
    }

    public static Optional<LvcSemanticExportTask> start(LvcVersionExportRequest request,
                                                        LvcTaskCallbacks<LvcExportResult> callbacks,
                                                        Consumer<LvcSemanticExportTask> scheduler)
    {
        Optional<LvcOperationHandle> handle = LvcTaskRegistry.tryAcquire(OPERATION_NAME, request.target().repositoryDirectory());

        if (handle.isEmpty())
        {
            return Optional.empty();
        }

        LvcTaskRegistry.allowEnding(handle.get(), () -> LvcTaskScheduling.cancel(handle.get()));
        LvcSemanticExportTask task = new LvcSemanticExportTask(handle.get(), request, callbacks);
        LvcDiagnostics.debug("LvcVersionExportWorkflow: export scheduled repo='{}' commit={} site={} output='{}' overwrite={} origin={}",
                request.target().repositoryDirectory(), request.target().commitId(), request.target().siteId(),
                request.file().path(), request.overwrite(), request.originPolicy());

        try
        {
            scheduler.accept(task);
        }
        catch (RuntimeException e)
        {
            LvcTaskRegistry.release(handle.get());
            throw e;
        }

        return Optional.of(task);
    }
}
