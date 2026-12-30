package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.LvcRepositoryTestSupport.createTwoCommitRepo;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import me.arnavpmr.lvc.LvcRepositoryTestSupport.SemanticRepo;
import me.arnavpmr.lvc.core.compare.LvcCompareRegions;
import me.arnavpmr.lvc.core.compare.LvcComparePlan;
import me.arnavpmr.lvc.core.compare.LvcVersionPair;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.model.LvcManifest.Region;

final class LvcVersionCompareIntegrationTest
{
    private LvcVersionCompareIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("version compare puts the earlier version first", LvcVersionCompareIntegrationTest::earlierVersionComesFirst);
        IntegrationTestSupport.run("version compare finds the previous version", LvcVersionCompareIntegrationTest::previousVersion);
        IntegrationTestSupport.run("version compare plans read both versions", LvcVersionCompareIntegrationTest::plansReadBothVersions);
        IntegrationTestSupport.run("version compare covers both versions' sub-regions once", LvcVersionCompareIntegrationTest::regionsCoverBothOnce);
    }

    private static void earlierVersionComesFirst() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Compare Order");
        String first = repo.first().commit().getName();
        String second = repo.second().commit().getName();

        IntegrationTestSupport.assertEquals(new LvcVersionPair(first, second), LvcVersionPair.of(repo.path(), first, second), "in order");
        IntegrationTestSupport.assertEquals(new LvcVersionPair(first, second), LvcVersionPair.of(repo.path(), second, first), "swapped");

        String older;
        String newer;

        try (Git git = Git.open(repo.path().toFile()))
        {
            older = commitAt(git, 1_000_000).getName();
            git.checkout().setCreateBranch(true).setName("side").setStartPoint(second).call();
            newer = commitAt(git, 2_000_000).getName();
        }

        IntegrationTestSupport.assertEquals(new LvcVersionPair(older, newer), LvcVersionPair.of(repo.path(), newer, older), "unrelated branches use the time");
        IntegrationTestSupport.assertEquals(new LvcVersionPair(second, older), LvcVersionPair.of(repo.path(), older, second),
                "an ancestor is earlier even when its clock is later");
    }

    private static void previousVersion() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Compare Previous");
        String first = repo.first().commit().getName();
        String second = repo.second().commit().getName();

        IntegrationTestSupport.assertEquals(Optional.of(new LvcVersionPair(first, second)), LvcVersionPair.withPrevious(repo.path(), second), "previous");
        IntegrationTestSupport.assertEquals(Optional.empty(), LvcVersionPair.withPrevious(repo.path(), first), "the first version has none");
    }

    private static void plansReadBothVersions() throws Exception
    {
        SemanticRepo repo = createTwoCommitRepo("Compare Plan");
        String first = repo.first().commit().getName();
        String second = repo.second().commit().getName();

        LvcComparePlan versions = LvcComparePlan.versions(repo.path(), new LvcVersionPair(first, second));
        IntegrationTestSupport.assertEquals(first, versions.before().commitId(), "before");
        IntegrationTestSupport.assertEquals(second, versions.after().commitId(), "after");
        IntegrationTestSupport.assertEquals(versions.before().manifest().site(versions.before().siteId()).regions(),
                versions.after().manifest().site(versions.after().siteId()).regions(), "both sides cover the same positions");

        LvcGitBranchOps.checkoutCommitToWorkingTree(repo.path(), first);
        LvcComparePlan world = LvcComparePlan.withWorld(repo.path(), second);
        IntegrationTestSupport.assertEquals(second, world.before().commitId(), "the version is the baseline for the world");
        IntegrationTestSupport.assertTrue(world.after() == null, "the world is not read from a version");
    }

    private static void regionsCoverBothOnce()
    {
        List<Region> before = List.of(region("A", 0, 0, 0, 4, 4, 4));
        List<Region> after = List.of(region("A", 2, 1, 1, 5, 2, 2), region("B", 10, 0, 0, 2, 2, 2), region("C", 1, 1, 1, 1, 1, 1));
        List<Region> union = LvcCompareRegions.union(before, after);
        Set<List<Integer>> expected = new HashSet<>();
        before.forEach(region -> addPositions(region, expected, false));
        after.forEach(region -> addPositions(region, expected, false));
        Set<List<Integer>> covered = new HashSet<>();
        union.forEach(region -> addPositions(region, covered, true));

        IntegrationTestSupport.assertEquals(expected, covered, "every position of both versions");
        IntegrationTestSupport.assertEquals(union.size(), (int) union.stream().map(Region::name).distinct().count(), "names stay unique");
        IntegrationTestSupport.assertEquals(before, LvcCompareRegions.union(before, before), "equal sub-regions are kept as they are");
    }

    private static void addPositions(Region region, Set<List<Integer>> positions, boolean unique)
    {
        for (int x = 0; x < region.size().get(0); x++)
        {
            for (int y = 0; y < region.size().get(1); y++)
            {
                for (int z = 0; z < region.size().get(2); z++)
                {
                    boolean added = positions.add(List.of(region.min().get(0) + x, region.min().get(1) + y, region.min().get(2) + z));
                    IntegrationTestSupport.assertTrue(added || !unique, "a position is covered twice");
                }
            }
        }
    }

    private static Region region(String name, int x, int y, int z, int sizeX, int sizeY, int sizeZ)
    {
        return new Region(name, List.of(x, y, z), List.of(sizeX, sizeY, sizeZ));
    }

    private static RevCommit commitAt(Git git, long seconds) throws Exception
    {
        var person = new org.eclipse.jgit.lib.PersonIdent("t", "t@example.com", java.time.Instant.ofEpochSecond(seconds), java.time.ZoneOffset.UTC);
        return git.commit().setAllowEmpty(true).setMessage("at " + seconds).setAuthor(person).setCommitter(person).call();
    }
}
