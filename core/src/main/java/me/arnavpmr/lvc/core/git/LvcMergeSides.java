package me.arnavpmr.lvc.core.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevWalk;
import me.arnavpmr.lvc.core.capture.LvcCapturePlanner;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

/** Reads single blocks of the three merged versions from Git, chunk by chunk as they are asked for. */
public final class LvcMergeSides
{
    private static final int SIZE = LvcChunk.DEFAULT_SIZE;

    private final Path repositoryDirectory;
    private final List<String> commitIds;
    private final Map<ChunkKey, List<Map<Integer, LvcMergeBlockPayload>>> chunks = new HashMap<>();
    @Nullable private List<LvcManifest> manifests;

    public LvcMergeSides(Path repositoryDirectory, LvcMergeConflictReport report)
    {
        this.repositoryDirectory = Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        this.commitIds = List.of(Objects.requireNonNull(report.baseCommitId(), "baseCommitId"),
                report.currentCommitId(), report.sourceCommitId());
    }

    public synchronized LvcMergeBlockSides block(String siteId, LvcIntPosition position) throws IOException
    {
        LvcChunkCoordinate chunk = new LvcChunkCoordinate(Math.floorDiv(position.x(), SIZE),
                Math.floorDiv(position.y(), SIZE), Math.floorDiv(position.z(), SIZE));
        ChunkKey key = new ChunkKey(siteId, chunk);
        List<Map<Integer, LvcMergeBlockPayload>> sides = this.chunks.get(key);

        if (sides == null)
        {
            sides = this.readChunk(key);
            this.chunks.put(key, sides);
        }

        int index = LvcCapturePlanner.index(Math.floorMod(position.x(), SIZE), Math.floorMod(position.y(), SIZE),
                Math.floorMod(position.z(), SIZE), SIZE, SIZE);
        return new LvcMergeBlockSides(sides.get(0).get(index), sides.get(1).get(index), sides.get(2).get(index));
    }

    private List<Map<Integer, LvcMergeBlockPayload>> readChunk(ChunkKey key) throws IOException
    {
        try (Git git = Git.open(this.repositoryDirectory.toFile());
             RevWalk walk = new RevWalk(git.getRepository()))
        {
            List<Map<Integer, LvcMergeBlockPayload>> sides = new ArrayList<>();
            List<LvcManifest> read = new ArrayList<>();

            for (int side = 0; side < this.commitIds.size(); side++)
            {
                var commit = LvcGitTreeReader.resolveCommit(git.getRepository(), walk, this.commitIds.get(side));
                LvcManifest manifest = this.manifests != null ? this.manifests.get(side) :
                        LvcSemanticRepository.readCommitManifest(git.getRepository(), commit);
                read.add(manifest);
                String hash = manifest.sites().stream().filter(site -> site.id().equals(key.siteId())).findFirst()
                        .map(site -> site.fullHashes().get(key.chunk().key())).orElse(null);
                sides.add(hash == null ? Map.of() : LvcRegionMergeEngine.payloadsByMaskIndex(
                        LvcMergeObjectResolver.readChunk(git.getRepository(), commit, hash)));
            }

            this.manifests = List.copyOf(read);
            return List.copyOf(sides);
        }
    }

    private record ChunkKey(String siteId, LvcChunkCoordinate chunk)
    {
    }
}
