package me.arnavpmr.lvc.core.git;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LvcCommitGraph
{
    private final Map<String, Row> rows;
    private final int laneCount;

    private LvcCommitGraph(Map<String, Row> rows, int laneCount)
    {
        this.rows = rows;
        this.laneCount = laneCount;
    }

    public static LvcCommitGraph empty()
    {
        return new LvcCommitGraph(Map.of(), 0);
    }

    // Commits must be ordered children before parents, as LvcGitHistoryOps.listGraph returns them.
    public static LvcCommitGraph layout(List<LvcCommitInfo> commits)
    {
        Map<String, Row> rows = new HashMap<>();
        List<String> lanes = new ArrayList<>();
        int laneCount = 0;

        for (LvcCommitInfo commit : commits)
        {
            String id = commit.id();
            int lane = lanes.indexOf(id);

            if (lane < 0)
            {
                lane = freeLane(lanes);
            }

            List<Edge> top = new ArrayList<>();

            for (int i = 0; i < lanes.size(); i++)
            {
                String expected = lanes.get(i);

                if (id.equals(expected))
                {
                    top.add(new Edge(i, lane));
                    lanes.set(i, null);
                }
                else if (expected != null)
                {
                    top.add(new Edge(i, i));
                }
            }

            List<String> parents = commit.parentIds();
            List<Edge> bottom = new ArrayList<>();
            List<Integer> passThrough = new ArrayList<>();

            for (int i = 0; i < lanes.size(); i++)
            {
                if (lanes.get(i) != null)
                {
                    passThrough.add(i);
                }
            }

            if (!parents.isEmpty())
            {
                lanes.set(lane, parents.getFirst());
                bottom.add(new Edge(lane, lane));
            }

            for (int p = 1; p < parents.size(); p++)
            {
                String parent = parents.get(p);
                int parentLane = lanes.indexOf(parent);

                if (parentLane < 0)
                {
                    parentLane = freeLane(lanes);
                    lanes.set(parentLane, parent);
                }

                bottom.add(new Edge(lane, parentLane));
            }

            for (int i : passThrough)
            {
                bottom.add(new Edge(i, i));
            }

            while (!lanes.isEmpty() && lanes.getLast() == null)
            {
                lanes.removeLast();
            }

            laneCount = Math.max(laneCount, Math.max(lane, maxLane(top, bottom)) + 1);
            rows.put(id, new Row(lane, List.copyOf(top), List.copyOf(bottom)));
        }

        return new LvcCommitGraph(Map.copyOf(rows), laneCount);
    }

    private static int freeLane(List<String> lanes)
    {
        int free = lanes.indexOf(null);

        if (free >= 0)
        {
            return free;
        }

        lanes.add(null);
        return lanes.size() - 1;
    }

    private static int maxLane(List<Edge> top, List<Edge> bottom)
    {
        int max = -1;

        for (Edge edge : top)
        {
            max = Math.max(max, Math.max(edge.from(), edge.to()));
        }

        for (Edge edge : bottom)
        {
            max = Math.max(max, Math.max(edge.from(), edge.to()));
        }

        return max;
    }

    public Row row(String commitId)
    {
        return this.rows.getOrDefault(commitId, new Row(0, List.of(), List.of()));
    }

    public int laneCount()
    {
        return this.laneCount;
    }

    public record Row(int lane, List<Edge> top, List<Edge> bottom)
    {
    }

    // A line in one half of a row: from a lane at the half's upper edge to a lane at its lower edge.
    public record Edge(int from, int to)
    {
    }
}
