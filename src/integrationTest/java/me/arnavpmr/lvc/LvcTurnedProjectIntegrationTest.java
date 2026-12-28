package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.IntegrationTestSupport.assertEquals;
import static me.arnavpmr.lvc.IntegrationTestSupport.assertTrue;
import static me.arnavpmr.lvc.IntegrationTestSupport.run;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.bootstrapMinecraft;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.inventoryBlockEntity;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import me.arnavpmr.lvc.core.capture.LvcCapturePlanner;
import me.arnavpmr.lvc.core.capture.LvcRetiredCoveragePlan;
import me.arnavpmr.lvc.core.capture.LvcSiteWorkPlan;
import me.arnavpmr.lvc.core.capture.LvcWorldReader;
import me.arnavpmr.lvc.core.model.LvcBlockBox;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.core.semantic.LvcCapturePublishCommitFlow;
import me.arnavpmr.lvc.core.semantic.LvcSemanticCaptureWorld;
import me.arnavpmr.lvc.core.semantic.LvcSemanticProjectEdits;
import me.arnavpmr.lvc.core.semantic.LvcSitePlacementSource;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.core.storage.LvcTrackedInventoryReader;
import me.arnavpmr.lvc.litematica.project.LvcProjectSelectionStorage;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticSchematicBuilder;
import me.arnavpmr.lvc.litematica.task.LvcRemoteSparseTargetPlanner;
import me.arnavpmr.lvc.litematica.world.LvcWorldBackend;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import me.arnavpmr.lvc.mc.nbt.LvcBlockEntityTurns;
import me.arnavpmr.lvc.mc.nbt.LvcCanonicalNbt;
import me.arnavpmr.lvc.mc.nbt.LvcEntityNbt;
import me.arnavpmr.lvc.mc.nbt.LvcMinecraftTrackedInventoryReader;
import me.arnavpmr.lvc.mc.world.LvcBlockPositions;
import me.arnavpmr.lvc.mc.world.LvcBlockTurns;

final class LvcTurnedProjectIntegrationTest
{
    private static final String OVERWORLD = "minecraft:overworld";
    private static final LvcIntPosition SIZE = new LvcIntPosition(5, 2, 18);
    private static final LvcIntPosition MIN = new LvcIntPosition(-1, 0, 2);
    private static final LvcIntPosition CHANGED = new LvcIntPosition(3, 1, 4);
    private static final LvcIntPosition CHEST = new LvcIntPosition(0, 0, 3);

