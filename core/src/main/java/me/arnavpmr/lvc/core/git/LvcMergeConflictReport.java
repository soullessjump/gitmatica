package me.arnavpmr.lvc.core.git;

import java.util.List;
import javax.annotation.Nullable;

/** {@code baseCommitId} is null when the branches need no three-way merge. */
public record LvcMergeConflictReport(String targetBranch, String sourceBranch, @Nullable String baseCommitId,
                                     String currentCommitId, String sourceCommitId,
                                     List<LvcMergeConflict> conflicts, List<LvcMergeConflict> unresolved)
{
    public LvcMergeConflictReport
    {
        conflicts = List.copyOf(conflicts);
        unresolved = List.copyOf(unresolved);
    }

    /** False while an open structural conflict may still hide or add block and entity conflicts. */
    public boolean complete()
    {
        return this.unresolved.stream().noneMatch(LvcMergeConflict::structural);
    }
}
