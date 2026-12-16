package me.arnavpmr.lvc.litematica.export;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.semantic.LvcExportResult;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticSchematicBuilder;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.litematica.util.LvcLitematicExportFiles;
import me.arnavpmr.lvc.litematica.util.LvcLitematicExportFiles.LitematicExportFile;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;

public final class LvcVersionExportJob implements AutoCloseable
{
    private final LvcVersionExportRequest request;
    private final Git git;
    private final RevWalk revWalk;
    private final RevCommit commit;
    private final LvcSemanticSchematicBuilder.BuildSession buildSession;
    @Nullable private LvcExportResult result;

    private LvcVersionExportJob(LvcVersionExportRequest request, Git git, RevWalk revWalk, RevCommit commit,
                                LvcSemanticSchematicBuilder.BuildSession buildSession)
    {
        this.request = request;
        this.git = git;
        this.revWalk = revWalk;
        this.commit = commit;
        this.buildSession = buildSession;
    }

    public static LvcVersionExportJob open(LvcVersionExportRequest request) throws IOException
    {
        Objects.requireNonNull(request, "request");
        Git git = Git.open(request.target().repositoryDirectory().toFile());
        RevWalk revWalk = new RevWalk(git.getRepository());

        try
        {
            Repository repository = git.getRepository();
            RevCommit commit = LvcGitTreeReader.resolveCommit(repository, revWalk, request.target().commitId());
            LvcManifest manifest = LvcSemanticRepository.readCommitManifest(repository, commit);
            LvcManifest.Site site = manifest.site(request.target().siteId());

            if (site.regions().isEmpty())
            {
                throw new IOException("LVC project has no tracked sub-regions to export");
            }

            LvcSemanticSchematicBuilder.BuildSession session = LvcSemanticSchematicBuilder.beginExportBuild(
                    manifest,
                    site.id(),
                    new LvcSitePlacement(site.dimension(), List.of(0, 0, 0)),
                    objectId -> readCommitObject(repository, commit, objectId),
                    request.originPolicy().schematicOrigin(site, BlockPos.ZERO)
            );
            return new LvcVersionExportJob(request, git, revWalk, commit, session);
        }
        catch (IOException | RuntimeException e)
        {
            revWalk.close();
            git.close();
            throw e;
        }
    }

    public boolean step() throws IOException
    {
        if (this.result != null)
        {
            return true;
        }

        if (!this.buildSession.isComplete())
        {
            this.buildSession.processNextChunk();
            return false;
        }

        LitematicExportFile file = this.request.file();
        LvcLitematicExportFiles.write(this.buildSession.result(), this.request.outputDirectory(), file, this.request.overwrite());
        this.result = new LvcExportResult(file.path(), file.fileName());
        return true;
    }

    public void runToCompletion() throws IOException
    {
        while (!this.step())
        {
            Thread.onSpinWait();
        }
    }

    public boolean building()
    {
        return !this.buildSession.isComplete();
    }

    public int processedChunks()
    {
        return this.buildSession.processedChunks();
    }

    public int totalChunks()
    {
        return this.buildSession.totalChunks();
    }

    public String commitId()
    {
        return this.commit.getName();
    }

    public LitematicaSchematic schematic()
    {
        return this.buildSession.result();
    }

    public LvcExportResult result()
    {
        return Objects.requireNonNull(this.result, "result");
    }

    @Override
    public void close()
    {
        this.revWalk.close();
        this.git.close();
    }

    private static byte[] readCommitObject(Repository repository, RevCommit commit, String objectId) throws IOException
    {
        byte[] bytes = LvcGitTreeReader.readCommitFile(repository, commit, LvcChunkStore.objectRepositoryPath(objectId));

        if (bytes == null)
        {
            throw new IOException("Commit " + commit.getName() + " is missing LVC object: " + objectId);
        }

        return bytes;
    }
}
