package me.arnavpmr.lvc.litematica.export;

import me.arnavpmr.lvc.core.export.LvcVersionExportTarget;
import me.arnavpmr.lvc.mc.export.LvcExportOriginPolicy;
import java.nio.file.Path;
import java.util.Objects;
import me.arnavpmr.lvc.litematica.util.LvcLitematicExportFiles.LitematicExportFile;

public record LvcVersionExportRequest(LvcVersionExportTarget target, Path outputDirectory, LitematicExportFile file,
                                      boolean overwrite, LvcExportOriginPolicy originPolicy)
{
    public LvcVersionExportRequest
    {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(outputDirectory, "outputDirectory");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(originPolicy, "originPolicy");
    }
}
