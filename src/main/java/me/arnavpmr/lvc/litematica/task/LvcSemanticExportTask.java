package me.arnavpmr.lvc.litematica.task;

import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import java.util.Objects;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportJob;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportRequest;
import me.arnavpmr.lvc.litematica.semantic.LvcExportResult;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.util.StringUtils;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;

public final class LvcSemanticExportTask extends LvcChunkedTaskBase<LvcExportResult>
{
    private final LvcVersionExportRequest request;
    @Nullable private LvcVersionExportJob job;

    public LvcSemanticExportTask(LvcOperationHandle handle, LvcVersionExportRequest request,
                                 LvcTaskCallbacks<LvcExportResult> callbacks)
    {
        super(handle, "LVC Export", callbacks, true);
        this.request = Objects.requireNonNull(request, "request");
    }

    public LvcVersionExportRequest request()
    {
        return this.request;
    }

    @Override
    public void init()
    {
        try
        {
            this.job = LvcVersionExportJob.open(this.request);
            LvcDiagnostics.debug(this.handle(), "semantic export initialized commit={} site={} chunks={} output='{}' origin={}",
                    this.job.commitId(), this.request.target().siteId(), this.job.totalChunks(), this.request.file().path(),
                    this.request.originPolicy());
            this.updateProgressHud();
        }
        catch (Exception e)
        {
            this.fail(e);
        }
    }

    @Override
    protected boolean step() throws Exception
    {
        boolean done = this.requireJob().step();

        if (done)
        {
            LvcDiagnostics.debug(this.handle(), "semantic export wrote file='{}' commit={}",
                    this.request.file().path(), this.requireJob().commitId());
        }

        return done;
    }

    @Override
    protected LvcExportResult result()
    {
        return this.requireJob().result();
    }

    @Override
    public void stop()
    {
        try
        {
            super.stop();
        }
        finally
        {
            if (this.job != null)
            {
                this.job.close();
            }
        }
    }

    @Override
    protected void updateProgressHud()
    {
        this.infoHudLines.clear();
        this.infoHudLines.add(GuiBase.TXT_WHITE + GuiBase.TXT_BOLD + this.getDisplayName() + GuiBase.TXT_RST);

        if (this.job == null)
        {
            return;
        }

        this.infoHudLines.add(StringUtils.translate("gitmatica.gui.label.lvc_project.task_phase",
                this.job.building() ? "build export" : "write file"));

        if (this.job.building())
        {
            this.infoHudLines.add(StringUtils.translate("gitmatica.gui.label.lvc_project.task_chunks",
                    this.job.processedChunks(), this.job.totalChunks()));
        }
    }

    private LvcVersionExportJob requireJob()
    {
        return Objects.requireNonNull(this.job, "job");
    }
}
