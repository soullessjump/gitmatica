package me.arnavpmr.lvc.litematica.export;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.eclipse.jgit.lib.Constants;
import me.arnavpmr.lvc.core.export.LvcVersionExportTarget;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.litematica.util.LvcLitematicExportFiles;
import me.arnavpmr.lvc.litematica.util.LvcLitematicExportFiles.LitematicExportFile;
import me.arnavpmr.lvc.mc.export.LvcExportOriginPolicy;

public record LvcProjectPlacementFile(Path path, String displayName)
{
    private static final String DIRECTORY = "gitmatica-placements";
    private static final String BUILD_DIRECTORY = "building";

    public static LvcProjectPlacementFile prepare(Path repositoryDirectory) throws IOException
    {
        String branch = Constants.R_HEADS + LvcGitBranchOps.preferredCheckoutBranchName(repositoryDirectory);
        LvcVersionExportTarget target = LvcVersionExportTarget.forCommit(repositoryDirectory, branch, null);
        Path directory = repositoryDirectory.toAbsolutePath().normalize().resolve(Constants.DOT_GIT).resolve(DIRECTORY);
        Path file = LvcLitematicExportFiles.targetFile(directory, target.suggestedFileName()).path();

        if (!Files.exists(file))
        {
            build(target, directory.resolve(BUILD_DIRECTORY), file);
        }

        return new LvcProjectPlacementFile(file, target.projectName() + " (" + target.shortId() + ")");
    }

    private static void build(LvcVersionExportTarget target, Path buildDirectory, Path file) throws IOException
    {
        LitematicExportFile building = LvcLitematicExportFiles.targetFile(buildDirectory, target.suggestedFileName());
        LvcVersionExportRequest request = new LvcVersionExportRequest(target, buildDirectory, building, true,
                LvcExportOriginPolicy.PROJECT);

        try (LvcVersionExportJob job = LvcVersionExportJob.open(request))
        {
            job.runToCompletion();
            Files.move(building.path(), file, StandardCopyOption.ATOMIC_MOVE);
        }
        finally
        {
            Files.deleteIfExists(building.path());
        }
    }
}
