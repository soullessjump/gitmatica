package me.arnavpmr.lvc.mc.world;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

/**
 * Shows other blocks in the client's world without changing the server's.
 * While it is active, what the server says about a covered position is kept
 * here instead of being shown, and is written back when the override ends.
 */
public final class LvcClientWorldOverride
{
    private static final int SET_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final Map<Long, RealChunk> REAL_CHUNKS = new HashMap<>();
    private static final ArrayDeque<Long> PENDING = new ArrayDeque<>();
    @Nullable private static ClientLevel level;
    @Nullable private static Target target;
    private static Runnable interactionListener = () -> {};
    private static boolean restoring;
    private static boolean writing;

    private LvcClientWorldOverride()
    {
    }

    public static void begin(ClientLevel clientLevel, Target shown, Runnable onBlockedInteraction)
    {
        if (target != null)
        {
            throw new IllegalStateException("The client world is already overridden");
        }

        level = Objects.requireNonNull(clientLevel, "clientLevel");
        target = Objects.requireNonNull(shown, "shown");
        interactionListener = onBlockedInteraction;
        PENDING.addAll(shown.chunks());
    }

    public static void show(Target shown)
    {
        if (target != null && !restoring)
        {
            target = Objects.requireNonNull(shown, "shown");
            PENDING.clear();
            PENDING.addAll(shown.chunks());
        }
    }

    public static void restore()
    {
        if (target != null)
        {
            restoring = true;
            PENDING.clear();
            PENDING.addAll(REAL_CHUNKS.keySet());
        }
    }

    public static void clear()
    {
        REAL_CHUNKS.clear();
        PENDING.clear();
        level = null;
        target = null;
        interactionListener = () -> {};
        restoring = false;
    }

    public static boolean isActive()
    {
        return target != null;
    }

    // Returns true once every loaded chunk shows what it should; a finished restore also ends the override.
    public static boolean process(long budgetNanos)
    {
        long deadline = Util.getNanos() + budgetNanos;

        while (!PENDING.isEmpty() && Util.getNanos() < deadline)
        {
            long chunk = PENDING.poll();

            if (restoring)
            {
                restoreChunk(chunk);
            }
            else
            {
                showChunk(chunk);
            }
        }

        if (!PENDING.isEmpty())
        {
            return false;
        }

        if (restoring)
        {
            clear();
        }

        return true;
    }

    public static boolean covers(BlockPos pos)
    {
        return target != null && !writing && REAL_CHUNKS.containsKey(chunkKey(pos)) && target.contains(pos);
    }

    public static boolean blocksInteraction(BlockPos pos)
    {
        if (!covers(pos))
        {
            return false;
        }

        interactionListener.run();
        return true;
    }

    public static void recordState(BlockPos pos, BlockState state)
    {
        RealChunk real = REAL_CHUNKS.get(chunkKey(pos));
        BlockState previous = real.states.get(pos.asLong());

        if (previous == null ? !state.equals(level.getBlockState(pos)) : !state.equals(previous))
        {
            real.blockEntities.remove(pos.asLong());
        }

        if (state.equals(level.getBlockState(pos)))
        {
            real.states.remove(pos.asLong());
        }
        else
        {
            real.states.put(pos.asLong(), state);
        }
    }

    public static void recordBlockEntity(BlockPos pos, CompoundTag tag)
    {
        REAL_CHUNKS.get(chunkKey(pos)).blockEntities.put(pos.asLong(), tag.copy());
    }

    public static void onChunkReplaced(ClientLevel changedLevel, int chunkX, int chunkZ)
    {
        long chunk = ChunkPos.pack(chunkX, chunkZ);

        if (target == null || changedLevel != level)
        {
            return;
        }

        REAL_CHUNKS.remove(chunk);

        if (!restoring && target.chunks().contains(chunk))
        {
            showChunk(chunk);
        }
    }

    private static void showChunk(long chunk)
    {
        ChunkPos chunkPos = ChunkPos.unpack(chunk);

        if (!level.hasChunk(chunkPos.x(), chunkPos.z()))
        {
            REAL_CHUNKS.remove(chunk);
            return;
        }

        RealChunk known = REAL_CHUNKS.get(chunk);
        RealChunk real = known != null ? known : new RealChunk();
        writing = true;

        try
        {
            target.forEachIn(chunkPos, pos -> showBlock(pos, real, known == null));
        }
        finally
        {
            writing = false;
        }

        REAL_CHUNKS.put(chunk, real);
    }

    private static void showBlock(BlockPos pos, RealChunk real, boolean first)
    {
        long key = pos.asLong();
        BlockState displayed = level.getBlockState(pos);
        BlockState actual = real.states.getOrDefault(key, displayed);
        BlockState shown = target.state(pos);

        if (first && displayed.hasBlockEntity())
        {
            BlockEntity blockEntity = level.getBlockEntity(pos);

            if (blockEntity != null)
            {
                real.blockEntities.put(key, blockEntity.saveWithoutMetadata(level.registryAccess()));
            }
        }

        if (!displayed.equals(shown))
        {
            level.setBlock(pos, shown, SET_FLAGS, 0);
        }

        if (shown.hasBlockEntity())
        {
            loadBlockEntity(pos, target.blockEntity(pos));
        }

        if (shown.equals(actual))
        {
            real.states.remove(key);
        }
        else
        {
            real.states.put(key, actual);
        }
    }

    private static void restoreChunk(long chunk)
    {
        RealChunk real = REAL_CHUNKS.remove(chunk);
        ChunkPos chunkPos = ChunkPos.unpack(chunk);

        if (real == null || !level.hasChunk(chunkPos.x(), chunkPos.z()))
        {
            return;
        }

        writing = true;

        try
        {
            real.states.long2ObjectEntrySet().forEach(entry ->
                    level.setBlock(BlockPos.of(entry.getLongKey()), entry.getValue(), SET_FLAGS, 0));
            real.blockEntities.long2ObjectEntrySet().forEach(entry ->
                    loadBlockEntity(BlockPos.of(entry.getLongKey()), entry.getValue()));
        }
        finally
        {
            writing = false;
        }
    }

    private static void loadBlockEntity(BlockPos pos, @Nullable CompoundTag tag)
    {
        BlockEntity blockEntity = level.getBlockEntity(pos);

        if (blockEntity != null)
        {
            blockEntity.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(),
                    tag != null ? tag : new CompoundTag()));
        }
    }

    private static long chunkKey(BlockPos pos)
    {
        return ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public interface Target
    {
        Set<Long> chunks();

        boolean contains(BlockPos pos);

        BlockState state(BlockPos pos);

        @Nullable
        CompoundTag blockEntity(BlockPos pos);

        void forEachIn(ChunkPos chunk, Consumer<BlockPos> consumer);
    }

    private static final class RealChunk
    {
        private final Long2ObjectOpenHashMap<BlockState> states = new Long2ObjectOpenHashMap<>();
        private final Long2ObjectOpenHashMap<CompoundTag> blockEntities = new Long2ObjectOpenHashMap<>();
    }
}
