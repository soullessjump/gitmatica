package me.arnavpmr.lvc.core.git;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;

final class LvcMergeDecisions
{
    private final Function<LvcMergeConflict, LvcBranchMergeConflictResolution> choices;
    private final Map<LvcMergeConflict.Key, LvcMergeConflict> conflicts = new LinkedHashMap<>();
    private final Map<LvcMergeConflict.Key, LvcMergeConflict> unresolved = new LinkedHashMap<>();
    private final Map<String, List<LvcManifest.Region>> regions = new HashMap<>();
    private final List<LvcMergeAutoEntities> automaticEntities = new ArrayList<>();
    @Nullable private List<LvcMergeAutoChange> automatic;

    private LvcMergeDecisions(Function<LvcMergeConflict, LvcBranchMergeConflictResolution> choices)
    {
        this.choices = choices;
    }

    /** Also remembers what merges by itself; only wanted for showing it. */
    LvcMergeDecisions collectingAutomatic()
    {
        this.automatic = new ArrayList<>();
        return this;
    }

    void noteAutomatic(String siteId, LvcIntPosition position, LvcBranchMergeConflictResolution from)
    {
        if (this.automatic != null)
        {
            this.automatic.add(new LvcMergeAutoChange(siteId, position, from));
        }
    }

    void noteAutomatic(LvcMergeConflict.Entities sides, LvcBranchMergeConflictResolution from)
    {
        if (this.automatic != null)
        {
            this.automaticEntities.add(new LvcMergeAutoEntities(sides, from));
        }
    }

    void noteRegions(String siteId, List<LvcManifest.Region> regions)
    {
        this.regions.put(siteId, List.copyOf(regions));
    }

    List<LvcMergeAutoChange> automatic()
    {
        return this.automatic == null ? List.of() : List.copyOf(this.automatic);
    }

    List<LvcMergeAutoEntities> automaticEntities()
    {
        return List.copyOf(this.automaticEntities);
    }

    Map<String, List<LvcManifest.Region>> regions()
    {
        return Map.copyOf(this.regions);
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

        if (resolution == LvcBranchMergeConflictResolution.SLOTS &&
                !(conflict instanceof LvcMergeConflict.Block block && block.container() != null))
        {
            resolution = null;
        }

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
            case SLOTS -> throw new IllegalArgumentException("A container merged by slot takes no single side");
        };
    }
}
