package me.arnavpmr.lvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcVersionSteps;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand;
import org.eclipse.jgit.lib.PersonIdent;

final class LvcVersionStepsIntegrationTest
{
    private static final PersonIdent AUTHOR = new PersonIdent("Tester", "tester@example.invalid");

    private LvcVersionStepsIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("version steps walk the branch and stop at both ends", LvcVersionStepsIntegrationTest::walksAndStops);
        IntegrationTestSupport.run("version steps skip versions that came in through a merge", LvcVersionStepsIntegrationTest::skipsMergedVersions);
        IntegrationTestSupport.run("version steps stay inside a branch's own history", LvcVersionStepsIntegrationTest::staysInsideBranch);
        IntegrationTestSupport.run("branch steps follow the list and wrap around", LvcVersionStepsIntegrationTest::branchesWrap);
    }

    private static void walksAndStops() throws Exception
    {
        Path repo = createRepo();
        String first = commit(repo, "first");
        String second = commit(repo, "second");
        String third = commit(repo, "third");

        assertStep(null, repo, false, "nothing is newer than the tip");
        assertStep(second, repo, true, "one step back from the tip");
        load(repo, second);
        IntegrationTestSupport.assertTrue(LvcGitBranchOps.isDetachedHead(repo), "an older version is loaded off the branch");
        assertStep(first, repo, true, "back again after loading an older version");
        assertStep(third, repo, false, "forward again after loading an older version");
        load(repo, first);
        assertStep(null, repo, true, "nothing is older than the first version");
        assertStep(second, repo, false, "forward goes one version, not to the tip");

        LvcVersionSteps.Loaded loaded = LvcVersionSteps.loaded(repo);
        IntegrationTestSupport.assertEquals("main", loaded.branch(), "the loaded version still belongs to its branch");
        IntegrationTestSupport.assertEquals("first", loaded.version().message(), "the loaded version is described");

        load(repo, third);
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.isDetachedHead(repo), "stepping to the tip returns to the branch");
    }

    private static void skipsMergedVersions() throws Exception
    {
        Path repo = createRepo();
        String base = commit(repo, "base");
        LvcGitBranchOps.createAndCheckoutBranch(repo, "feature");
        String side = commit(repo, "side");
        LvcGitBranchOps.checkoutBranchToWorkingTree(repo, "main");
        String main = commit(repo, "main work");
        String merge;

        try (Git git = Git.open(repo.toFile()))
        {
            merge = git.merge().include(git.getRepository().resolve("feature")).setCommit(true)
                    .setFastForward(MergeCommand.FastForwardMode.NO_FF).setMessage("merge").call().getNewHead().getName();
        }

        assertStep(main, repo, true, "back from a merge stays on the branch's own line");
        load(repo, main);
        assertStep(base, repo, true, "back past the merge");
        assertStep(merge, repo, false, "forward to the merge");
        load(repo, side);
        assertStep(merge, repo, false, "forward from a merged version goes to where it came in");
        assertStep(base, repo, true, "back from a merged version goes to where it left");
    }

    private static void staysInsideBranch() throws Exception
    {
        Path repo = createRepo();
        String old = commit(repo, "old");
        String base = commit(repo, "base");
        LvcGitBranchOps.createAndCheckoutBranch(repo, "feature");
        String first = commit(repo, "feature one");
        String second = commit(repo, "feature two");

        load(repo, first);
        assertStep(second, repo, false, "forward stays on the remembered branch");
        assertStep(base, repo, true, "back to where the branch started");
        load(repo, base);
        assertStep(null, repo, true, "the branch history ends where the list ends");
        assertStep(first, repo, false, "forward from the start of the branch");

        LvcGitBranchOps.checkoutBranchToWorkingTree(repo, "main");
        assertStep(old, repo, true, "main has its own steps");
        load(repo, second);
        IntegrationTestSupport.assertEquals(null, LvcVersionSteps.loaded(repo).branch(), "a version of another branch is not called part of main");
        assertStep(null, repo, false, "main has nothing newer than another branch's version");
        assertStep(base, repo, true, "back returns to main");
    }

    private static void branchesWrap()
    {
        List<String> branches = List.of("a", "b", "c");
        assertBranch("b", branches, "a", false);
        assertBranch("a", branches, "c", false);
        assertBranch("c", branches, "a", true);
        assertBranch("a", branches, "b", true);
        assertBranch(null, List.of("main"), "main", false);
        assertBranch("a", branches, "gone", false);
    }

    private static Path createRepo() throws Exception
    {
        Path repo = Files.createTempDirectory("lvc-version-steps-");
        Git.init().setDirectory(repo.toFile()).setInitialBranch("main").call().close();
        return repo;
    }

    private static String commit(Path repo, String message) throws Exception
    {
        Files.writeString(repo.resolve(message + ".txt"), message);

        try (Git git = Git.open(repo.toFile()))
        {
            git.add().addFilepattern(".").call();
            return git.commit().setMessage(message).setAuthor(AUTHOR).setCommitter(AUTHOR).setSign(false).call().getName();
        }
    }

    // What loading a version does to the repository once the world is written.
    private static void load(Path repo, String commitId) throws Exception
    {
        LvcGitBranchOps.checkoutCommitToWorkingTree(repo, commitId);
        LvcGitBranchOps.reattachHeadToBranchIfAtTip(repo, LvcGitBranchOps.preferredCheckoutBranchName(repo));
    }

    private static void assertStep(String expected, Path repo, boolean older, String message) throws Exception
    {
        IntegrationTestSupport.assertEquals(expected, LvcVersionSteps.neighbor(repo, older).map(LvcCommitInfo::id).orElse(null), message);
    }

    private static void assertBranch(String expected, List<String> branches, String current, boolean previous)
    {
        IntegrationTestSupport.assertEquals(Optional.ofNullable(expected), LvcVersionSteps.neighborBranch(branches, current, previous),
                (previous ? "before " : "after ") + current);
    }
}
