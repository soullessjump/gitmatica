package me.arnavpmr.lvc.core.semantic;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.capture.LvcCaptureEngine;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

public final class LvcCapturePublishCommitFlow
{
    private LvcCapturePublishCommitFlow()
    {
    }

    public static LvcSemanticRepository.CommitResult initProject(Path repositoryDirectory, String projectName,
                                                                 LvcManifest.Site site,
                                                                 LvcSitePlacement placement,
                                                                 LvcSemanticCaptureWorld captureWorld,
                                                                 LvcPlayerIdentity player) throws Exception
    {
        LvcDiagnostics.debug("LvcCapturePublishCommitFlow: init start repo='{}' site='{}' regions={}",
                repositoryDirectory, site.id(), site.regions().size());
        LvcSemanticRepository.CommitResult result = captureWorld.capture((reader, capturesBlockEntities) ->
                LvcSemanticRepository.initProject(repositoryDirectory, projectName, site, placement, reader, player));
        LvcDiagnostics.debug("LvcCapturePublishCommitFlow: init committed repo='{}' site='{}' commit='{}'",
                repositoryDirectory, site.id(), result.commit() == null ? "<none>" : result.commit().getName());
        return result;
    }

    public static LvcSemanticRepository.CommitResult commitActiveSite(Path repositoryDirectory, ActiveSite activeSite,
                                                                      LvcSemanticCaptureWorld captureWorld,
                                                                      LvcPlayerIdentity player,
                                                                      String message) throws Exception
    {
        String commitMessage = normalizeCommitMessage(message);

        if (activeSite.site().regions().isEmpty())
        {
            throw new IOException("Add at least one LVC sub-region before saving a version");
        }

        LvcDiagnostics.debug("LvcCapturePublishCommitFlow: save-version start repo='{}' site='{}' regions={} messageLength={}",
                repositoryDirectory, activeSite.siteId(), activeSite.site().regions().size(), commitMessage.length());
        LvcSemanticRepository.CommitResult result = captureWorld.capture((reader, capturesBlockEntities) ->
                LvcSemanticRepository.commitSite(repositoryDirectory, activeSite.manifest(), activeSite.siteId(),
                        activeSite.placement(), reader, player, commitMessage));
        LvcDiagnostics.debug("LvcCapturePublishCommitFlow: save-version complete repo='{}' site='{}' commit='{}'",
                repositoryDirectory, activeSite.siteId(), result.commit() == null ? "<none>" : result.commit().getName());
        return result;
    }

    public static LvcSemanticRepository.CommitResult updateActiveSiteAreas(Path repositoryDirectory, ActiveSite activeSite,
                                                                           LvcSemanticCaptureWorld captureWorld,
                                                                           List<LvcManifest.Region> updatedRegions,
                                                                           LvcPlayerIdentity player,
                                                                           String message) throws Exception
    {
        String commitMessage = normalizeCommitMessage(message);
        LvcDiagnostics.debug("LvcCapturePublishCommitFlow: update-areas start repo='{}' site='{}' oldRegions={} newRegions={} messageLength={}",
                repositoryDirectory, activeSite.siteId(), activeSite.site().regions().size(), updatedRegions.size(), commitMessage.length());
        LvcSemanticRepository.CommitResult result = captureWorld.capture((reader, capturesBlockEntities) ->
                LvcSemanticRepository.updateSiteAreas(repositoryDirectory, activeSite.manifest(), activeSite.siteId(),
                        activeSite.placement(), updatedRegions, reader, player, commitMessage));
        LvcDiagnostics.debug("LvcCapturePublishCommitFlow: update-areas complete repo='{}' site='{}' commit='{}' regions={}",
                repositoryDirectory,
                activeSite.siteId(),
                result.commit() == null ? "<none>" : result.commit().getName(),
                result.manifest().site(activeSite.siteId()).regions().size());
        return result;
    }

    public static LvcSemanticScanResult scanChanges(Path repositoryDirectory, LvcSemanticCaptureWorld captureWorld,
                                                    LvcSitePlacementSource placements) throws Exception
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");

        if (!LvcSemanticRepository.isSemanticProject(repositoryDirectory))
        {
            throw new IOException("Scan Changes currently supports semantic LVC projects only");
        }

        ActiveSite activeSite = readActiveSite(repositoryDirectory, captureWorld.dimensionId(), placements);
        return captureWorld.capture((reader, capturesBlockEntities) ->
        {
            LvcCaptureEngine.Result scan = LvcCaptureEngine.scanSite(activeSite.site(), activeSite.placement(), reader);
            Map<String, String> expectedTrackedHashes = LvcSemanticRepository.computeTrackedHashesFromFullObjects(
                    repositoryDirectory, activeSite.site(), captureWorld.trackedInventoryReader(), capturesBlockEntities);
            return LvcSemanticScanResult.compare(activeSite.siteId(), expectedTrackedHashes, scan);
        });
    }

    public static ActiveSite readActiveSite(Path repositoryDirectory, String worldDimension,
                                            LvcSitePlacementSource placements) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(worldDimension, "worldDimension");

        LvcManifest manifest = LvcSemanticRepository.readManifest(repositoryDirectory);
        String siteId = LvcSemanticRepository.defaultSiteId(manifest);
        LvcManifest.Site site = manifest.site(siteId);
        LvcSitePlacement placement = placements.requireSitePlacement(repositoryDirectory, site);

        requirePlacementDimension(placement, worldDimension);
        return new ActiveSite(manifest, siteId, site, placement);
    }

    public static ActiveSite readActiveSemanticProject(Path repositoryDirectory,
                                                       LvcSitePlacementSource placements) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");

        if (!LvcSemanticRepository.isSemanticProject(repositoryDirectory))
        {
            throw new IOException("Project editor currently supports semantic LVC projects only");
        }

        LvcManifest manifest = LvcSemanticRepository.readManifest(repositoryDirectory);
        String siteId = LvcSemanticRepository.defaultSiteId(manifest);
        LvcManifest.Site site = manifest.site(siteId);
        LvcSitePlacement placement = placements.requireSitePlacement(repositoryDirectory, site);

        return new ActiveSite(manifest, siteId, site, placement);
    }

    public static void requireSiteReady(LvcManifest.Site site) throws IOException
    {
        if (site.regions().isEmpty())
        {
            throw new IOException("LVC project has no tracked sub-regions");
        }
    }

    public static void requirePlacementDimension(LvcSitePlacement placement, String worldDimension) throws IOException
    {
        if (!worldDimension.equals(placement.dimension()))
        {
            throw new LvcUserActionException(LvcUserActionException.Reason.WRONG_DIMENSION,
                    "Active LVC site is in " + placement.dimension() + " but current world is " + worldDimension);
        }
    }

    private static String normalizeCommitMessage(String message)
    {
        String trimmed = Objects.requireNonNull(message, "message").trim();

        if (trimmed.isEmpty())
        {
            throw new IllegalArgumentException("Commit message must not be blank");
        }

        return trimmed;
    }

    public record ActiveSite(LvcManifest manifest, String siteId,
                             LvcManifest.Site site, LvcSitePlacement placement)
    {
    }
}
