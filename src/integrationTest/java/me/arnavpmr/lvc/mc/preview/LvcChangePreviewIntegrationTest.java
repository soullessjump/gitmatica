package me.arnavpmr.lvc.mc.preview;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;

public final class LvcChangePreviewIntegrationTest
{
    private static final BlockPos ORIGIN = BlockPos.ZERO;

    private LvcChangePreviewIntegrationTest()
    {
    }

    public static void runAll()
    {
        run("change preview centers on a single change", LvcChangePreviewIntegrationTest::centersSingleChange);
        run("change preview shows every change once and fits each place", LvcChangePreviewIntegrationTest::coversEveryChangeOnce);
        run("change preview starts with the place nearest to the player", LvcChangePreviewIntegrationTest::startsNearest);
        run("change preview outlines neighbors of one color together", LvcChangePreviewIntegrationTest::mergesOutlines);
        run("change preview keeps highlights at its border inside", LvcChangePreviewIntegrationTest::highlightsAtBorder);
    }

    private static void centersSingleChange()
    {
        BlockPos change = new BlockPos(-3, 70, 21);
        List<LvcPreviewStop> stops = LvcPreviewStop.cover(List.of(change), ORIGIN);
        assertEquals(1, stops.size(), "one change needs one place");
        assertEquals(new BlockPos(8, 8, 8), change.subtract(stops.get(0).min()), "the change should be in the middle");
    }

    private static void coversEveryChangeOnce()
    {
        Set<BlockPos> changes = new HashSet<>();

        for (int x = -40; x < 40; x++)
        {
            changes.add(new BlockPos(x, x / 3, -x));
            changes.add(new BlockPos(x * 7, 0, 5));
        }

        List<BlockPos> shown = new ArrayList<>();

        for (LvcPreviewStop stop : LvcPreviewStop.cover(changes, ORIGIN))
        {
            for (BlockPos change : stop.changes())
            {
                BlockPos local = change.subtract(stop.min());
                int size = LvcSceneSnapshot.SIZE;
                assertEquals(true, local.getX() >= 0 && local.getY() >= 0 && local.getZ() >= 0 &&
                        local.getX() < size && local.getY() < size && local.getZ() < size, "change outside its place: " + local);
                shown.add(change);
            }
        }

        assertEquals(changes.size(), shown.size(), "no change should be shown twice");
        assertEquals(changes, new HashSet<>(shown), "every change should be shown");
    }

    private static void startsNearest()
    {
        BlockPos near = new BlockPos(100, 64, 100);
        BlockPos far = new BlockPos(0, 64, 0);
        List<LvcPreviewStop> stops = LvcPreviewStop.cover(List.of(far, near), new BlockPos(90, 64, 90));
        assertEquals(List.of(List.of(near), List.of(far)), stops.stream().map(LvcPreviewStop::changes).toList(),
                "places should be ordered by distance");
    }

    private static void mergesOutlines()
    {
        BlockPos first = new BlockPos(4, 4, 4);
        LvcPreviewHighlights single = new LvcPreviewHighlights(ORIGIN, Map.of(first, 1));
        assertEquals(6, single.faces().size(), "faces of one block");
        assertEquals(12, single.edges().size(), "edges of one block");

        LvcPreviewHighlights pair = new LvcPreviewHighlights(ORIGIN, Map.of(first, 1, first.east(), 1));
        assertEquals(10, pair.faces().size(), "faces of two joined blocks");
        assertEquals(12, pair.edges().size(), "two joined blocks share one outline");

        LvcPreviewHighlights mixed = new LvcPreviewHighlights(ORIGIN, Map.of(first, 1, first.east(), 2));
        assertEquals(24, mixed.edges().size(), "different colors keep their own outlines");
    }

    private static void highlightsAtBorder()
    {
        BlockPos corner = new BlockPos(15, 15, 15);
        LvcPreviewHighlights highlights = new LvcPreviewHighlights(ORIGIN, Map.of(corner, 1, corner.east(), 1));
        assertEquals(6, highlights.faces().size(), "a change outside the place should be left out");
        assertEquals(12, highlights.edges().size(), "the border block should have a full outline");
    }

    private static void run(String name, Runnable test)
    {
        test.run();
        System.out.println("[integration] PASS " + name);
    }

    private static void assertEquals(Object expected, Object actual, String message)
    {
        if (!expected.equals(actual))
        {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }
}
