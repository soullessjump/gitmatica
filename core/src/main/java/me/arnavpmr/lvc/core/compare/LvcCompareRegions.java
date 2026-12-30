package me.arnavpmr.lvc.core.compare;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import me.arnavpmr.lvc.core.model.LvcManifest.Region;

public final class LvcCompareRegions
{
    private LvcCompareRegions()
    {
    }

    // The first version's sub-regions, plus the parts of the second version's that they do not cover.
    // Added parts never overlap, because the verifier would report a shared position twice.
    public static List<Region> union(List<Region> first, List<Region> second)
    {
        List<Region> result = new ArrayList<>(first);
        Set<String> names = new HashSet<>();
        first.forEach(region -> names.add(region.name()));

        for (Region region : second)
        {
            List<Region> parts = List.of(region);

            for (Region covered : List.copyOf(result))
            {
                List<Region> remaining = new ArrayList<>();
                parts.forEach(part -> remaining.addAll(subtract(part, covered)));
                parts = remaining;
            }

            for (Region part : parts)
            {
                result.add(new Region(uniqueName(region.name(), names), part.min(), part.size()));
            }
        }

        return List.copyOf(result);
    }

    private static List<Region> subtract(Region region, Region removed)
    {
        int[] min = new int[3];
        int[] max = new int[3];

        for (int axis = 0; axis < 3; axis++)
        {
            min[axis] = region.min().get(axis);
            max[axis] = min[axis] + region.size().get(axis);

            if (min[axis] >= removed.min().get(axis) + removed.size().get(axis) || max[axis] <= removed.min().get(axis))
            {
                return List.of(region);
            }
        }

        List<Region> parts = new ArrayList<>();

        for (int axis = 0; axis < 3; axis++)
        {
            int removedMin = removed.min().get(axis);
            int removedMax = removedMin + removed.size().get(axis);

            if (min[axis] < removedMin)
            {
                parts.add(slice(region.name(), min, max, axis, min[axis], removedMin));
                min[axis] = removedMin;
            }

            if (max[axis] > removedMax)
            {
                parts.add(slice(region.name(), min, max, axis, removedMax, max[axis]));
                max[axis] = removedMax;
            }
        }

        return parts;
    }

    private static Region slice(String name, int[] min, int[] max, int axis, int from, int to)
    {
        List<Integer> sliceMin = new ArrayList<>();
        List<Integer> sliceSize = new ArrayList<>();

        for (int i = 0; i < 3; i++)
        {
            int low = i == axis ? from : min[i];
            int high = i == axis ? to : max[i];
            sliceMin.add(low);
            sliceSize.add(high - low);
        }

        return new Region(name, sliceMin, sliceSize);
    }

    private static String uniqueName(String name, Set<String> names)
    {
        String candidate = name;

        for (int suffix = 2; !names.add(candidate); suffix++)
        {
            candidate = name + " (" + suffix + ")";
        }

        return candidate;
    }
}
