package me.arnavpmr.lvc.core.git;

import java.util.List;
import javax.annotation.Nullable;

public final class LvcVersionRules
{
    private LvcVersionRules()
    {
    }

    public static boolean canDeleteLatest(List<LvcCommitInfo> history, boolean detachedHead, @Nullable LvcCommitInfo commit)
    {
        return commit != null
                && !detachedHead
                && history.size() > 1
                && history.get(0).id().equals(commit.id());
    }
}
