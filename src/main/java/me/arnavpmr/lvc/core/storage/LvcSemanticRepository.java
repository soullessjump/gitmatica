package me.arnavpmr.lvc.core.storage;

import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.capture.LvcCaptureEngine;
import me.arnavpmr.lvc.core.capture.LvcWorldReader;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;

public final class LvcSemanticRepository
{
    public static final String MANIFEST = "lvc.json";
    private static final String INITIAL_COMMIT_MESSAGE = "Created Project";

    private LvcSemanticRepository()
    {
    }

    public static boolean isSemanticProject(Path repositoryDirectory)
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        return Files.isRegularFile(repositoryDirectory.resolve(MANIFEST));
    }

    public static CommitResult initProject(Path repositoryDirectory, String projectName, LvcManifest.Site site,
                                           LvcSitePlacement placement, LvcWorldReader worldReader,
                                           LvcPlayerIdentity player) throws IOException, GitAPIException
    {
        return initProject(repositoryDirectory, projectName, site, placement, worldReader, player, INITIAL_COMMIT_MESSAGE);
    }

    public static CommitResult initProject(Path repositoryDirectory, String projectName, LvcManifest.Site site,
                                           LvcSitePlacement placement, LvcWorldReader worldReader,
                                           LvcPlayerIdentity player, String commitMessage) throws IOException, GitAPIException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(placement, "placement");
        Objects.requireNonNull(worldReader, "worldReader");
        Objects.requireNonNull(player, "player");

        LvcManifest initialManifest = LvcManifest.create(projectName, List.of(site));
        LvcCaptureEngine.Result capture = LvcCaptureEngine.captureSite(repositoryDirectory, site, placement, worldReader);
        LvcManifest capturedManifest = initialManifest.withSiteHashRefs(site.id(), capture.fullHashes(), capture.trackedHashes());

        writeVersionedProjectFiles(repositoryDirectory, capturedManifest);
        RevCommit commit = commitSemanticFiles(
                repositoryDirectory, player, commitMessage, true);

        if (commit == null)
        {
            throw new IOException("Semantic LVC init unexpectedly had no changes");
        }

        return new CommitResult(capturedManifest, commit);
    }

    public static CommitResult initProjectFromCapture(Path repositoryDirectory, String projectName, LvcManifest.Site site,
                                                      LvcSitePlacement placement, LvcCaptureEngine.Result capture,
                                                      LvcPlayerIdentity player) throws IOException, GitAPIException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(placement, "placement");
        Objects.requireNonNull(capture, "capture");
        Objects.requireNonNull(player, "player");

        LvcManifest initialManifest = LvcManifest.create(projectName, List.of(site));
        LvcManifest capturedManifest = initialManifest.withSiteHashRefs(site.id(), capture.fullHashes(), capture.trackedHashes());

        writeVersionedProjectFiles(repositoryDirectory, capturedManifest);
        RevCommit commit = commitSemanticFiles(
                repositoryDirectory, player, INITIAL_COMMIT_MESSAGE, true);

        if (commit == null)
        {
            throw new IOException("Semantic LVC init unexpectedly had no changes");
        }

        return new CommitResult(capturedManifest, commit);
    }

    public static EmptyProjectResult initEmptyProject(Path repositoryDirectory, String projectName, LvcManifest.Site site)
            throws IOException, GitAPIException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(site, "site");

        LvcManifest manifest = LvcManifest.create(projectName, List.of(site));

        writeVersionedProjectFiles(repositoryDirectory, manifest);
        initGitRepository(repositoryDirectory);

        return new EmptyProjectResult(manifest);
    }

    public static CommitResult commitSite(Path repositoryDirectory, LvcManifest manifest, String siteId,
                                          LvcSitePlacement placement, LvcWorldReader worldReader,
                                          LvcPlayerIdentity player, String message) throws IOException, GitAPIException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(siteId, "siteId");
        Objects.requireNonNull(placement, "placement");
        Objects.requireNonNull(worldReader, "worldReader");
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(message, "message");

        if (message.isBlank())
        {
            throw new IllegalArgumentException("LVC commit message must not be blank");
        }

        LvcManifest.Site site = manifest.site(siteId);
        LvcCaptureEngine.Result scan = LvcCaptureEngine.scanSite(site, placement, worldReader);

        if (scan.unknownChunks().isEmpty() && saveVersionHasNoCommitChanges(repositoryDirectory, site, scan.trackedHashes(),
                worldReader.trackedInventoryReader()))
        {
            return new CommitResult(manifest, null);
        }

        LvcCaptureEngine.Result capture = LvcCaptureEngine.captureSite(repositoryDirectory, site, placement, worldReader);
        return commitSiteFromCapture(repositoryDirectory, manifest, siteId, capture, player, message);
    }

    public static CommitResult commitSiteFromCapture(Path repositoryDirectory, LvcManifest manifest,
                                                     String siteId, LvcCaptureEngine.Result capture,
                                                     LvcPlayerIdentity player, String message) throws IOException, GitAPIException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(siteId, "siteId");
        Objects.requireNonNull(capture, "capture");
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(message, "message");

        if (message.isBlank())
        {
            throw new IllegalArgumentException("LVC commit message must not be blank");
        }

        LvcManifest capturedManifest = manifest.withSiteHashRefs(siteId, capture.fullHashes(), capture.trackedHashes());

        writeVersionedProjectFiles(repositoryDirectory, capturedManifest);
        LvcSemanticObjectPruner.pruneChangedObjects(repositoryDirectory, manifest, capturedManifest, siteId);
        RevCommit commit = commitSemanticFiles(repositoryDirectory, player, message.trim(), false);
        return new CommitResult(capturedManifest, commit);
    }

    public static CommitResult updateSiteAreas(Path repositoryDirectory, LvcManifest manifest, String siteId,
                                               LvcSitePlacement placement, List<LvcManifest.Region> regions,
                                               LvcWorldReader worldReader, LvcPlayerIdentity player, String message)
            throws IOException, GitAPIException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(siteId, "siteId");
        Objects.requireNonNull(placement, "placement");
        Objects.requireNonNull(regions, "regions");
        Objects.requireNonNull(worldReader, "worldReader");
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(message, "message");

        if (message.isBlank())
        {
            throw new IllegalArgumentException("LVC commit message must not be blank");
        }

        LvcManifest.Site site = manifest.site(siteId);
        LvcManifest.Site updatedSite = site.withRegions(regions);
        LvcCaptureEngine.Result capture = LvcCaptureEngine.captureSite(repositoryDirectory, updatedSite, placement, worldReader);
        return updateSiteAreasFromCapture(repositoryDirectory, manifest, siteId, updatedSite.regions(), capture, player, message);
    }

    public static CommitResult updateSiteAreasFromCapture(Path repositoryDirectory, LvcManifest manifest,
                                                          String siteId, List<LvcManifest.Region> regions,
                                                          LvcCaptureEngine.Result capture, LvcPlayerIdentity player,
                                                          String message) throws IOException, GitAPIException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(siteId, "siteId");
        Objects.requireNonNull(regions, "regions");
        Objects.requireNonNull(capture, "capture");
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(message, "message");

        if (message.isBlank())
        {
            throw new IllegalArgumentException("LVC commit message must not be blank");
        }

        LvcManifest.Site updatedSite = manifest.site(siteId).withRegions(regions);
        LvcManifest capturedManifest = manifest.withSite(siteId, updatedSite.withHashRefs(capture.fullHashes(), capture.trackedHashes()));

        writeVersionedProjectFiles(repositoryDirectory, capturedManifest);
        LvcSemanticObjectPruner.pruneChangedObjects(repositoryDirectory, manifest, capturedManifest, siteId);
        RevCommit commit = commitSemanticFiles(repositoryDirectory, player, message.trim(), false);
        return new CommitResult(capturedManifest, commit);
    }

    public static LvcManifest readManifest(Path repositoryDirectory) throws IOException
    {
        String manifestJson = Files.readString(repositoryDirectory.resolve(MANIFEST), StandardCharsets.UTF_8);
        logSerializedContentIgnored(repositoryDirectory.toString(), manifestJson);
        LvcManifest manifest = LvcManifestJsonCodec.decode(manifestJson);
        LvcManifest hydrated = hydrateHashIndexes(manifest, indexPath -> Files.readAllBytes(resolveVersionedPath(repositoryDirectory, indexPath)));
        LvcDiagnostics.debug("LvcSemanticRepository: read manifest repo='{}' sites={} chunkRefs={} internalContent='{}'",
                repositoryDirectory, hydrated.sites().size(), totalHashRefs(hydrated), contentSummary(hydrated.content()));
        return hydrated;
    }

    public static boolean sameRegionDefinitions(LvcManifest first, LvcManifest second)
    {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");

        if (first.sites().size() != second.sites().size())
        {
            return false;
        }

        Map<String, List<LvcManifest.Region>> secondRegionsBySite = new HashMap<>();

        for (LvcManifest.Site site : second.sites())
        {
            secondRegionsBySite.put(site.id(), site.regions());
        }

        for (LvcManifest.Site site : first.sites())
        {
            if (!site.regions().equals(secondRegionsBySite.get(site.id())))
            {
                return false;
            }
        }

        return true;
    }

    public static String trackingOverlayDefinitionId(LvcManifest manifest)
    {
        Objects.requireNonNull(manifest, "manifest");
        List<LvcManifest.Site> sites = manifest.sites().stream()
                .map(site -> site.withManualOrigin(LvcManifest.ZERO_ORIGIN))
                .toList();
        LvcManifest overlayDefinition = new LvcManifest(
                LvcManifest.FORMAT_V1,
                manifest.name(),
                manifest.content(),
                sites
        ).validate();
        return LvcChunkStore.objectId(
                LvcManifestJsonCodec.encode(overlayDefinition)
                        .getBytes(StandardCharsets.UTF_8));
    }

    public static LvcManifest readCommitManifest(Repository repository, RevCommit commit) throws IOException
    {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(commit, "commit");
        String manifestJson = LvcGitTreeReader.readCommitTextFile(repository, commit, MANIFEST);

        if (manifestJson == null)
        {
            throw new IOException("Commit does not contain lvc.json: " + commit.getName());
        }

        logSerializedContentIgnored(commit.getName(), manifestJson);
        LvcManifest manifest = LvcManifestJsonCodec.decode(manifestJson);
        LvcManifest hydrated = hydrateHashIndexes(manifest, indexPath -> LvcGitTreeReader.readCommitFile(repository, commit, indexPath));
        LvcDiagnostics.debug("LvcSemanticRepository: read commit manifest commit={} sites={} chunkRefs={} internalContent='{}'",
                commit.getName(), hydrated.sites().size(), totalHashRefs(hydrated), contentSummary(hydrated.content()));
        return hydrated;
    }

    public static LvcManifest hydrateHashIndexes(LvcManifest manifest, HashIndexReader indexReader) throws IOException
    {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(indexReader, "indexReader");
        List<LvcManifest.Site> sites = new java.util.ArrayList<>(manifest.sites().size());

        for (LvcManifest.Site site : manifest.sites())
        {
            byte[] bytes = indexReader.read(site.hashIndex());

            if (bytes == null)
            {
                throw new IOException("Missing LVC hash index: " + site.hashIndex());
            }

            LvcHashIndexCodec.HashRefs refs = LvcHashIndexCodec.decode(bytes);
            LvcDiagnostics.debug("LvcSemanticRepository: hydrated hash index '{}' bytes={} chunks={}",
                    site.hashIndex(), bytes.length, refs.fullHashes().size());
            sites.add(site.withHashRefs(refs.fullHashes(), refs.trackedHashes()));
        }

        return new LvcManifest(manifest.format(), manifest.name(), manifest.content(), sites).validate();
    }

    public static Map<String, String> computeTrackedHashesFromFullObjects(Path repositoryDirectory, LvcManifest.Site site,
                                                                          LvcTrackedInventoryReader inventoryReader)
            throws IOException
    {
        return computeTrackedHashesFromFullObjects(repositoryDirectory, site, inventoryReader, true);
    }

    public static Map<String, String> computeTrackedHashesFromFullObjects(Path repositoryDirectory, LvcManifest.Site site,
                                                                          LvcTrackedInventoryReader inventoryReader,
                                                                          boolean includeBlockEntities) throws IOException
    {
        Objects.requireNonNull(inventoryReader, "inventoryReader");
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(site, "site");
        Map<String, String> trackedHashes = new java.util.TreeMap<>();
        Map<String, String> trackedHashesByFullObjectId = new HashMap<>();

        for (Map.Entry<String, String> entry : site.fullHashes().entrySet())
        {
            String trackedHash = trackedHashesByFullObjectId.get(entry.getValue());

            if (trackedHash == null)
            {
                LvcChunk chunk = LvcChunkCodec.decode(LvcChunkStore.readObject(repositoryDirectory, entry.getValue()));
                byte[] trackedContent = includeBlockEntities ?
                        LvcChunkCodec.encodeTrackedContent(chunk, inventoryReader) :
                        LvcChunkCodec.encodeTrackedBlockStateContent(chunk);
                trackedHash = LvcChunkStore.objectId(trackedContent);
                trackedHashesByFullObjectId.put(entry.getValue(), trackedHash);
            }

            trackedHashes.put(entry.getKey(), trackedHash);
        }

        if (trackedHashes.isEmpty())
        {
            return site.trackedHashesForComparison();
        }

        LvcDiagnostics.debug("LvcSemanticRepository: computed tracked hashes from full objects repo='{}' chunks={} uniqueObjects={} includeBlockEntities={}",
                repositoryDirectory, trackedHashes.size(), trackedHashesByFullObjectId.size(), includeBlockEntities);
        return Map.copyOf(trackedHashes);
    }

    public static int countBlockEntityRecords(Path repositoryDirectory, LvcManifest.Site site) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(site, "site");
        int count = 0;

        for (String objectId : site.fullHashes().values())
        {
            LvcChunk chunk = LvcChunkCodec.decode(LvcChunkStore.readObject(repositoryDirectory, objectId));
            count += chunk.blockEntities().size();
        }

        return count;
    }

    public static boolean saveVersionHasNoCommitChanges(Path repositoryDirectory, LvcManifest.Site site,
                                                        Map<String, String> capturedTrackedHashes,
                                                        LvcTrackedInventoryReader inventoryReader)
            throws IOException, GitAPIException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(capturedTrackedHashes, "capturedTrackedHashes");

        Map<String, String> expectedTrackedHashes = computeTrackedHashesFromFullObjects(repositoryDirectory, site, inventoryReader);
        boolean trackedMatches = Objects.equals(expectedTrackedHashes, capturedTrackedHashes);
        boolean hasGitChanges = LvcGitBranchOps.hasUncommittedChanges(repositoryDirectory);

        LvcDiagnostics.debug("LvcSemanticRepository: save-version no-op check repo='{}' site='{}' trackedMatches={} hasGitChanges={} capturedChunks={} expectedChunks={}",
                repositoryDirectory, site.id(), trackedMatches, hasGitChanges, capturedTrackedHashes.size(), expectedTrackedHashes.size());
        return trackedMatches && !hasGitChanges;
    }

    public static void writeVersionedProjectFiles(Path repositoryDirectory, LvcManifest manifest) throws IOException
    {
        Files.createDirectories(repositoryDirectory);
        writeHashIndexes(repositoryDirectory, manifest);
        Files.writeString(repositoryDirectory.resolve(MANIFEST), LvcManifestJsonCodec.encode(manifest), StandardCharsets.UTF_8);
        LvcDiagnostics.debug("LvcSemanticRepository: wrote versioned project files repo='{}' sites={} chunkRefs={} internalContent='{}' manifestContentSerialized=false readmeGenerated=false",
                repositoryDirectory, manifest.sites().size(), totalHashRefs(manifest), contentSummary(manifest.content()));
    }

    @Nullable
    private static RevCommit commitSemanticFiles(Path repositoryDirectory, LvcPlayerIdentity player, String message, boolean allowEmpty) throws IOException, GitAPIException
    {
        return LvcRepository.commitFilePatterns(
                repositoryDirectory,
                player,
                message,
                List.of(MANIFEST, LvcHashIndexCodec.INDEXES_DIRECTORY, LvcChunkStore.OBJECTS_DIRECTORY),
                allowEmpty
        );
    }

    public static long hashIndexesLastModified(Path repositoryDirectory, LvcManifest manifest) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(manifest, "manifest");
        long newest = 0L;

        for (LvcManifest.Site site : manifest.sites())
        {
            newest = Math.max(newest, Files.getLastModifiedTime(resolveVersionedPath(repositoryDirectory, site.hashIndex())).toMillis());
        }

        return newest;
    }

    private static void writeHashIndexes(Path repositoryDirectory, LvcManifest manifest) throws IOException
    {
        for (LvcManifest.Site site : manifest.sites())
        {
            Path indexPath = resolveVersionedPath(repositoryDirectory, site.hashIndex());
            LvcHashIndexCodec.write(indexPath, site.fullHashes(), site.trackedHashesForComparison());
            LvcDiagnostics.debug("LvcSemanticRepository: wrote hash index '{}' site={} chunks={} bytes={} storageMode={}",
                    site.hashIndex(), site.id(), site.fullHashes().size(), Files.size(indexPath), LvcHashIndexCodec.STORAGE_MODE);
        }
    }

    private static int totalHashRefs(LvcManifest manifest)
    {
        int total = 0;

        for (LvcManifest.Site site : manifest.sites())
        {
            total += site.fullHashes().size();
        }

        return total;
    }

    public static String defaultSiteId(LvcManifest manifest)
    {
        Objects.requireNonNull(manifest, "manifest");

        if (manifest.sites().isEmpty())
        {
            throw new IllegalArgumentException("LVC manifest has no sites");
        }

        for (LvcManifest.Site site : manifest.sites())
        {
            if ("main".equals(site.id()))
            {
                return site.id();
            }
        }

        return manifest.sites().get(0).id();
    }

    private static void logSerializedContentIgnored(String source, String manifestJson)
    {
        if (LvcManifestJsonCodec.hasLegacySerializedContent(manifestJson))
        {
            LvcDiagnostics.debug("LvcSemanticRepository: ignored serialized internal content metadata source='{}'", source);
        }
    }

    private static String contentSummary(LvcManifest.Content content)
    {
        return content.chunkFormat() + ", " + content.hashIndexFormat() + ", " + content.hash() + ", " + content.chunkSize();
    }

    private static Path resolveVersionedPath(Path repositoryDirectory, String relativePath) throws IOException
    {
        Path repositoryRoot = repositoryDirectory.toAbsolutePath().normalize();
        Path resolved = repositoryRoot.resolve(relativePath).normalize();

        if (!resolved.startsWith(repositoryRoot))
        {
            throw new IOException("LVC versioned path escapes repository: " + relativePath);
        }

        return resolved;
    }

    private static void initGitRepository(Path repositoryDirectory) throws GitAPIException, IOException
    {
        if (Files.isDirectory(repositoryDirectory.resolve(".git")))
        {
            return;
        }

        try (Git git = Git.init().setDirectory(repositoryDirectory.toFile()).setInitialBranch(LvcGitBranchOps.DEFAULT_BRANCH).call())
        {
            // Repository intentionally has no initial commit in the manual browser flow.
            LvcRepository.disableLineEndingConversion(git.getRepository());
        }
    }

    public record CommitResult(LvcManifest manifest, @Nullable RevCommit commit)
    {
    }

    public record EmptyProjectResult(LvcManifest manifest)
    {
    }

    @FunctionalInterface
    public interface HashIndexReader
    {
        @Nullable byte[] read(String indexPath) throws IOException;
    }
}
