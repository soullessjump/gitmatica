package me.arnavpmr.lvc.litematica.export;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.litematica.util.LvcLitematicExportFiles;

public record LvcVersionExportTarget(Path repositoryDirectory, String commitId, String siteId, String projectName)
{
    public LvcVersionExportTarget
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(commitId, "commitId");
        Objects.requireNonNull(siteId, "siteId");
        Objects.requireNonNull(projectName, "projectName");
    }

    public static LvcVersionExportTarget forCommit(Path repositoryDirectory, String commitId, @Nullable String siteId)
            throws IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile());
             RevWalk revWalk = new RevWalk(git.getRepository()))
        {
            RevCommit commit = LvcGitTreeReader.resolveCommit(git.getRepository(), revWalk, commitId);
            LvcManifest manifest = LvcSemanticRepository.readCommitManifest(git.getRepository(), commit);
            String resolvedSiteId = siteId != null && hasSite(manifest, siteId) ?
                    siteId : LvcSemanticRepository.defaultSiteId(manifest);
            return new LvcVersionExportTarget(repositoryDirectory, commit.getName(), resolvedSiteId, manifest.name());
        }
    }

    public String shortId()
    {
        return this.commitId.substring(0, Math.min(8, this.commitId.length()));
    }

    public String suggestedFileName()
    {
        return LvcLitematicExportFiles.commitBaseName(this.projectName, this.commitId);
    }

    private static boolean hasSite(LvcManifest manifest, String siteId)
    {
        return manifest.sites().stream().anyMatch(site -> site.id().equals(siteId));
    }
}
