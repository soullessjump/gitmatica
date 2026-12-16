package me.arnavpmr.lvc;

import java.util.List;
import me.arnavpmr.lvc.core.export.LvcExportNames;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.core.git.LvcVersionRules;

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
