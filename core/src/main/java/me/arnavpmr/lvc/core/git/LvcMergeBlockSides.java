package me.arnavpmr.lvc.core.git;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.BiPredicate;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.storage.LvcChunkCodec;

/** One block position on the three sides of a merge. A null side does not track the position. */
public record LvcMergeBlockSides(@Nullable LvcMergeBlockPayload base, @Nullable LvcMergeBlockPayload current,
                                 @Nullable LvcMergeBlockPayload source)
{
    public enum Outcome
    {
        SAME,
        ONLY_YOURS_CHANGED,
        ONLY_INCOMING_CHANGED,
        CONFLICT;

        static <T> Outcome of(@Nullable T base, @Nullable T current, @Nullable T source, BiPredicate<T, T> same)
        {
            if (same.test(current, source))
            {
                return SAME;
            }

            if (same.test(current, base))
            {
                return ONLY_INCOMING_CHANGED;
            }

            return same.test(source, base) ? ONLY_YOURS_CHANGED : CONFLICT;
        }
    }

    public Outcome outcome()
    {
        return Outcome.of(this.base, this.current, this.source, LvcMergeBlockSides::trackedPayloadEquals);
    }

    /** What the merge puts here; an undecided conflict stays at its base. */
    @Nullable
    public LvcMergeBlockPayload merged(Outcome outcome, @Nullable LvcBranchMergeConflictResolution resolution)
    {
        return switch (outcome)
        {
            case SAME -> this.equivalentPayload();
            case ONLY_YOURS_CHANGED -> this.current;
            case ONLY_INCOMING_CHANGED -> this.source;
            case CONFLICT -> resolution == null ? this.base : this.side(resolution);
        };
    }

    @Nullable
    public LvcMergeBlockPayload side(LvcBranchMergeConflictResolution side)
    {
        return LvcMergeDecisions.pick(side, this.base, this.current, this.source);
    }

    @Nullable
    private LvcMergeBlockPayload equivalentPayload()
    {
        if (this.current == null || this.source == null || fullPayloadEquals(this.current, this.source))
        {
            return this.current;
        }

        return this.base != null && fullPayloadEquals(this.current, this.base) ? this.source : this.current;
    }

    private static boolean trackedPayloadEquals(@Nullable LvcMergeBlockPayload left, @Nullable LvcMergeBlockPayload right)
    {
        if (left == null || right == null)
        {
            return left == right;
        }

        return Objects.equals(LvcChunkCodec.canonicalTrackedBlockState(left.blockState()),
                LvcChunkCodec.canonicalTrackedBlockState(right.blockState())) &&
                Arrays.equals(left.blockEntityNbt(), right.blockEntityNbt());
    }

    private static boolean fullPayloadEquals(LvcMergeBlockPayload left, LvcMergeBlockPayload right)
    {
        return Objects.equals(left.blockState(), right.blockState()) &&
                Arrays.equals(left.blockEntityNbt(), right.blockEntityNbt());
    }
}
