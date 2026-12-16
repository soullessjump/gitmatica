package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.LvcIntegrationFixtures.placementAt;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.twoBlockSite;

import java.nio.file.Files;
import java.nio.file.Path;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.semantic.LvcCapturePublishCommitFlow;
import me.arnavpmr.lvc.core.semantic.LvcSemanticCaptureWorld;
import me.arnavpmr.lvc.core.semantic.LvcSemanticCommitSnapshot;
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
