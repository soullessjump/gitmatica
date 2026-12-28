package me.arnavpmr.lvc.mc.world;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ChorusPlantBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.StairsShape;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcTurn;

public final class LvcBlockTurns
{
    private static final Map<LvcTurn, Map<BlockState, BlockState>> TO_WORLD = new ConcurrentHashMap<>();
    private static final Map<LvcTurn, Map<BlockState, BlockState>> TO_PROJECT = new ConcurrentHashMap<>();
    private static final List<Direction> SIDES = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    private static final Map<Direction, BooleanProperty> SIDE_PROPERTIES = Map.of(
            Direction.NORTH, ChorusPlantBlock.NORTH,
            Direction.EAST, ChorusPlantBlock.EAST,
            Direction.SOUTH, ChorusPlantBlock.SOUTH,
            Direction.WEST, ChorusPlantBlock.WEST);

    private LvcBlockTurns()
    {
    }

    public static BlockState toWorld(BlockState projectState, LvcTurn turn) throws LvcUserActionException
    {
        if (turn.isNone())
        {
            return projectState;
        }

        Map<BlockState, BlockState> known = TO_WORLD.computeIfAbsent(turn, ignored -> new ConcurrentHashMap<>());
        BlockState worldState = known.get(projectState);

        if (worldState == null)
        {
            worldState = apply(projectState, turn);
            requireLossless(projectState, undo(worldState, turn), turn);
            known.put(projectState, worldState);
        }

        return worldState;
    }

    public static BlockState toProject(BlockState worldState, LvcTurn turn) throws LvcUserActionException
    {
        if (turn.isNone())
        {
            return worldState;
        }

        Map<BlockState, BlockState> known = TO_PROJECT.computeIfAbsent(turn, ignored -> new ConcurrentHashMap<>());
        BlockState projectState = known.get(worldState);

        if (projectState == null)
        {
            projectState = undo(worldState, turn);
            requireLossless(worldState, apply(projectState, turn), turn);
            known.put(worldState, projectState);
        }

        return projectState;
    }

    public static Direction toWorld(Direction direction, LvcTurn turn)
    {
        return rotation(turn).rotate(mirror(turn).mirror(direction));
    }

    public static Direction toProject(Direction direction, LvcTurn turn)
    {
        return mirror(turn).mirror(rotation(turn.rotation().inverse()).rotate(direction));
    }

    public static BlockPos toWorld(BlockPos projectPosition, LvcPlacementFrame frame)
    {
        return LvcBlockPositions.of(frame.toWorld(position(projectPosition)));
    }

    public static BlockPos toProject(BlockPos worldPosition, LvcPlacementFrame frame)
    {
        return LvcBlockPositions.of(frame.toProject(position(worldPosition)));
    }

    public static LvcTurn turn(Rotation rotation, Mirror mirror)
    {
        return new LvcTurn(LvcTurn.Rotation.valueOf(rotation.name()), LvcTurn.Mirror.valueOf(mirror.name()));
    }

    public static Rotation rotation(LvcTurn turn)
    {
        return rotation(turn.rotation());
    }

    public static Mirror mirror(LvcTurn turn)
    {
        return Mirror.valueOf(turn.mirror().name());
    }

    private static Rotation rotation(LvcTurn.Rotation rotation)
    {
        return Rotation.valueOf(rotation.name());
    }

    private static LvcIntPosition position(BlockPos position)
    {
        return new LvcIntPosition(position.getX(), position.getY(), position.getZ());
    }

    private static BlockState apply(BlockState state, LvcTurn turn)
    {
        return rotate(mirror(state, mirror(turn)), rotation(turn));
    }

    private static BlockState undo(BlockState state, LvcTurn turn)
    {
        return mirror(rotate(state, rotation(turn.rotation().inverse())), mirror(turn));
    }

    // Vanilla leaves some stair corners, double chests, fire and chorus plants wrong, and Litematica's
    // fixes for them depend on the player's settings, which stored versions must not.
    private static BlockState mirror(BlockState state, Mirror mirror)
    {
        if (mirror == Mirror.NONE)
        {
            return state;
        }

        if (state.getBlock() instanceof StairBlock)
        {
            return state.setValue(StairBlock.FACING, mirror.mirror(state.getValue(StairBlock.FACING)))
                    .setValue(StairBlock.SHAPE, mirrored(state.getValue(StairBlock.SHAPE)));
        }

        if (state.getBlock() instanceof ChestBlock)
        {
            return state.setValue(ChestBlock.FACING, mirror.mirror(state.getValue(ChestBlock.FACING)))
                    .setValue(ChestBlock.TYPE, state.getValue(ChestBlock.TYPE).getOpposite());
        }

        return hasUnturnedSides(state) ? withSides(state, mirror, Rotation.NONE) : state.mirror(mirror);
    }

    private static BlockState rotate(BlockState state, Rotation rotation)
    {
        if (rotation == Rotation.NONE)
        {
            return state;
        }

        return hasUnturnedSides(state) ? withSides(state, Mirror.NONE, rotation) : state.rotate(rotation);
    }

    private static boolean hasUnturnedSides(BlockState state)
    {
        return state.getBlock() instanceof ChorusPlantBlock || state.getBlock() instanceof FireBlock;
    }

    private static BlockState withSides(BlockState state, Mirror mirror, Rotation rotation)
    {
        BlockState turned = state;

        for (Direction side : SIDES)
        {
            turned = turned.setValue(SIDE_PROPERTIES.get(rotation.rotate(mirror.mirror(side))), state.getValue(SIDE_PROPERTIES.get(side)));
        }

        return turned;
    }

    private static StairsShape mirrored(StairsShape shape)
    {
        return switch (shape)
        {
            case STRAIGHT -> StairsShape.STRAIGHT;
            case INNER_LEFT -> StairsShape.INNER_RIGHT;
            case INNER_RIGHT -> StairsShape.INNER_LEFT;
            case OUTER_LEFT -> StairsShape.OUTER_RIGHT;
            case OUTER_RIGHT -> StairsShape.OUTER_LEFT;
        };
    }

    private static void requireLossless(BlockState state, BlockState returned, LvcTurn turn) throws LvcUserActionException
    {
        if (returned != state)
        {
            LvcDiagnostics.warn("block state='{}' does not survive being turned by {}", state, turn);
            throw new LvcUserActionException(LvcUserActionException.Reason.UNTURNABLE_BLOCK,
                    BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        }
    }
}
