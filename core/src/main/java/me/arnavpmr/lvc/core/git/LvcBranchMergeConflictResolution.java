package me.arnavpmr.lvc.core.git;

public enum LvcBranchMergeConflictResolution
{
    BASE,
    INCOMING,
    YOURS,
    /** Only for a container: every slot takes what changed, and slots changed on both sides are chosen one by one. */
    SLOTS
}
