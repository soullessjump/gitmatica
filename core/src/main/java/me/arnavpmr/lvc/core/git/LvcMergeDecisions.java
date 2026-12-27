package me.arnavpmr.lvc.core.git;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;

final class LvcMergeDecisions
{
    private final Function<LvcMergeConflict, LvcBranchMergeConflictResolution> choices;
    private final Map<LvcMergeConflict.Key, LvcMergeConflict> conflicts = new LinkedHashMap<>();
    private final Map<LvcMergeConflict.Key, LvcMergeConflict> unresolved = new LinkedHashMap<>();

    private LvcMergeDecisions(Function<LvcMergeConflict, LvcBranchMergeConflictResolution> choices)
    {
        this.choices = choices;
    }

    static LvcMergeDecisions same(@Nullable LvcBranchMergeConflictResolution resolution)
    {
        return new LvcMergeDecisions(conflict -> resolution);
    }

    static LvcMergeDecisions each(Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices)
    {
        Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> copy = Map.copyOf(choices);
        return new LvcMergeDecisions(conflict -> copy.get(conflict.key()));
    }

    @Nullable
    LvcBranchMergeConflictResolution choose(LvcMergeConflict conflict)
    {
        LvcMergeConflict.Key key = conflict.key();
        LvcBranchMergeConflictResolution resolution = this.choices.apply(conflict);
        this.conflicts.putIfAbsent(key, conflict);

        if (resolution == null)
        {
            this.unresolved.putIfAbsent(key, conflict);
        }

        return resolution;
    }

    List<LvcMergeConflict> conflicts()
    {
        return List.copyOf(this.conflicts.values());
    }

    List<LvcMergeConflict> unresolved()
    {
        return List.copyOf(this.unresolved.values());
    }

    @Nullable
    static <T> T pick(LvcBranchMergeConflictResolution resolution, @Nullable T base,
                      @Nullable T current, @Nullable T source)
    {
        return switch (resolution)
        {
            case BASE -> base;
            case INCOMING -> source;
            case YOURS -> current;
        };
    }
}
