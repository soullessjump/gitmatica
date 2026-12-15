package me.arnavpmr.lvc.core.git;

import java.util.List;

public record LvcCommitInfo(String id, String shortId, String message, String description, String author, String time,
                            int subRegionCount, String changes, List<String> parentIds, List<String> refs)
{
    public LvcCommitInfo
    {
        parentIds = List.copyOf(parentIds);
        refs = List.copyOf(refs);
    }
}
