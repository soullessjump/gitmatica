package me.arnavpmr.lvc.core.git;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntFunction;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.git.LvcMergeBlockSides.Outcome;

/**
 * A container both branches changed, taken apart so that it can be merged slot by slot. That is only done when asked
 * for: when a branch just moved an item, merging the slots by themselves would copy or lose it.
 */
public final class LvcMergeContainer
{
    /** Stands for the data that is in no slot, such as a custom name or a lock. */
    public static final int OTHER_DATA = -1;

    private static final String TYPE = "id";

    private final String blockState;
    private final LvcContainerNbt nbt;
    private final LvcContainerNbt.Contents base;
    private final LvcContainerNbt.Contents current;
    private final LvcContainerNbt.Contents source;

    private LvcMergeContainer(String blockState, LvcContainerNbt nbt, LvcContainerNbt.Contents base,
                              LvcContainerNbt.Contents current, LvcContainerNbt.Contents source)
    {
        this.blockState = blockState;
        this.nbt = nbt;
        this.base = base;
        this.current = current;
        this.source = source;
    }

    /** Null unless all three sides have the same block with a container in it. */
    @Nullable
    static LvcMergeContainer of(LvcMergeBlockSides sides, LvcContainerNbt nbt) throws IOException
    {
        LvcMergeBlockPayload base = sides.base();
        LvcMergeBlockPayload current = sides.current();
        LvcMergeBlockPayload source = sides.source();

        if (base == null || current == null || source == null ||
                !base.blockState().equals(current.blockState()) || !source.blockState().equals(current.blockState()) ||
                base.blockEntityNbt() == null || current.blockEntityNbt() == null || source.blockEntityNbt() == null)
        {
            return null;
        }

        LvcContainerNbt.Contents baseContents = nbt.read(base.blockEntityNbt());
        LvcContainerNbt.Contents currentContents = nbt.read(current.blockEntityNbt());
        LvcContainerNbt.Contents sourceContents = nbt.read(source.blockEntityNbt());

        if (baseContents == null || currentContents == null || sourceContents == null ||
                baseContents.slots().isEmpty() && currentContents.slots().isEmpty() && sourceContents.slots().isEmpty() ||
                !Arrays.equals(baseContents.other().get(TYPE), currentContents.other().get(TYPE)) ||
                !Arrays.equals(sourceContents.other().get(TYPE), currentContents.other().get(TYPE)))
        {
            return null;
        }

        return new LvcMergeContainer(current.blockState(), nbt, baseContents, currentContents, sourceContents);
    }

    /** The slots both branches changed differently, {@link #OTHER_DATA} first if it is one of them. */
    public List<Integer> conflictingSlots()
    {
        SortedSet<Integer> slots = new TreeSet<>();

        for (int slot : allKeys(LvcContainerNbt.Contents::slots))
        {
            if (this.outcome(LvcContainerNbt.Contents::slots, slot) == Outcome.CONFLICT)
            {
                slots.add(slot);
            }
        }

        if (!this.conflictingData().isEmpty())
        {
            slots.add(OTHER_DATA);
        }

        return List.copyOf(slots);
    }

    public List<String> conflictingData()
    {
        return this.allKeys(LvcContainerNbt.Contents::other).stream()
                .filter(key -> this.outcome(LvcContainerNbt.Contents::other, key) == Outcome.CONFLICT).toList();
    }

    public LvcContainerNbt.Contents side(LvcBranchMergeConflictResolution side)
    {
        return LvcMergeDecisions.pick(side, this.base, this.current, this.source);
    }

    /** Keeps what only one branch changed and asks for the rest; an undecided slot stays at its base. */
    public LvcMergeBlockPayload merge(IntFunction<LvcBranchMergeConflictResolution> choices) throws IOException
    {
        TreeMap<Integer, byte[]> slots = new TreeMap<>();
        TreeMap<String, byte[]> other = new TreeMap<>();

        for (int slot : this.allKeys(LvcContainerNbt.Contents::slots))
        {
            this.mergeEntry(LvcContainerNbt.Contents::slots, slot, slot, choices, slots);
        }

        for (String key : this.allKeys(LvcContainerNbt.Contents::other))
        {
            this.mergeEntry(LvcContainerNbt.Contents::other, key, OTHER_DATA, choices, other);
        }

        return new LvcMergeBlockPayload(this.blockState, this.nbt.write(new LvcContainerNbt.Contents(slots, other)));
    }

    private <K> void mergeEntry(Part<K> part, K key, int slot, IntFunction<LvcBranchMergeConflictResolution> choices,
                                TreeMap<K, byte[]> merged)
    {
        LvcBranchMergeConflictResolution side = switch (this.outcome(part, key))
        {
            case SAME, ONLY_YOURS_CHANGED -> LvcBranchMergeConflictResolution.YOURS;
            case ONLY_INCOMING_CHANGED -> LvcBranchMergeConflictResolution.INCOMING;
            case CONFLICT -> choices.apply(slot);
        };
        byte[] value = part.of(this.side(side == null ? LvcBranchMergeConflictResolution.BASE : side)).get(key);

        if (value != null)
        {
            merged.put(key, value);
        }
    }

    private <K> Outcome outcome(Part<K> part, K key)
    {
        return Outcome.of(part.of(this.base).get(key), part.of(this.current).get(key), part.of(this.source).get(key), Arrays::equals);
    }

    private <K> SortedSet<K> allKeys(Part<K> part)
    {
        SortedSet<K> keys = new TreeSet<>(part.of(this.base).keySet());
        keys.addAll(part.of(this.current).keySet());
        keys.addAll(part.of(this.source).keySet());
        return keys;
    }

    private interface Part<K>
    {
        SortedMap<K, byte[]> of(LvcContainerNbt.Contents contents);
    }
}
