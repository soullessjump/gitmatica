package me.arnavpmr.lvc.litematica.gui;

import java.util.List;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Group;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Kind;
import me.arnavpmr.lvc.litematica.diff.LvcVerifierDiffGroups.Entry;
import me.arnavpmr.lvc.litematica.gui.widgets.LvcChangeEntry;

record LvcChangeCounts(int added, int removed, int changedStates, int changedBlocks, int changedInventories)
{
    static LvcChangeCounts of(List<Group<Entry>> groups)
    {
        return new LvcChangeCounts(
                count(groups, Kind.BLOCKS_ADDED),
                count(groups, Kind.BLOCKS_REMOVED),
                count(groups, Kind.BLOCKSTATE_CHANGED),
                count(groups, Kind.BLOCKS_CHANGED),
                count(groups, Kind.INVENTORIES_CHANGED)
        );
    }

    private static int count(List<Group<Entry>> groups, Kind kind)
    {
        int count = 0;

        for (Group<Entry> group : groups)
        {
            count += LvcChangeEntry.mismatchCount(group, kind);
        }

        return count;
    }
}
