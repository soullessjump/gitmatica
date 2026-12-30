package me.arnavpmr.lvc;

import me.arnavpmr.lvc.mc.git.LvcMinecraftBranchMerge;
import static me.arnavpmr.lvc.LvcRepositoryTestSupport.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.StoredConfig;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcGitRemoteOps;
import me.arnavpmr.lvc.core.git.LvcRemoteProgress;
import me.arnavpmr.lvc.litematica.project.LvcProjectCatalog;
import me.arnavpmr.lvc.litematica.project.LvcProjectPaths;
import me.arnavpmr.lvc.core.storage.LvcRepository;

final class LvcCloneIntegrationTest
{
    private LvcCloneIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("clone creates a project from a remote", LvcCloneIntegrationTest::cloneCreatesProject);
        IntegrationTestSupport.run("clone names a second copy with a suffix", LvcCloneIntegrationTest::cloneAddsSuffixForDuplicates);
        IntegrationTestSupport.run("clone rejects a repository that is not a project", LvcCloneIntegrationTest::cloneRejectsNonProject);
        IntegrationTestSupport.run("clone rejects an empty remote", LvcCloneIntegrationTest::cloneRejectsEmptyRemote);
        IntegrationTestSupport.run("clone derives project names from remote URLs", LvcCloneIntegrationTest::cloneDerivesProjectNames);
        IntegrationTestSupport.run("clone reports progress", LvcCloneIntegrationTest::cloneReportsProgress);
        IntegrationTestSupport.run("a cancelled clone leaves no project folder", LvcCloneIntegrationTest::cancelledCloneLeavesNothing);
        IntegrationTestSupport.run("a cancelled push leaves the remote unchanged", LvcCloneIntegrationTest::cancelledPushLeavesRemote);
        IntegrationTestSupport.run("ahead and behind counts follow the remote", LvcCloneIntegrationTest::aheadBehindFollowsRemote);
        IntegrationTestSupport.run("ahead count follows the pushed branch while HEAD is detached", LvcCloneIntegrationTest::aheadCountWhileDetached);
        IntegrationTestSupport.run("changing the remote URL forgets the old remote's branches", LvcCloneIntegrationTest::changedRemoteForgetsBranches);
    }

    private static void cloneCreatesProject() throws Exception
    {
        SemanticRepo source = createTwoCommitRepo("Clone Source");
        Path remote = pushToNewRemote(source.path());
        Path gameDir = Files.createTempDirectory("lvc-clone-game-");

        Path cloned = LvcProjectCatalog.cloneProject(gameDir, remote.toUri().toString());

        IntegrationTestSupport.assertEquals(LvcProjectPaths.reposDirectory(gameDir).resolve("remote").toAbsolutePath().normalize(),
                cloned.toAbsolutePath().normalize(), "clone goes into the projects folder, named after the repository");
        IntegrationTestSupport.assertTrue(LvcProjectCatalog.isProjectRepository(cloned), "clone should be a Gitmatica project");
        IntegrationTestSupport.assertEquals(1, LvcProjectCatalog.listProjects(gameDir).size(), "clone should be listed");
        IntegrationTestSupport.assertEquals(source.second().commit().getId(), LvcRepository.resolveHead(cloned), "clone should check out the remote tip");
        IntegrationTestSupport.assertEquals(LvcGitBranchOps.DEFAULT_BRANCH, LvcGitBranchOps.headPointerName(cloned), "clone should be on the remote default branch");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.hasUncommittedChanges(cloned), "clone should leave a clean working tree");
        IntegrationTestSupport.assertEquals(remote.toUri().toString(), LvcGitRemoteOps.remoteOriginUrl(cloned), "clone should keep the remote URL");

        try (Git git = Git.open(cloned.toFile()))
        {
            StoredConfig config = git.getRepository().getConfig();
            IntegrationTestSupport.assertEquals("false", config.getString(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_AUTOCRLF), "clone should disable line ending conversion");
            IntegrationTestSupport.assertEquals("origin", config.getString("branch", LvcGitBranchOps.DEFAULT_BRANCH, "remote"), "clone should track origin");
        }

        IntegrationTestSupport.assertEquals("UP_TO_DATE", pullStatus(cloned), "a fresh clone should already be up to date");
    }

    private static void cloneAddsSuffixForDuplicates() throws Exception
    {
        SemanticRepo source = createTwoCommitRepo("Clone Duplicate");
        Path remote = pushToNewRemote(source.path());
        Path gameDir = Files.createTempDirectory("lvc-clone-game-");

        LvcProjectCatalog.cloneProject(gameDir, remote.toUri().toString());
        Path second = LvcProjectCatalog.cloneProject(gameDir, remote.toUri().toString());

        IntegrationTestSupport.assertEquals("remote-2", second.getFileName().toString(), "second clone gets a numbered name");
        IntegrationTestSupport.assertEquals(2, LvcProjectCatalog.listProjects(gameDir).size(), "both clones should be listed");
    }

    private static void cloneRejectsNonProject() throws Exception
    {
        Path plain = Files.createTempDirectory("lvc-clone-plain-");

        try (Git git = Git.init().setDirectory(plain.toFile()).call())
        {
            Files.writeString(plain.resolve("readme.txt"), "not a project", StandardCharsets.UTF_8);
            git.add().addFilepattern("readme.txt").call();
            git.commit().setMessage("plain").setAuthor("t", "t@example.com").setCommitter("t", "t@example.com").call();
        }

        Path remote = pushToNewRemote(plain);
        Path gameDir = Files.createTempDirectory("lvc-clone-game-");
        assertCloneFails(gameDir, remote, "not a Gitmatica project");
    }

    private static void cloneRejectsEmptyRemote() throws Exception
    {
        Path remote = Files.createTempDirectory("lvc-clone-remote-").resolve("remote.git");

        try (Git ignored = Git.init().setBare(true).setDirectory(remote.toFile()).call())
        {
            Path gameDir = Files.createTempDirectory("lvc-clone-game-");
            assertCloneFails(gameDir, remote, "empty");
        }
    }

    private static void cloneDerivesProjectNames()
    {
        IntegrationTestSupport.assertEquals("castle", LvcGitRemoteOps.projectNameFromUrl("https://github.com/someone/castle.git"), "https URL");
        IntegrationTestSupport.assertEquals("castle", LvcGitRemoteOps.projectNameFromUrl("https://github.com/someone/castle/"), "trailing slash");
        IntegrationTestSupport.assertEquals("castle", LvcGitRemoteOps.projectNameFromUrl("https://github.com/someone/castle"), "no .git suffix");
    }

    private static void assertCloneFails(Path gameDir, Path remote, String expectedMessage) throws Exception
    {
        try
        {
            LvcProjectCatalog.cloneProject(gameDir, remote.toUri().toString());
            throw new AssertionError("clone should fail: " + expectedMessage);
        }
        catch (IOException e)
        {
            IntegrationTestSupport.assertTrue(e.getMessage().contains(expectedMessage), "clone failure message: " + e.getMessage());
            IntegrationTestSupport.assertEquals(0, e.getSuppressed().length, "cleanup should not fail: " + java.util.Arrays.toString(e.getSuppressed()));
        }

        IntegrationTestSupport.assertTrue(!Files.exists(LvcProjectPaths.reposDirectory(gameDir).resolve("remote")), "failed clone should leave no folder behind");
    }

    private static String pullStatus(Path repoDir) throws Exception
    {
        String tracking = LvcGitRemoteOps.fetchCurrentBranch(repoDir);
        return LvcMinecraftBranchMerge.mergeBranch(repoDir, tracking, LvcIntegrationFixtures.player("CloneCheck")).status().name();
    }

    private static Path pushToNewRemote(Path repoDir) throws Exception
    {
        Path remoteDir = Files.createTempDirectory("lvc-clone-remote-").resolve("remote.git");

        try (Git ignored = Git.init().setBare(true).setDirectory(remoteDir.toFile()).call())
        {
            LvcGitRemoteOps.setRemote(repoDir, remoteDir.toUri().toString());
            LvcGitRemoteOps.push(repoDir);
        }

        return remoteDir;
    }

    private static void cloneReportsProgress() throws Exception
    {
        SemanticRepo source = createTwoCommitRepo("Clone Progress");
        Path remote = pushToNewRemote(source.path());
        Path gameDir = Files.createTempDirectory("lvc-clone-game-");
        LvcRemoteProgress progress = new LvcRemoteProgress();

        LvcProjectCatalog.cloneProject(gameDir, remote.toUri().toString(), progress);

        IntegrationTestSupport.assertTrue(progress.snapshot().task() != null, "clone should report at least one progress step");
    }

    private static void cancelledCloneLeavesNothing() throws Exception
    {
        SemanticRepo source = createTwoCommitRepo("Clone Cancel");
        Path remote = pushToNewRemote(source.path());
        Path gameDir = Files.createTempDirectory("lvc-clone-game-");
        LvcRemoteProgress progress = new LvcRemoteProgress();
        progress.cancel();

        boolean failed = false;

        try
        {
            LvcProjectCatalog.cloneProject(gameDir, remote.toUri().toString(), progress);
        }
        catch (Exception e)
        {
            failed = true;
        }

        IntegrationTestSupport.assertTrue(failed, "a cancelled clone should fail");
        IntegrationTestSupport.assertTrue(!Files.exists(LvcProjectPaths.repositoryDirectory(gameDir, "remote")), "a cancelled clone should remove its folder");
    }

    private static void cancelledPushLeavesRemote() throws Exception
    {
        SemanticRepo source = createTwoCommitRepo("Push Cancel");
        Path remote = Files.createTempDirectory("lvc-push-cancel-remote-");

        try (Git ignored = Git.init().setBare(true).setDirectory(remote.toFile()).call())
        {
        }

        LvcGitRemoteOps.setRemote(source.path(), remote.toUri().toString());
        LvcRemoteProgress progress = new LvcRemoteProgress();
        progress.cancel();

        try
        {
            LvcGitRemoteOps.push(source.path(), progress);
        }
        catch (Exception e)
        {
            IntegrationTestSupport.assertTrue(e.getMessage() != null, "a cancelled push should explain itself");
        }

        try (Git bare = Git.open(remote.toFile()))
        {
            IntegrationTestSupport.assertTrue(bare.getRepository().getRefDatabase().getRefs().isEmpty(), "a cancelled push should not create remote branches");
        }
    }

    private static void aheadBehindFollowsRemote() throws Exception
    {
        SemanticRepo source = createTwoCommitRepo("Ahead Behind");
        Path remote = pushToNewRemote(source.path());
        Path gameDir = Files.createTempDirectory("lvc-clone-game-");
        Path first = LvcProjectCatalog.cloneProject(gameDir, remote.toUri().toString());
        Path second = LvcProjectCatalog.cloneProject(gameDir, remote.toUri().toString());

        IntegrationTestSupport.assertEquals(new LvcGitRemoteOps.AheadBehind(0, 0), LvcGitRemoteOps.aheadBehind(first), "a fresh clone is level with the remote");

        emptyCommit(second, "pushed");
        LvcGitRemoteOps.push(second);
        emptyCommit(second, "local only");
        LvcGitRemoteOps.fetchOrigin(first);

        IntegrationTestSupport.assertEquals(new LvcGitRemoteOps.AheadBehind(0, 1), LvcGitRemoteOps.aheadBehind(first), "the other clone sees one version to pull");
        IntegrationTestSupport.assertEquals(new LvcGitRemoteOps.AheadBehind(1, 0), LvcGitRemoteOps.aheadBehind(second), "the pushing clone has one version to push");
    }

    private static void aheadCountWhileDetached() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Detached Ahead");
        pushToNewRemote(repo.path());
        emptyCommit(repo.path(), "local only");
        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), repo.first().commit().getName());

        IntegrationTestSupport.assertEquals(new LvcGitRemoteOps.AheadBehind(1, 0), LvcGitRemoteOps.aheadBehind(repo.path()), "the branch still has a version to push");
    }

    private static void changedRemoteForgetsBranches() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Changed Remote");
        Path remote = pushToNewRemote(repo.path());

        LvcGitRemoteOps.setRemote(repo.path(), remote.toUri().toString());
        IntegrationTestSupport.assertEquals(new LvcGitRemoteOps.AheadBehind(0, 0), LvcGitRemoteOps.aheadBehind(repo.path()), "the same URL keeps the known state");

        LvcGitRemoteOps.setRemote(repo.path(), remote.resolveSibling("other.git").toUri().toString());
        IntegrationTestSupport.assertTrue(LvcGitRemoteOps.aheadBehind(repo.path()) == null, "a new URL has an unknown state");
    }

    private static void emptyCommit(Path repository, String message) throws Exception
    {
        try (Git git = Git.open(repository.toFile()))
        {
            git.commit().setAllowEmpty(true).setMessage(message).setAuthor("t", "t@example.com").setCommitter("t", "t@example.com").call();
        }
    }
}
