package me.arnavpmr.lvc;

import me.arnavpmr.lvc.core.semantic.LvcExportResult;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.blockPosToList;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.bootstrapMinecraft;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.placementAt;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;
import static me.arnavpmr.lvc.LvcSemanticTestSupport.entityPayload;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.eclipse.jgit.api.Git;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.litematica.export.LvcExportFileChoice;
import me.arnavpmr.lvc.litematica.export.LvcProjectPlacementFile;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.mc.export.LvcExportOriginPolicy;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportJob;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportRequest;
import me.arnavpmr.lvc.core.export.LvcVersionExportTarget;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportWorkflow;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.litematica.overlay.LvcOverlayDescriptorTestAccess;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayExportSource;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticProjectOperations;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.core.storage.LvcManifestJsonCodec;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.litematica.task.LvcSemanticExportTask;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;

final class LvcVersionExportIntegrationTest
{
    private static final List<Integer> MOVED_ORIGIN = List.of(-4, 70, 8);

    private LvcVersionExportIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("version export without manual origin uses the minimum sub-region corner", LvcVersionExportIntegrationTest::automaticOriginUsesMinimumCorner);
        IntegrationTestSupport.run("version export with manual origin handles negative and outside-bounds origins", LvcVersionExportIntegrationTest::manualOriginHandlesNegativeOutsideBounds);
        IntegrationTestSupport.run("version export with manual origin treats v1 versions as zero", LvcVersionExportIntegrationTest::manualOriginTreatsV1AsZero);
        IntegrationTestSupport.run("version export resolves selected, historical, parent and current overlay versions", LvcVersionExportIntegrationTest::resolvesRepresentedVersions);
        IntegrationTestSupport.run("version export of a dirty current overlay writes HEAD", LvcVersionExportIntegrationTest::dirtyCurrentOverlayExportsHead);
        IntegrationTestSupport.run("version export file choice sanitizes names and needs Shift to overwrite", LvcVersionExportIntegrationTest::fileChoiceRules);
        IntegrationTestSupport.run("version export blocks a second export until the first finishes", LvcVersionExportIntegrationTest::duplicateSubmitIsRefused);
        IntegrationTestSupport.run("version export writes exact blocks and entities and leaves the repository clean", LvcVersionExportIntegrationTest::exactContentAndCleanRepository);
        IntegrationTestSupport.run("project placement file keeps project positions without locking", LvcVersionExportIntegrationTest::placementFileKeepsProjectPositions);
        IntegrationTestSupport.run("a failed project placement file leaves nothing behind", LvcVersionExportIntegrationTest::failedPlacementFileLeavesNothing);
    }

    private static void placementFileKeepsProjectPositions() throws Exception
    {
        Project project = project("lvc-placement-file-");
        LvcGitBranchOps.checkoutCommitToWorkingTree(project.repoDir, project.initialCommit);
        Set<String> modifiedBefore = modifiedFiles(project.repoDir);

        LvcProjectPlacementFile file = LvcProjectPlacementFile.prepare(project.repoDir);
        CompoundTag regions = NbtIo.readCompressed(file.path(), NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("Regions");

        IntegrationTestSupport.assertEquals("Export Project (" + project.originCommit.substring(0, 8) + ")", file.displayName(),
                "the branch's latest version is used while HEAD is detached");
        IntegrationTestSupport.assertEquals(List.of(3, 2, 5), writtenPosition(regions, "A"), "region A position");
        IntegrationTestSupport.assertEquals(List.of(6, 1, 9), writtenPosition(regions, "B"), "region B position");
        IntegrationTestSupport.assertTrue(!LvcTrackingOverlayService.isSemanticTrackingCachePath(file.path()), "not a tracking overlay");
        IntegrationTestSupport.assertTrue(LvcTaskRegistry.activeOperation().isEmpty(), "the project is not locked");
        IntegrationTestSupport.assertEquals(modifiedBefore, modifiedFiles(project.repoDir), "the project files are unchanged");

        var written = Files.getLastModifiedTime(file.path());
        IntegrationTestSupport.assertEquals(file, LvcProjectPlacementFile.prepare(project.repoDir), "the same version gives the same file");
        IntegrationTestSupport.assertEquals(written, Files.getLastModifiedTime(file.path()), "the file is not written again");
    }

    private static void failedPlacementFileLeavesNothing() throws Exception
    {
        Project project = project("lvc-placement-missing-");
        LvcManifest manifest = LvcSemanticRepository.readManifest(project.repoDir);
        Map<String, String> missing = new java.util.TreeMap<>();
        manifest.site("main").fullHashes().keySet().forEach(key -> missing.put(key, LvcChunkStore.objectId(new byte[] {1})));
        LvcSemanticRepository.writeVersionedProjectFiles(project.repoDir, manifest.withSiteHashRefs("main", missing, missing));

        try (Git git = Git.open(project.repoDir.toFile()))
        {
            git.add().addFilepattern(".").call();
            git.commit().setMessage("missing objects").setAuthor("T", "t@example.invalid").call();
        }

        try
        {
            LvcProjectPlacementFile.prepare(project.repoDir);
            throw new AssertionError("a version with missing blocks must be refused");
        }
        catch (java.io.IOException expected)
        {
        }

        Path directory = project.repoDir.resolve(".git").resolve("gitmatica-placements");

        if (Files.exists(directory))
        {
            try (var files = Files.walk(directory))
            {
                IntegrationTestSupport.assertEquals(0L, files.filter(Files::isRegularFile).count(), "no partial file is left");
            }
        }
    }

    private static void automaticOriginUsesMinimumCorner() throws Exception
    {
        Project project = project("lvc-export-auto-");
        LitematicaSchematic exported = exportAndRead(project.repoDir, project.originCommit, LvcExportOriginPolicy.AUTOMATIC);

        assertRegionPosition(exported, "A", 0, 1, 0);
        assertRegionPosition(exported, "B", 3, 0, 4);
    }

    private static void manualOriginHandlesNegativeOutsideBounds() throws Exception
    {
        Project project = project("lvc-export-manual-");
        LitematicaSchematic exported = exportAndRead(project.repoDir, project.originCommit, LvcExportOriginPolicy.MANUAL);

        assertRegionPosition(exported, "A", 3 + 4, 2 - 70, 5 - 8);
        assertRegionPosition(exported, "B", 6 + 4, 1 - 70, 9 - 8);

        LitematicaSchematic initial = exportAndRead(project.repoDir, project.initialCommit, LvcExportOriginPolicy.MANUAL);
        assertRegionPosition(initial, "A", 3, 2, 5);
    }

    private static void manualOriginTreatsV1AsZero() throws Exception
    {
        Project project = project("lvc-export-v1-");
        LvcManifest v2 = LvcSemanticRepository.readManifest(project.repoDir);
        LvcManifest v1 = new LvcManifest(LvcManifest.FORMAT_V1, v2.name(), v2.content(),
                List.of(v2.site("main").withManualOrigin(LvcManifest.ZERO_ORIGIN))).validate();
        Files.writeString(project.repoDir.resolve(LvcSemanticRepository.MANIFEST), LvcManifestJsonCodec.encode(v1),
                StandardCharsets.UTF_8);
        String v1Commit;

        try (Git git = Git.open(project.repoDir.toFile()))
        {
            git.add().addFilepattern(LvcSemanticRepository.MANIFEST).call();
            v1Commit = git.commit().setMessage("v1 manifest").setAuthor("V1", "v1@example.invalid").call().getName();
        }

        LitematicaSchematic exported = exportAndRead(project.repoDir, v1Commit, LvcExportOriginPolicy.MANUAL);
        assertRegionPosition(exported, "A", 3, 2, 5);
        assertRegionPosition(exported, "B", 6, 1, 9);
    }

    private static void resolvesRepresentedVersions() throws Exception
    {
        Project project = project("lvc-export-resolve-");
        Path cacheFile = project.repoDir.resolve(".git").resolve("lvc-cache").resolve("overlay.litematic");
        String head = LvcRepository.resolveHead(project.repoDir).getName();

        LvcVersionExportTarget selected = LvcVersionExportTarget.forCommit(project.repoDir, project.initialCommit, null);
        IntegrationTestSupport.assertEquals(project.initialCommit, selected.commitId(), "selected commit should be exported");
        IntegrationTestSupport.assertEquals("main", selected.siteId(), "selected commit should use the default site");
        IntegrationTestSupport.assertEquals("Export Project-" + project.initialCommit.substring(0, 8),
                selected.suggestedFileName(), "suggested name should be project-shortcommit");
        IntegrationTestSupport.assertEquals(project.initialCommit.substring(0, 8), selected.shortId(), "short id");

        LvcOverlayDescriptorTestAccess.write(project.repoDir, head, "main", cacheFile, "current");
        IntegrationTestSupport.assertEquals(head,
                LvcTrackingOverlayExportSource.resolve(project.repoDir, cacheFile).commitId(),
                "current overlay should export HEAD");

        LvcOverlayDescriptorTestAccess.write(project.repoDir, project.initialCommit, "main", cacheFile, "parent");
        IntegrationTestSupport.assertEquals(project.initialCommit,
                LvcTrackingOverlayExportSource.resolve(project.repoDir, cacheFile).commitId(),
                "parent overlay should export its represented commit");

        LvcOverlayDescriptorTestAccess.write(project.repoDir, project.initialCommit, "main", cacheFile, "current");
        IntegrationTestSupport.assertEquals(project.initialCommit,
                LvcTrackingOverlayExportSource.resolve(project.repoDir, cacheFile).commitId(),
                "historical overlay should export its represented commit");

        IntegrationTestSupport.assertEquals(head,
                LvcTrackingOverlayExportSource.resolve(project.repoDir, cacheFile.resolveSibling("other.litematic")).commitId(),
                "a schematic without a matching descriptor should export HEAD");

        LvcOverlayDescriptorTestAccess.write(project.repoDir, head, "main", cacheFile, "parent");

        try
        {
            LvcTrackingOverlayExportSource.resolve(project.repoDir, cacheFile);
            throw new AssertionError("a parent overlay of the first version has nothing to export");
        }
        catch (java.io.IOException expected)
        {
            IntegrationTestSupport.assertTrue(expected.getMessage().contains("parent"), "parent error message");
        }
    }

    private static void dirtyCurrentOverlayExportsHead() throws Exception
    {
        Project project = project("lvc-export-dirty-");
        Path cacheFile = project.repoDir.resolve(".git").resolve("lvc-cache").resolve("overlay.litematic");
        LvcManifest working = LvcSemanticRepository.readManifest(project.repoDir);
        LvcSemanticRepository.writeVersionedProjectFiles(project.repoDir, working.withSiteManualOrigin("main", List.of(1, 1, 1)));
        String head = LvcRepository.resolveHead(project.repoDir).getName();
        LvcOverlayDescriptorTestAccess.write(project.repoDir, head, "main", cacheFile, "current");
        Set<String> dirtyBefore = modifiedFiles(project.repoDir);

        IntegrationTestSupport.assertTrue(!dirtyBefore.isEmpty(), "working manifest change should dirty the repository");

        LvcVersionExportTarget target = LvcTrackingOverlayExportSource.resolve(project.repoDir, cacheFile);
        LitematicaSchematic exported = exportAndRead(project.repoDir, target.commitId(), LvcExportOriginPolicy.MANUAL);

        IntegrationTestSupport.assertEquals(project.originCommit, target.commitId(), "dirty overlay should export HEAD");
        assertRegionPosition(exported, "A", 3 + 4, 2 - 70, 5 - 8);
        IntegrationTestSupport.assertEquals(dirtyBefore, modifiedFiles(project.repoDir), "export should not touch working changes");
    }

    private static void fileChoiceRules() throws Exception
    {
        bootstrapMinecraft();
        Path root = Files.createTempDirectory("lvc-export-files-");
        Path nested = Files.createDirectories(root.resolve("builds").resolve("v2"));

        LvcExportFileChoice edited = LvcExportFileChoice.resolve(nested, "  my-build  ", false);
        IntegrationTestSupport.assertTrue(edited.valid(), "edited name should be valid");
        IntegrationTestSupport.assertEquals("my-build.litematic", edited.file().fileName(), "extension should be added once");
        IntegrationTestSupport.assertEquals(nested.resolve("my-build.litematic"), edited.file().path(), "nested directory should be kept");

        LvcExportFileChoice withExtension = LvcExportFileChoice.resolve(nested, "my-build.litematic", false);
        IntegrationTestSupport.assertEquals("my-build.litematic", withExtension.file().fileName(), "existing extension should not repeat");

        LvcExportFileChoice illegal = LvcExportFileChoice.resolve(nested, "a/b:c*?", false);
        IntegrationTestSupport.assertTrue(illegal.valid(), "illegal characters should be replaced");
        IntegrationTestSupport.assertEquals(nested, illegal.file().path().getParent(), "illegal characters must not leave the directory");

        IntegrationTestSupport.assertEquals("litematica.error.schematic_save.invalid_schematic_name",
                LvcExportFileChoice.resolve(nested, "   ", false).errorKey(), "blank names should be rejected");
        IntegrationTestSupport.assertEquals("litematica.error.schematic_save.invalid_directory",
                LvcExportFileChoice.resolve(root.resolve("missing"), "x", false).errorKey(), "missing directories should be rejected");

        Files.writeString(nested.resolve("taken.litematic"), "old");
        IntegrationTestSupport.assertEquals("litematica.error.schematic_write_to_file_failed.exists",
                LvcExportFileChoice.resolve(nested, "taken", false).errorKey(), "existing files need Shift");
        IntegrationTestSupport.assertTrue(LvcExportFileChoice.resolve(nested, "taken", true).valid(), "Shift should allow overwrite");

        Files.createDirectories(nested.resolve("folder.litematic"));
        IntegrationTestSupport.assertTrue(!LvcExportFileChoice.resolve(nested, "folder", true).valid(), "Shift must not replace a directory");

        Project project = project("lvc-export-overwrite-");
        LvcExportFileChoice taken = LvcExportFileChoice.resolve(nested, "taken", true);
        LvcExportFileChoice takenNoShift = new LvcExportFileChoice(taken.file(), null, "");
        String failure = runExpectingFailure(new LvcVersionExportRequest(
                LvcVersionExportTarget.forCommit(project.repoDir, project.originCommit, null),
                nested, takenNoShift.file(), false, LvcExportOriginPolicy.AUTOMATIC));
        IntegrationTestSupport.assertTrue(failure != null, "write without Shift must not replace a file created meanwhile");
        IntegrationTestSupport.assertEquals("old", Files.readString(nested.resolve("taken.litematic")), "existing file should be kept");

        runExport(new LvcVersionExportRequest(LvcVersionExportTarget.forCommit(project.repoDir, project.originCommit, null),
                nested, taken.file(), true, LvcExportOriginPolicy.AUTOMATIC));
        IntegrationTestSupport.assertTrue(Files.size(nested.resolve("taken.litematic")) > 3, "Shift export should replace the file");
    }

    private static void duplicateSubmitIsRefused() throws Exception
    {
        Project project = project("lvc-export-duplicate-");
        Path outputDir = Files.createTempDirectory("lvc-export-duplicate-out-");
        LvcVersionExportRequest request = request(project.repoDir, project.originCommit, outputDir, "dup",
                LvcExportOriginPolicy.AUTOMATIC);
        List<LvcSemanticExportTask> scheduled = new ArrayList<>();
        Optional<LvcSemanticExportTask> first = LvcVersionExportWorkflow.start(request, ignoredCallbacks(), scheduled::add);
        Optional<LvcSemanticExportTask> second = LvcVersionExportWorkflow.start(request, ignoredCallbacks(), scheduled::add);

        IntegrationTestSupport.assertTrue(first.isPresent(), "first export should start");
        IntegrationTestSupport.assertTrue(second.isEmpty(), "second export should be refused while the first runs");
        IntegrationTestSupport.assertEquals(1, scheduled.size(), "only one export task should be scheduled");

        finish(first.get());
        IntegrationTestSupport.assertTrue(Files.isRegularFile(outputDir.resolve("dup.litematic")), "first export should write its file");

        Optional<LvcSemanticExportTask> third = LvcVersionExportWorkflow.start(request(project.repoDir, project.originCommit,
                outputDir, "dup-again", LvcExportOriginPolicy.AUTOMATIC), ignoredCallbacks(), scheduled::add);
        IntegrationTestSupport.assertTrue(third.isPresent(), "export should start again after the first finished");
        finish(third.get());
    }

    private static void exactContentAndCleanRepository() throws Exception
    {
        Project project = project("lvc-export-exact-");
        String headBefore = LvcRepository.resolveHead(project.repoDir).getName();
        LitematicaSchematic reference = LvcSemanticProjectOperations.buildSemanticCommitSchematic(project.repoDir, project.originCommit);
        LitematicaSchematic exported = exportAndRead(project.repoDir, project.originCommit, LvcExportOriginPolicy.MANUAL);

        for (String region : List.of("A", "B"))
        {
            BlockPos size = reference.getAreaSize(region);

            IntegrationTestSupport.assertEquals(size, exported.getAreaSize(region), "region size " + region);

            for (int x = 0; x < Math.abs(size.getX()); x++)
            {
                IntegrationTestSupport.assertEquals(reference.getSubRegionContainer(region).get(x, 0, 0),
                        exported.getSubRegionContainer(region).get(x, 0, 0), "block " + region + " x=" + x);
            }

            IntegrationTestSupport.assertEquals(reference.getEntityListForRegion(region).size(),
                    exported.getEntityListForRegion(region).size(), "entity count " + region);
        }

        IntegrationTestSupport.assertEquals("minecraft:dirt",
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                        exported.getSubRegionContainer("A").get(1, 0, 0).getBlock()).toString(),
                "exported version should keep its committed block");
        IntegrationTestSupport.assertEquals(1, exported.getEntityListForRegion("A").size(), "exported entity");
        IntegrationTestSupport.assertEquals(headBefore, LvcRepository.resolveHead(project.repoDir).getName(), "export should not move HEAD");

        try (Git git = Git.open(project.repoDir.toFile()))
        {
            IntegrationTestSupport.assertTrue(git.status().call().isClean(), "export should leave the repository clean");
        }
    }

    private static Project project(String prefix) throws Exception
    {
        bootstrapMinecraft();
        Path repoDir = Files.createTempDirectory(prefix);
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        reader.setEntities(new LvcChunkCoordinate(0, 0, 0),
                List.of(new LvcChunk.EntityRecord(entityPayload("minecraft:armor_stand", 3.5, 2.0, 5.5))));
        LvcManifest.Site site = new LvcManifest.Site("main", "Main", "minecraft:overworld", List.of(
                new LvcManifest.Region("A", List.of(3, 2, 5), List.of(2, 1, 1)),
                new LvcManifest.Region("B", List.of(6, 1, 9), List.of(1, 1, 1))
        ), Map.of());
        LvcSemanticRepository.CommitResult init = LvcSemanticRepository.initProject(repoDir, "Export Project", site,
                placementAt(0, 0, 0), reader, player("ExportInit"));

        reader.setBlock(new LvcIntPosition(4, 2, 5), "minecraft:dirt");
        LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir).withSiteManualOrigin("main", MOVED_ORIGIN);
        LvcSemanticRepository.writeVersionedProjectFiles(repoDir, manifest);
        LvcSemanticRepository.CommitResult moved = LvcSemanticRepository.commitSite(repoDir, manifest, "main",
                placementAt(0, 0, 0), reader, player("ExportMove"), "move origin and change a block");

        IntegrationTestSupport.assertNotNull(moved.commit(), "origin move should create a commit");
        return new Project(repoDir, init.commit().getName(), moved.commit().getName());
    }

    private static List<Integer> writtenPosition(CompoundTag regions, String region)
    {
        CompoundTag position = regions.getCompoundOrEmpty(region).getCompoundOrEmpty("Position");
        return List.of(position.getIntOr("x", 0), position.getIntOr("y", 0), position.getIntOr("z", 0));
    }

    private static LitematicaSchematic exportAndRead(Path repoDir, String commitId, LvcExportOriginPolicy policy) throws Exception
    {
        Path outputDir = Files.createTempDirectory("lvc-export-out-");
        LvcVersionExportRequest request = request(repoDir, commitId, outputDir, "export", policy);
        Optional<LvcSemanticExportTask> task = LvcVersionExportWorkflow.start(request, ignoredCallbacks(), scheduled -> {});
        IntegrationTestSupport.assertTrue(task.isPresent(), "export should start");

        try (LvcVersionExportJob job = LvcVersionExportJob.open(task.get().request()))
        {
            job.runToCompletion();
            CompoundTag regions = NbtIo.readCompressed(job.result().file(), NbtAccounter.unlimitedHeap())
                    .getCompoundOrEmpty("Regions");

            for (String region : regions.keySet())
            {
                IntegrationTestSupport.assertEquals(blockPosToList(job.schematic().getSubRegionPosition(region)),
                        writtenPosition(regions, region),
                        "written region " + region + " position");
            }

            IntegrationTestSupport.assertEquals(2, regions.size(), "written region count");
            return job.schematic();
        }
        finally
        {
            LvcTaskRegistry.activeOperation().ifPresent(LvcTaskRegistry::release);
        }
    }

    private static LvcVersionExportRequest request(Path repoDir, String commitId, Path outputDir, String name,
                                                   LvcExportOriginPolicy policy) throws Exception
    {
        LvcExportFileChoice choice = LvcExportFileChoice.resolve(outputDir, name, false);
        IntegrationTestSupport.assertTrue(choice.valid(), "export file choice should be valid: " + choice.errorKey());
        return new LvcVersionExportRequest(LvcVersionExportTarget.forCommit(repoDir, commitId, null), outputDir,
                choice.file(), false, policy);
    }

    private static void runExport(LvcVersionExportRequest request) throws Exception
    {
        String failure = runExpectingFailure(request);

        if (failure != null)
        {
            throw new AssertionError("export failed: " + failure);
        }
    }

    private static String runExpectingFailure(LvcVersionExportRequest request) throws Exception
    {
        Optional<LvcSemanticExportTask> task = LvcVersionExportWorkflow.start(request, ignoredCallbacks(), scheduled -> {});
        IntegrationTestSupport.assertTrue(task.isPresent(), "export should start");
        return finish(task.get());
    }

    private static String finish(LvcSemanticExportTask task)
    {
        try (LvcVersionExportJob job = LvcVersionExportJob.open(task.request()))
        {
            int steps = 0;

            while (!job.step())
            {
                steps++;
            }

            IntegrationTestSupport.assertTrue(steps > 0, "export should be built over several steps");
            IntegrationTestSupport.assertEquals(task.request().file().path(), job.result().file(), "export result file");
            return null;
        }
        catch (Exception e)
        {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        finally
        {
            LvcTaskRegistry.activeOperation().ifPresent(LvcTaskRegistry::release);
        }
    }

    private static LvcTaskCallbacks<me.arnavpmr.lvc.core.semantic.LvcExportResult> ignoredCallbacks()
    {
        return LvcTaskCallbacks.of(result -> {}, error -> {}, () -> {});
    }

    private static void assertRegionPosition(LitematicaSchematic schematic, String region, int x, int y, int z)
    {
        IntegrationTestSupport.assertEquals(List.of(x, y, z), blockPosToList(schematic.getSubRegionPosition(region)),
                "region " + region + " position");
    }

    private static Set<String> modifiedFiles(Path repoDir) throws Exception
    {
        try (Git git = Git.open(repoDir.toFile()))
        {
            org.eclipse.jgit.api.Status status = git.status().call();
            Set<String> files = new java.util.TreeSet<>(status.getModified());
            files.addAll(status.getUntracked());
            files.addAll(status.getChanged());
            return files;
        }
    }

    private record Project(Path repoDir, String initialCommit, String originCommit)
    {
    }
}
