package me.arnavpmr.lvc.core.git;

import java.util.List;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.semantic.LvcSemanticScanResult;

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

    public static boolean nothingToSave(LvcSemanticScanResult scan, boolean uncommittedFiles)
    {
        return scan.clean() && !uncommittedFiles;
    }

    public static PushAvailability pushAvailability(@Nullable String remoteUrl, boolean remoteKnown,
                                                    @Nullable LvcGitRemoteOps.AheadBehind aheadBehind)
    {
        if (remoteUrl == null || remoteUrl.isBlank())
        {
            return PushAvailability.NO_REMOTE;
        }

        return remoteKnown && aheadBehind != null && aheadBehind.ahead() == 0
                ? PushAvailability.NOTHING_TO_PUSH
                : PushAvailability.AVAILABLE;
    }

    public enum PushAvailability
    {
        AVAILABLE,
        NO_REMOTE,
        NOTHING_TO_PUSH
    }
}
