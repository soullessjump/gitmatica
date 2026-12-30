package me.arnavpmr.lvc;

import me.arnavpmr.lvc.mc.git.LvcMinecraftBranchMerge;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcBranchMergeResult;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcBranchMergeStatus;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.inventoryBlockEntity;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.placementAt;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.singleLineSite;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.twoBlockSite;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.twoNamedBlockRegions;
import static me.arnavpmr.lvc.LvcRepositoryTestSupport.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import me.arnavpmr.lvc.core.git.LvcMergeConflictException;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.core.task.LvcOperationJournal;

final class LvcMergeIntegrationTest
{
    private LvcMergeIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("merge branch fast-forwards current branch", LvcMergeIntegrationTest::mergeBranchFastForwardsCurrentBranch);
        IntegrationTestSupport.run("merge branch creates semantic two-parent merge commit", LvcMergeIntegrationTest::mergeBranchCreatesSemanticTwoParentMergeCommit);
        IntegrationTestSupport.run("merge branch cancels semantic conflicts without moving head", LvcMergeIntegrationTest::mergeBranchCancelsSemanticConflictsWithoutMovingHead);
        IntegrationTestSupport.run("merge branch conflicts when same inventory changes differently", LvcMergeIntegrationTest::mergeBranchConflictsWhenSameInventoryChangesDifferently);
        IntegrationTestSupport.run("merge branch conflict resolution accepts base incoming and yours", LvcMergeIntegrationTest::mergeBranchConflictResolutionAcceptsBaseIncomingAndYours);
        IntegrationTestSupport.run("merge branch combines independent sub-region renames", LvcMergeIntegrationTest::mergeBranchCombinesIndependentSubRegionRenames);
        IntegrationTestSupport.run("merge branch combines independent sub-region bounds changes", LvcMergeIntegrationTest::mergeBranchCombinesIndependentSubRegionBoundsChanges);
        IntegrationTestSupport.run("merge branch merges blocks within expanded tracking area", LvcMergeIntegrationTest::mergeBranchMergesBlocksWithinExpandedTrackingArea);
        IntegrationTestSupport.run("merge branch conflicts when same sub-region bounds change differently", LvcMergeIntegrationTest::mergeBranchConflictsWhenSameSubRegionBoundsChangeDifferently);
        IntegrationTestSupport.run("structural conflict choice still merges block payloads", LvcMergeIntegrationTest::structuralConflictChoiceStillMergesBlockPayloads);
        IntegrationTestSupport.run("merge branch applies one source to every block conflict", LvcMergeIntegrationTest::mergeBranchAppliesOneSourceToEveryBlockConflict);
        IntegrationTestSupport.run("merge branch keeps a one-sided manual origin change", LvcMergeIntegrationTest::mergeBranchKeepsOneSidedManualOriginChange);
        IntegrationTestSupport.run("merge branch conflicts when manual origin changes differently", LvcMergeIntegrationTest::mergeBranchConflictsWhenManualOriginChangesDifferently);
    }

    private static void mergeBranchFastForwardsCurrentBranch() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Fast Forward Merge");
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repo.path(), "feature/ff");
        LvcSemanticRepository.CommitResult featureCommit = commitSingleBlock(repo.path(), repo.second(), repo.reader(), "minecraft:gold_block", "FastForwardFeature", "feature work");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH);

        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(repo.path(), branchName, player("FastForwardMerger"));

        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.FAST_FORWARD, result.status(), "merge should fast-forward when current branch is an ancestor");
        IntegrationTestSupport.assertEquals(featureCommit.commit().getName(), result.commitId(), "fast-forward result commit");
        IntegrationTestSupport.assertEquals(LvcGitBranchOps.DEFAULT_BRANCH, LvcGitBranchOps.headPointerName(repo.path()), "fast-forward merge should keep current branch checked out");
        IntegrationTestSupport.assertEquals(featureCommit.commit().getId(), LvcRepository.resolveHead(repo.path()), "fast-forward merge should move current branch to source tip");
        assertMergeRestoreJournal(repo.path(), result.commitId(), LvcGitBranchOps.DEFAULT_BRANCH, branchName, repo.second().commit().getName());

        try (Git git = Git.open(repo.path().toFile());
             RevWalk revWalk = new RevWalk(git.getRepository()))
        {
            RevCommit head = revWalk.parseCommit(git.getRepository().resolve(Constants.HEAD));
            IntegrationTestSupport.assertEquals(1, head.getParentCount(), "fast-forward should not create a merge commit");
        }
    }

    private static void mergeBranchCreatesSemanticTwoParentMergeCommit() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.CommitResult initial = LvcSemanticRepository.initProject(repoDir, "Semantic Merge", twoBlockSite(), placementAt(0, 0, 0), reader, player("MergeInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/semantic");

        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:gold_block");
        LvcSemanticRepository.CommitResult featureCommit = commitCurrent(repoDir, reader, "MergeFeature", "feature changes second block");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:stone");
        LvcSemanticRepository.CommitResult mainCommit = commitCurrent(repoDir, reader, "MergeMain", "main changes first block");
        String mainObject = mainCommit.manifest().site("main").fullHashes().get("0,0,0");

        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(repoDir, branchName, player("SemanticMerger"));

        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.MERGED, result.status(), "diverged branches should create a merge commit");
        IntegrationTestSupport.assertEquals(1, result.mergedChunks(), "different block edits in the same LVC chunk should merge semantically");
        IntegrationTestSupport.assertEquals(LvcGitBranchOps.DEFAULT_BRANCH, LvcGitBranchOps.headPointerName(repoDir), "merge should keep target branch checked out");
        assertMergeRestoreJournal(repoDir, result.commitId(), LvcGitBranchOps.DEFAULT_BRANCH, branchName, mainCommit.commit().getName());
        String mergedObject = LvcSemanticRepository.readManifest(repoDir).site("main").fullHashes().get("0,0,0");
        String mainObjectPath = LvcChunkStore.objectRepositoryPath(mainObject);

        IntegrationTestSupport.assertTrue(!mainObject.equals(mergedObject), "semantic merge should create a new merged object");
        IntegrationTestSupport.assertTrue(!Files.exists(LvcChunkStore.objectPath(repoDir, mainObject)), "merge should prune obsolete target-branch object from current working tree");

        try (Git git = Git.open(repoDir.toFile());
             RevWalk revWalk = new RevWalk(git.getRepository()))
        {
            Repository repository = git.getRepository();
            RevCommit head = revWalk.parseCommit(repository.resolve(Constants.HEAD));
            IntegrationTestSupport.assertEquals(2, head.getParentCount(), "semantic merge should create a two-parent commit");
            IntegrationTestSupport.assertEquals(mainCommit.commit().getId(), head.getParent(0).getId(), "first merge parent should be current branch tip");
            IntegrationTestSupport.assertEquals(featureCommit.commit().getId(), head.getParent(1).getId(), "second merge parent should be source branch tip");
            IntegrationTestSupport.assertTrue(LvcGitTreeReader.readCommitFile(repository, mainCommit.commit(), mainObjectPath) != null, "target parent should still contain pruned object");
            IntegrationTestSupport.assertEquals(null, LvcGitTreeReader.readCommitFile(repository, head, mainObjectPath), "merge commit should not carry pruned target object");
        }

        LvcChunk mergedChunk = readOnlyChunk(repoDir);
        IntegrationTestSupport.assertEquals("minecraft:dirt", mergedChunk.blockStateAtTrackedOrdinal(0), "merged chunk should keep main's first block edit");
        IntegrationTestSupport.assertEquals("minecraft:gold_block", mergedChunk.blockStateAtTrackedOrdinal(1), "merged chunk should include feature's second block edit");
    }

    private static void mergeBranchCancelsSemanticConflictsWithoutMovingHead() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-conflict-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Semantic Merge Conflict", twoBlockSite(), placementAt(0, 0, 0), reader, player("ConflictInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/conflict");

        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:gold_block");
        LvcSemanticRepository.CommitResult featureCommit = commitCurrent(repoDir, reader, "ConflictFeature", "feature changes first block");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        LvcSemanticRepository.CommitResult mainCommit = commitCurrent(repoDir, reader, "ConflictMain", "main changes first block");

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(repoDir, branchName, player("ConflictMerger"));
            throw new AssertionError("merge should be canceled when the same tracked block changed differently");
        }
        catch (LvcMergeConflictException expected)
        {
            IntegrationTestSupport.assertEquals(LvcMergeConflictException.Reason.BLOCK_PAYLOAD, expected.reason(), "same-block semantic conflict should be typed as block payload");
            IntegrationTestSupport.assertTrue(expected.getMessage().contains("conflict"), "merge conflict error should explain conflict context");
        }

        IntegrationTestSupport.assertEquals(mainCommit.commit().getId(), LvcRepository.resolveHead(repoDir), "conflict cancel must not move HEAD");
        IntegrationTestSupport.assertEquals(featureCommit.commit().getName(), LvcGitBranchOps.localBranchTipCommitId(repoDir, branchName), "conflict cancel must not move source branch");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.hasUncommittedChanges(repoDir), "conflict cancel must leave working tree clean");
        IntegrationTestSupport.assertEquals("minecraft:dirt", readOnlyChunk(repoDir).blockStateAtTrackedOrdinal(0), "conflict cancel should leave target branch content checked out");
        IntegrationTestSupport.assertEquals(null, LvcOperationJournal.read(repoDir), "conflict-only merge must not leave a recovery journal");
    }

    private static void mergeBranchConflictsWhenSameInventoryChangesDifferently() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-inventory-conflict-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:furnace");
        LvcIntPosition pos = new LvcIntPosition(0, 0, 0);
        reader.setBlockEntity(pos, inventoryBlockEntity("minecraft:stone", "Merge Inventory"));
        LvcSemanticRepository.initProject(repoDir, "Semantic Merge Inventory Conflict",
                singleLineSite(), placementAt(0, 0, 0), reader, player("InventoryConflictInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/inventory-conflict");

        reader.setBlockEntity(pos, inventoryBlockEntity("minecraft:gold_ingot", "Merge Inventory"));
        LvcSemanticRepository.CommitResult featureCommit = commitCurrent(repoDir, reader, "InventoryConflictFeature", "feature changes inventory");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        reader.setBlockEntity(pos, inventoryBlockEntity("minecraft:diamond", "Merge Inventory"));
        LvcSemanticRepository.CommitResult mainCommit = commitCurrent(repoDir, reader, "InventoryConflictMain", "main changes inventory");

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(repoDir, branchName, player("InventoryConflictMerger"));
            throw new AssertionError("merge should be canceled when the same inventory changed differently");
        }
        catch (LvcMergeConflictException expected)
        {
            IntegrationTestSupport.assertEquals(LvcMergeConflictException.Reason.BLOCK_PAYLOAD, expected.reason(), "same-inventory semantic conflict should be typed as block payload");
            IntegrationTestSupport.assertTrue(expected.getMessage().contains("conflict"), "inventory merge conflict error should explain conflict context");
        }

        IntegrationTestSupport.assertEquals(mainCommit.commit().getId(), LvcRepository.resolveHead(repoDir), "inventory conflict cancel must not move HEAD");
        IntegrationTestSupport.assertEquals(featureCommit.commit().getName(), LvcGitBranchOps.localBranchTipCommitId(repoDir, branchName), "inventory conflict cancel must not move source branch");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.hasUncommittedChanges(repoDir), "inventory conflict cancel must leave working tree clean");
        IntegrationTestSupport.assertEquals("minecraft:furnace", readOnlyChunk(repoDir).blockStateAtTrackedOrdinal(0), "inventory conflict cancel should leave target branch content checked out");
        IntegrationTestSupport.assertEquals(null, LvcOperationJournal.read(repoDir), "inventory conflict-only merge must not leave a recovery journal");
    }

    private static void mergeBranchConflictResolutionAcceptsBaseIncomingAndYours() throws Exception
    {
        for (LvcBranchMergeConflictResolution resolution : List.of(
                LvcBranchMergeConflictResolution.BASE,
                LvcBranchMergeConflictResolution.INCOMING,
                LvcBranchMergeConflictResolution.YOURS))
        {
            Path repoDir = Files.createTempDirectory("lvc-semantic-merge-resolve-");
            FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
            LvcSemanticRepository.initProject(repoDir, "Semantic Merge Resolve", twoBlockSite(), placementAt(0, 0, 0), reader, player("ResolveInitial" + resolution));
            String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/resolve-" + resolution.name().toLowerCase(java.util.Locale.ROOT));

            reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:gold_block");
            reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:emerald_block");
            LvcSemanticRepository.CommitResult featureCommit = commitCurrent(repoDir, reader, "ResolveFeature" + resolution, "feature changes conflict and second block");

            LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
            reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
            reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:stone");
            LvcSemanticRepository.CommitResult mainCommit = commitCurrent(repoDir, reader, "ResolveMain" + resolution, "main changes conflicting block");

            LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(repoDir, branchName, player("ResolveMerger" + resolution), resolution);

            IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.MERGED, result.status(), "resolved conflict should create a merge commit");

            try (Git git = Git.open(repoDir.toFile());
                 RevWalk revWalk = new RevWalk(git.getRepository()))
            {
                RevCommit head = revWalk.parseCommit(git.getRepository().resolve(Constants.HEAD));
                IntegrationTestSupport.assertEquals(2, head.getParentCount(), "resolved conflict merge should have two parents");
                IntegrationTestSupport.assertEquals(mainCommit.commit().getId(), head.getParent(0).getId(), "resolved merge first parent");
                IntegrationTestSupport.assertEquals(featureCommit.commit().getId(), head.getParent(1).getId(), "resolved merge second parent");
            }

            LvcChunk mergedChunk = readOnlyChunk(repoDir);
            IntegrationTestSupport.assertEquals(expectedResolvedConflictState(resolution), mergedChunk.blockStateAtTrackedOrdinal(0), "resolved conflict should choose requested side");
            IntegrationTestSupport.assertEquals("minecraft:emerald_block", mergedChunk.blockStateAtTrackedOrdinal(1), "resolved conflict should still keep non-conflicting incoming edit");
            IntegrationTestSupport.assertTrue(!LvcGitBranchOps.hasUncommittedChanges(repoDir), "resolved conflict merge should leave working tree clean");
        }
    }

    private static void mergeBranchCombinesIndependentSubRegionRenames() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-region-renames-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Semantic Region Renames", twoNamedBlockRegions(),
                placementAt(0, 0, 0), reader, player("RegionRenameInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/rename-right");

        renameRegionInWorkingManifest(repoDir, "Right", "Feature Right");
        commitCurrent(repoDir, reader, "RegionRenameFeature", "rename right");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        renameRegionInWorkingManifest(repoDir, "Left", "Current Left");
        commitCurrent(repoDir, reader, "RegionRenameMain", "rename left");

        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(
                repoDir, branchName, player("RegionRenameMerger"));
        List<String> names = LvcSemanticRepository.readManifest(repoDir).site("main").regions().stream()
                .map(LvcManifest.Region::name)
                .toList();

        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.MERGED, result.status(),
                "independent sub-region renames should merge");
        IntegrationTestSupport.assertEquals(List.of("Current Left", "Feature Right"), names,
                "renaming uses delete-plus-add identity and preserves independent renamed regions");
    }

    private static void mergeBranchCombinesIndependentSubRegionBoundsChanges() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-region-bounds-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Semantic Region Bounds", twoNamedBlockRegions(),
                placementAt(0, 0, 0), reader, player("RegionBoundsInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/move-right");

        moveRegionInWorkingManifest(repoDir, "Right", List.of(11, 0, 0));
        commitCurrent(repoDir, reader, "RegionBoundsFeature", "move right");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        moveRegionInWorkingManifest(repoDir, "Left", List.of(10, 0, 0));
        commitCurrent(repoDir, reader, "RegionBoundsMain", "move left");

        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(
                repoDir, branchName, player("RegionBoundsMerger"));
        List<LvcManifest.Region> regions = LvcSemanticRepository.readManifest(repoDir)
                .site("main")
                .regions();

        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.MERGED, result.status(),
                "independent sub-region bounds changes should merge");
        IntegrationTestSupport.assertEquals(List.of(10, 0, 0), regions.get(0).min(),
                "merge should keep the current branch bounds change");
        IntegrationTestSupport.assertEquals(List.of(11, 0, 0), regions.get(1).min(),
                "merge should include the incoming branch bounds change");
    }

    private static void mergeBranchMergesBlocksWithinExpandedTrackingArea() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-expanded-region-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Semantic Expanded Region", singleLineSite(),
                placementAt(0, 0, 0), reader, player("ExpandedRegionInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/expand-line");

        resizeRegionInWorkingManifest(repoDir, "Line", List.of(2, 1, 1));
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:gold_block");
        commitCurrent(repoDir, reader, "ExpandedRegionFeature", "expand line and add block");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        commitCurrent(repoDir, reader, "ExpandedRegionMain", "change original block");

        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(
                repoDir, branchName, player("ExpandedRegionMerger"));
        LvcManifest.Site mergedSite = LvcSemanticRepository.readManifest(repoDir).site("main");
        LvcChunk mergedChunk = readOnlyChunk(repoDir);

        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.MERGED, result.status(),
                "expanded sub-region and independent block change should merge");
        IntegrationTestSupport.assertEquals(List.of(2, 1, 1), mergedSite.regions().get(0).size(),
                "structural merge should establish the expanded tracking area first");
        IntegrationTestSupport.assertEquals("minecraft:dirt",
                mergedChunk.blockStateAtTrackedOrdinal(0),
                "block merge should retain the current change inside the original area");
        IntegrationTestSupport.assertEquals("minecraft:gold_block",
                mergedChunk.blockStateAtTrackedOrdinal(1),
                "block merge should include incoming content from the newly tracked area");
    }

    private static void mergeBranchConflictsWhenSameSubRegionBoundsChangeDifferently() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-region-bounds-conflict-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Semantic Region Bounds Conflict", twoNamedBlockRegions(),
                placementAt(0, 0, 0), reader, player("RegionBoundsConflictInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/move-right-conflict");

        moveRegionInWorkingManifest(repoDir, "Right", List.of(2, 0, 0));
        commitCurrent(repoDir, reader, "RegionBoundsConflictFeature", "move right to two");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        moveRegionInWorkingManifest(repoDir, "Right", List.of(3, 0, 0));
        LvcSemanticRepository.CommitResult mainCommit = commitCurrent(
                repoDir, reader, "RegionBoundsConflictMain", "move right to three");

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(repoDir, branchName, player("RegionBoundsConflictMerger"));
            throw new AssertionError("different bounds changes to the same sub-region should conflict");
        }
        catch (LvcMergeConflictException expected)
        {
            IntegrationTestSupport.assertEquals(LvcMergeConflictException.Reason.SUBREGION, expected.reason(),
                    "same-name bounds conflicts should be typed as sub-region conflicts");
        }

        IntegrationTestSupport.assertEquals(mainCommit.commit().getId(), LvcRepository.resolveHead(repoDir),
                "bounds conflict cancel must not move HEAD");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.hasUncommittedChanges(repoDir),
                "bounds conflict cancel must leave the working tree clean");
    }

    private static void structuralConflictChoiceStillMergesBlockPayloads() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-structural-choice-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Semantic Structural Choice", singleLineSite(),
                placementAt(0, 0, 0), reader, player("StructuralChoiceInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/expand-line-to-two");

        resizeRegionInWorkingManifest(repoDir, "Line", List.of(2, 1, 1));
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:gold_block");
        commitCurrent(repoDir, reader, "StructuralChoiceFeature", "expand line to two");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        resizeRegionInWorkingManifest(repoDir, "Line", List.of(3, 1, 1));
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        commitCurrent(repoDir, reader, "StructuralChoiceMain", "expand line to three and change first block");

        LvcMinecraftBranchMerge.mergeBranch(
                repoDir,
                branchName,
                player("StructuralChoiceMerger"),
                LvcBranchMergeConflictResolution.INCOMING
        );
        LvcManifest.Site mergedSite = LvcSemanticRepository.readManifest(repoDir).site("main");
        LvcChunk mergedChunk = readOnlyChunk(repoDir);

        IntegrationTestSupport.assertEquals(List.of(2, 1, 1),
                mergedSite.regions().get(0).size(),
                "incoming should select only the conflicting sub-region definition");
        IntegrationTestSupport.assertEquals("minecraft:dirt",
                mergedChunk.blockStateAtTrackedOrdinal(0),
                "definition resolution must not replace non-conflicting current block changes");
        IntegrationTestSupport.assertEquals("minecraft:gold_block",
                mergedChunk.blockStateAtTrackedOrdinal(1),
                "definition resolution should retain incoming content in the expanded area");
    }

    private static void mergeBranchAppliesOneSourceToEveryBlockConflict() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-all-region-conflicts-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Semantic All Region Conflicts", twoNamedBlockRegions(),
                placementAt(0, 0, 0), reader, player("AllConflictInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repoDir, "feature/all-conflicts");

        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:gold_block");
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:emerald_block");
        commitCurrent(repoDir, reader, "AllConflictFeature", "incoming changes both regions");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:diamond_block");
        commitCurrent(repoDir, reader, "AllConflictMain", "current changes both regions");

        LvcMinecraftBranchMerge.mergeBranch(repoDir, branchName, player("AllConflictMerger"),
                LvcBranchMergeConflictResolution.INCOMING);
        LvcChunk mergedChunk = readOnlyChunk(repoDir);

        IntegrationTestSupport.assertEquals("minecraft:gold_block",
                mergedChunk.blockStateAtTrackedOrdinal(0),
                "incoming choice should apply to the first conflicted sub-region");
        IntegrationTestSupport.assertEquals("minecraft:emerald_block",
                mergedChunk.blockStateAtTrackedOrdinal(1),
                "incoming choice should apply to every conflicted sub-region");
    }

    private static void mergeBranchKeepsOneSidedManualOriginChange() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-semantic-merge-origin-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(
                repoDir, "Semantic Origin Merge", singleLineSite(),
                placementAt(0, 0, 0), reader, player("OriginInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(
                repoDir, "feature/move-origin");

        moveManualOriginInWorkingManifest(repoDir, List.of(-4, 70, 8));
        commitCurrent(repoDir, reader, "OriginFeature", "move manual origin");

        LvcGitBranchOps.checkoutBranchToWorkingTree(
                repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        commitCurrent(repoDir, reader, "OriginMain", "change tracked block");

        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(
                repoDir, branchName, player("OriginMerger"));
        LvcManifest merged = LvcSemanticRepository.readManifest(repoDir);

        IntegrationTestSupport.assertEquals(
                LvcBranchMergeStatus.MERGED, result.status(),
                "one-sided manual origin should merge with independent content");
        IntegrationTestSupport.assertEquals(
                List.of(-4, 70, 8), merged.site("main").manualOrigin(),
                "merge should retain the incoming manual origin");
        IntegrationTestSupport.assertEquals(
                "minecraft:dirt",
                readOnlyChunk(repoDir).blockStateAtTrackedOrdinal(0),
                "origin merge should retain the current block change");
    }

    private static void mergeBranchConflictsWhenManualOriginChangesDifferently()
            throws Exception
    {
        Path repoDir = Files.createTempDirectory(
                "lvc-semantic-merge-origin-conflict-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(
                repoDir, "Semantic Origin Conflict", singleLineSite(),
                placementAt(0, 0, 0), reader, player("OriginConflictInitial"));
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(
                repoDir, "feature/origin-conflict");

        moveManualOriginInWorkingManifest(repoDir, List.of(1, 2, 3));
        commitCurrent(repoDir, reader, "OriginConflictFeature", "move incoming origin");

        LvcGitBranchOps.checkoutBranchToWorkingTree(
                repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        moveManualOriginInWorkingManifest(repoDir, List.of(4, 5, 6));
        LvcSemanticRepository.CommitResult mainCommit = commitCurrent(
                repoDir, reader, "OriginConflictMain", "move current origin");

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(
                    repoDir, branchName, player("OriginConflictMerger"));
            throw new AssertionError(
                    "different manual-origin changes should conflict");
        }
        catch (LvcMergeConflictException expected)
        {
            IntegrationTestSupport.assertEquals(
                    LvcMergeConflictException.Reason.MANUAL_ORIGIN,
                    expected.reason(),
                    "manual-origin conflicts should be typed distinctly");
        }

        IntegrationTestSupport.assertEquals(
                mainCommit.commit().getId(), LvcRepository.resolveHead(repoDir),
                "manual-origin conflict must not move HEAD");
    }

    private static void renameRegionInWorkingManifest(Path repoDir, String oldName, String newName) throws Exception
    {
        LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir);
        LvcManifest.Site site = manifest.site("main");
        List<LvcManifest.Region> regions = site.regions().stream()
                .map(region -> region.name().equals(oldName) ?
                        new LvcManifest.Region(newName, region.min(), region.size()) :
                        region)
                .toList();
        LvcSemanticRepository.writeVersionedProjectFiles(repoDir,
                manifest.withSite("main", site.withRegions(regions)));
    }

    private static void moveRegionInWorkingManifest(Path repoDir, String name, List<Integer> min) throws Exception
    {
        LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir);
        LvcManifest.Site site = manifest.site("main");
        List<LvcManifest.Region> regions = site.regions().stream()
                .map(region -> region.name().equals(name) ?
                        new LvcManifest.Region(region.name(), min, region.size()) :
                        region)
                .toList();
        LvcSemanticRepository.writeVersionedProjectFiles(repoDir,
                manifest.withSite("main", site.withRegions(regions)));
    }

    private static void resizeRegionInWorkingManifest(Path repoDir, String name, List<Integer> size) throws Exception
    {
        LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir);
        LvcManifest.Site site = manifest.site("main");
        List<LvcManifest.Region> regions = site.regions().stream()
                .map(region -> region.name().equals(name) ?
                        new LvcManifest.Region(region.name(), region.min(), size) :
                        region)
                .toList();
        LvcSemanticRepository.writeVersionedProjectFiles(repoDir,
                manifest.withSite("main", site.withRegions(regions)));
    }

    private static void moveManualOriginInWorkingManifest(
            Path repoDir,
            List<Integer> origin) throws Exception
    {
        LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir);
        LvcSemanticRepository.writeVersionedProjectFiles(
                repoDir,
                manifest.withSiteManualOrigin("main", origin));
    }
}
