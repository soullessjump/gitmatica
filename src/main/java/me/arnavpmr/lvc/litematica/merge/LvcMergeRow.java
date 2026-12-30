package me.arnavpmr.lvc.litematica.merge;

import java.util.List;
import me.arnavpmr.lvc.core.git.LvcMergeAutoChange;
import me.arnavpmr.lvc.core.git.LvcMergeAutoEntities;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;

/** One line of the merge list; two rows are the same when their ids are, whatever was chosen since. */
public record LvcMergeRow(Type type, String id, int number, List<LvcMergeConflict> conflicts, List<LvcMergeAutoChange> automatic,
                          List<LvcMergeAutoEntities> automaticEntities)
{
    public enum Type
    {
        STRUCTURE(0, true),
        BLOCKS(0, true),
        ENTITIES(0, true),
        AUTOMATIC(0, true),
        GROUP(1, true),
        AUTOMATIC_GROUP(1, false),
        AUTOMATIC_ENTITIES(1, false),
        CONFLICT(1, false),
        GROUP_CONFLICT(2, false),
        CONTAINER(2, true),
        SLOT(3, false);

        private final int depth;
        private final boolean expandable;

        Type(int depth, boolean expandable)
        {
            this.depth = depth;
            this.expandable = expandable;
        }

        public int depth()
        {
            return this.depth;
        }

        public boolean expandable()
        {
            return this.expandable;
        }
    }

    @Override
    public boolean equals(Object other)
    {
        return other instanceof LvcMergeRow row && row.id.equals(this.id);
    }

    @Override
    public int hashCode()
    {
        return this.id.hashCode();
    }
}
