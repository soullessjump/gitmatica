package me.arnavpmr.lvc.litematica.diff;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

public final class LvcSpatialDiffGroups
{
    private static final int CELL_SIZE = 4;
    private static final Comparator<BlockPos> POSITION_ORDER = Comparator
            .comparingInt((BlockPos position) -> position.getX())
            .thenComparingInt(position -> position.getY())
            .thenComparingInt(position -> position.getZ());

    private LvcSpatialDiffGroups()
    {
    }

    public static <T> List<Group<T>> build(List<PositionedChange<T>> changes)
    {
        Map<BlockPos, List<PositionedChange<T>>> changesByPosition = new HashMap<>();

        for (PositionedChange<T> change : changes)
        {
            changesByPosition.computeIfAbsent(change.position(), ignored -> new ArrayList<>()).add(change);
        }

        List<Group<T>> groups = new ArrayList<>();

        for (List<BlockPos> positions : nearbyComponents(changesByPosition.keySet()))
        {
            EnumMap<Kind, List<T>> entries = emptyEntries();

            for (BlockPos position : positions)
            {
                for (PositionedChange<T> change : changesByPosition.getOrDefault(position, List.of()))
                {
                    entries.get(change.kind()).add(change.value());
                }
            }

            groups.add(new Group<>(positions.get(0), entries));
        }

        return List.copyOf(groups);
    }

    public static List<List<BlockPos>> nearbyComponents(Set<BlockPos> positions)
    {
        List<BlockPos> orderedPositions = new ArrayList<>(positions);
        orderedPositions.sort(POSITION_ORDER);
        Map<BlockPos, List<BlockPos>> unvisitedCells = new HashMap<>();

        for (BlockPos position : orderedPositions)
        {
            unvisitedCells.computeIfAbsent(cell(position), ignored -> new ArrayList<>()).add(position);
        }

        List<List<BlockPos>> components = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();

        for (BlockPos seed : orderedPositions)
        {
            BlockPos seedCell = cell(seed);

            if (!unvisitedCells.containsKey(seedCell))
            {
                continue;
            }

            List<BlockPos> component = new ArrayList<>(unvisitedCells.remove(seedCell));
            queue.add(seedCell);

            while (!queue.isEmpty())
            {
                BlockPos cell = queue.removeFirst();

                for (BlockPos neighbor : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 1, 1)))
                {
                    List<BlockPos> nearby = unvisitedCells.remove(neighbor);

                    if (nearby != null)
                    {
                        component.addAll(nearby);
                        queue.addLast(neighbor.immutable());
                    }
                }
            }

            component.sort(POSITION_ORDER);
            components.add(List.copyOf(component));
        }

        return List.copyOf(components);
    }

    private static BlockPos cell(BlockPos position)
    {
        return new BlockPos(
                Math.floorDiv(position.getX(), CELL_SIZE),
                Math.floorDiv(position.getY(), CELL_SIZE),
                Math.floorDiv(position.getZ(), CELL_SIZE));
    }

    private static <T> EnumMap<Kind, List<T>> emptyEntries()
    {
        EnumMap<Kind, List<T>> entries = new EnumMap<>(Kind.class);

        for (Kind kind : Kind.values())
        {
            entries.put(kind, new ArrayList<>());
        }

        return entries;
    }

    public enum Kind
    {
        INVENTORIES_CHANGED,
        BLOCKS_ADDED,
        BLOCKS_REMOVED,
        BLOCKS_CHANGED,
        BLOCKSTATE_CHANGED
    }

    public record PositionedChange<T>(BlockPos position, Kind kind, T value)
    {
        public PositionedChange
        {
            position = position.immutable();
        }
    }

    public record Group<T>(BlockPos anchor, Map<Kind, List<T>> entries)
    {
        public Group
        {
            anchor = anchor.immutable();
            EnumMap<Kind, List<T>> copy = new EnumMap<>(Kind.class);

            for (Kind kind : Kind.values())
            {
                copy.put(kind, List.copyOf(entries.getOrDefault(kind, List.of())));
            }

            entries = Map.copyOf(copy);
        }

        public List<T> entries(Kind kind)
        {
            return this.entries.getOrDefault(kind, List.of());
        }

        public List<T> allEntries()
        {
            return this.allEntries(kind -> true);
        }

        public List<T> allEntries(Predicate<Kind> kindFilter)
        {
            List<T> result = new ArrayList<>();

            for (Kind kind : Kind.values())
            {
                if (kindFilter.test(kind))
                {
                    result.addAll(this.entries(kind));
                }
            }

            return result;
        }
    }
}
