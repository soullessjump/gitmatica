package me.arnavpmr.lvc.litematica.gui;

import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Kind;

enum LvcChangeFilter
{
    ALL,
    ADDED,
    CHANGED,
    REMOVED,
    INVENTORY;

    boolean includes(Kind kind)
    {
        return switch (this)
        {
            case ALL -> true;
            case ADDED -> kind == Kind.BLOCKS_ADDED;
            case CHANGED -> kind == Kind.BLOCKS_CHANGED || kind == Kind.BLOCKSTATE_CHANGED;
            case REMOVED -> kind == Kind.BLOCKS_REMOVED;
            case INVENTORY -> kind == Kind.INVENTORIES_CHANGED;
        };
    }
}
