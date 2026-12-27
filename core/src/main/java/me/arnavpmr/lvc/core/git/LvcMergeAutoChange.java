package me.arnavpmr.lvc.core.git;

import me.arnavpmr.lvc.core.model.LvcIntPosition;

/** A block only one side changed, so the merge takes it without asking. */
public record LvcMergeAutoChange(String siteId, LvcIntPosition position, LvcBranchMergeConflictResolution from)
{
}
