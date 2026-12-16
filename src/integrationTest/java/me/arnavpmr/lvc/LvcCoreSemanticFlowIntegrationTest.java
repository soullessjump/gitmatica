package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.LvcIntegrationFixtures.placementAt;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.twoBlockSite;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.semantic.LvcCapturePublishCommitFlow;
import me.arnavpmr.lvc.core.semantic.LvcSemanticCaptureWorld;
import me.arnavpmr.lvc.core.semantic.LvcSemanticCommitSnapshot;
import me.arnavpmr.lvc.core.semantic.LvcSemanticProjectEdits;
import me.arnavpmr.lvc.core.semantic.LvcSitePlacementSource;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.core.storage.LvcTrackedInventoryReader;

final class LvcCoreSemanticFlowIntegrationTest
{
    private static final LvcSitePlacementSource PLACEMENT = (repositoryDirectory, site) -> placementAt(0, 0, 0);

    private LvcCoreSemanticFlowIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("core semantic flow commits and scans through the capture world interface",
                LvcCoreSemanticFlowIntegrationTest::commitsAndScansThroughTheCaptureWorldInterface);
        IntegrationTestSupport.run("core semantic flow refuses a site in another dimension",
                LvcCoreSemanticFlowIntegrationTest::refusesASiteInAnotherDimension);
        IntegrationTestSupport.run("core project edits keep region names unique and store the manual origin",
                LvcCoreSemanticFlowIntegrationTest::projectEditsKeepRegionNamesUniqueAndStoreTheManualOrigin);
    }

    private static void projectEditsKeepRegionNamesUniqueAndStoreTheManualOrigin() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-core-semantic-edits-");
        LvcCapturePublishCommitFlow.initProject(repoDir, "Core Edits", twoBlockSite(), placementAt(10, 64, 10),
                captureWorld(new FakeWorldReader("minecraft:stone"), "minecraft:overworld"), player("CoreEdits"));
        LvcSemanticProjectEdits edits = new LvcSemanticProjectEdits((repositoryDirectory, site) -> placementAt(10, 64, 10));

        edits.createRegion(repoDir, " Tower ", new LvcIntPosition(0, 1, 0), new LvcIntPosition(1, 2, 1));
        try
        {
            edits.createRegion(repoDir, "Tower", new LvcIntPosition(0, 0, 0), new LvcIntPosition(1, 1, 1));
            throw new AssertionError("a duplicate sub-region name must be refused");
        }
        catch (IllegalArgumentException expected)
        {
        }

        edits.updateRegionDefinition(repoDir, "Tower", "Spire", new LvcIntPosition(0, 2, 0), new LvcIntPosition(1, 3, 1));
        IntegrationTestSupport.assertTrue(edits.updateManualOriginFromWorld(repoDir, new LvcIntPosition(12, 64, 9)),
                "a new manual origin is stored");
        IntegrationTestSupport.assertTrue(!edits.updateManualOrigin(repoDir, new LvcIntPosition(2, 0, -1)),
                "the same relative origin is not written again");
        edits.updateProjectName(repoDir, " Renamed ");

        LvcSemanticProjectEdits.EditorState state = edits.readState(repoDir);
        IntegrationTestSupport.assertEquals("Renamed", state.projectName(), "project name");
        IntegrationTestSupport.assertEquals(new LvcIntPosition(12, 64, 9), state.manualOrigin(), "manual origin in world coordinates");
        IntegrationTestSupport.assertEquals(List.of("Line", "Spire"),
                state.regions().stream().map(region -> region.name()).toList(), "sub-region names");
    }

    private static void commitsAndScansThroughTheCaptureWorldInterface() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-core-semantic-flow-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticCaptureWorld world = captureWorld(reader, "minecraft:overworld");

        LvcCapturePublishCommitFlow.initProject(repoDir, "Core Flow", twoBlockSite(), placementAt(0, 0, 0), world, player("CoreInit"));
        IntegrationTestSupport.assertTrue(LvcCapturePublishCommitFlow.scanChanges(repoDir, world, PLACEMENT).clean(),
                "a fresh project scans clean");

        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:gold_block");
        IntegrationTestSupport.assertTrue(!LvcCapturePublishCommitFlow.scanChanges(repoDir, world, PLACEMENT).clean(),
                "a changed block shows up in the scan");

        LvcCapturePublishCommitFlow.ActiveSite activeSite = LvcCapturePublishCommitFlow.readActiveSite(repoDir, world.dimensionId(), PLACEMENT);
        LvcSemanticRepository.CommitResult commit = LvcCapturePublishCommitFlow.commitActiveSite(
                repoDir, activeSite, world, player("CoreCommit"), "  gold block  ");
        IntegrationTestSupport.assertTrue(LvcCapturePublishCommitFlow.scanChanges(repoDir, world, PLACEMENT).clean(),
                "the scan is clean after saving the change");
        IntegrationTestSupport.assertEquals("gold block", commit.commit().getShortMessage(), "commit message is trimmed");

        LvcSemanticCommitSnapshot snapshot = LvcSemanticCommitSnapshot.read(repoDir, commit.commit().getName());
        for (String objectId : snapshot.site().fullHashes().values())
        {
            IntegrationTestSupport.assertTrue(snapshot.object(objectId).length > 0, "snapshot holds object " + objectId);
        }
    }

    private static void refusesASiteInAnotherDimension() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-core-semantic-dimension-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcCapturePublishCommitFlow.initProject(repoDir, "Core Dimension", twoBlockSite(), placementAt(0, 0, 0),
                captureWorld(reader, "minecraft:overworld"), player("CoreDimension"));

        try
        {
            LvcCapturePublishCommitFlow.scanChanges(repoDir, captureWorld(reader, "minecraft:the_nether"), PLACEMENT);
            throw new AssertionError("scan in another dimension must fail");
        }
        catch (LvcUserActionException e)
        {
            IntegrationTestSupport.assertEquals(LvcUserActionException.Reason.WRONG_DIMENSION, e.reason(), "failure reason");
        }
    }

    private static LvcSemanticCaptureWorld captureWorld(FakeWorldReader reader, String dimensionId)
    {
        return new LvcSemanticCaptureWorld()
        {
            @Override
            public String dimensionId()
            {
                return dimensionId;
            }

            @Override
            public LvcTrackedInventoryReader trackedInventoryReader()
            {
                return reader.trackedInventoryReader();
            }

            @Override
            public <T> T capture(CaptureAction<T> action) throws Exception
            {
                return action.run(reader, true);
            }
        };
    }
}
