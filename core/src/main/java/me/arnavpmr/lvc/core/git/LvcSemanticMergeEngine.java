package me.arnavpmr.lvc.core.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcManifestJsonCodec;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

final class LvcSemanticMergeEngine
{
    private LvcSemanticMergeEngine()
    {
    }

    /** Finds every conflict without writing anything; {@link LvcSemanticMergePlan#write} stores the merged objects. */
    static LvcSemanticMergePlan plan(Repository repository, RevCommit baseCommit, RevCommit currentCommit,
                                     RevCommit sourceCommit, LvcMergeDecisions decisions,
                                     LvcMergeNbtReaders nbtReaders) throws IOException
    {
        LvcManifest baseManifest = LvcSemanticRepository.readCommitManifest(repository, baseCommit);
        LvcManifest currentManifest = LvcSemanticRepository.readCommitManifest(repository, currentCommit);
        LvcManifest sourceManifest = LvcSemanticRepository.readCommitManifest(repository, sourceCommit);
        LvcManifest metadata = chooseManifestMetadata(
                baseManifest, currentManifest, sourceManifest, decisions);

        if (metadata == null)
        {
            return LvcSemanticMergeEngine::writeUnresolved;
        }

        Map<String, LvcManifest.Site> baseSites = sitesById(baseManifest);
        Map<String, LvcManifest.Site> currentSites = sitesById(currentManifest);
        Map<String, LvcManifest.Site> sourceSites = sitesById(sourceManifest);
        List<SitePlan> sitePlans = new ArrayList<>(metadata.sites().size());

        for (LvcManifest.Site metadataSite : metadata.sites())
        {
            sitePlans.add(planSite(
                    repository,
                    baseCommit,
                    currentCommit,
                    sourceCommit,
                    metadataSite,
                    baseSites.get(metadataSite.id()),
                    currentSites.get(metadataSite.id()),
                    sourceSites.get(metadataSite.id()),
                    decisions,
                    nbtReaders
            ));
        }

        String format = mergedFormat(baseManifest, currentManifest, sourceManifest);
        return repositoryDirectory -> write(repositoryDirectory, format, metadata, sitePlans);
    }

    private static LvcSemanticMergeResult write(Path repositoryDirectory, String format, LvcManifest metadata,
                                                List<SitePlan> sitePlans) throws IOException
    {
        List<LvcManifest.Site> mergedSites = new ArrayList<>(sitePlans.size());
        int mergedChunks = 0;

        for (int index = 0; index < sitePlans.size(); index++)
        {
            LvcMergeSiteResult siteMerge = sitePlans.get(index).write(repositoryDirectory);
            mergedSites.add(metadata.sites().get(index)
                    .withManualOrigin(siteMerge.manualOrigin())
                    .withRegions(siteMerge.regions())
                    .withHashRefs(siteMerge.fullHashes(), siteMerge.trackedHashes()));
            mergedChunks += siteMerge.mergedChunks();
        }

        return new LvcSemanticMergeResult(
                new LvcManifest(format, metadata.name(), metadata.content(), mergedSites),
                mergedChunks
        );
    }

    private static <T> T writeUnresolved(Path repositoryDirectory)
    {
        throw new IllegalStateException("Cannot write a merge with unresolved structural conflicts");
    }

    @Nullable
    private static LvcManifest chooseManifestMetadata(
            LvcManifest baseManifest,
            LvcManifest currentManifest,
            LvcManifest sourceManifest,
            LvcMergeDecisions decisions)
    {
        String baseJson = metadataJson(baseManifest);
        String currentJson = metadataJson(currentManifest);
        String sourceJson = metadataJson(sourceManifest);

        if (currentJson.equals(sourceJson))
        {
            return currentManifest;
        }

        if (currentJson.equals(baseJson))
        {
            return sourceManifest;
        }

        if (sourceJson.equals(baseJson))
        {
            return currentManifest;
        }

        LvcBranchMergeConflictResolution resolution = decisions.choose(
                new LvcMergeConflict.Metadata(baseManifest, currentManifest, sourceManifest));
        return resolution == null ? null :
                LvcMergeDecisions.pick(resolution, baseManifest, currentManifest, sourceManifest);
    }

    private static String metadataJson(LvcManifest manifest)
    {
        List<LvcManifest.Site> sites = manifest.sites().stream()
                .map(site -> site
                        .withRegions(List.of())
                        .withManualOrigin(LvcManifest.ZERO_ORIGIN))
                .toList();
        return LvcManifestJsonCodec.encode(new LvcManifest(
                LvcManifest.FORMAT_V1,
                manifest.name(),
                manifest.content(),
                sites));
    }

    private static String mergedFormat(LvcManifest... manifests)
    {
        for (LvcManifest manifest : manifests)
        {
            if (LvcManifest.FORMAT_V2.equals(manifest.format()))
            {
                return LvcManifest.FORMAT_V2;
            }
        }

        return LvcManifest.FORMAT_V1;
    }

