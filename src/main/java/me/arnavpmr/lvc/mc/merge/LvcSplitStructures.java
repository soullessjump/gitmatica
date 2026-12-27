package me.arnavpmr.lvc.mc.merge;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Finds doors, beds and the like that a merge would leave with only one of their two blocks. */
public final class LvcSplitStructures
{
    private LvcSplitStructures()
    {
    }

    /** Looks at {@code positions} and their neighbors; a lookup returns null where the block is not known. */
    public static List<BlockPos> find(Collection<BlockPos> positions, Function<BlockPos, BlockState> result,
                                      List<Function<BlockPos, BlockState>> sides)
    {
        Set<BlockPos> candidates = new TreeSet<>();

        for (BlockPos position : positions)
        {
            candidates.add(position.immutable());

            for (Direction direction : Direction.values())
            {
                candidates.add(position.relative(direction));
            }
        }

        List<BlockPos> split = new ArrayList<>();

        for (BlockPos position : candidates)
        {
            if (isSplit(position, result) && sides.stream().noneMatch(side -> isSplit(position, side)))
            {
                split.add(position);
            }
        }

        return List.copyOf(split);
    }

    private static boolean isSplit(BlockPos position, Function<BlockPos, BlockState> blocks)
    {
        BlockState state = blocks.apply(position);
        Partner partner = state == null ? null : partner(state);

        if (partner == null)
        {
            return false;
        }

        BlockState other = blocks.apply(position.relative(partner.direction()));
        return other != null && !partner.matches().test(other);
    }

    @Nullable
    private static Partner partner(BlockState state)
    {
        if (state.getBlock() instanceof DoorBlock ||
                state.getBlock() instanceof DoublePlantBlock && !(state.getBlock() instanceof PitcherCropBlock))
        {
            DoubleBlockHalf half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
            return new Partner(half == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN, other ->
                    other.is(state.getBlock()) && other.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != half);
        }

        if (state.getBlock() instanceof BedBlock)
        {
            Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            BedPart part = state.getValue(BlockStateProperties.BED_PART);
            return new Partner(part == BedPart.FOOT ? facing : facing.getOpposite(), other ->
                    other.is(state.getBlock()) && other.getValue(BlockStateProperties.BED_PART) != part &&
                            other.getValue(BlockStateProperties.HORIZONTAL_FACING) == facing);
        }

        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
        {
            return new Partner(ChestBlock.getConnectedDirection(state), other ->
                    other.is(state.getBlock()) && other.getValue(ChestBlock.TYPE) == state.getValue(ChestBlock.TYPE).getOpposite() &&
                            other.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING));
        }

        if (state.getBlock() instanceof PistonBaseBlock && state.getValue(PistonBaseBlock.EXTENDED))
        {
            Direction facing = state.getValue(BlockStateProperties.FACING);
            return new Partner(facing, other -> other.is(Blocks.MOVING_PISTON) ||
                    other.is(Blocks.PISTON_HEAD) && other.getValue(BlockStateProperties.FACING) == facing);
        }

        if (state.getBlock() instanceof PistonHeadBlock)
        {
            Direction facing = state.getValue(BlockStateProperties.FACING);
            return new Partner(facing.getOpposite(), other -> other.is(Blocks.MOVING_PISTON) ||
                    other.getBlock() instanceof PistonBaseBlock && other.getValue(PistonBaseBlock.EXTENDED) &&
                            other.getValue(BlockStateProperties.FACING) == facing);
        }

        return null;
    }

    private record Partner(Direction direction, Predicate<BlockState> matches)
    {
    }
}
