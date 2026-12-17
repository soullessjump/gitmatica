package me.arnavpmr.lvc.mc.preview;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** One place to look at: a cube of {@link LvcSceneSnapshot#SIZE} blocks with the changes it shows. */
public record LvcPreviewStop(BlockPos min, List<BlockPos> changes)
{
    private static final int SIZE = LvcSceneSnapshot.SIZE;

    /** Covers every change once, starting with the ones nearest to the viewer. */
    public static List<LvcPreviewStop> cover(Collection<BlockPos> changes, BlockPos viewer)
    {
        Map<BlockPos, Set<BlockPos>> cells = new HashMap<>();

        for (BlockPos change : changes)
        {
            cells.computeIfAbsent(cell(change), ignored -> new HashSet<>()).add(change.immutable());
        }

        List<BlockPos> ordered = cells.values().stream().flatMap(Set::stream)
                .sorted(Comparator.<BlockPos>comparingDouble(viewer::distSqr).thenComparing(Comparator.naturalOrder())).toList();
        List<LvcPreviewStop> stops = new ArrayList<>();

        for (BlockPos seed : ordered)
        {
            if (cells.get(cell(seed)).contains(seed))
            {
                stops.add(around(seed, cells));
            }
        }

        return List.copyOf(stops);
    }

    private static LvcPreviewStop around(BlockPos seed, Map<BlockPos, Set<BlockPos>> cells)
    {
        BlockPos from = seed.offset(-SIZE / 2, -SIZE / 2, -SIZE / 2);
        BlockPos to = from.offset(SIZE - 1, SIZE - 1, SIZE - 1);
        List<BlockPos> shown = new ArrayList<>();

        for (BlockPos cell : BlockPos.betweenClosed(cell(from), cell(to)))
        {
            Set<BlockPos> candidates = cells.get(cell);

            if (candidates != null)
            {
                candidates.removeIf(pos -> isWithin(pos, from, to) && shown.add(pos));
            }
        }

        BlockPos low = shown.stream().reduce(BlockPos::min).orElse(seed);
        BlockPos high = shown.stream().reduce(BlockPos::max).orElse(seed);
        BlockPos min = new BlockPos(centered(low.getX(), high.getX()), centered(low.getY(), high.getY()),
                centered(low.getZ(), high.getZ()));
        return new LvcPreviewStop(min, List.copyOf(shown));
    }

    private static int centered(int low, int high)
    {
        return Math.floorDiv(low + high + 1, 2) - SIZE / 2;
    }

    private static BlockPos cell(BlockPos pos)
    {
        return new BlockPos(Math.floorDiv(pos.getX(), SIZE), Math.floorDiv(pos.getY(), SIZE), Math.floorDiv(pos.getZ(), SIZE));
    }

    private static boolean isWithin(BlockPos pos, BlockPos from, BlockPos to)
    {
        return pos.getX() >= from.getX() && pos.getX() <= to.getX() && pos.getY() >= from.getY() && pos.getY() <= to.getY() &&
                pos.getZ() >= from.getZ() && pos.getZ() <= to.getZ();
    }
}
