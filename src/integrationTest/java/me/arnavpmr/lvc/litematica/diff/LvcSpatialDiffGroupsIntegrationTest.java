package me.arnavpmr.lvc.litematica.diff;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Group;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Kind;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.PositionedChange;

public final class LvcSpatialDiffGroupsIntegrationTest
{
    private LvcSpatialDiffGroupsIntegrationTest()
    {
    }

    public static void runAll()
    {
        run("diff groups keep every kind of adjacent change together", LvcSpatialDiffGroupsIntegrationTest::adjacentChangesShareGroup);
        run("diff groups join changes up to four blocks apart", LvcSpatialDiffGroupsIntegrationTest::nearbyChangesShareGroup);
        run("diff groups keep distant changes apart and deterministically ordered", LvcSpatialDiffGroupsIntegrationTest::distantChangesStayApart);
        run("diff group entry projection follows subgroup filters without losing entries", LvcSpatialDiffGroupsIntegrationTest::filteredEntryProjection);
    }

    private static void adjacentChangesShareGroup()
    {
        BlockPos center = new BlockPos(0, 0, 0);
        List<BlockPos> positions = List.of(center, center.east(), center.west(), center.above(), center.below(),
                center.north(), center.south());
        List<PositionedChange<String>> changes = new ArrayList<>();

        for (BlockPos position : positions)
        {
            changes.add(new PositionedChange<>(position, Kind.BLOCKS_ADDED, position.toShortString()));
        }

        changes.add(new PositionedChange<>(center, Kind.INVENTORIES_CHANGED, "inventory"));

        List<Group<String>> groups = LvcSpatialDiffGroups.build(changes);
        assertEquals(1, groups.size(), "face-adjacent changes should form one group");
        assertEquals(positions.size(), groups.get(0).entries(Kind.BLOCKS_ADDED).size(),
                "group should contain every face-adjacent payload");
        assertEquals(List.of("inventory"), groups.get(0).entries(Kind.INVENTORIES_CHANGED),
                "different change payloads at one position should share the spatial group");
        assertEquals(List.of(), groups.get(0).entries(Kind.BLOCKS_REMOVED),
                "categories without changes should remain available and empty");
    }

    private static void nearbyChangesShareGroup()
    {
        assertGroupCount(1, "diagonal changes", new BlockPos(2, 2, 2), new BlockPos(3, 3, 3));
        assertGroupCount(1, "changes four blocks apart on every axis", new BlockPos(3, 3, 3), new BlockPos(7, 7, 7));
        assertGroupCount(1, "changes across a chunk section border", new BlockPos(15, 15, 15), new BlockPos(17, 16, 16));
        assertGroupCount(1, "changes across the origin", new BlockPos(-2, -2, -2), new BlockPos(2, 2, 2));
        assertGroupCount(1, "changes linked by another one", new BlockPos(0, 0, 0), new BlockPos(4, 0, 0),
                new BlockPos(8, 0, 0));
    }

    private static void distantChangesStayApart()
    {
        for (int x = -4; x < 4; x++)
        {
            assertGroupCount(2, "changes eight blocks apart from x=" + x, new BlockPos(x, 0, 0), new BlockPos(x + 8, 0, 0));
        }

        List<Group<String>> groups = LvcSpatialDiffGroups.build(List.of(
                change(new BlockPos(30, 0, 1)),
                change(new BlockPos(30, 0, 0)),
                change(new BlockPos(3, 0, 0)),
                change(new BlockPos(2, 9, 0)),
                change(new BlockPos(2, 0, 3))));
        assertEquals(List.of(new BlockPos(2, 0, 3), new BlockPos(2, 9, 0), new BlockPos(30, 0, 0)),
                groups.stream().map(Group::anchor).toList(), "groups should sort by their lowest coordinate");
        assertEquals(2, groups.get(2).entries(Kind.BLOCKS_CHANGED).size(), "nearby payloads should stay together");
    }

    private static void assertGroupCount(int expected, String message, BlockPos... positions)
    {
        assertEquals(expected, LvcSpatialDiffGroups.build(
                Arrays.stream(positions).map(LvcSpatialDiffGroupsIntegrationTest::change).toList()).size(), message);
    }

    private static PositionedChange<String> change(BlockPos position)
    {
        return new PositionedChange<>(position, Kind.BLOCKS_CHANGED, position.toShortString());
    }

    private static void filteredEntryProjection()
    {
        BlockPos pos = BlockPos.ZERO;
        Group<String> group = LvcSpatialDiffGroups.build(List.of(
                new PositionedChange<>(pos, Kind.INVENTORIES_CHANGED, "inventory"),
                new PositionedChange<>(pos, Kind.BLOCKS_ADDED, "added"),
                new PositionedChange<>(pos, Kind.BLOCKS_REMOVED, "removed"),
                new PositionedChange<>(pos, Kind.BLOCKS_CHANGED, "changed block"),
                new PositionedChange<>(pos, Kind.BLOCKSTATE_CHANGED, "changed state")
        )).getFirst();

        assertEquals(List.of("added"), group.allEntries(kind -> kind == Kind.BLOCKS_ADDED),
                "added filter should project only added entries");
        assertEquals(List.of("changed block", "changed state"),
                group.allEntries(kind -> kind == Kind.BLOCKS_CHANGED || kind == Kind.BLOCKSTATE_CHANGED),
                "changed filter should project both changed subgroups");
        assertEquals(List.of("inventory", "added", "removed", "changed block", "changed state"), group.allEntries(),
                "unfiltered projection should still contain every subgroup");
    }

    private static void run(String name, Runnable test)
    {
        try
        {
            test.run();
            System.out.println("[PASS] " + name);
        }
        catch (Throwable throwable)
        {
            System.err.println("[FAIL] " + name);
            throw throwable;
        }
    }

    private static void assertEquals(Object expected, Object actual, String message)
    {
        if (expected.equals(actual) == false)
        {
            throw new AssertionError(message + " expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
