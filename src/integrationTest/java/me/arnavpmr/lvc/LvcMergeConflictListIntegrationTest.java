package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.LvcIntegrationFixtures.placementAt;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.singleLineSite;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.twoNamedBlockRegions;
import static me.arnavpmr.lvc.LvcRepositoryTestSupport.commitCurrent;
import static me.arnavpmr.lvc.LvcRepositoryTestSupport.readOnlyChunk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcBranchMergeStatus;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.core.git.LvcMergeConflictException;
import me.arnavpmr.lvc.core.git.LvcMergeConflictReport;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcChunkCodec;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.core.task.LvcOperationJournal;
import me.arnavpmr.lvc.mc.git.LvcMinecraftBranchMerge;

final class LvcMergeConflictListIntegrationTest
{
    static final String FEATURE = "feature/conflicts";
    private static final LvcBranchMergeConflictResolution BASE = LvcBranchMergeConflictResolution.BASE;
    private static final LvcBranchMergeConflictResolution INCOMING = LvcBranchMergeConflictResolution.INCOMING;
    private static final LvcBranchMergeConflictResolution YOURS = LvcBranchMergeConflictResolution.YOURS;

    private LvcMergeConflictListIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("merge conflicts are all listed without changing the repository", LvcMergeConflictListIntegrationTest::listsEveryConflictWithoutChangingTheRepository);
        IntegrationTestSupport.run("merge conflicts can each take a different side", LvcMergeConflictListIntegrationTest::eachConflictTakesItsOwnSide);
        IntegrationTestSupport.run("merge with missing choices reports what is left", LvcMergeConflictListIntegrationTest::missingChoicesAreReported);
        IntegrationTestSupport.run("merge rejects choices made for older branch tips", LvcMergeConflictListIntegrationTest::rejectsChoicesForOlderTips);
        IntegrationTestSupport.run("open sub-region conflicts keep the conflict list incomplete", LvcMergeConflictListIntegrationTest::openSubRegionConflictsKeepTheListIncomplete);
        IntegrationTestSupport.run("entities changed on both branches are listed as a conflict", LvcMergeConflictListIntegrationTest::entityConflictsAreListed);
        IntegrationTestSupport.run("branches without a three-way merge have no conflicts", LvcMergeConflictListIntegrationTest::fastForwardHasNoConflicts);
        IntegrationTestSupport.run("manual origin and block conflicts are listed together", LvcMergeConflictListIntegrationTest::originAndBlockConflictsAreListedTogether);
    }

    private static void listsEveryConflictWithoutChangingTheRepository() throws Exception
    {
        LineRepo repo = conflictingLine();
        TreeSet<String> before = files(repo.path());
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo.path(), FEATURE, Map.of());

        IntegrationTestSupport.assertEquals(List.of(block(0), block(17), block(18)),
                report.conflicts().stream().map(LvcMergeConflict::key).toList(),
                "every conflicting block should be listed in order, across chunks");
        IntegrationTestSupport.assertEquals(report.conflicts(), report.unresolved(), "nothing is chosen yet");
        IntegrationTestSupport.assertTrue(report.complete(), "block conflicts alone leave the list complete");
        IntegrationTestSupport.assertEquals(repo.base(), report.baseCommitId(), "base commit");
        IntegrationTestSupport.assertEquals(repo.main(), report.currentCommitId(), "current commit");
        IntegrationTestSupport.assertEquals(repo.feature(), report.sourceCommitId(), "source commit");
        LvcMergeConflict.Block first = (LvcMergeConflict.Block) report.conflicts().getFirst();
        IntegrationTestSupport.assertEquals("minecraft:stone", first.base().blockState(), "base side");
        IntegrationTestSupport.assertEquals("minecraft:dirt", first.current().blockState(), "current side");
        IntegrationTestSupport.assertEquals("minecraft:gold_block", first.source().blockState(), "incoming side");
        IntegrationTestSupport.assertEquals(before, files(repo.path()), "listing must not add or remove files");
        IntegrationTestSupport.assertEquals(repo.main(), LvcRepository.resolveHead(repo.path()).getName(), "listing must not move HEAD");
        IntegrationTestSupport.assertEquals(null, LvcOperationJournal.read(repo.path()), "listing must not write a journal");
    }

    private static void eachConflictTakesItsOwnSide() throws Exception
    {
        LineRepo repo = conflictingLine();
        Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices =
                Map.of(block(0), INCOMING, block(17), YOURS, block(18), BASE);
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo.path(), FEATURE, choices);

        IntegrationTestSupport.assertEquals(3, report.conflicts().size(), "chosen conflicts should stay in the list");
        IntegrationTestSupport.assertTrue(report.unresolved().isEmpty(), "every conflict is chosen");
        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.MERGED,
                LvcMinecraftBranchMerge.mergeBranch(repo.path(), report, player("EachMerger"), choices).status(), "merge status");
        IntegrationTestSupport.assertEquals("minecraft:gold_block", stateAt(repo.path(), 0), "incoming choice");
        IntegrationTestSupport.assertEquals("minecraft:emerald_block", stateAt(repo.path(), 5), "one-sided change still merges by itself");
        IntegrationTestSupport.assertEquals("minecraft:dirt", stateAt(repo.path(), 17), "yours choice");
        IntegrationTestSupport.assertEquals("minecraft:stone", stateAt(repo.path(), 18), "base choice");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.hasUncommittedChanges(repo.path()), "merge should leave the working tree clean");
    }

    private static void missingChoicesAreReported() throws Exception
    {
        LineRepo repo = conflictingLine();
        TreeSet<String> before = files(repo.path());
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo.path(), FEATURE, Map.of());

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(repo.path(), report, player("MissingMerger"), Map.of(block(17), YOURS));
            throw new AssertionError("a merge with open conflicts should be rejected");
        }
        catch (LvcMergeConflictException expected)
        {
            IntegrationTestSupport.assertEquals(List.of(block(0), block(18)),
                    expected.conflicts().stream().map(LvcMergeConflict::key).toList(), "remaining conflicts");
        }

        IntegrationTestSupport.assertEquals(repo.main(), LvcRepository.resolveHead(repo.path()).getName(), "rejected merge must not move HEAD");
        IntegrationTestSupport.assertEquals(before, files(repo.path()), "rejected merge must not write files");
    }

    private static void rejectsChoicesForOlderTips() throws Exception
    {
        LineRepo repo = conflictingLine();
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo.path(), FEATURE, Map.of());
        repo.reader().setBlock(new LvcIntPosition(3, 0, 0), "minecraft:bricks");
        String newHead = commitCurrent(repo.path(), repo.reader(), "TipMain", "later change").commit().getName();

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(repo.path(), report, player("TipMerger"),
                    Map.of(block(0), YOURS, block(17), YOURS, block(18), YOURS));
            throw new AssertionError("choices for an older tip should be rejected");
        }
        catch (IOException expected)
        {
            IntegrationTestSupport.assertTrue(expected.getMessage().contains("changed after"), "rejection should explain why: " + expected.getMessage());
        }

        IntegrationTestSupport.assertEquals(newHead, LvcRepository.resolveHead(repo.path()).getName(), "rejected merge must not move HEAD");
    }

    private static void openSubRegionConflictsKeepTheListIncomplete() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-merge-list-regions-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Region List", twoNamedBlockRegions(), placementAt(0, 0, 0), reader, player("RegionInitial"));
        LvcGitBranchOps.createAndCheckoutBranch(repoDir, FEATURE);
        editSite(repoDir, site -> resizeRight(site, 3));
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:gold_block");
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:gold_block");
        commitCurrent(repoDir, reader, "RegionFeature", "feature");
        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        editSite(repoDir, site -> resizeRight(site, 2));
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        reader.setBlock(new LvcIntPosition(1, 0, 0), "minecraft:dirt");
        commitCurrent(repoDir, reader, "RegionMain", "main");

        LvcMergeConflict.Key region = new LvcMergeConflict.Key(
                LvcMergeConflictException.Reason.SUBREGION, "main", "Right", null, null);
        LvcMergeConflictReport open = LvcMinecraftBranchMerge.findConflicts(repoDir, FEATURE, Map.of());
        IntegrationTestSupport.assertEquals(List.of(region, block(0)),
                open.conflicts().stream().map(LvcMergeConflict::key).toList(),
                "only blocks in decided sub-regions are known while a definition is open");
        IntegrationTestSupport.assertTrue(!open.complete(), "an open definition leaves the list incomplete");

        LvcMergeConflictReport chosen = LvcMinecraftBranchMerge.findConflicts(repoDir, FEATURE, Map.of(region, INCOMING));
        IntegrationTestSupport.assertEquals(List.of(region, block(0), block(1)),
                chosen.conflicts().stream().map(LvcMergeConflict::key).toList(),
                "a chosen definition should reveal its block conflicts");
        IntegrationTestSupport.assertTrue(chosen.complete(), "a chosen definition completes the list");
        IntegrationTestSupport.assertTrue(!chosen.unresolved().contains(chosen.conflicts().getFirst()), "the chosen definition is resolved");

        LvcMinecraftBranchMerge.mergeBranch(repoDir, chosen, player("RegionMerger"),
                Map.of(region, INCOMING, block(0), YOURS, block(1), INCOMING));
        IntegrationTestSupport.assertEquals(List.of(3, 1, 1), right(LvcSemanticRepository.readManifest(repoDir).site("main")).size(), "incoming definition");
        IntegrationTestSupport.assertEquals("minecraft:dirt", readOnlyChunk(repoDir).blockStateAtTrackedOrdinal(0), "yours block");
        IntegrationTestSupport.assertEquals("minecraft:gold_block", readOnlyChunk(repoDir).blockStateAtTrackedOrdinal(1), "incoming block");
    }

    private static void entityConflictsAreListed() throws Exception
    {
        LvcMergeConflict.Key key = new LvcMergeConflict.Key(LvcMergeConflictException.Reason.ENTITY_PAYLOAD,
                "main", null, null, new LvcChunkCoordinate(0, 0, 0));

        Path strict = entityConflictRepo();
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(strict, FEATURE, Map.of());
        IntegrationTestSupport.assertEquals(List.of(key),
                report.unresolved().stream().map(LvcMergeConflict::key).toList(), "entity conflict should be listed");

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(strict, report, player("EntityMerger"), Map.of());
            throw new AssertionError("an open entity conflict should stop a merge made with single choices");
        }
        catch (LvcMergeConflictException expected)
        {
            IntegrationTestSupport.assertEquals(LvcMergeConflictException.Reason.ENTITY_PAYLOAD, expected.reason(), "conflict reason");
        }

        LvcMinecraftBranchMerge.mergeBranch(strict, report, player("EntityMerger"), Map.of(key, INCOMING));
        assertOnlyEntity("minecraft:item_frame", strict);

        Path oneChoice = entityConflictRepo();

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(oneChoice, FEATURE, player("EntityMerger"));
            throw new AssertionError("an entity conflict should stop a merge without choices");
        }
        catch (LvcMergeConflictException expected)
        {
            IntegrationTestSupport.assertEquals(List.of(key),
                    expected.conflicts().stream().map(LvcMergeConflict::key).toList(), "conflicts the exception carries");
        }

        LvcMinecraftBranchMerge.mergeBranch(oneChoice, FEATURE, player("EntityMerger"), YOURS);
        assertOnlyEntity("minecraft:armor_stand", oneChoice);
    }

    private static void fastForwardHasNoConflicts() throws Exception
    {
        LvcRepositoryTestSupport.SemanticRepo repo = LvcRepositoryTestSupport.createTwoCommitRepo("List Fast Forward");
        LvcGitBranchOps.createAndCheckoutBranch(repo.path(), FEATURE);
        repo.reader().setBlock(new LvcIntPosition(0, 0, 0), "minecraft:gold_block");
        commitCurrent(repo.path(), repo.reader(), "ForwardFeature", "feature");
        LvcGitBranchOps.checkoutBranchToWorkingTree(repo.path(), LvcGitBranchOps.DEFAULT_BRANCH);

        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo.path(), FEATURE, Map.of());
        IntegrationTestSupport.assertTrue(report.conflicts().isEmpty() && report.complete(), "fast-forward has no conflicts");
        IntegrationTestSupport.assertEquals(null, report.baseCommitId(), "fast-forward needs no merge base");
        IntegrationTestSupport.assertEquals(LvcBranchMergeStatus.FAST_FORWARD,
                LvcMinecraftBranchMerge.mergeBranch(repo.path(), report, player("ForwardMerger"), Map.of()).status(), "merge status");
    }

    private static void originAndBlockConflictsAreListedTogether() throws Exception
    {
        Path repoDir = originConflictRepo();
        LvcMergeConflict.Key origin = new LvcMergeConflict.Key(
                LvcMergeConflictException.Reason.MANUAL_ORIGIN, "main", null, null, null);
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repoDir, FEATURE, Map.of());
        IntegrationTestSupport.assertEquals(List.of(origin, block(0)),
                report.conflicts().stream().map(LvcMergeConflict::key).toList(), "both kinds should be listed");

        LvcMinecraftBranchMerge.mergeBranch(repoDir, report, player("OriginMerger"), Map.of(origin, INCOMING, block(0), YOURS));
        IntegrationTestSupport.assertEquals(List.of(1, 2, 3), LvcSemanticRepository.readManifest(repoDir).site("main").manualOrigin(), "incoming origin");
        IntegrationTestSupport.assertEquals("minecraft:dirt", readOnlyChunk(repoDir).blockStateAtTrackedOrdinal(0), "yours block");
    }

    static Path originConflictRepo() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-merge-list-origin-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Origin List", singleLineSite(), placementAt(0, 0, 0), reader, player("OriginInitial"));
        LvcGitBranchOps.createAndCheckoutBranch(repoDir, FEATURE);
        editSite(repoDir, site -> site.withManualOrigin(List.of(1, 2, 3)));
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:gold_block");
        commitCurrent(repoDir, reader, "OriginFeature", "feature");
        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        editSite(repoDir, site -> site.withManualOrigin(List.of(4, 5, 6)));
        reader.setBlock(new LvcIntPosition(0, 0, 0), "minecraft:dirt");
        commitCurrent(repoDir, reader, "OriginMain", "main");
        return repoDir;
    }

    static LineRepo conflictingLine() throws Exception
    {
        Path repoDir = Files.createTempDirectory("lvc-merge-list-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        String base = LvcSemanticRepository.initProject(repoDir, "Conflict List", singleLineSite(20),
                placementAt(0, 0, 0), reader, player("ListInitial")).commit().getName();
        LvcGitBranchOps.createAndCheckoutBranch(repoDir, FEATURE);
        setBlocks(reader, "minecraft:gold_block", 0, 17, 18);
        setBlocks(reader, "minecraft:emerald_block", 5);
        String feature = commitCurrent(repoDir, reader, "ListFeature", "feature").commit().getName();
        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        setBlocks(reader, "minecraft:dirt", 0, 17, 18);
        setBlocks(reader, "minecraft:stone", 5);
        String main = commitCurrent(repoDir, reader, "ListMain", "main").commit().getName();
        return new LineRepo(repoDir, reader, base, feature, main);
    }

    private static Path entityConflictRepo() throws Exception
    {
        LvcChunkCoordinate chunk = new LvcChunkCoordinate(0, 0, 0);
        Path repoDir = Files.createTempDirectory("lvc-merge-list-entities-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repoDir, "Entity List", singleLineSite(4), placementAt(0, 0, 0), reader, player("EntityInitial"));
        LvcGitBranchOps.createAndCheckoutBranch(repoDir, FEATURE);
        reader.setEntities(chunk, List.of(entity("minecraft:item_frame")));
        setBlocks(reader, "minecraft:gold_block", 1);
        commitCurrent(repoDir, reader, "EntityFeature", "feature");
        LvcGitBranchOps.checkoutBranchToWorkingTree(repoDir, LvcGitBranchOps.DEFAULT_BRANCH);
        reader.setEntities(chunk, List.of(entity("minecraft:armor_stand")));
        setBlocks(reader, "minecraft:stone", 1);
        setBlocks(reader, "minecraft:dirt", 2);
        commitCurrent(repoDir, reader, "EntityMain", "main");
        return repoDir;
    }

    private static LvcChunk.EntityRecord entity(String id) throws Exception
    {
        return new LvcChunk.EntityRecord(LvcSemanticTestSupport.entityPayload(id, 0.5, 0.0, 0.5));
    }

    private static void assertOnlyEntity(String id, Path repoDir) throws Exception
    {
        List<LvcChunk.EntityRecord> entities = readOnlyChunk(repoDir).entities();
        IntegrationTestSupport.assertEquals(1, entities.size(), "merged entity count");
        IntegrationTestSupport.assertTrue(Arrays.equals(entity(id).canonicalNbt(), entities.getFirst().canonicalNbt()), "merged entity should be " + id);
    }

    static LvcMergeConflict.Key block(int x)
    {
        return new LvcMergeConflict.Key(LvcMergeConflictException.Reason.BLOCK_PAYLOAD, "main", null, new LvcIntPosition(x, 0, 0), null);
    }

    private static void setBlocks(FakeWorldReader reader, String state, int... xs)
    {
        for (int x : xs)
        {
            reader.setBlock(new LvcIntPosition(x, 0, 0), state);
        }
    }

    static String stateAt(Path repoDir, int x) throws Exception
    {
        LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir);
        String objectId = manifest.site("main").fullHashes().get(Math.floorDiv(x, 16) + ",0,0");
        return LvcChunkCodec.decode(
                LvcChunkStore.readObject(repoDir, objectId)).blockStateAtTrackedOrdinal(Math.floorMod(x, 16));
    }

    private static TreeSet<String> files(Path directory) throws IOException
    {
        try (Stream<Path> paths = Files.walk(directory))
        {
            TreeSet<String> files = new TreeSet<>();

            for (Path path : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator)
            {
                files.add(directory.relativize(path) + " " + Files.size(path));
            }

            return files;
        }
    }

    private static void editSite(Path repoDir, UnaryOperator<LvcManifest.Site> edit) throws Exception
    {
        LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir);
        LvcSemanticRepository.writeVersionedProjectFiles(repoDir, manifest.withSite("main", edit.apply(manifest.site("main"))));
    }

    private static LvcManifest.Site resizeRight(LvcManifest.Site site, int sizeX)
    {
        return site.withRegions(site.regions().stream()
                .map(region -> region.name().equals("Right") ?
                        new LvcManifest.Region(region.name(), region.min(), List.of(sizeX, 1, 1)) : region)
                .toList());
    }

    private static LvcManifest.Region right(LvcManifest.Site site)
    {
        return site.regions().stream().filter(region -> region.name().equals("Right")).findFirst().orElseThrow();
    }

    record LineRepo(Path path, FakeWorldReader reader, String base, String feature, String main)
    {
    }
}
