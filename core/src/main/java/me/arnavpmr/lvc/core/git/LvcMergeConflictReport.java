package me.arnavpmr.lvc.core.git;

import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;

/**
 * {@code baseCommitId} is null when the branches need no three-way merge. {@code mergedRegions} has the sub-regions
 * of every site whose definitions are all decided.
 */
public record LvcMergeConflictReport(String targetBranch, String sourceBranch, @Nullable String baseCommitId,
                                     String currentCommitId, String sourceCommitId,
                                     List<LvcMergeConflict> conflicts, List<LvcMergeConflict> unresolved,
                                     List<LvcMergeAutoChange> automatic,
                                     List<LvcMergeAutoEntities> automaticEntities,
                                     Map<String, List<LvcManifest.Region>> mergedRegions)
{
    public LvcMergeConflictReport
    {
        conflicts = List.copyOf(conflicts);
        unresolved = List.copyOf(unresolved);
        automatic = List.copyOf(automatic);
        automaticEntities = List.copyOf(automaticEntities);
        mergedRegions = Map.copyOf(mergedRegions);
    }

    /** False where the merged project no longer tracks the position; true while that is still undecided. */
    public boolean mayTrack(String siteId, LvcIntPosition position)
    {
        List<LvcManifest.Region> regions = this.mergedRegions.get(siteId);
        return regions == null || regions.stream().anyMatch(region -> contains(region, position));
    }

    private static boolean contains(LvcManifest.Region region, LvcIntPosition position)
    {
        LvcIntPosition min = LvcIntPosition.fromList(region.min());
        LvcIntPosition size = LvcIntPosition.fromList(region.size());
        return position.x() >= min.x() && position.x() < (long) min.x() + size.x() &&
                position.y() >= min.y() && position.y() < (long) min.y() + size.y() &&
                position.z() >= min.z() && position.z() < (long) min.z() + size.z();
    }

    /** False while an open structural conflict may still hide or add block and entity conflicts. */
    public boolean complete()
    {
        return this.unresolved.stream().noneMatch(LvcMergeConflict::structural);
    }
}
