package me.arnavpmr.lvc;

import me.arnavpmr.lvc.core.storage.LvcManifestJsonCodec;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.core.git.LvcGitHistoryOps;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticProjectOperations;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticProjectEditor;
import me.arnavpmr.lvc.core.semantic.LvcEmptyProjectResult;
import me.arnavpmr.lvc.litematica.project.LvcProjectSelectionStorage;
import me.arnavpmr.lvc.litematica.project.LvcProjectCatalog;
import me.arnavpmr.lvc.litematica.project.LvcProjectSummary;
import me.arnavpmr.lvc.litematica.project.LvcProject;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.areaSelectionFromBoxes;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.boxJson;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.objectId;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.placementAt;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;
import static me.arnavpmr.lvc.LvcSemanticTestSupport.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import fi.dy.masa.litematica.selection.AreaSelection;
import me.arnavpmr.lvc.core.capture.LvcCaptureEngine;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.core.LvcUserActionException;

final class LvcSemanticManifestIntegrationTest
{
    private LvcSemanticManifestIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("semantic manifest round trip", LvcSemanticManifestIntegrationTest::semanticManifestAndLocalStateRoundTrip);
        IntegrationTestSupport.run("semantic manifest rejects duplicate sub-region names", LvcSemanticManifestIntegrationTest::semanticManifestRejectsDuplicateSubRegionNames);
        IntegrationTestSupport.run("semantic manifest allows overlapping regions as tracked union masks", LvcSemanticManifestIntegrationTest::semanticManifestAllowsOverlappingRegionsAsTrackedUnionMasks);
        IntegrationTestSupport.run("semantic region comparison detects names and bounds only", LvcSemanticManifestIntegrationTest::semanticRegionComparisonDetectsNamesAndBoundsOnly);
        IntegrationTestSupport.run("project service maps selection to semantic site", LvcSemanticManifestIntegrationTest::projectServiceMapsSelectionToSemanticSite);
        IntegrationTestSupport.run("project service updates regions from existing placement origin", LvcSemanticManifestIntegrationTest::projectServiceUpdatesRegionsFromExistingPlacementOrigin);
        IntegrationTestSupport.run("tracking overlay first load uses seeded project origin", LvcSemanticManifestIntegrationTest::trackingOverlayFirstLoadUsesSeededProjectOrigin);
        IntegrationTestSupport.run("project service creates empty browser project without commit", LvcSemanticManifestIntegrationTest::projectServiceCreatesEmptyBrowserProjectWithoutCommit);
        IntegrationTestSupport.run("project summary reports no origin when placement is not loaded", LvcSemanticManifestIntegrationTest::projectSummaryToleratesMissingLocalStateWithoutCreatingIt);
    }

    private static void semanticManifestAndLocalStateRoundTrip() throws Exception
    {
        String objectId = "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        LvcManifest.Site overworldMain = new LvcManifest.Site(
                "overworld_main",
                "Overworld Main",
                "minecraft:overworld",
                List.of(new LvcManifest.Region("Storage", List.of(0, 0, 0), List.of(32, 16, 32))),
                Map.of("0,0,0", objectId)
        );
        LvcManifest.Site overworldRemote = new LvcManifest.Site(
                "overworld_remote",
                "Overworld Remote",
                "minecraft:overworld",
                List.of(new LvcManifest.Region("Dropoff", List.of(0, 0, 0), List.of(16, 16, 16))),
                Map.of()
        );
        LvcManifest manifest = LvcManifest.create("Gold Farm", List.of(overworldMain, overworldRemote));
        String json = LvcManifestJsonCodec.encode(manifest);

        IntegrationTestSupport.assertEquals(
                Set.of("format", "name", "sites"),
                JsonParser.parseString(json).getAsJsonObject().keySet(),
                "manifest should serialize only supported top-level metadata"
        );
        IntegrationTestSupport.assertTrue(!json.contains("\"content\""), "manifest should not serialize internal content settings");
        IntegrationTestSupport.assertTrue(!json.contains("\"chunk_size\""), "manifest should not expose internal chunk size");
        IntegrationTestSupport.assertTrue(!json.contains("\"hash_index_format\""), "manifest should not expose internal hash index format");
        IntegrationTestSupport.assertTrue(json.contains("\"hash_index\""), "manifest should reference external hash index");
        IntegrationTestSupport.assertTrue(json.contains("\"manual_origin\""),
                "v2 manifest should serialize each site's manual origin");
        IntegrationTestSupport.assertTrue(!json.contains("\"full_hashes\""), "manifest should not serialize full hashes");
        IntegrationTestSupport.assertTrue(!json.contains("\"chunks\""), "manifest should not serialize old chunks key");
        IntegrationTestSupport.assertTrue(!json.contains("\"tracked_hashes\""), "manifest should not serialize tracked hashes");
        IntegrationTestSupport.assertTrue(
                !JsonParser.parseString(json).getAsJsonObject()
                        .getAsJsonArray("sites").get(0).getAsJsonObject()
                        .getAsJsonArray("regions").get(0).getAsJsonObject().has("id"),
                "sub-regions should be identified solely by name");

        LvcManifest decodedManifest = LvcManifestJsonCodec.decode(json);
        IntegrationTestSupport.assertEquals("Gold Farm", decodedManifest.name(), "manifest name");
        IntegrationTestSupport.assertEquals(LvcManifest.Content.defaultContent(), decodedManifest.content(), "manifest should hydrate internal content defaults");
        IntegrationTestSupport.assertEquals(2, decodedManifest.sites().size(), "same dimension multi-site manifest should be valid");
        IntegrationTestSupport.assertEquals(LvcManifest.FORMAT_V2,
                decodedManifest.format(), "new manifests should use v2");
        IntegrationTestSupport.assertEquals(LvcManifest.ZERO_ORIGIN,
                decodedManifest.sites().get(0).manualOrigin(),
                "new sites should default to a zero manual origin");
        IntegrationTestSupport.assertEquals("indexes/overworld_main.lvcidx", decodedManifest.sites().get(0).hashIndex(), "manifest should round-trip hash index reference");
        IntegrationTestSupport.assertEquals(0, decodedManifest.sites().get(0).fullHashes().size(), "manifest JSON alone should not carry full hashes");
        IntegrationTestSupport.assertEquals(0, decodedManifest.sites().get(0).trackedHashes().size(), "manifest JSON alone should not carry tracked hashes");

        var legacyJson = JsonParser.parseString(json).getAsJsonObject();
        legacyJson.getAsJsonArray("sites").get(0).getAsJsonObject()
                .getAsJsonArray("regions").get(0).getAsJsonObject()
                .addProperty("id", "legacy-storage-id");
        LvcManifest legacyManifest = LvcManifestJsonCodec.decode(legacyJson.toString());
        IntegrationTestSupport.assertEquals(
                "Storage",
                legacyManifest.sites().get(0).regions().get(0).name(),
                "legacy region IDs should be ignored while reading existing histories"
        );
        IntegrationTestSupport.assertTrue(
                !JsonParser.parseString(LvcManifestJsonCodec.encode(legacyManifest)).getAsJsonObject()
                        .getAsJsonArray("sites").get(0).getAsJsonObject()
                        .getAsJsonArray("regions").get(0).getAsJsonObject().has("id"),
                "rewriting a legacy manifest should remove the obsolete region ID"
        );

        String userEditedContentJson = json.replaceFirst(
                "\"sites\"",
                "\"content\": {\"chunk_format\": \"user-edit\", \"hash_index_format\": \"user-edit\", \"hash\": \"md5\", \"chunk_size\": [99, 99, 99]},\n  \"sites\""
        );
        IntegrationTestSupport.assertTrue(LvcManifestJsonCodec.hasLegacySerializedContent(userEditedContentJson), "old/user-edited content block should be detectable for diagnostics");
        LvcManifest userEditedContentManifest = LvcManifestJsonCodec.decode(userEditedContentJson);
        IntegrationTestSupport.assertEquals(LvcManifest.Content.defaultContent(), userEditedContentManifest.content(), "manifest JSON content block must not override internal content defaults");
        IntegrationTestSupport.assertTrue(!LvcManifestJsonCodec.encode(userEditedContentManifest).contains("\"content\""), "rewritten manifest should drop old content block");

        LvcManifest v1 = new LvcManifest(
                LvcManifest.FORMAT_V1,
                manifest.name(),
                manifest.content(),
                manifest.sites()
        ).validate();
        String v1Json = LvcManifestJsonCodec.encode(v1);
        IntegrationTestSupport.assertTrue(!v1Json.contains("\"manual_origin\""),
                "v1 manifests should not serialize manual origin");
        IntegrationTestSupport.assertEquals(LvcManifest.ZERO_ORIGIN,
                LvcManifestJsonCodec.decode(v1Json).site("overworld_main").manualOrigin(),
                "v1 sites should read with an implicit zero manual origin");

        LvcManifest movedOrigin = v1.withSiteManualOrigin(
                "overworld_main", List.of(-12, 70, 5));
        IntegrationTestSupport.assertEquals(LvcManifest.FORMAT_V2,
                movedOrigin.format(), "changing a v1 origin should upgrade to v2");
        IntegrationTestSupport.assertEquals(List.of(-12, 70, 5),
                movedOrigin.site("overworld_main").manualOrigin(),
                "manual origin should preserve signed coordinates");

    }

    private static void semanticManifestRejectsDuplicateSubRegionNames()
    {
        try
        {
            LvcManifest.create(
                    "Duplicate Regions",
                    List.of(new LvcManifest.Site(
                            "main",
                            "Main",
                            "minecraft:overworld",
                            List.of(
                                    new LvcManifest.Region("Same", List.of(0, 0, 0), List.of(1, 1, 1)),
                                    new LvcManifest.Region("Same", List.of(2, 0, 0), List.of(1, 1, 1))
                            ),
                            Map.of()
                    ))
            );
            throw new AssertionError("duplicate sub-region names should be rejected");
        }
        catch (IllegalArgumentException expected)
        {
            IntegrationTestSupport.assertTrue(
                    expected.getMessage().contains("Duplicate LVC region name"),
                    "duplicate-name error should explain the identity requirement"
            );
        }
    }

    private static void semanticRegionComparisonDetectsNamesAndBoundsOnly()
    {
        LvcManifest baseline = LvcManifest.create("Regions", List.of(new LvcManifest.Site(
                "main",
                "Main",
                "minecraft:overworld",
                List.of(new LvcManifest.Region(
                        "Storage", List.of(0, 0, 0), List.of(4, 5, 6))),
                Map.of("0,0,0", objectId("baseline"))
        )));
        LvcManifest contentOnlyChange = baseline.withSiteHashRefs(
                "main",
                Map.of("0,0,0", objectId("updated")),
                Map.of("0,0,0", objectId("tracked"))
        );
        LvcManifest renamed = baseline.withSite(
                "main",
                baseline.site("main").withRegions(List.of(new LvcManifest.Region(
                        "Renamed Storage", List.of(0, 0, 0), List.of(4, 5, 6))))
        );
        LvcManifest resized = baseline.withSite(
                "main",
                baseline.site("main").withRegions(List.of(new LvcManifest.Region(
                        "Storage", List.of(1, 2, 3), List.of(7, 8, 9))))
        );
        LvcManifest movedOrigin = baseline.withSiteManualOrigin(
                "main", List.of(10, -2, 30));

        IntegrationTestSupport.assertTrue(
                LvcSemanticRepository.sameRegionDefinitions(baseline, contentOnlyChange),
                "block-content hash changes should not require a structural overlay rebuild"
        );
        IntegrationTestSupport.assertTrue(
                !LvcSemanticRepository.sameRegionDefinitions(baseline, renamed),
                "renaming a sub-region should require a structural overlay rebuild"
        );
        IntegrationTestSupport.assertTrue(
                !LvcSemanticRepository.sameRegionDefinitions(baseline, resized),
                "changing sub-region bounds should require a structural overlay rebuild"
        );
        IntegrationTestSupport.assertTrue(
                LvcSemanticRepository.sameRegionDefinitions(baseline, movedOrigin),
                "changing manual origin should not require a structural overlay rebuild"
        );
        IntegrationTestSupport.assertEquals(
                LvcSemanticRepository.trackingOverlayDefinitionId(baseline),
                LvcSemanticRepository.trackingOverlayDefinitionId(movedOrigin),
                "manual origin should not change tracking overlay identity"
        );
    }

    private static void semanticManifestAllowsOverlappingRegionsAsTrackedUnionMasks() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-overlap-union-");
        LvcManifest manifest = LvcManifest.create("Overlap", List.of(new LvcManifest.Site(
                "main",
                "Main",
                "minecraft:overworld",
                List.of(
                        new LvcManifest.Region("A", List.of(0, 0, 0), List.of(2, 1, 1)),
                        new LvcManifest.Region("B", List.of(1, 0, 0), List.of(2, 1, 1))
                ),
                Map.of()
        )));
        LvcManifest.Site site = manifest.site("main");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:dirt");

        LvcCaptureEngine.Result result = LvcCaptureEngine.captureSite(repoDir, site, placementAt(0, 0, 0), reader);
        LvcChunk chunk = readOnlyCapturedChunk(repoDir, result);

        IntegrationTestSupport.assertEquals(2, site.regions().size(), "overlapping region definitions should be preserved");
        IntegrationTestSupport.assertEquals(3, chunk.trackedCount(), "overlapping regions should track the union, not duplicate shared blocks");
        IntegrationTestSupport.assertEquals(3, reader.requestedPositions.size(), "overlap position should be read once");
        IntegrationTestSupport.assertTrue(chunk.isTracked(0), "first region start should be tracked");
        IntegrationTestSupport.assertTrue(chunk.isTracked(1), "shared overlap should be tracked once");
        IntegrationTestSupport.assertTrue(chunk.isTracked(2), "second region end should be tracked");
        IntegrationTestSupport.assertEquals("minecraft:stone", chunk.blockStateAtTrackedOrdinal(0), "first tracked block state");
        IntegrationTestSupport.assertEquals("minecraft:dirt", chunk.blockStateAtTrackedOrdinal(1), "overlapped tracked block state");
        IntegrationTestSupport.assertEquals("minecraft:stone", chunk.blockStateAtTrackedOrdinal(2), "last tracked block state");
    }

    private static void projectServiceMapsSelectionToSemanticSite()
    {
        AreaSelection selection = areaSelectionFromBoxes(
                "Farm",
                List.of(
                        boxJson("Main Storage", new BlockPos(10, 64, 10), new BlockPos(11, 65, 11)),
                        boxJson("Main/Storage", new BlockPos(20, 70, 20), new BlockPos(20, 70, 20))
                )
        );

        LvcManifest.Site site = LvcProjectSelectionStorage.createMainSiteFromSelection("Farm", "minecraft:overworld", selection);
        LvcSitePlacement placement = LvcProjectSelectionStorage.createSitePlacement(selection.getEffectiveOrigin(), "minecraft:overworld");

        IntegrationTestSupport.assertEquals("main", site.id(), "MVP creates one active site");
        IntegrationTestSupport.assertEquals("minecraft:overworld", site.dimension(), "site dimension");
        IntegrationTestSupport.assertEquals(2, site.regions().size(), "selection boxes become explicit regions");
        IntegrationTestSupport.assertEquals("Main Storage", site.regions().get(0).name(),
                "sub-region name should be preserved as its semantic identity");
        IntegrationTestSupport.assertEquals("Main/Storage", site.regions().get(1).name(),
                "distinct exact names should remain distinct");
        IntegrationTestSupport.assertEquals(List.of(0, 0, 0), site.regions().get(0).min(), "first region should be relative to placement origin");
        IntegrationTestSupport.assertEquals(List.of(2, 2, 2), site.regions().get(0).size(), "region size should be inclusive of both corners");
        IntegrationTestSupport.assertEquals(List.of(10, 64, 10), placement.origin(), "placement stores the world origin");
    }

    private static void projectServiceUpdatesRegionsFromExistingPlacementOrigin()
    {
        AreaSelection expandedSelection = areaSelectionFromBoxes(
                "Farm",
                List.of(boxJson("Line", new BlockPos(10, 64, 10), new BlockPos(26, 64, 10)))
        );

        List<LvcManifest.Region> expanded = LvcProjectSelectionStorage.createRegionsFromSelection(
                expandedSelection, new BlockPos(10, 64, 10));

        IntegrationTestSupport.assertEquals("Line", expanded.get(0).name(),
                "same region name should remain the semantic identity while resizing");
        IntegrationTestSupport.assertEquals(List.of(0, 0, 0), expanded.get(0).min(), "update areas should stay relative to existing placement origin");
        IntegrationTestSupport.assertEquals(List.of(17, 1, 1), expanded.get(0).size(), "expanded region size");

        AreaSelection renamedSelection = areaSelectionFromBoxes(
                "Farm",
                List.of(boxJson("Renamed Line", new BlockPos(10, 64, 10), new BlockPos(10, 64, 10)))
        );
        List<LvcManifest.Region> renamed = LvcProjectSelectionStorage.createRegionsFromSelection(
                renamedSelection, new BlockPos(10, 64, 10));

        IntegrationTestSupport.assertEquals("Renamed Line", renamed.get(0).name(), "region display name should update");
    }

    private static void trackingOverlayFirstLoadUsesSeededProjectOrigin() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-overlay-seeded-origin-");
        AreaSelection selection = areaSelectionFromBoxes(
                "Farm",
                List.of(
                        boxJson("Storage", new BlockPos(20, 70, 20), new BlockPos(20, 70, 20)),
                        boxJson("Barn", new BlockPos(10, 64, 10), new BlockPos(11, 64, 11))
                )
        );
        LvcManifest.Site site = LvcProjectSelectionStorage.createMainSiteFromSelection("Farm", "minecraft:overworld", selection);
        LvcSitePlacement placement = LvcProjectSelectionStorage.createSitePlacement(selection.getEffectiveOrigin(), "minecraft:overworld");

        LvcTrackingOverlayService.seedTrackingOverlayOrigin(repoDir, placement);
        LvcSitePlacement resolved = LvcTrackingOverlayService.resolveSitePlacementForTrackingOverlay(repoDir, site);

        IntegrationTestSupport.assertEquals(List.of(10, 64, 10), resolved.origin(), "first overlay load should use selection-derived project origin");
    }

    private static void projectServiceCreatesEmptyBrowserProjectWithoutCommit() throws Exception
    {
        Path gameDir = Files.createTempDirectory("lvc-empty-project-game-");
        BlockPos origin = new BlockPos(12, 65, -4);
        LvcEmptyProjectResult created = LvcSemanticProjectOperations.createEmptyProject(gameDir, "Manual Project", "minecraft:overworld");
        Path repoDir = created.repositoryDirectory();

        IntegrationTestSupport.assertEquals("Manual Project", created.projectName(), "manual project display name");
        IntegrationTestSupport.assertTrue(Files.isDirectory(repoDir.resolve(".git")), "manual project should initialize Git repository");
        IntegrationTestSupport.assertTrue(Files.isRegularFile(repoDir.resolve(LvcSemanticRepository.MANIFEST)), "manual project should write manifest");
        IntegrationTestSupport.assertTrue(!Files.exists(repoDir.resolve("local.json")), "manual project should not write local.json");
        IntegrationTestSupport.assertTrue(!Files.exists(repoDir.resolve("README.md")), "manual project should not generate README");
        IntegrationTestSupport.assertEquals(null, LvcRepository.resolveHead(repoDir), "manual project should start without an initial commit");
        IntegrationTestSupport.assertEquals(0, LvcGitHistoryOps.listCommits(repoDir).size(), "manual project history should start empty");

        try (Git git = Git.open(repoDir.toFile()))
        {
            IntegrationTestSupport.assertEquals(Constants.R_HEADS + LvcGitBranchOps.DEFAULT_BRANCH, git.getRepository().getFullBranch(), "manual project should initialize the default branch");
        }

        LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir);

        IntegrationTestSupport.assertEquals(0, manifest.site("main").regions().size(), "manual project should start with no regions");
        IntegrationTestSupport.assertEquals(0, manifest.site("main").fullHashes().size(), "manual project should start with no full hashes");
        IntegrationTestSupport.assertEquals(0, manifest.site("main").trackedHashes().size(), "manual project should start with no tracked hashes");

        try
        {
            LvcSemanticProjectEditor.createRegion(repoDir, "First Area", BlockPos.ZERO, new BlockPos(1, 1, 1));
            throw new AssertionError("manual project region edit should require a loaded placement");
        }
        catch (LvcUserActionException e)
        {
            IntegrationTestSupport.assertEquals(LvcUserActionException.Reason.MISSING_PLACEMENT, e.reason(), "manual project region edit should require a loaded placement");
        }

        LvcManifest withRegion = manifest.withSite(
                "main",
                manifest.site("main").withRegions(List.of(new LvcManifest.Region("First Area", List.of(0, 0, 0), List.of(2, 2, 2))))
        );
        LvcSemanticRepository.writeVersionedProjectFiles(repoDir, withRegion);
        LvcSemanticRepository.CommitResult firstCommit = LvcSemanticRepository.commitSite(
                repoDir,
                withRegion,
                "main",
                placementAt(origin.getX(), origin.getY(), origin.getZ()),
                new FakeWorldReader("minecraft:stone"),
                player("ManualProject"),
                "first version"
        );

        IntegrationTestSupport.assertNotNull(firstCommit.commit(), "manual project first region save should create first commit");
        IntegrationTestSupport.assertEquals(firstCommit.commit().getId(), LvcRepository.resolveHead(repoDir), "manual project first commit should become HEAD");
        IntegrationTestSupport.assertEquals(1, firstCommit.manifest().site("main").regions().size(), "first commit should keep the new region");
        IntegrationTestSupport.assertEquals(1, firstCommit.manifest().site("main").fullHashes().size(), "first commit should capture tracked content");
        IntegrationTestSupport.assertEquals(firstCommit.manifest().site("main").fullHashes().keySet(), firstCommit.manifest().site("main").trackedHashes().keySet(), "first commit should track hash per full hash");
    }

    private static void projectSummaryToleratesMissingLocalStateWithoutCreatingIt() throws Exception
    {
        Path gameDir = Files.createTempDirectory("lvc-summary-missing-local-game-");
        Path repoDir = LvcSemanticProjectOperations.createEmptyProject(gameDir, "Summary Project", "minecraft:overworld").repositoryDirectory();

        LvcProjectSummary summary = LvcProjectCatalog.summarize(new LvcProject("Summary Project", repoDir));

        IntegrationTestSupport.assertEquals("Summary Project", summary.name(), "summary should still read manifest name");
        IntegrationTestSupport.assertEquals(null, summary.origin(), "summary should report unknown origin when placement is not loaded");
        IntegrationTestSupport.assertTrue(!Files.exists(repoDir.resolve("local.json")), "summary should not generate local.json");
    }
}
