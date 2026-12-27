package me.arnavpmr.lvc.core.git;

/** Entities only one side changed, so the merge takes them without asking. */
public record LvcMergeAutoEntities(LvcMergeConflict.Entities sides, LvcBranchMergeConflictResolution from)
{
}
