package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.IntegrationTestSupport.assertEquals;
import static me.arnavpmr.lvc.IntegrationTestSupport.assertTrue;
import static me.arnavpmr.lvc.IntegrationTestSupport.run;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.bootstrapMinecraft;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ChorusPlantBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import fi.dy.masa.litematica.util.PositionUtils;
import me.arnavpmr.lvc.core.capture.LvcCaptureEngine;
import me.arnavpmr.lvc.core.capture.LvcWorldReader;
import me.arnavpmr.lvc.core.model.LvcBlockBox;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.core.placement.LvcPlacementMemory;
import me.arnavpmr.lvc.mc.capture.LvcWorldColumns;
import me.arnavpmr.lvc.mc.nbt.LvcBlockEntityTurns;
import me.arnavpmr.lvc.mc.nbt.LvcCanonicalNbt;
import me.arnavpmr.lvc.mc.nbt.LvcEntityNbt;
import me.arnavpmr.lvc.mc.world.LvcBlockPositions;
import me.arnavpmr.lvc.mc.world.LvcBlockTurns;

final class LvcPlacementTurnIntegrationTest
{
    private static final LvcIntPosition ORIGIN = new LvcIntPosition(-37, 64, 21);

    private LvcPlacementTurnIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        bootstrapMinecraft();
        run("placement turns match Litematica and can be undone", LvcPlacementTurnIntegrationTest::positions);
        run("placement turns keep every block state", LvcPlacementTurnIntegrationTest::everyBlockState);
        run("placement turns move block shapes with the block", LvcPlacementTurnIntegrationTest::shapes);
        run("placement turns keep double chests and pistons facing together", LvcPlacementTurnIntegrationTest::directions);
        run("placement turns keep a moving piston", LvcPlacementTurnIntegrationTest::movingPiston);
        run("placement turns keep entities", LvcPlacementTurnIntegrationTest::entities);
        run("placement turns keep paintings on their wall", LvcPlacementTurnIntegrationTest::paintings);
        run("placement turns pick the world chunks a project chunk reaches", LvcPlacementTurnIntegrationTest::columns);
        run("placement memory keeps the direction of each world", LvcPlacementTurnIntegrationTest::memory);
        run("a reader that cannot turn refuses a turned project", LvcPlacementTurnIntegrationTest::unturnableReader);
    }

    static List<LvcTurn> turns()
    {
        List<LvcTurn> turns = new ArrayList<>();

        for (LvcTurn.Mirror mirror : LvcTurn.Mirror.values())
        {
            for (LvcTurn.Rotation rotation : LvcTurn.Rotation.values())
            {
                turns.add(new LvcTurn(rotation, mirror));
            }
        }

        return turns;
    }

    private static void positions()
    {
        for (LvcTurn turn : turns())
        {
            LvcPlacementFrame frame = new LvcPlacementFrame(ORIGIN, turn);

            for (LvcIntPosition position : List.of(new LvcIntPosition(0, 0, 0), new LvcIntPosition(3, -2, 7), new LvcIntPosition(-5, 1, 0)))
            {
                BlockPos litematica = PositionUtils.getTransformedBlockPos(LvcBlockPositions.of(position),
                        LvcBlockTurns.mirror(turn), LvcBlockTurns.rotation(turn)).offset(LvcBlockPositions.of(ORIGIN));
                assertEquals(litematica, LvcBlockPositions.of(frame.toWorld(position)), "same place as Litematica " + turn);
                assertEquals(position, frame.toProject(frame.toWorld(position)), "undone " + turn);
            }

            LvcBlockBox box = LvcBlockBox.ofSize(new LvcIntPosition(-2, 1, 3), new LvcIntPosition(4, 5, 6));
            assertEquals(box, frame.toProject(frame.toWorld(box)), "box " + turn);
        }
    }

    private static void everyBlockState() throws Exception
    {
        for (Block block : BuiltInRegistries.BLOCK)
        {
            for (BlockState state : block.getStateDefinition().getPossibleStates())
            {
                for (LvcTurn turn : turns())
                {
                    if (LvcBlockTurns.toProject(LvcBlockTurns.toWorld(state, turn), turn) != state ||
                            LvcBlockTurns.toWorld(LvcBlockTurns.toProject(state, turn), turn) != state)
                    {
                        throw new AssertionError(state + " changes when turned by " + turn);
                    }
                }
            }
        }
    }

    private static void shapes() throws Exception
    {
        int compared = 0;
        Set<Class<?>> checkedKinds = new HashSet<>();

        for (Block block : BuiltInRegistries.BLOCK)
        {
            if (!(block instanceof StairBlock || block instanceof FenceBlock || block instanceof IronBarsBlock ||
                    block instanceof TrapDoorBlock || block instanceof ChorusPlantBlock || block instanceof PistonBaseBlock) ||
                    !checkedKinds.add(block.getClass()))
            {
                continue;
            }

            for (BlockState state : block.getStateDefinition().getPossibleStates())
            {
                for (LvcTurn turn : turns())
                {
                    Set<List<Long>> expected = new HashSet<>();
                    boxes(state).forEach(box -> expected.add(cells(turn, box)));
                    Set<List<Long>> actual = new HashSet<>();
                    boxes(LvcBlockTurns.toWorld(state, turn)).forEach(box -> actual.add(cells(LvcTurn.NONE, box)));
                    assertEquals(volume(expected), volume(actual), "shape of " + state + " turned by " + turn);
                    compared++;
                }
            }
        }

        assertTrue(compared > 5_000, "shapes compared");
    }

    private static List<AABB> boxes(BlockState state)
    {
        return state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
    }

    private static List<Long> cells(LvcTurn turn, AABB box)
    {
        LvcBlockBox pixels = LvcBlockBox.between(
                new LvcIntPosition(pixel(box.minX), pixel(box.minY), pixel(box.minZ)),
                new LvcIntPosition(pixel(box.maxX), pixel(box.maxY), pixel(box.maxZ)));
        LvcBlockBox turned = LvcBlockBox.between(turn.apply(pixels.min()), turn.apply(pixels.max()));
        return List.of((long) turned.min().x(), (long) turned.min().y(), (long) turned.min().z(),
                (long) turned.max().x(), (long) turned.max().y(), (long) turned.max().z());
    }

    // Doubled pixels measured from the middle of the block, so a turn keeps the block itself in place.
    private static int pixel(double value)
    {
        return (int) Math.round((value - 0.5) * 32.0);
    }

    private static Set<List<Integer>> volume(Set<List<Long>> boxes)
    {
        Set<List<Integer>> filled = new HashSet<>();

        for (int x = -15; x < 16; x += 2)
        {
            for (int y = -15; y < 16; y += 2)
            {
                for (int z = -15; z < 16; z += 2)
                {
                    for (List<Long> box : boxes)
                    {
                        if (x > box.get(0) && x < box.get(3) && y > box.get(1) && y < box.get(4) && z > box.get(2) && z < box.get(5))
                        {
                            filled.add(List.of(x, y, z));
                            break;
                        }
                    }
                }
            }
        }

        return filled;
    }

    private static void directions() throws Exception
    {
        for (LvcTurn turn : turns())
        {
            for (Block block : List.of(Blocks.CHEST, Blocks.TRAPPED_CHEST))
            {
                for (BlockState state : block.getStateDefinition().getPossibleStates())
                {
                    BlockState turned = LvcBlockTurns.toWorld(state, turn);
                    assertEquals(LvcBlockTurns.toWorld(state.getValue(ChestBlock.FACING), turn), turned.getValue(ChestBlock.FACING), "chest front");

                    if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
                    {
                        assertEquals(LvcBlockTurns.toWorld(ChestBlock.getConnectedDirection(state), turn),
                                ChestBlock.getConnectedDirection(turned), "other half of " + state + " turned by " + turn);
                    }
                }
            }

            for (Direction direction : Direction.values())
            {
                BlockState piston = Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, direction);
                assertEquals(LvcBlockTurns.toWorld(direction, turn), LvcBlockTurns.toWorld(piston, turn).getValue(PistonBaseBlock.FACING), "piston");
                assertEquals(direction, LvcBlockTurns.toProject(LvcBlockTurns.toWorld(direction, turn), turn), "direction undone");
            }
        }
    }

    private static void movingPiston() throws Exception
    {
        BlockState moved = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:piston");
        tag.store("facing", Direction.LEGACY_ID_CODEC, Direction.NORTH);
        tag.store("blockState", BlockState.CODEC, moved);

        for (LvcTurn turn : turns())
        {
            CompoundTag world = LvcBlockEntityTurns.toWorld(tag, turn);
            assertEquals(LvcBlockTurns.toWorld(Direction.NORTH, turn), world.read("facing", Direction.LEGACY_ID_CODEC).orElseThrow(), "facing");
            assertEquals(LvcBlockTurns.toWorld(moved, turn), world.read("blockState", BlockState.CODEC).orElseThrow(), "moved block");
            assertEquals(tag, LvcBlockEntityTurns.toProject(world, turn), "undone");
        }
    }

    private static void entities() throws Exception
    {
        List<CompoundTag> entities = new ArrayList<>();
        CompoundTag rider = entity("minecraft:pig", new Vec3(2.25, 1.5, 3.75), 30.0F);
        CompoundTag boat = entity("minecraft:oak_boat", new Vec3(2.25, 1.0, 3.75), -45.0F);
        boat.store("Motion", Vec3.CODEC, new Vec3(0.125, 0.0, -0.25));
        ListTag passengers = new ListTag();
        passengers.add(rider);
        boat.put("Passengers", passengers);
        entities.add(boat);

        CompoundTag villager = entity("minecraft:villager", new Vec3(4.5, 1.0, 0.5), 90.0F);
        villager.putInt("SleepingX", 4);
        villager.putInt("SleepingY", 1);
        villager.putInt("SleepingZ", 0);
        entities.add(villager);

        CompoundTag falling = entity("minecraft:falling_block", new Vec3(1.5, 3.0, 1.5), 0.0F);
        falling.store("BlockState", BlockState.CODEC, Blocks.ANVIL.defaultBlockState());
        entities.add(falling);

        CompoundTag shulker = entity("minecraft:shulker", new Vec3(0.5, 2.0, 5.5), 0.0F);
        shulker.store("AttachFace", Direction.LEGACY_ID_CODEC, Direction.WEST);
        entities.add(shulker);

        for (Direction facing : Direction.values())
        {
            CompoundTag frame = entity("minecraft:item_frame", hangingPosition(new BlockPos(2, 1, 4), facing), facing.getAxis().isHorizontal() ? facing.get2DDataValue() * 90 : 0.0F);
            frame.store("Facing", Direction.LEGACY_ID_CODEC, facing);
            frame.store("block_pos", BlockPos.CODEC, new BlockPos(2, 1, 4));
            entities.add(frame);
        }

        for (CompoundTag source : entities)
        {
            byte[] project = LvcCanonicalNbt.encodeUnnamed(source);

            for (LvcTurn turn : turns())
            {
                LvcPlacementFrame frame = new LvcPlacementFrame(ORIGIN, turn);
                CompoundTag world = LvcEntityNbt.materializeForWorld(project, frame);
                BlockPos block = BlockPos.containing(LvcEntityNbt.position(source));
                assertEquals(LvcBlockPositions.of(frame.toWorld(new LvcIntPosition(block.getX(), block.getY(), block.getZ()))),
                        BlockPos.containing(LvcEntityNbt.position(world)), "block of " + source.getStringOr("id", "") + " turned by " + turn);
                assertTrue(LvcEntityNbt.position(source).distanceTo(LvcEntityNbt.projectPosition(LvcEntityNbt.position(world), frame)) < 1.0E-9, "position undone");
                assertEquals(LvcCanonicalNbt.decodeUnnamedCompound(project), projectAgain(world, frame), source.getStringOr("id", "") + " turned by " + turn);

                source.read("Facing", Direction.LEGACY_ID_CODEC).ifPresent(facing ->
                {
                    BlockPos attached = world.read("block_pos", BlockPos.CODEC).orElseThrow();
                    Direction turned = world.read("Facing", Direction.LEGACY_ID_CODEC).orElseThrow();
                    assertEquals(LvcBlockTurns.toWorld(facing, turn), turned, "frame side");
                    assertTrue(hangingPosition(attached, turned).distanceTo(world.read("Pos", Vec3.CODEC).orElseThrow()) < 1.0E-9, "frame stays on its block");
                });
            }
        }

        CompoundTag turned = LvcEntityNbt.materializeForWorld(LvcCanonicalNbt.encodeUnnamed(boat),
                new LvcPlacementFrame(new LvcIntPosition(0, 0, 0), new LvcTurn(LvcTurn.Rotation.CLOCKWISE_90, LvcTurn.Mirror.NONE)));
        assertEquals(45.0F, turned.getListOrEmpty("Rotation").getFloatOr(0, 0.0F), "yaw turns clockwise");
        assertEquals(new Vec3(0.25, 0.0, 0.125), turned.read("Motion", Vec3.CODEC).orElseThrow(), "motion turns too");
        assertEquals(new Vec3(-2.75, 1.5, 2.25), LvcEntityNbt.position(turned.getListOrEmpty("Passengers").getCompoundOrEmpty(0)), "passenger turns with it");
    }

    private static void paintings() throws Exception
    {
        for (int width = 1; width <= 4; width++)
        {
            for (Direction facing : Direction.Plane.HORIZONTAL)
            {
                BlockPos attached = new BlockPos(3, 2, -1);
                CompoundTag painting = entity("minecraft:painting", paintingPosition(attached, facing, width), facing.get2DDataValue() * 90);
                painting.store("facing", Direction.LEGACY_ID_CODEC_2D, facing);
                painting.store("block_pos", BlockPos.CODEC, attached);
                byte[] project = LvcCanonicalNbt.encodeUnnamed(painting);

                for (LvcTurn turn : turns())
                {
                    LvcPlacementFrame frame = new LvcPlacementFrame(ORIGIN, turn);
                    CompoundTag world = LvcEntityNbt.materializeForWorld(project, frame);
                    Direction turned = world.read("facing", Direction.LEGACY_ID_CODEC_2D).orElseThrow();
                    Vec3 loaded = paintingPosition(world.read("block_pos", BlockPos.CODEC).orElseThrow(), turned, width);
                    assertEquals(LvcBlockTurns.toWorld(facing, turn), turned, "painting side");
                    assertTrue(loaded.distanceTo(LvcEntityNbt.position(world)) < 1.0E-9, "a " + width + " wide painting facing " + facing + " lands where Minecraft hangs it, turned by " + turn);
                    assertEquals(LvcCanonicalNbt.decodeUnnamedCompound(project), projectAgain(world, frame), "painting undone");
                }
            }
        }
    }

    private static CompoundTag projectAgain(CompoundTag world, LvcPlacementFrame frame) throws Exception
    {
        return LvcCanonicalNbt.decodeUnnamedCompound(
                LvcEntityNbt.captureServuxBulkProjectRelative(world, new ChunkPos(0, 0), 0, frame));
    }

    private static CompoundTag entity(String id, Vec3 position, float yaw)
    {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.store("Pos", Vec3.CODEC, position);
        ListTag rotation = new ListTag();
        rotation.add(FloatTag.valueOf(yaw));
        rotation.add(FloatTag.valueOf(0.0F));
        tag.put("Rotation", rotation);
        return tag;
    }

    private static Vec3 hangingPosition(BlockPos attached, Direction facing)
    {
        return Vec3.atCenterOf(attached).relative(facing, -0.46875);
    }

    private static Vec3 paintingPosition(BlockPos attached, Direction facing, int width)
    {
        return hangingPosition(attached, facing).relative(facing.getCounterClockWise(), width % 2 == 0 ? 0.5 : 0.0);
    }

    private static void columns()
    {
        LvcChunkCoordinate chunk = new LvcChunkCoordinate(1, 0, 0);

        for (LvcTurn turn : turns())
        {
            LvcPlacementFrame frame = new LvcPlacementFrame(ORIGIN, turn);
            Set<ChunkPos> expected = new HashSet<>();

            for (int x = 16; x < 32; x++)
            {
                for (int z = 0; z < 16; z++)
                {
                    LvcIntPosition world = frame.toWorld(new LvcIntPosition(x, 0, z));
                    expected.add(new ChunkPos(world.x() >> 4, world.z() >> 4));
                }
            }

            assertEquals(expected, new HashSet<>(LvcWorldColumns.of(chunk, frame, 16, 16, 16)), "chunks turned by " + turn);
        }
    }

    private static void memory() throws Exception
    {
        Path file = Files.createTempDirectory("lvc-placement-turn-memory-").resolve("placements.json");
        LvcSitePlacement straight = new LvcSitePlacement("minecraft:overworld", List.of(1, 2, 3));

        for (LvcTurn turn : turns())
        {
            LvcSitePlacement turned = new LvcSitePlacement("minecraft:overworld", List.of(4, 5, 6), turn);
            LvcPlacementMemory memory = new LvcPlacementMemory(file);
            memory.remember("save:A", "p", straight);
            memory.remember("save:B", "p", turned);
            assertEquals(straight, new LvcPlacementMemory(file).find("save:A", "p", "minecraft:overworld"), "A stays straight");
            assertEquals(turned, new LvcPlacementMemory(file).find("save:B", "p", "minecraft:overworld"), "B remembers " + turn);
        }

        Files.writeString(file, """
                {"version":1,"placements":[{"world":"save:A","project":"p","dimension":"minecraft:overworld",
                 "origin":[1,2,3],"rotation":"sideways","mirror":"none"}]}""");
        assertEquals(null, new LvcPlacementMemory(file).find("save:A", "p", "minecraft:overworld"), "unknown direction is not guessed");
    }

    private static void unturnableReader() throws Exception
    {
        LvcWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSitePlacement turned = new LvcSitePlacement("minecraft:overworld", List.of(0, 0, 0),
                new LvcTurn(LvcTurn.Rotation.CLOCKWISE_90, LvcTurn.Mirror.NONE));

        try
        {
            LvcCaptureEngine.scanSite(LvcIntegrationFixtures.twoBlockSite(), turned, reader);
        }
        catch (UnsupportedOperationException expected)
        {
            return;
        }

        throw new AssertionError("a turned project must not be read as if it were straight");
    }
}
