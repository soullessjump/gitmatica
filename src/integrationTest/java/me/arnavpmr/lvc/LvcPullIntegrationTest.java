package me.arnavpmr.lvc;

import me.arnavpmr.lvc.mc.git.LvcMinecraftBranchMerge;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.placementAt;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.twoBlockSite;
import static me.arnavpmr.lvc.LvcRepositoryTestSupport.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import me.arnavpmr.lvc.core.git.LvcBranchMergeResult;
import me.arnavpmr.lvc.core.git.LvcBranchMergeStatus;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcGitRemoteOps;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

final class LvcPullIntegrationTest
{
    private static final String TRACKING_BRANCH = "origin/" + LvcGitBranchOps.DEFAULT_BRANCH;

    private LvcPullIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("pull fast-forwards to newer remote commits", LvcPullIntegrationTest::pullFastForwardsToRemote);
        IntegrationTestSupport.run("pull merges diverged local and remote commits", LvcPullIntegrationTest::pullMergesDivergedHistory);
        IntegrationTestSupport.run("pull reports up to date after push", LvcPullIntegrationTest::pullIsUpToDateAfterPush);
        IntegrationTestSupport.run("pull fails when the remote lacks the current branch", LvcPullIntegrationTest::pullFailsWithoutRemoteBranch);
    }

    private static void pullFastForwardsToRemote() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Pull Fast Forward");
        pushToNewRemote(repo.path());
        resetHard(repo.path(), repo.first().commit());

        String tracking = LvcGitRemoteOps.fetchCurrentBranch(repo.path());
        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(repo.path(), tracking, player("PullFastForward"));

        IntegrationTestSupport.assertEquals(TRACKING_BRANCH, tracking, "fetch should name the remote-tracking branch");
        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.FAST_FORWARD, result.status(), "pull should fast-forward when only the remote moved");
        IntegrationTestSupport.assertEquals(repo.second().commit().getId(), LvcRepository.resolveHead(repo.path()), "pull should move HEAD to the remote tip");
        IntegrationTestSupport.assertEquals(LvcGitBranchOps.DEFAULT_BRANCH, LvcGitBranchOps.headPointerName(repo.path()), "pull should keep the local branch checked out");
    }

    private static void pullMergesDivergedHistory() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-pull-merge-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.CommitResult initial = LvcSemanticRepository.initProject(repoDir, "Pull Merge", twoBlockSite(), placementAt(0, 0, 0), reader, player("PullInitial"));
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:gold_block");
        LvcSemanticRepository.CommitResult remoteCommit = commitCurrent(repoDir, reader, "PullRemote", "remote changes second block");
        pushToNewRemote(repoDir);

        resetHard(repoDir, initial.commit());
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:stone");
        LvcSemanticRepository.CommitResult localCommit = commitCurrent(repoDir, reader, "PullLocal", "local changes first block");

        String tracking = LvcGitRemoteOps.fetchCurrentBranch(repoDir);
        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(repoDir, tracking, player("PullMerger"));

        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.MERGED, result.status(), "pull should merge diverged histories");
        assertMergeRestoreJournal(repoDir, result.commitId(), LvcGitBranchOps.DEFAULT_BRANCH, tracking, localCommit.commit().getName());

        try (Git git = Git.open(repoDir.toFile());
             RevWalk revWalk = new RevWalk(git.getRepository()))
        {
            RevCommit head = revWalk.parseCommit(git.getRepository().resolve(Constants.HEAD));
            IntegrationTestSupport.assertEquals(2, head.getParentCount(), "pull merge should have two parents");
            IntegrationTestSupport.assertEquals(localCommit.commit().getId(), head.getParent(0).getId(), "first parent should be the local tip");
            IntegrationTestSupport.assertEquals(remoteCommit.commit().getId(), head.getParent(1).getId(), "second parent should be the remote tip");
        }

        LvcChunk mergedChunk = readOnlyChunk(repoDir);
        IntegrationTestSupport.assertEquals("minecraft:dirt", mergedChunk.blockStateAtTrackedOrdinal(0), "pull merge should keep the local edit");
        IntegrationTestSupport.assertEquals("minecraft:gold_block", mergedChunk.blockStateAtTrackedOrdinal(1), "pull merge should include the remote edit");
    }

    private static void pullIsUpToDateAfterPush() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Pull Up To Date");
        pushToNewRemote(repo.path());

        String tracking = LvcGitRemoteOps.fetchCurrentBranch(repo.path());
        LvcBranchMergeResult result = LvcMinecraftBranchMerge.mergeBranch(repo.path(), tracking, player("PullUpToDate"));

        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.UP_TO_DATE, result.status(), "pull right after push should be up to date");
        IntegrationTestSupport.assertEquals(repo.second().commit().getId(), LvcRepository.resolveHead(repo.path()), "up-to-date pull should not move HEAD");
    }

    private static void pullFailsWithoutRemoteBranch() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Pull Missing Branch");
        Path remoteDir = Files.createTempDirectory("lvc-pull-remote-").resolve("remote.git");

        try (Git ignored = Git.init().setBare(true).setDirectory(remoteDir.toFile()).call())
        {
            LvcGitRemoteOps.setRemote(repo.path(), remoteDir.toUri().toString());
        }

        try
        {
            LvcGitRemoteOps.fetchCurrentBranch(repo.path());
            throw new AssertionError("fetch should fail when the remote has no current branch");
        }
        catch (IOException e)
        {
            IntegrationTestSupport.assertTrue(e.getMessage().contains("no branch"), "missing remote branch message: " + e.getMessage());
        }
    }

    private static void pushToNewRemote(Path repoDir) throws Exception
    {
        Path remoteDir = Files.createTempDirectory("lvc-pull-remote-").resolve("remote.git");

        try (Git ignored = Git.init().setBare(true).setDirectory(remoteDir.toFile()).call())
        {
            LvcGitRemoteOps.setRemote(repoDir, remoteDir.toUri().toString());
            LvcGitRemoteOps.push(repoDir);
        }
    }

    private static void resetHard(Path repoDir, RevCommit commit) throws Exception
    {
        try (Git git = Git.open(repoDir.toFile()))
        {
            git.reset().setMode(ResetCommand.ResetType.HARD).setRef(commit.getName()).call();
        }
    }
}