    private LvcTurnedProjectIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        bootstrapMinecraft();
        run("a project standing straight in one world and turned in another stays clean in both", LvcTurnedProjectIntegrationTest::twoWorlds);
        run("a turned project is pasted through Servux in world directions", LvcTurnedProjectIntegrationTest::servuxPaste);
        run("a turned project retires blocks at their turned place", LvcTurnedProjectIntegrationTest::retiredCoverage);
        run("sub-regions and the manual origin are edited in a turned project", LvcTurnedProjectIntegrationTest::edits);
    }

    private static void twoWorlds() throws Exception
    {
        for (LvcTurn turn : LvcPlacementTurnIntegrationTest.turns())
        {
            Path repoDir = Files.createTempDirectory("lvc-turned-worlds-");
            LvcSitePlacement placementA = new LvcSitePlacement(OVERWORLD, List.of(100, 64, 100));
            LvcSitePlacement placementB = new LvcSitePlacement(OVERWORLD, List.of(-7, 10, 33), turn);
            TurnedWorld worldA = new TurnedWorld(placementA.frame());
            TurnedWorld worldB = new TurnedWorld(placementB.frame());
            fill(worldA);
            fill(worldB);

            LvcCapturePublishCommitFlow.initProject(repoDir, "Turned", site(), placementA, capture(worldA), player("Turned"));
            assertTrue(scan(repoDir, worldA, placementA), "A is clean after saving");
            assertTrue(scan(repoDir, worldB, placementB), "B is clean, turned by " + turn);

            BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
            worldB.place(CHANGED, stairs);
            assertTrue(!scan(repoDir, worldB, placementB), "the change in B is found");
            LvcSitePlacementSource sourceB = (directory, site) -> placementB;
            LvcCapturePublishCommitFlow.commitActiveSite(repoDir,
                    LvcCapturePublishCommitFlow.readActiveSite(repoDir, OVERWORLD, sourceB), capture(worldB), player("Turned"), "from B");
            assertTrue(scan(repoDir, worldB, placementB), "B is clean after saving");
            assertTrue(!scan(repoDir, worldA, placementA), "A is behind");

            LitematicaSchematic target = LvcSemanticSchematicBuilder.buildWorldAlignedSchematic(
                    LvcSemanticRepository.readManifest(repoDir), "main", placementA, objectId -> LvcChunkStore.readObject(repoDir, objectId));
            assertEquals(stairs, target.getSubRegionContainer(slab(CHANGED)).get(0, CHANGED.y() - MIN.y(), CHANGED.z() - MIN.z()),
                    "the change comes back at the same project place, turned by " + turn);
            worldA.place(CHANGED, stairs);
            assertTrue(scan(repoDir, worldA, placementA), "only that block differed, turned by " + turn);
        }
    }

    private static void servuxPaste() throws Exception
    {
        for (LvcTurn turn : LvcPlacementTurnIntegrationTest.turns())
        {
            Path repoDir = Files.createTempDirectory("lvc-turned-servux-");
            LvcSitePlacement straight = new LvcSitePlacement(OVERWORLD, List.of(0, 0, 0));
            LvcSitePlacement placement = new LvcSitePlacement(OVERWORLD, List.of(-7, 10, 33), turn);
            LvcPlacementFrame frame = placement.frame();
            TurnedWorld saved = new TurnedWorld(straight.frame());
            fill(saved);
            LvcCapturePublishCommitFlow.initProject(repoDir, "Paste", site(), straight, capture(saved), player("Paste"));
            LvcManifest manifest = LvcSemanticRepository.readManifest(repoDir);
            TurnedWorld live = new TurnedWorld(frame);
            fill(live);

            LitematicaSchematic whole = LvcSemanticSchematicBuilder.buildWorldAlignedSchematic(manifest, "main", placement,
                    objectId -> LvcChunkStore.readObject(repoDir, objectId));

            for (Map.Entry<LvcIntPosition, BlockState> entry : live.blocks.entrySet())
            {
                String slab = slab(frame.toProject(entry.getKey()));
                BlockPos local = LvcBlockPositions.of(entry.getKey()).subtract(corner(whole, slab, frame));
                assertEquals(entry.getValue(), whole.getSubRegionContainer(slab).get(local.getX(), local.getY(), local.getZ()), "pasted block turned by " + turn);
            }

            assertTrue(whole.getBlockEntityMapForRegion(slab(CHEST)).containsKey(
                    LvcBlockPositions.of(frame.toWorld(CHEST)).subtract(corner(whole, slab(CHEST), frame))), "chest contents follow the chest");
            String pigSlab = "Slab 1";
            Vec3 pasted = whole.getEntityListForRegion(pigSlab).getFirst().posVec().add(Vec3.atLowerCornerOf(corner(whole, pigSlab, frame)));
            assertTrue(pasted.distanceTo(LvcEntityNbt.position(live.entities.getFirst())) < 1.0E-9, "entity turned by " + turn);

            live.place(CHANGED, Blocks.DIRT.defaultBlockState());

            for (LvcWorldBackend backend : List.of(LvcWorldBackend.SERVUX, LvcWorldBackend.COMMANDS))
            {
                LvcRemoteSparseTargetPlanner planner = new LvcRemoteSparseTargetPlanner(backend, live.reader().facing(turn), manifest.site("main"));
                LvcSemanticSchematicBuilder.BuildSession session = LvcSemanticSchematicBuilder.beginWorldAlignedBuild(manifest, "main", placement,
                        objectId -> LvcChunkStore.readObject(repoDir, objectId), planner::include);
                LvcSemanticTestSupport.finishSchematicBuild(session);
                assertEquals(1, session.includedBlocks(), "only the changed block is sent, turned by " + turn);
                assertEquals(1, planner.stateMismatches(), "one mismatch");

                if (backend == LvcWorldBackend.COMMANDS)
                {
                    assertEquals(List.of(new LvcRemoteSparseTargetPlanner.CommandMutation(LvcBlockPositions.of(frame.toWorld(CHANGED)),
                            LvcBlockTurns.toWorld(state(CHANGED), turn))), planner.commandMutations(), "command in world directions");
                }
            }
        }
    }

    private static void retiredCoverage() throws Exception
    {
        LvcManifest.Site previous = LvcSemanticTestSupport.validatedSingleSite(List.of(new LvcManifest.Region("Line", List.of(0, 0, 0), List.of(3, 1, 1))));
        LvcManifest.Site updated = LvcSemanticTestSupport.validatedSingleSite(List.of(new LvcManifest.Region("Line", List.of(0, 0, 0), List.of(1, 1, 1))));

        for (LvcTurn turn : LvcPlacementTurnIntegrationTest.turns())
        {
            LvcPlacementFrame frame = new LvcPlacementFrame(new LvcIntPosition(10, 20, 30), turn);
            TurnedWorld world = new TurnedWorld(frame);
            world.place(new LvcIntPosition(2, 0, 0), Blocks.DIRT.defaultBlockState());
            LvcRemoteSparseTargetPlanner planner = new LvcRemoteSparseTargetPlanner(LvcWorldBackend.COMMANDS, world.reader().facing(turn), updated);

            for (LvcSiteWorkPlan.ChunkWork work : LvcRetiredCoveragePlan.between(previous, updated).chunks())
            {
                planner.scanRetiredCoverageChunk(work, frame);
            }

            assertEquals(1, planner.retiredNonAirBlocks(), "retired block found, turned by " + turn);
        }
    }

    private static void edits() throws Exception
    {
        for (LvcTurn turn : LvcPlacementTurnIntegrationTest.turns())
        {
            Path repoDir = Files.createTempDirectory("lvc-turned-edits-");
            LvcSitePlacement placement = new LvcSitePlacement(OVERWORLD, List.of(5, 64, -9), turn);
            TurnedWorld world = new TurnedWorld(placement.frame());
            fill(world);
            LvcCapturePublishCommitFlow.initProject(repoDir, "Edits", site(), placement, capture(world), player("Edits"));
            LvcSemanticProjectEdits edits = new LvcSemanticProjectEdits((directory, site) -> placement);
            LvcIntPosition worldOrigin = placement.frame().toWorld(new LvcIntPosition(2, 1, 5));
            assertTrue(edits.updateManualOriginFromWorld(repoDir, worldOrigin), "manual origin stored");
            assertEquals(List.of(2, 1, 5), LvcSemanticRepository.readManifest(repoDir).site("main").manualOrigin(), "kept in project directions");
            assertEquals(worldOrigin, edits.readState(repoDir).manualOrigin(), "shown at the same world block, turned by " + turn);

            AreaSelection selection = new AreaSelection();

            for (LvcManifest.Region region : site().regions())
            {
                LvcBlockBox box = placement.frame().toWorld(region);
                selection.addSubRegionBox(new Box(LvcBlockPositions.of(box.max()), LvcBlockPositions.of(box.min()), region.name()), false);
            }

            assertEquals(site().regions(), LvcProjectSelectionStorage.createRegionsFromSelection(selection, placement.frame()), "area selection turned by " + turn);
        }
    }

    private static LvcManifest.Site site()
    {
        return LvcSemanticTestSupport.validatedSingleSite(java.util.stream.IntStream.range(MIN.x(), MIN.x() + SIZE.x())
                .mapToObj(x -> new LvcManifest.Region("Slab " + x, List.of(x, MIN.y(), MIN.z()), List.of(1, SIZE.y(), SIZE.z())))
                .toList());
    }

    // Litematica needs a running client to store more than three kinds of block in one sub-region.
    private static String slab(LvcIntPosition position)
    {
        return "Slab " + position.x();
    }

    private static BlockPos corner(LitematicaSchematic schematic, String slab, LvcPlacementFrame frame)
    {
        return schematic.getSubRegionPosition(slab).offset(LvcBlockPositions.of(frame.origin()));
    }

    private static void fill(TurnedWorld world) throws Exception
    {
        for (int x = MIN.x(); x < MIN.x() + SIZE.x(); x++)
        {
            for (int y = MIN.y(); y < MIN.y() + SIZE.y(); y++)
            {
                for (int z = MIN.z(); z < MIN.z() + SIZE.z(); z++)
                {
                    LvcIntPosition position = new LvcIntPosition(x, y, z);
                    world.place(position, state(position));
                }
            }
        }

        world.blockEntities.put(world.frame.toWorld(CHEST), inventoryBlockEntity("minecraft:diamond", "Stored"));
        CompoundTag pig = new CompoundTag();
        pig.putString("id", "minecraft:pig");
        pig.store("Pos", Vec3.CODEC, new Vec3(1.25, 1.0, 6.75));
        world.entities.add(LvcEntityNbt.materializeForWorld(LvcCanonicalNbt.encodeUnnamed(pig), world.frame));
    }

    private static BlockState state(LvcIntPosition position)
    {
        if (position.equals(CHEST))
        {
            return Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, ChestType.LEFT);
        }

        Direction side = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST).get(Math.floorMod(position.x() + position.z() % 2, 4));
        return switch (Math.floorMod(position.x(), 4))
        {
            case 0 -> Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, side);
            case 1 -> Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING, side);
            case 2 -> Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, side);
            default -> Blocks.STONE.defaultBlockState();
        };
    }

    private static boolean scan(Path repoDir, TurnedWorld world, LvcSitePlacement placement) throws Exception
    {
        return LvcCapturePublishCommitFlow.scanChanges(repoDir, capture(world), (directory, site) -> placement).clean();
    }

    private static LvcSemanticCaptureWorld capture(TurnedWorld world)
    {
        return new LvcSemanticCaptureWorld()
        {
            @Override
            public String dimensionId()
            {
                return OVERWORLD;
            }

            @Override
            public LvcTrackedInventoryReader trackedInventoryReader()
            {
                return LvcMinecraftTrackedInventoryReader.INSTANCE;
            }

            @Override
            public <T> T capture(CaptureAction<T> action) throws Exception
            {
                return action.run(world.reader(), true);
            }
        };
    }

    /** Holds real world states, so a missing or doubled turn shows up as a difference. */
    private static final class TurnedWorld
    {
        private final LvcPlacementFrame frame;
        private final Map<LvcIntPosition, BlockState> blocks = new HashMap<>();
        private final Map<LvcIntPosition, CompoundTag> blockEntities = new HashMap<>();
        private final List<CompoundTag> entities = new java.util.ArrayList<>();

        private TurnedWorld(LvcPlacementFrame frame)
        {
            this.frame = frame;
        }

        private void place(LvcIntPosition projectPosition, BlockState projectState) throws IOException
        {
            this.blocks.put(this.frame.toWorld(projectPosition), LvcBlockTurns.toWorld(projectState, this.frame.turn()));
        }

        private LvcWorldReader reader()
        {
            return new Reader(LvcTurn.NONE);
        }

        private final class Reader implements LvcWorldReader
        {
            private final LvcTurn turn;

            private Reader(LvcTurn turn)
            {
                this.turn = turn;
            }

            @Override
            public LvcWorldReader facing(LvcTurn turn)
            {
                return new Reader(turn);
            }

            @Override
            public LvcTrackedInventoryReader trackedInventoryReader()
            {
                return LvcMinecraftTrackedInventoryReader.INSTANCE;
            }

            @Override
            public String blockStateAt(LvcIntPosition worldPos) throws IOException
            {
                return LvcMinecraftWorldReader.blockStateString(LvcBlockTurns.toProject(
                        TurnedWorld.this.blocks.getOrDefault(worldPos, Blocks.AIR.defaultBlockState()), this.turn));
            }

            @Override
            public byte[] blockEntityNbtAt(LvcIntPosition worldPos) throws IOException
            {
                CompoundTag tag = TurnedWorld.this.blockEntities.get(worldPos);
                return tag == null ? null : LvcCanonicalNbt.encodeBlockEntity(LvcBlockEntityTurns.toProject(tag, this.turn));
            }

            @Override
            public List<LvcChunk.EntityRecord> entityRecordsInChunk(LvcChunkCoordinate coordinate, LvcPlacementFrame frame,
                                                                    BitSet mask, int sizeX, int sizeY, int sizeZ) throws IOException
            {
                List<LvcChunk.EntityRecord> records = new java.util.ArrayList<>();

                for (CompoundTag entity : TurnedWorld.this.entities)
                {
                    Vec3 position = LvcEntityNbt.projectPosition(LvcEntityNbt.position(entity), frame);
                    int x = (int) Math.floor(position.x) - coordinate.x() * sizeX;
                    int y = (int) Math.floor(position.y) - coordinate.y() * sizeY;
                    int z = (int) Math.floor(position.z) - coordinate.z() * sizeZ;

                    if (x >= 0 && x < sizeX && y >= 0 && y < sizeY && z >= 0 && z < sizeZ && mask.get(LvcCapturePlanner.index(x, y, z, sizeX, sizeY)))
                    {
                        records.add(new LvcChunk.EntityRecord(LvcEntityNbt.captureServuxBulkProjectRelative(
                                entity, new net.minecraft.world.level.ChunkPos(0, 0), 0, frame)));
                    }
                }

                return records;
            }
        }
    }
}