    private static SitePlan planSite(
            Repository repository,
            RevCommit baseCommit,
            RevCommit currentCommit,
            RevCommit sourceCommit,
            LvcManifest.Site metadataSite,
            @Nullable LvcManifest.Site baseSite,
            @Nullable LvcManifest.Site currentSite,
            @Nullable LvcManifest.Site sourceSite,
            LvcMergeDecisions decisions,
            LvcMergeNbtReaders nbtReaders)
            throws IOException
    {
        if (baseSite == null)
        {
            if (currentSite == null)
            {
                return wholeSite(repository, sourceCommit, sourceSite);
            }

            if (sourceSite == null || sameSite(currentSite, sourceSite))
            {
                return wholeSite(repository, currentCommit, currentSite);
            }
        }

        if (baseSite == null || currentSite == null || sourceSite == null)
        {
            LvcBranchMergeConflictResolution resolution = decisions.choose(new LvcMergeConflict.Site(
                    baseSite == null ? LvcMergeConflictException.Reason.SITE_ADD :
                            LvcMergeConflictException.Reason.SITE_DELETE,
                    metadataSite.id(), baseSite, currentSite, sourceSite));

            if (resolution == null)
            {
                return LvcSemanticMergeEngine::writeUnresolved;
            }

            return wholeSite(
                    repository,
                    LvcMergeDecisions.pick(resolution, baseCommit, currentCommit, sourceCommit),
                    LvcMergeDecisions.pick(resolution, baseSite, currentSite, sourceSite));
        }

        List<Integer> manualOrigin = mergeManualOrigin(baseSite, currentSite, sourceSite, decisions);
        LvcRegionMergeEngine regionMerge = LvcRegionMergeEngine.plan(
                repository,
                baseCommit,
                currentCommit,
                sourceCommit,
                metadataSite,
                baseSite,
                currentSite,
                sourceSite,
                decisions,
                nbtReaders
        );

        if (manualOrigin == null || regionMerge == null)
        {
            return LvcSemanticMergeEngine::writeUnresolved;
        }

        return repositoryDirectory ->
        {
            LvcRegionMergeResult result = regionMerge.write(repositoryDirectory);
            LvcManifest.Site site = result.site();
            return new LvcMergeSiteResult(
                    site.fullHashes(),
                    site.trackedHashesForComparison(),
                    result.mergedChunks(),
                    site.regions(),
                    manualOrigin
            );
        };
    }

    @Nullable
    private static List<Integer> mergeManualOrigin(
            LvcManifest.Site baseSite,
            LvcManifest.Site currentSite,
            LvcManifest.Site sourceSite,
            LvcMergeDecisions decisions)
    {
        List<Integer> base = baseSite.manualOrigin();
        List<Integer> current = currentSite.manualOrigin();
        List<Integer> source = sourceSite.manualOrigin();

        if (current.equals(source))
        {
            return current;
        }

        if (current.equals(base))
        {
            return source;
        }

        if (source.equals(base))
        {
            return current;
        }

        LvcBranchMergeConflictResolution resolution = decisions.choose(
                new LvcMergeConflict.ManualOrigin(baseSite.id(), base, current, source));
        return resolution == null ? null : LvcMergeDecisions.pick(resolution, base, current, source);
    }

    private static SitePlan wholeSite(Repository repository, RevCommit commit, @Nullable LvcManifest.Site site)
    {
        return repositoryDirectory -> site == null ? emptySite() :
                retainedSite(repositoryDirectory, repository, commit, site);
    }

    private static LvcMergeSiteResult retainedSite(
            Path repositoryDirectory,
            Repository repository,
            RevCommit commit,
            LvcManifest.Site site) throws IOException
    {
        LvcMergeObjectResolver.ensureSiteObjects(
                repositoryDirectory, repository, commit, site);
        return new LvcMergeSiteResult(
                site.fullHashes(),
                site.trackedHashesForComparison(),
                0,
                site.regions(),
                site.manualOrigin()
        );
    }

    private static LvcMergeSiteResult emptySite()
    {
        return new LvcMergeSiteResult(
                Map.of(), Map.of(), 0, List.of(), LvcManifest.ZERO_ORIGIN);
    }

    private static boolean sameSite(LvcManifest.Site currentSite, LvcManifest.Site sourceSite)
    {
        return Objects.equals(currentSite.manualOrigin(), sourceSite.manualOrigin()) &&
                Objects.equals(currentSite.regions(), sourceSite.regions()) &&
                Objects.equals(currentSite.fullHashes(), sourceSite.fullHashes()) &&
                Objects.equals(
                        currentSite.trackedHashesForComparison(),
                        sourceSite.trackedHashesForComparison()
                );
    }

    private static Map<String, LvcManifest.Site> sitesById(LvcManifest manifest)
    {
        Map<String, LvcManifest.Site> sites = new HashMap<>();

        for (LvcManifest.Site site : manifest.sites())
        {
            sites.put(site.id(), site);
        }

        return sites;
    }

    @FunctionalInterface
    private interface SitePlan
    {
        LvcMergeSiteResult write(Path repositoryDirectory) throws IOException;
    }
}

@FunctionalInterface
interface LvcSemanticMergePlan
{
    LvcSemanticMergeResult write(Path repositoryDirectory) throws IOException;
}

record LvcSemanticMergeResult(LvcManifest manifest, int mergedChunks)
{
}

record LvcMergeSiteResult(Map<String, String> fullHashes,
                          Map<String, String> trackedHashes,
                          int mergedChunks,
                          List<LvcManifest.Region> regions,
                          List<Integer> manualOrigin)
{
}

record LvcMergeChunkRef(String fullHash, String trackedHash)
{
}
