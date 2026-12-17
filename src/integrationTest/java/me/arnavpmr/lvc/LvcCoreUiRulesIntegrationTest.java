package me.arnavpmr.lvc;

import java.util.List;
import me.arnavpmr.lvc.core.export.LvcExportNames;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.core.git.LvcGitRemoteOps.AheadBehind;
import me.arnavpmr.lvc.core.git.LvcVersionRules;
import me.arnavpmr.lvc.core.git.LvcVersionRules.PushAvailability;
import me.arnavpmr.lvc.core.semantic.LvcSemanticScanResult;

final class LvcCoreUiRulesIntegrationTest
{
    private LvcCoreUiRulesIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("only the latest version on a branch with history can be deleted",
                LvcCoreUiRulesIntegrationTest::onlyTheLatestVersionCanBeDeleted);
        IntegrationTestSupport.run("export file names use the project name and a short commit id",
                LvcCoreUiRulesIntegrationTest::exportFileNamesUseProjectNameAndShortCommitId);
        IntegrationTestSupport.run("saving is refused only when a full scan and the files are clean",
                LvcCoreUiRulesIntegrationTest::savingNeedsChanges);
        IntegrationTestSupport.run("pushing is refused without a remote or versions to push",
                LvcCoreUiRulesIntegrationTest::pushingNeedsRemoteAndVersions);
    }

    private static void onlyTheLatestVersionCanBeDeleted()
    {
        LvcCommitInfo latest = commit("bbbbbbbbbbbb");
        LvcCommitInfo first = commit("aaaaaaaaaaaa");
        List<LvcCommitInfo> history = List.of(latest, first);

        IntegrationTestSupport.assertTrue(LvcVersionRules.canDeleteLatest(history, false, latest), "latest version");
        IntegrationTestSupport.assertTrue(!LvcVersionRules.canDeleteLatest(history, false, first), "older version");
        IntegrationTestSupport.assertTrue(!LvcVersionRules.canDeleteLatest(history, true, latest), "detached head");
        IntegrationTestSupport.assertTrue(!LvcVersionRules.canDeleteLatest(List.of(latest), false, latest), "only version");
        IntegrationTestSupport.assertTrue(!LvcVersionRules.canDeleteLatest(List.of(), false, latest), "empty history");
        IntegrationTestSupport.assertTrue(!LvcVersionRules.canDeleteLatest(history, false, null), "no selection");
    }

    private static void savingNeedsChanges()
    {
        IntegrationTestSupport.assertTrue(LvcVersionRules.nothingToSave(scan(0, 0), false), "clean");
        IntegrationTestSupport.assertTrue(!LvcVersionRules.nothingToSave(scan(1, 0), false), "changed chunk");
        IntegrationTestSupport.assertTrue(!LvcVersionRules.nothingToSave(scan(0, 1), false), "unloaded chunk");
        IntegrationTestSupport.assertTrue(!LvcVersionRules.nothingToSave(scan(0, 0), true), "uncommitted project files");
    }

    private static void pushingNeedsRemoteAndVersions()
    {
        String url = "https://example.com/project.git";
        AheadBehind level = new AheadBehind(0, 0);

        IntegrationTestSupport.assertEquals(PushAvailability.NO_REMOTE, LvcVersionRules.pushAvailability(null, true, null), "no remote");
        IntegrationTestSupport.assertEquals(PushAvailability.NO_REMOTE, LvcVersionRules.pushAvailability(" ", true, null), "blank remote");
        IntegrationTestSupport.assertEquals(PushAvailability.NOTHING_TO_PUSH, LvcVersionRules.pushAvailability(url, true, level), "level");
        IntegrationTestSupport.assertEquals(PushAvailability.NOTHING_TO_PUSH, LvcVersionRules.pushAvailability(url, true, new AheadBehind(0, 2)), "behind only");
        IntegrationTestSupport.assertEquals(PushAvailability.AVAILABLE, LvcVersionRules.pushAvailability(url, true, new AheadBehind(1, 2)), "ahead");
        IntegrationTestSupport.assertEquals(PushAvailability.AVAILABLE, LvcVersionRules.pushAvailability(url, true, null), "branch not on remote");
        IntegrationTestSupport.assertEquals(PushAvailability.AVAILABLE, LvcVersionRules.pushAvailability(url, false, level), "remote unknown");
    }

    private static LvcSemanticScanResult scan(int changed, int unknown)
    {
        return new LvcSemanticScanResult("main", 3, changed, 0, 0, unknown);
    }

    private static void exportFileNamesUseProjectNameAndShortCommitId()
    {
        IntegrationTestSupport.assertEquals("Castle-0123abcd", LvcExportNames.commitBaseName(" Castle ", "0123abcdef456789"), "long id");
        IntegrationTestSupport.assertEquals("Castle-abc", LvcExportNames.commitBaseName("Castle", "abc"), "short id");
        try
        {
            LvcExportNames.commitBaseName(" ", "abc");
            throw new AssertionError("a blank project name must be refused");
        }
        catch (IllegalArgumentException expected)
        {
        }
    }

    private static LvcCommitInfo commit(String id)
    {
        return new LvcCommitInfo(id, id.substring(0, 8), "message", "", "author", "time", 1, "", List.of(), List.of());
    }
}
