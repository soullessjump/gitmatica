package me.arnavpmr.lvc.mc.preview;

import java.util.Arrays;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/**
 * A fixed copy of a small cube of blocks, fully lit. Everything outside the cube is air,
 * so the faces where the cube cuts through the surroundings are drawn too.
 */
public final class LvcSceneSnapshot implements BlockAndTintGetter
{
    public static final int SIZE = 16;

    private final BlockPos min;
    private final BlockState[] states = new BlockState[SIZE * SIZE * SIZE];
    private final TintSource tints;

    public LvcSceneSnapshot(BlockPos min, Function<BlockPos, BlockState> source, TintSource tints)
    {
        this.min = min.immutable();
        this.tints = tints;
        Arrays.setAll(this.states, index -> source.apply(this.position(index)));
    }

    public BlockPos min()
    {
        return this.min;
    }

    public int blockCount()
    {
        return this.states.length;
    }

    public BlockPos position(int index)
    {
        return this.min.offset(index % SIZE, index / (SIZE * SIZE), index / SIZE % SIZE);
    }

    public BlockState state(int index)
    {
        return this.states[index];
    }

    @Override
    public BlockState getBlockState(BlockPos pos)
    {
        int x = pos.getX() - this.min.getX();
        int y = pos.getY() - this.min.getY();
        int z = pos.getZ() - this.min.getZ();
        return (x | y | z) >= 0 && x < SIZE && y < SIZE && z < SIZE ?
                this.states[(y * SIZE + z) * SIZE + x] : Blocks.AIR.defaultBlockState();
    }

    @Override
    public FluidState getFluidState(BlockPos pos)
    {
        return this.getBlockState(pos).getFluidState();
    }

    @Override
    @Nullable
    public BlockEntity getBlockEntity(BlockPos pos)
    {
        return null;
    }

    @Override
    public CardinalLighting cardinalLighting()
    {
        return CardinalLighting.DEFAULT;
    }

    @Override
    public LevelLightEngine getLightEngine()
    {
        return LevelLightEngine.EMPTY;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos)
    {
        return 15;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening)
    {
        return 15;
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver color)
    {
        return this.tints.tint(pos, color);
    }

    @Override
    public int getHeight()
    {
        return SIZE;
    }

    @Override
    public int getMinY()
    {
        return this.min.getY();
    }

    @FunctionalInterface
    public interface TintSource
    {
        int tint(BlockPos pos, ColorResolver color);
    }
}
