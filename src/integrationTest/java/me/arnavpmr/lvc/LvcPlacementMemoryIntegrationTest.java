package me.arnavpmr.lvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.placement.LvcPlacementMemory;
import me.arnavpmr.lvc.mc.world.LvcWorldIdentity;

import static me.arnavpmr.lvc.IntegrationTestSupport.assertEquals;
import static me.arnavpmr.lvc.IntegrationTestSupport.assertTrue;
import static me.arnavpmr.lvc.IntegrationTestSupport.run;

final class LvcPlacementMemoryIntegrationTest
{
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    private LvcPlacementMemoryIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        run("placement memory survives a restart", LvcPlacementMemoryIntegrationTest::survivesRestart);
        run("placement memory keeps worlds, projects and dimensions apart", LvcPlacementMemoryIntegrationTest::keepsKeysApart);
        run("placement memory replaces the saved position", LvcPlacementMemoryIntegrationTest::replacesPosition);
        run("placement memory treats a corrupt file as empty and keeps a copy", LvcPlacementMemoryIntegrationTest::corruptFile);
        run("placement memory skips only the invalid entries", LvcPlacementMemoryIntegrationTest::invalidEntries);
        run("placement memory forgets a deleted project in every world", LvcPlacementMemoryIntegrationTest::forgetsProject);
        run("placement memory names projects relative to the game folder", LvcPlacementMemoryIntegrationTest::projectKeys);
        run("world identity separates saves and normalizes servers", LvcPlacementMemoryIntegrationTest::worldIdentity);
    }

    private static void survivesRestart() throws Exception
    {
        Path file = file();
        assertEquals(null, new LvcPlacementMemory(file).find("save:A", "p", OVERWORLD), "missing file");
        assertTrue(new LvcPlacementMemory(file).remember("save:A", "p", at(OVERWORLD, 1, -60, 3)), "write");
        assertEquals(at(OVERWORLD, 1, -60, 3), new LvcPlacementMemory(file).find("save:A", "p", OVERWORLD), "reopened");
        IntegrationTestSupport.assertFileContains(file, "\"rotation\": \"none\"");
        IntegrationTestSupport.assertFileContains(file, "\"mirror\": \"none\"");
    }

    private static void keepsKeysApart() throws Exception
    {
        LvcPlacementMemory memory = new LvcPlacementMemory(file());
        memory.remember("save:A", "p", at(OVERWORLD, 1, 1, 1));
        memory.remember("save:A", "p", at(NETHER, 2, 2, 2));
        assertEquals(null, memory.find("save:B", "p", OVERWORLD), "other save");
        assertEquals(null, memory.find("save:A", "q", OVERWORLD), "other project");
        memory.remember("save:B", "p", at(OVERWORLD, 3, 3, 3));
        assertEquals(at(OVERWORLD, 1, 1, 1), memory.find("save:A", "p", OVERWORLD), "A unchanged");
        assertEquals(at(NETHER, 2, 2, 2), memory.find("save:A", "p", NETHER), "A nether");
        assertEquals(at(OVERWORLD, 3, 3, 3), memory.find("save:B", "p", OVERWORLD), "B");
    }

    private static void replacesPosition() throws Exception
    {
        Path file = file();
        LvcPlacementMemory memory = new LvcPlacementMemory(file);
        memory.remember("save:A", "p", at(OVERWORLD, 1, 1, 1));
        memory.remember("save:A", "p", at(OVERWORLD, 9, 9, 9));
        assertEquals(at(OVERWORLD, 9, 9, 9), memory.find("save:A", "p", OVERWORLD), "moved");
        assertEquals(1, Files.readString(file).split("\"world\"", -1).length - 1, "one entry");
    }

    private static void corruptFile() throws Exception
    {
        for (String contents : List.of("{ not json", "", "[]", "{\"version\":99,\"placements\":[]}", "{}"))
        {
            Path file = file();
            Files.writeString(file, contents);
            LvcPlacementMemory memory = new LvcPlacementMemory(file);
            assertEquals(null, memory.find("save:A", "p", OVERWORLD), "corrupt read " + contents);
            assertTrue(memory.remember("save:A", "p", at(OVERWORLD, 1, 2, 3)), "write after corrupt");
            assertEquals(at(OVERWORLD, 1, 2, 3), memory.find("save:A", "p", OVERWORLD), "recovered");
            assertEquals(contents, Files.readString(file.resolveSibling(file.getFileName() + ".unreadable")), "copy kept");
        }
    }

    private static void invalidEntries() throws Exception
    {
        Path file = file();
        Files.writeString(file, """
                {"version":1,"placements":[
                  {"world":"save:A","project":"p","dimension":"minecraft:overworld","origin":[1,2]},
                  null,
                  {"world":"save:A","project":"q","dimension":"minecraft:overworld","origin":[4,5,6]}
                ]}""");
        LvcPlacementMemory memory = new LvcPlacementMemory(file);
        assertEquals(null, memory.find("save:A", "p", OVERWORLD), "short origin");
        assertEquals(at(OVERWORLD, 4, 5, 6), memory.find("save:A", "q", OVERWORLD), "valid neighbour");
    }

    private static void forgetsProject() throws Exception
    {
        LvcPlacementMemory memory = new LvcPlacementMemory(file());
        memory.remember("save:A", "p", at(OVERWORLD, 1, 1, 1));
        memory.remember("save:B", "p", at(NETHER, 1, 1, 1));
        memory.remember("save:A", "q", at(OVERWORLD, 2, 2, 2));
        memory.forgetProject("p");
        assertEquals(null, memory.find("save:A", "p", OVERWORLD), "forgotten in A");
        assertEquals(null, memory.find("save:B", "p", NETHER), "forgotten in B");
        assertEquals(at(OVERWORLD, 2, 2, 2), memory.find("save:A", "q", OVERWORLD), "other project kept");
    }

    private static void projectKeys() throws Exception
    {
        Path game = Files.createTempDirectory("lvc-placement-game-");
        assertEquals("repos/house", LvcPlacementMemory.projectKey(game, game.resolve("repos/x/../house")), "inside");
        Path outside = game.resolveSibling("elsewhere");
        assertEquals(outside.toAbsolutePath().normalize().toString().replace('\\', '/'),
                LvcPlacementMemory.projectKey(game, outside), "outside");
    }

    private static void worldIdentity()
    {
        assertEquals("save:New World (1)", LvcWorldIdentity.ofSave(Path.of("saves", "New World (1)", ".")), "save folder");
        assertEquals("server:play.example.org", LvcWorldIdentity.ofServer(" Play.Example.org:25565 "), "default port");
        assertEquals("server:play.example.org:25570", LvcWorldIdentity.ofServer("play.example.org:25570"), "other port");
        assertEquals(LvcWorldIdentity.ofLan("example.local:50001"), LvcWorldIdentity.ofLan("example.local:50002"), "LAN port");
    }

    private static LvcSitePlacement at(String dimension, int x, int y, int z)
    {
        return new LvcSitePlacement(dimension, List.of(x, y, z));
    }

    private static Path file() throws Exception
    {
        return Files.createTempDirectory("lvc-placement-memory-").resolve("placements.json");
    }
}
