package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.LvcIntegrationFixtures.areaSelectionFromBoxes;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.bootstrapMinecraft;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.boxJson;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.inventoryBlockEntity;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import me.arnavpmr.lvc.core.importer.LvcLitematicImportException;
import me.arnavpmr.lvc.litematica.importer.LvcLitematicImportSource;
import me.arnavpmr.lvc.litematica.importer.LvcLitematicProjectImport;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.litematica.project.LvcProjectPaths;
import me.arnavpmr.lvc.core.semantic.LvcProjectCreationResult;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticProjectOperations;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.data.tag.converter.DataConverterNbt;
import fi.dy.masa.malilib.util.nbt.NbtUtils;

final class LvcLitematicImportIntegrationTest
{
    private static final BlockPos PLACEMENT_ORIGIN = new BlockPos(100, 64, -20);

    private LvcLitematicImportIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("litematic import keeps named sub-regions, bounds and gaps",
                LvcLitematicImportIntegrationTest::keepsRegionsBoundsAndGaps);
        IntegrationTestSupport.run("litematic import keeps blocks, block entities, entities and metadata",
                LvcLitematicImportIntegrationTest::keepsPayloadsAndMetadata);
        IntegrationTestSupport.run("litematic import accepts overlaps that agree",
                LvcLitematicImportIntegrationTest::acceptsAgreeingOverlap);
        IntegrationTestSupport.run("litematic import rejects conflicting overlaps before creating the repository",
                LvcLitematicImportIntegrationTest::rejectsConflictingOverlap);
        IntegrationTestSupport.run("litematic import reports unreadable payloads before creating the repository",
                LvcLitematicImportIntegrationTest::reportsUnreadablePayloads);
    }

    private static void keepsRegionsBoundsAndGaps() throws Exception
    {
        LvcProjectCreationResult result = importProject(twoRegionSchematic(), "Gap Project");
        LvcManifest.Site site = site(result);

        IntegrationTestSupport.assertEquals(List.of(
                new LvcManifest.Region("Hall", List.of(0, 0, 0), List.of(3, 2, 1)),
                new LvcManifest.Region("Tower", List.of(6, 0, 2), List.of(1, 3, 1))
        ), site.regions(), "imported regions keep names and project-relative bounds");
        LitematicaSchematic rebuilt = LvcSemanticProjectOperations.buildSemanticCommitSchematic(
                result.repositoryDirectory(), result.commitId());
        IntegrationTestSupport.assertEquals(2, rebuilt.getAreas().size(),
                "the gap between sub-regions is not tracked as a region");
        IntegrationTestSupport.assertEquals("minecraft:gold_block", blockId(rebuilt, "Tower", 0, 2, 0),
                "top of a sub-region saved with its first corner at the maximum");
        IntegrationTestSupport.assertEquals("minecraft:stone", blockId(rebuilt, "Hall", 2, 1, 0), "hall block");
    }

    private static void keepsPayloadsAndMetadata() throws Exception
    {
        LvcProjectCreationResult result = importProject(twoRegionSchematic(), "Payload Project");
        LitematicaSchematic rebuilt = LvcSemanticProjectOperations.buildSemanticCommitSchematic(
                result.repositoryDirectory(), result.commitId());

        CompoundTag furnace = DataConverterNbt.toVanillaCompound(rebuilt.getBlockEntityMapForRegion("Hall").get(new BlockPos(1, 0, 0)));
        IntegrationTestSupport.assertNotNull(furnace, "imported block entity");
        IntegrationTestSupport.assertEquals("Imported furnace", furnace.getStringOr("CustomName", ""),
                "block entity data");
        List<LitematicaSchematic.EntityInfo> entities = rebuilt.getEntityListForRegion("Tower");
        IntegrationTestSupport.assertEquals(1, entities.size(), "imported entity");
        IntegrationTestSupport.assertEquals(new Vec3(0.5D, 1.0D, 0.5D), entities.getFirst().posVec(),
                "entity keeps its place inside its sub-region");

        try (Git git = Git.open(result.repositoryDirectory().toFile()))
        {
            RevCommit commit = git.log().call().iterator().next();
            String message = commit.getFullMessage();
            IntegrationTestSupport.assertTrue(message.startsWith("Imported castle.litematic"), "commit names the file: " + message);
            IntegrationTestSupport.assertTrue(message.contains("Author: Builder"), "commit keeps the author: " + message);
            IntegrationTestSupport.assertTrue(git.status().call().isClean(), "imported repository is clean");
        }
    }

    private static void acceptsAgreeingOverlap() throws Exception
    {
        LitematicaSchematic schematic = overlappingSchematic(false);
        LvcLitematicImportSource source = LvcLitematicImportSource.read(schematic);
        IntegrationTestSupport.assertEquals(List.of(), source.problems(), "agreeing overlap has no problems");
        importProject(schematic, "Overlap Project");
    }

    private static void rejectsConflictingOverlap() throws Exception
    {
        LvcLitematicImportSource source = LvcLitematicImportSource.read(overlappingSchematic(true));
        IntegrationTestSupport.assertEquals(List.of("Overlapping sub-regions Left and Right hold different blocks at 1, 0, 0"),
                source.problems(), "conflicting overlap is reported");
        assertRejected(source, "Conflict Project");
    }

    private static void reportsUnreadablePayloads() throws Exception
    {
        LitematicaSchematic schematic = twoRegionSchematic();
        CompoundTag noType = new CompoundTag();
        noType.putString("CustomName", "Mystery");
        schematic.getBlockEntityMapForRegion("Hall").put(new BlockPos(0, 1, 0), DataConverterNbt.fromVanillaCompound(noType));
        schematic.getEntityListForRegion("Hall").add(new LitematicaSchematic.EntityInfo(new Vec3(0.5D, 0D, 0.5D),
                new CompoundData()));
        LvcLitematicImportSource source = LvcLitematicImportSource.read(schematic);

        IntegrationTestSupport.assertEquals(List.of(
                "Block entity in sub-region Hall at 0, 1, 0 has no type",
                "Entity in sub-region Hall has no type or position"
        ), source.problems(), "unreadable payloads are reported");
        assertRejected(source, "Unreadable Project");
    }

    private static void assertRejected(LvcLitematicImportSource source, String projectName) throws Exception
    {
        Path gameDirectory = Files.createTempDirectory("lvc-import-rejected-");

        try
        {
            LvcLitematicProjectImport.importProject(gameDirectory, projectName, source, "Imported test.litematic",
                    PLACEMENT_ORIGIN, "minecraft:overworld", player("Importer"));
            throw new AssertionError("import should be rejected");
        }
        catch (LvcLitematicImportException expected)
        {
            IntegrationTestSupport.assertEquals(source.problems(), expected.problems(), "rejection lists the problems");
        }

        IntegrationTestSupport.assertTrue(!Files.exists(LvcProjectPaths.repositoryDirectory(gameDirectory, projectName)),
                "a rejected import creates no repository");
    }

    private static LvcProjectCreationResult importProject(LitematicaSchematic schematic, String projectName) throws Exception
    {
        Path gameDirectory = Files.createTempDirectory("lvc-import-");
        LvcLitematicImportSource source = LvcLitematicImportSource.read(schematic);
        IntegrationTestSupport.assertEquals(List.of(), source.problems(), "source problems");
        return LvcLitematicProjectImport.importProject(gameDirectory, projectName, source,
                LvcLitematicProjectImport.commitMessage(schematic, "castle.litematic"),
                PLACEMENT_ORIGIN, "minecraft:overworld", player("Importer"));
    }

    private static LvcManifest.Site site(LvcProjectCreationResult result) throws Exception
    {
        LvcManifest manifest = LvcSemanticRepository.readManifest(result.repositoryDirectory());
        return manifest.site(LvcSemanticRepository.defaultSiteId(manifest));
    }

    private static LitematicaSchematic twoRegionSchematic() throws Exception
    {
        bootstrapMinecraft();
        LitematicaSchematic schematic = schematic(List.of(
                boxJson("Hall", new BlockPos(0, 0, 0), new BlockPos(2, 1, 0)),
                boxJson("Tower", new BlockPos(6, 2, 2), new BlockPos(6, 0, 2))));
        schematic.getMetadata().setAuthor("Builder");
        fill(schematic, "Hall", Blocks.STONE.defaultBlockState());
        fill(schematic, "Tower", Blocks.OAK_PLANKS.defaultBlockState());
        schematic.getSubRegionContainer("Hall").set(1, 0, 0, Blocks.FURNACE.defaultBlockState());
        schematic.getSubRegionContainer("Tower").set(0, 2, 0, Blocks.GOLD_BLOCK.defaultBlockState());
        CompoundTag furnace = inventoryBlockEntity("minecraft:coal", "Imported furnace");
        schematic.getBlockEntityMapForRegion("Hall").put(new BlockPos(1, 0, 0), DataConverterNbt.fromVanillaCompound(furnace));
        CompoundTag stand = new CompoundTag();
        stand.putString("id", "minecraft:armor_stand");
        NbtUtils.putVec3dCodec(stand, new Vec3(0.5D, -1.0D, 0.5D), "Pos");
        schematic.getEntityListForRegion("Tower").add(new LitematicaSchematic.EntityInfo(new Vec3(0.5D, -1.0D, 0.5D), DataConverterNbt.fromVanillaCompound(stand)));
        return schematic;
    }

    private static LitematicaSchematic overlappingSchematic(boolean conflicting)
    {
        bootstrapMinecraft();
        LitematicaSchematic schematic = schematic(List.of(
                boxJson("Left", new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)),
                boxJson("Right", new BlockPos(1, 0, 0), new BlockPos(2, 0, 0))));
        fill(schematic, "Left", Blocks.STONE.defaultBlockState());
        fill(schematic, "Right", Blocks.STONE.defaultBlockState());

        if (conflicting)
        {
            schematic.getSubRegionContainer("Right").set(0, 0, 0, Blocks.DIRT.defaultBlockState());
        }

        return schematic;
    }

    private static LitematicaSchematic schematic(List<com.google.gson.JsonObject> boxes)
    {
        AreaSelection selection = areaSelectionFromBoxes("Imported", boxes);
        selection.setExplicitOrigin(BlockPos.ZERO);
        return LitematicaSchematic.createEmptySchematic(selection, "Builder");
    }

    private static void fill(LitematicaSchematic schematic, String region, BlockState state)
    {
        BlockPos size = schematic.getAreaSize(region);

        for (int y = 0; y < Math.abs(size.getY()); y++)
        {
            for (int z = 0; z < Math.abs(size.getZ()); z++)
            {
                for (int x = 0; x < Math.abs(size.getX()); x++)
                {
                    schematic.getSubRegionContainer(region).set(x, y, z, state);
                }
            }
        }
    }

    private static String blockId(LitematicaSchematic schematic, String region, int x, int y, int z)
    {
        return BuiltInRegistries.BLOCK.getKey(schematic.getSubRegionContainer(region).get(x, y, z).getBlock()).toString();
    }
}
