package me.arnavpmr.lvc.core.semantic;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

public record LvcSemanticCommitSnapshot(String commitId, LvcManifest manifest, String siteId, LvcManifest.Site site,
                                        Map<String, byte[]> objectBytesById)
{
    public static LvcSemanticCommitSnapshot read(Path repositoryDirectory, String commitId) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");

        try (Git git = Git.open(repositoryDirectory.toFile());
             RevWalk revWalk = new RevWalk(git.getRepository()))
        {
            Repository repository = git.getRepository();
            RevCommit commit = LvcGitTreeReader.resolveCommit(repository, revWalk, commitId);
            LvcManifest manifest = LvcSemanticRepository.readCommitManifest(repository, commit);
            String siteId = LvcSemanticRepository.defaultSiteId(manifest);
            LvcManifest.Site site = manifest.site(siteId);
            return new LvcSemanticCommitSnapshot(commit.getName(), manifest, siteId, site,
                    readChunkObjects(repository, commit, site));
        }
    }

    public byte[] object(String objectId) throws IOException
    {
        byte[] bytes = this.objectBytesById.get(objectId);

        if (bytes == null)
        {
            throw new IOException("Commit " + this.commitId + " is missing LVC object: " + objectId);
        }

        return bytes;
    }

    private static Map<String, byte[]> readChunkObjects(Repository repository, RevCommit commit,
                                                        LvcManifest.Site site) throws IOException
    {
        Map<String, byte[]> objects = new HashMap<>();

        for (String objectId : site.fullHashes().values())
        {
            String objectPath = LvcChunkStore.objectRepositoryPath(objectId);
            byte[] bytes = LvcGitTreeReader.readCommitFile(repository, commit, objectPath);

            if (bytes == null)
            {
                throw new IOException("Commit " + commit.getName() + " is missing LVC object: " + objectPath);
            }

            objects.put(objectId, bytes);
        }

        return Map.copyOf(objects);
    }
}
