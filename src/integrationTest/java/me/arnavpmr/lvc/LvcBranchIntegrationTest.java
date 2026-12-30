package me.arnavpmr.lvc;

import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.core.git.LvcGitHistoryOps;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.litematica.project.LvcProjectCatalog;
import me.arnavpmr.lvc.litematica.project.LvcProjectSummary;
import me.arnavpmr.lvc.litematica.project.LvcProject;
import static me.arnavpmr.lvc.LvcRepositoryTestSupport.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import me.arnavpmr.lvc.core.storage.LvcRepository;

final class LvcBranchIntegrationTest
{
    private LvcBranchIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("commit history remains scoped to the branch after checkout", LvcBranchIntegrationTest::commitHistoryRemainsScopedToBranchAfterCheckout);
        IntegrationTestSupport.run("a branch can be created at an older version without switching", LvcBranchIntegrationTest::branchCanBeCreatedAtOlderVersion);
        IntegrationTestSupport.run("history graph lists every branch with parents and branch names", LvcBranchIntegrationTest::historyGraphListsEveryBranch);
        IntegrationTestSupport.run("history graph lays out a merge in two lanes", LvcBranchIntegrationTest::historyGraphLaysOutMerge);
        IntegrationTestSupport.run("head commit detection compares resolved Git commits", LvcBranchIntegrationTest::headCommitDetectionComparesResolvedGitCommits);
        IntegrationTestSupport.run("head pointer name shows branch or detached commit", LvcBranchIntegrationTest::headPointerNameShowsBranchOrDetachedCommit);
        IntegrationTestSupport.run("detached head at branch tip can reattach without restore", LvcBranchIntegrationTest::detachedHeadAtBranchTipCanReattachWithoutRestore);
        IntegrationTestSupport.run("detached older head can reattach after checking out branch tip", LvcBranchIntegrationTest::detachedOlderHeadCanReattachAfterCheckingOutBranchTip);
        IntegrationTestSupport.run("create branch shows branch start and later commits", LvcBranchIntegrationTest::createBranchShowsBranchStartAndLaterCommits);
        IntegrationTestSupport.run("create branch rejects duplicate invalid and empty repo inputs", LvcBranchIntegrationTest::createBranchRejectsDuplicateInvalidAndEmptyRepoInputs);
        IntegrationTestSupport.run("delete branch removes non-current branch and rejects protected inputs", LvcBranchIntegrationTest::deleteBranchRemovesNonCurrentBranchAndRejectsProtectedInputs);
        IntegrationTestSupport.run("rename branch updates refs metadata and rejects invalid inputs", LvcBranchIntegrationTest::renameBranchUpdatesRefsMetadataAndRejectsInvalidInputs);
    }

    private static void commitHistoryRemainsScopedToBranchAfterCheckout() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Branch Scoped History");
        List<String> branchHistory = LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList();

        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), repo.first().commit().getName());

        List<String> historyAfterDetachedCommit = LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList();
        IntegrationTestSupport.assertEquals(branchHistory, historyAfterDetachedCommit, "history should stay scoped to the branch selected before checkout");
        IntegrationTestSupport.assertTrue(historyAfterDetachedCommit.contains(repo.second().commit().getName()), "branch tip should remain visible");
    }

    private static void headCommitDetectionComparesResolvedGitCommits() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Head Match");

        IntegrationTestSupport.assertTrue(LvcGitBranchOps.headMatchesCommit(repo.path(), repo.second().commit().getName()), "branch HEAD should match the newest commit");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.headMatchesCommit(repo.path(), repo.first().commit().getName()), "branch HEAD should not match an older commit");

        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), repo.first().commit().getName());

        IntegrationTestSupport.assertTrue(LvcGitBranchOps.headMatchesCommit(repo.path(), repo.first().commit().getName().substring(0, 8)), "detached HEAD should match the selected short commit id");
    }

    private static void headPointerNameShowsBranchOrDetachedCommit() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Head Pointer");

        IntegrationTestSupport.assertEquals(LvcGitBranchOps.DEFAULT_BRANCH, LvcGitBranchOps.headPointerName(repo.path()), "attached HEAD should display the branch name");

        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), repo.first().commit().getName());

        IntegrationTestSupport.assertEquals(repo.first().commit().getName().substring(0, 8), LvcGitBranchOps.headPointerName(repo.path()), "detached HEAD should display the short commit id");
    }

    private static void detachedHeadAtBranchTipCanReattachWithoutRestore() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Reattach Tip");

        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), repo.second().commit().getName());

        IntegrationTestSupport.assertTrue(LvcGitBranchOps.isDetachedHead(repo.path()), "checking out the current commit by id should detach HEAD");
        IntegrationTestSupport.assertTrue(LvcGitBranchOps.reattachHeadToBranchIfAtTip(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH), "detached branch tip should reattach to the branch");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.isDetachedHead(repo.path()), "reattached HEAD should be on a local branch");
        IntegrationTestSupport.assertEquals(repo.second().commit().getId(), LvcRepository.resolveHead(repo.path()), "reattach must not move HEAD");

        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), repo.first().commit().getName());

        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.reattachHeadToBranchIfAtTip(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH), "older detached commits should not silently reattach to the branch tip");
        IntegrationTestSupport.assertTrue(LvcGitBranchOps.isDetachedHead(repo.path()), "older checkout should remain detached");
    }

    private static void detachedOlderHeadCanReattachAfterCheckingOutBranchTip() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Reattach After Tip Checkout");

        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), repo.first().commit().getName());
        IntegrationTestSupport.assertTrue(LvcGitBranchOps.isDetachedHead(repo.path()), "older checkout should detach HEAD");

        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), repo.second().commit().getName());
        IntegrationTestSupport.assertTrue(LvcGitBranchOps.reattachHeadToBranchIfAtTip(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH), "checking out the branch tip by commit id should be reattachable");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.isDetachedHead(repo.path()), "branch tip checkout should end attached after reattach");
        IntegrationTestSupport.assertEquals(repo.second().commit().getId(), LvcRepository.resolveHead(repo.path()), "reattach after tip checkout must keep HEAD at the selected commit");
    }

    private static void createBranchShowsBranchStartAndLaterCommits() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Create Branch History");
        List<String> mainHistory = LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList();

        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repo.path(), "feature/build");

        IntegrationTestSupport.assertEquals("feature/build", branchName, "created branch name should be normalized");
        IntegrationTestSupport.assertEquals("feature/build", LvcGitBranchOps.headPointerName(repo.path()), "new branch should become the active HEAD branch");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.isDetachedHead(repo.path()), "created branch checkout should keep HEAD attached");
        IntegrationTestSupport.assertEquals(repo.second().commit().getId(), LvcRepository.resolveHead(repo.path()), "creating a branch must not move away from the current commit");

        List<String> branchHistory = LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList();
        IntegrationTestSupport.assertEquals(List.of(repo.second().commit().getName()), branchHistory, "new branch should show only its start commit before new work");

        LvcSemanticRepository.CommitResult featureCommit = commitSingleBlock(repo.path(), repo.second(), repo.reader(), "minecraft:gold_block", "FeatureCommit", "feature work");

        branchHistory = LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList();
        IntegrationTestSupport.assertEquals(List.of(featureCommit.commit().getName(), repo.second().commit().getName()), branchHistory, "branch history should show branch commits back to the start commit");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH);

        List<String> mainHistoryAfterBranchWork = LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList();
        IntegrationTestSupport.assertEquals(mainHistory, mainHistoryAfterBranchWork, "main history should remain full and unchanged");
        LvcProjectSummary summary = LvcProjectCatalog.summarize(new LvcProject("Create Branch History", repo.path()));
        IntegrationTestSupport.assertEquals(3, summary.versionCount(), "project summary should count unique commits across all local branches");

        List<String> branches = LvcGitBranchOps.listLocalBranches(repo.path());
        IntegrationTestSupport.assertTrue(branches.contains(LvcGitBranchOps.DEFAULT_BRANCH), "main branch should still exist");
        IntegrationTestSupport.assertTrue(branches.contains("feature/build"), "new branch should be listed");
    }

    private static void createBranchRejectsDuplicateInvalidAndEmptyRepoInputs() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Create Branch Validation");

        LvcGitBranchOps.createAndCheckoutBranch(repo.path(), "feature/valid");
        assertCreateBranchRejected(repo.path(), "feature/valid", "Branch already exists");
        assertCreateBranchRejected(repo.path(), "FEATURE/VALID", "Branch already exists");
        assertCreateBranchRejected(repo.path(), " ", "must not be blank");
        assertCreateBranchRejected(repo.path(), "HEAD", "cannot be HEAD");
        assertCreateBranchRejected(repo.path(), "refs/heads/bad", "must not start with refs/");
        assertCreateBranchRejected(repo.path(), "bad branch", "must not contain whitespace");
        assertCreateBranchRejected(repo.path(), "bad..branch", "Invalid branch name");

        Path emptyRepo = Files.createTempDirectory("lvc-empty-branch-");

        try (Git ignored = Git.init().setDirectory(emptyRepo.toFile()).setInitialBranch(LvcGitBranchOps.DEFAULT_BRANCH).call())
        {
            assertCreateBranchRejected(emptyRepo, "feature/empty", "Create the first version");
        }
    }

    private static void deleteBranchRemovesNonCurrentBranchAndRejectsProtectedInputs() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Delete Branch Validation");
        String branchName = LvcGitBranchOps.createAndCheckoutBranch(repo.path(), "feature/delete");
        LvcSemanticRepository.CommitResult featureCommit = commitSingleBlock(repo.path(), repo.second(), repo.reader(), "minecraft:gold_block", "DeleteFeature", "feature work");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH);

        String deletedBranchName = LvcGitBranchOps.deleteBranch(repo.path(), branchName);

        IntegrationTestSupport.assertEquals(branchName, deletedBranchName, "deleted branch name should be returned");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.listLocalBranches(repo.path()).contains(branchName), "deleted branch should disappear from local branch list");
        IntegrationTestSupport.assertEquals(LvcGitBranchOps.DEFAULT_BRANCH, LvcGitBranchOps.headPointerName(repo.path()), "deleting another branch must not move HEAD");

        List<String> mainHistory = LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList();
        IntegrationTestSupport.assertEquals(List.of(repo.second().commit().getName(), repo.first().commit().getName()), mainHistory, "main history should remain unchanged after deleting another branch");

        try (Git git = Git.open(repo.path().toFile()))
        {
            IntegrationTestSupport.assertEquals(null, git.getRepository().getConfig().getString("lvcBranchStart", branchName, "commit"), "branch start metadata should be removed");
            IntegrationTestSupport.assertEquals(null, git.getRepository().resolve(Constants.R_HEADS + branchName), "deleted branch ref should be gone");
            IntegrationTestSupport.assertTrue(git.getRepository().resolve(featureCommit.commit().getName()) != null, "force-deleted branch commit object may remain until Git GC");
        }

        assertDeleteBranchRejected(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH, "Cannot delete the checked-out branch");
        assertDeleteBranchRejected(repo.path(), "feature/missing", "Branch does not exist");
        assertDeleteBranchRejected(repo.path(), " ", "must not be blank");
    }

    private static void renameBranchUpdatesRefsMetadataAndRejectsInvalidInputs() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Rename Branch Validation");
        String oldBranchName = LvcGitBranchOps.createAndCheckoutBranch(repo.path(), "feature/old");
        LvcSemanticRepository.CommitResult featureCommit = commitSingleBlock(repo.path(), repo.second(), repo.reader(), "minecraft:gold_block", "RenameFeature", "feature work");
        List<String> oldBranchHistory = LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList();

        String renamedCurrentBranch = LvcGitBranchOps.renameBranch(repo.path(), oldBranchName, "feature/new");

        IntegrationTestSupport.assertEquals("feature/new", renamedCurrentBranch, "renamed current branch name should be returned");
        IntegrationTestSupport.assertEquals("feature/new", LvcGitBranchOps.headPointerName(repo.path()), "renaming the checked-out branch should keep HEAD attached to the new branch");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.listLocalBranches(repo.path()).contains(oldBranchName), "old branch name should disappear after current branch rename");
        IntegrationTestSupport.assertTrue(LvcGitBranchOps.listLocalBranches(repo.path()).contains("feature/new"), "new branch name should appear after current branch rename");
        IntegrationTestSupport.assertEquals(featureCommit.commit().getName(), LvcGitBranchOps.localBranchTipCommitId(repo.path(), "feature/new"), "renamed branch tip should keep the old branch commit");
        IntegrationTestSupport.assertEquals(oldBranchHistory, LvcGitHistoryOps.listCommits(repo.path()).stream().map(LvcCommitInfo::id).toList(), "renamed current branch should keep focused branch history");

        try (Git git = Git.open(repo.path().toFile()))
        {
            Repository repository = git.getRepository();
            IntegrationTestSupport.assertEquals(null, repository.getConfig().getString("lvcBranchStart", oldBranchName, "commit"), "old branch-start metadata should be removed after rename");
            IntegrationTestSupport.assertEquals(repo.second().commit().getName(), repository.getConfig().getString("lvcBranchStart", "feature/new", "commit"), "new branch-start metadata should keep the original start commit");
            IntegrationTestSupport.assertEquals(null, repository.resolve(Constants.R_HEADS + oldBranchName), "old branch ref should be gone after rename");
            IntegrationTestSupport.assertTrue(repository.resolve(Constants.R_HEADS + "feature/new") != null, "new branch ref should exist after rename");
            IntegrationTestSupport.assertEquals(Constants.R_HEADS + "feature/new", repository.getConfig().getString("lvc", null, "historyBranch"), "history branch metadata should follow current branch rename");
        }

        LvcGitBranchOps.checkoutBranchToWorkingTree(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH);

        String renamedOtherBranch = LvcGitBranchOps.renameBranch(repo.path(), "feature/new", "feature/renamed");

        IntegrationTestSupport.assertEquals("feature/renamed", renamedOtherBranch, "renamed non-current branch name should be returned");
        IntegrationTestSupport.assertEquals(LvcGitBranchOps.DEFAULT_BRANCH, LvcGitBranchOps.headPointerName(repo.path()), "renaming another branch must not move HEAD");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.listLocalBranches(repo.path()).contains("feature/new"), "old non-current branch name should disappear");
        IntegrationTestSupport.assertTrue(LvcGitBranchOps.listLocalBranches(repo.path()).contains("feature/renamed"), "new non-current branch name should appear");

        try (Git git = Git.open(repo.path().toFile()))
        {
            Repository repository = git.getRepository();
            IntegrationTestSupport.assertEquals(null, repository.getConfig().getString("lvcBranchStart", "feature/new", "commit"), "intermediate branch-start metadata should be removed after second rename");
            IntegrationTestSupport.assertEquals(repo.second().commit().getName(), repository.getConfig().getString("lvcBranchStart", "feature/renamed", "commit"), "renamed non-current branch should keep branch-start metadata");
        }

        assertRenameBranchRejected(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH, "feature/renamed", "Branch already exists");
        assertRenameBranchRejected(repo.path(), "feature/missing", "feature/unused", "Branch does not exist");
        assertRenameBranchRejected(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH, " ", "must not be blank");
        assertRenameBranchRejected(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH, "HEAD", "cannot be HEAD");
        assertRenameBranchRejected(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH, "refs/heads/bad", "must not start with refs/");
        assertRenameBranchRejected(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH, "bad branch", "must not contain whitespace");
        assertRenameBranchRejected(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH, "bad..branch", "Invalid branch name");
        assertRenameBranchRejected(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH, LvcGitBranchOps.DEFAULT_BRANCH, "must be different");
    }

    private static void branchCanBeCreatedAtOlderVersion() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Branch At Version");
        String first = repo.first().commit().getId().name();
        String headBefore = LvcGitBranchOps.headPointerName(repo.path());

        String created = LvcGitBranchOps.createBranchAt(repo.path(), "from-first", first);

        IntegrationTestSupport.assertEquals("from-first", created, "the branch keeps its name");
        IntegrationTestSupport.assertEquals(first, LvcGitBranchOps.localBranchTipCommitId(repo.path(), "from-first"), "the branch points at the chosen version");
        IntegrationTestSupport.assertEquals(headBefore, LvcGitBranchOps.headPointerName(repo.path()), "creating the branch does not switch to it");

        boolean rejected = false;

        try
        {
            LvcGitBranchOps.createBranchAt(repo.path(), "from-first", first);
        }
        catch (Exception e)
        {
            rejected = true;
        }

        IntegrationTestSupport.assertTrue(rejected, "an existing branch name is rejected");
    }

    private static void historyGraphListsEveryBranch() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("History Graph");
        String first = repo.first().commit().getId().name();
        LvcGitBranchOps.createBranchAt(repo.path(), "side", first);
        String sideTip;

        try (org.eclipse.jgit.api.Git git = org.eclipse.jgit.api.Git.open(repo.path().toFile()))
        {
            String current = git.getRepository().getFullBranch();
            git.checkout().setName("side").call();
            sideTip = git.commit().setAllowEmpty(true).setMessage("side work").setAuthor("t", "t@example.com").setCommitter("t", "t@example.com").call().getName();
            git.checkout().setName(org.eclipse.jgit.lib.Repository.shortenRefName(current)).call();
        }

        java.util.List<me.arnavpmr.lvc.core.git.LvcCommitInfo> graph = me.arnavpmr.lvc.core.git.LvcGitHistoryOps.listGraph(repo.path());
        java.util.Map<String, Integer> order = new java.util.HashMap<>();

        for (int i = 0; i < graph.size(); i++)
        {
            order.put(graph.get(i).id(), i);
        }

        IntegrationTestSupport.assertEquals(3, graph.size(), "the graph holds both branches' versions once each");
        IntegrationTestSupport.assertTrue(order.containsKey(sideTip), "the other branch's version is listed");

        for (me.arnavpmr.lvc.core.git.LvcCommitInfo commit : graph)
        {
            for (String parent : commit.parentIds())
            {
                IntegrationTestSupport.assertTrue(order.get(parent) > order.get(commit.id()), "parents come after their children");
            }
        }

        me.arnavpmr.lvc.core.git.LvcCommitInfo side = graph.get(order.get(sideTip));
        IntegrationTestSupport.assertTrue(side.refs().contains("side"), "the branch name is attached to its tip");
        IntegrationTestSupport.assertEquals(java.util.List.of(first), side.parentIds(), "the branch version records its parent");
    }

    private static void historyGraphLaysOutMerge()
    {
        java.util.List<me.arnavpmr.lvc.core.git.LvcCommitInfo> commits = java.util.List.of(
                graphCommit("m", "b", "c"),
                graphCommit("b", "a"),
                graphCommit("c", "a"),
                graphCommit("a"));
        me.arnavpmr.lvc.core.git.LvcCommitGraph graph = me.arnavpmr.lvc.core.git.LvcCommitGraph.layout(commits);

        IntegrationTestSupport.assertEquals(2, graph.laneCount(), "a merge needs two lanes");
        IntegrationTestSupport.assertEquals(0, graph.row("m").lane(), "the merge sits in the first lane");
        IntegrationTestSupport.assertTrue(graph.row("m").bottom().contains(new me.arnavpmr.lvc.core.git.LvcCommitGraph.Edge(0, 1)), "the merge opens a lane for its second parent");
        IntegrationTestSupport.assertEquals(1, graph.row("c").lane(), "the merged branch runs in the second lane");
        IntegrationTestSupport.assertTrue(graph.row("b").bottom().contains(new me.arnavpmr.lvc.core.git.LvcCommitGraph.Edge(1, 1)), "the second lane passes beside the first branch");
        IntegrationTestSupport.assertEquals(0, graph.row("a").lane(), "the common ancestor returns to the first lane");
        IntegrationTestSupport.assertTrue(graph.row("a").top().contains(new me.arnavpmr.lvc.core.git.LvcCommitGraph.Edge(1, 0)), "the second lane joins at the common ancestor");
        IntegrationTestSupport.assertEquals(1, me.arnavpmr.lvc.core.git.LvcCommitGraph.layout(java.util.List.of(graphCommit("y", "x"), graphCommit("x"))).laneCount(), "a straight history uses one lane");
    }

    private static me.arnavpmr.lvc.core.git.LvcCommitInfo graphCommit(String id, String... parents)
    {
        return new me.arnavpmr.lvc.core.git.LvcCommitInfo(id, id, id, "", "t", "", 0, "", java.util.List.of(parents), java.util.List.of());
    }
}
