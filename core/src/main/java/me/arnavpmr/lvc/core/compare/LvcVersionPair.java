package me.arnavpmr.lvc.core.compare;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;

public record LvcVersionPair(String beforeId, String afterId)
{
    public static LvcVersionPair of(Path repositoryDirectory, String firstId, String secondId) throws IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile());
             RevWalk walk = new RevWalk(git.getRepository()))
        {
            RevCommit first = LvcGitTreeReader.resolveCommit(git.getRepository(), walk, firstId);
            RevCommit second = LvcGitTreeReader.resolveCommit(git.getRepository(), walk, secondId);

            if (first.equals(second))
            {
                throw new IOException("Choose two different versions to compare");
            }

            boolean secondIsEarlier = walk.isMergedInto(second, first) ||
                    !walk.isMergedInto(first, second) && second.getCommitTime() < first.getCommitTime();
            return secondIsEarlier
                    ? new LvcVersionPair(second.getName(), first.getName())
                    : new LvcVersionPair(first.getName(), second.getName());
        }
    }

    public static Optional<LvcVersionPair> withPrevious(Path repositoryDirectory, String versionId) throws IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile());
             RevWalk walk = new RevWalk(git.getRepository()))
        {
            RevCommit version = LvcGitTreeReader.resolveCommit(git.getRepository(), walk, versionId);
            return version.getParentCount() == 0
                    ? Optional.empty()
                    : Optional.of(new LvcVersionPair(version.getParent(0).getName(), version.getName()));
        }
    }
}
