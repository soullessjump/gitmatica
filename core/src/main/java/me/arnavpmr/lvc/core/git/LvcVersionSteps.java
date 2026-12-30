package me.arnavpmr.lvc.core.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;

/** Finds the version or branch next to the loaded one. */
public final class LvcVersionSteps
{
    private LvcVersionSteps()
    {
    }

    /**
     * The neighbour on the current branch's own line; versions that only came in through a merge are skipped.
     * With an older version loaded, the current branch is the one it was loaded from.
     */
    public static Optional<LvcCommitInfo> neighbor(Path repositoryDirectory, boolean older) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");

        try (Git git = LvcGitBranchOps.openGit(repositoryDirectory);
             RevWalk walk = new RevWalk(git.getRepository()))
        {
            Repository repository = git.getRepository();
            ObjectId head = LvcGitBranchOps.resolveHeadCommitId(repository);
            List<RevCommit> line = branchLine(repository, walk);

            if (head == null || line.isEmpty())
            {
                return Optional.empty();
            }

            RevCommit loaded = walk.parseCommit(head);
            int index = line.indexOf(loaded);
            RevCommit target = null;

            if (index >= 0)
            {
                int neighbor = older ? index + 1 : index - 1;
                target = neighbor >= 0 && neighbor < line.size() ? line.get(neighbor) : null;
            }
            else
            {
                for (RevCommit candidate : older ? line : line.reversed())
                {
                    if (older ? walk.isMergedInto(candidate, loaded) : walk.isMergedInto(loaded, candidate))
                    {
                        target = candidate;
                        break;
                    }
                }
            }

            return target == null ? Optional.empty() :
                    Optional.of(LvcGitHistoryOps.commitInfo(repository, target, List.of()));
        }
    }

    public static Loaded loaded(Path repositoryDirectory) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");

        try (Git git = LvcGitBranchOps.openGit(repositoryDirectory);
             RevWalk walk = new RevWalk(git.getRepository()))
        {
            Repository repository = git.getRepository();
            ObjectId head = LvcGitBranchOps.resolveHeadCommitId(repository);

            if (head == null)
            {
                throw new IOException("The project has no loaded version");
            }

            RevCommit commit = walk.parseCommit(head);
            String branch = LvcGitBranchMetadata.historyBranchRef(repository);
            ObjectId tip = repository.resolve(branch);
            boolean onBranch = branch.startsWith(Constants.R_HEADS) && tip != null &&
                    walk.isMergedInto(commit, walk.parseCommit(tip));
            return new Loaded(onBranch ? branch.substring(Constants.R_HEADS.length()) : null,
                    LvcGitHistoryOps.commitInfo(repository, walk.parseCommit(head), List.of()));
        }
    }

    public static Optional<String> neighborBranch(List<String> branches, String current, boolean previous)
    {
        if (branches.stream().allMatch(current::equals))
        {
            return Optional.empty();
        }

        int index = branches.indexOf(current);

        if (index < 0)
        {
            return Optional.of(previous ? branches.getLast() : branches.getFirst());
        }

        return Optional.of(branches.get(Math.floorMod(index + (previous ? -1 : 1), branches.size())));
    }

    // Newest first, ending where the history list of the branch ends.
    private static List<RevCommit> branchLine(Repository repository, RevWalk walk) throws IOException
    {
        String branch = LvcGitBranchMetadata.historyBranchRef(repository);
        ObjectId tip = repository.resolve(branch);
        List<RevCommit> line = new ArrayList<>();

        if (tip == null)
        {
            return line;
        }

        ObjectId floor = LvcGitHistoryOps.branchHistoryFloor(repository, branch, tip);
        RevCommit commit = walk.parseCommit(tip);

        while (true)
        {
            line.add(commit);

            if (commit.equals(floor) || commit.getParentCount() == 0)
            {
                return line;
            }

            commit = walk.parseCommit(commit.getParent(0));
        }
    }

    /** @param branch null when the loaded version is not part of the current branch */
    public record Loaded(@Nullable String branch, LvcCommitInfo version)
    {
    }
}
