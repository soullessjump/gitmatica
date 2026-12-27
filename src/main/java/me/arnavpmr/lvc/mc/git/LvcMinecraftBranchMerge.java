package me.arnavpmr.lvc.mc.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcBranchMergeOps;
import me.arnavpmr.lvc.core.git.LvcBranchMergeResult;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.core.git.LvcMergeConflictReport;
import me.arnavpmr.lvc.core.git.LvcMergeNbtReaders;
import me.arnavpmr.lvc.mc.nbt.LvcMinecraftContainerNbt;
import me.arnavpmr.lvc.mc.nbt.LvcMinecraftEntityPositionReader;
import me.arnavpmr.lvc.mc.nbt.LvcMinecraftTrackedInventoryReader;
import org.eclipse.jgit.api.errors.GitAPIException;

public final class LvcMinecraftBranchMerge
{
    public static final LvcMergeNbtReaders NBT_READERS = new LvcMergeNbtReaders(
            LvcMinecraftEntityPositionReader.INSTANCE, LvcMinecraftTrackedInventoryReader.INSTANCE,
            LvcMinecraftContainerNbt.INSTANCE);

    private LvcMinecraftBranchMerge()
    {
    }

    public static LvcBranchMergeResult mergeBranch(Path repositoryDirectory, String sourceBranch,
                                                   LvcPlayerIdentity player) throws IOException, GitAPIException
    {
        return mergeBranch(repositoryDirectory, sourceBranch, player, null);
    }

    public static LvcBranchMergeResult mergeBranch(Path repositoryDirectory, String sourceBranch,
                                                   LvcPlayerIdentity player,
                                                   @Nullable LvcBranchMergeConflictResolution conflictResolution)
            throws IOException, GitAPIException
    {
        return LvcBranchMergeOps.mergeBranch(repositoryDirectory, sourceBranch, player, conflictResolution, NBT_READERS);
    }

    public static LvcMergeConflictReport findConflicts(
            Path repositoryDirectory, String sourceBranch,
            Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices) throws IOException
    {
        return LvcBranchMergeOps.findConflicts(repositoryDirectory, sourceBranch, choices, NBT_READERS);
    }

    public static LvcMergeConflictReport compare(
            Path repositoryDirectory, String sourceBranch,
            Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices) throws IOException
    {
        return LvcBranchMergeOps.compare(repositoryDirectory, sourceBranch, choices, NBT_READERS);
    }

    public static LvcBranchMergeResult mergeBranch(
            Path repositoryDirectory, LvcMergeConflictReport report, LvcPlayerIdentity player,
            Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices) throws IOException, GitAPIException
    {
        return LvcBranchMergeOps.mergeBranch(repositoryDirectory, report, player, choices, NBT_READERS);
    }
}
