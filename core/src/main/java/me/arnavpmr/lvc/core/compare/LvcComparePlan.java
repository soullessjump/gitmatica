package me.arnavpmr.lvc.core.compare;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

public record LvcComparePlan(Path repositoryDirectory, Side before, @Nullable Side after)
{
    public static LvcComparePlan versions(Path repositoryDirectory, LvcVersionPair pair) throws IOException
    {
        return read(repositoryDirectory, pair.beforeId(), pair.afterId(), true);
    }

    public static LvcComparePlan withWorld(Path repositoryDirectory, String versionId) throws IOException
    {
        return read(repositoryDirectory, versionId, Constants.HEAD, false);
    }

    private static LvcComparePlan read(Path repositoryDirectory, String beforeId, String afterId, boolean keepAfter)
            throws IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile());
             RevWalk walk = new RevWalk(git.getRepository()))
        {
            RevCommit before = LvcGitTreeReader.resolveCommit(git.getRepository(), walk, beforeId);
            RevCommit after = LvcGitTreeReader.resolveCommit(git.getRepository(), walk, afterId);
            LvcManifest beforeManifest = LvcSemanticRepository.readCommitManifest(git.getRepository(), before);
            LvcManifest afterManifest = LvcSemanticRepository.readCommitManifest(git.getRepository(), after);
            LvcManifest.Site beforeSite = beforeManifest.site(LvcSemanticRepository.defaultSiteId(beforeManifest));
            LvcManifest.Site afterSite = afterManifest.site(LvcSemanticRepository.defaultSiteId(afterManifest));
            List<LvcManifest.Region> regions = LvcCompareRegions.union(beforeSite.regions(), afterSite.regions());

            if (regions.isEmpty())
            {
                throw new IOException("The versions have no sub-regions to compare");
            }

            return new LvcComparePlan(repositoryDirectory, side(before, beforeManifest, beforeSite, regions),
                    keepAfter ? side(after, afterManifest, afterSite, regions) : null);
        }
    }

    private static Side side(RevCommit commit, LvcManifest manifest, LvcManifest.Site site, List<LvcManifest.Region> regions)
    {
        LvcManifest widened = new LvcManifest(manifest.format(), manifest.name(), manifest.content(),
                List.of(site.withRegions(regions)));
        return new Side(commit.getName(), commit.getShortMessage(), widened, site.id());
    }

    public record Side(String commitId, String message, LvcManifest manifest, String siteId)
    {
        public String label()
        {
            return this.message + " (" + this.commitId.substring(0, 7) + ")";
        }
    }
}
