package me.arnavpmr.lvc.core.git;

import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.core.storage.LvcHashIndexCodec;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.core.storage.LvcSemanticObjectPruner;
import me.arnavpmr.lvc.core.task.LvcOperationJournal;

public final class LvcBranchMergeOps
{
    private LvcBranchMergeOps()
    {
    }

    public static LvcBranchMergeResult mergeBranch(Path repositoryDirectory, String sourceBranch,
                                                   LvcPlayerIdentity player,
                                                   @Nullable LvcBranchMergeConflictResolution conflictResolution,
                                                   LvcMergeNbtReaders nbtReaders) throws IOException, GitAPIException
    {
        return mergeBranch(repositoryDirectory, sourceBranch, player,
                LvcMergeDecisions.same(conflictResolution), null, nbtReaders);
    }

    /** Lists every conflict of merging {@code sourceBranch} into the current branch without changing anything. */
    public static LvcMergeConflictReport findConflicts(
            Path repositoryDirectory, String sourceBranch,
            Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices,
            LvcMergeNbtReaders nbtReaders) throws IOException
    {
        return listConflicts(repositoryDirectory, sourceBranch, choices, nbtReaders, false);
    }

    /** Like {@link #findConflicts}, but also lists the changes when the branches need no three-way merge. */
    public static LvcMergeConflictReport compare(
            Path repositoryDirectory, String sourceBranch,
            Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices,
            LvcMergeNbtReaders nbtReaders) throws IOException
    {
        return listConflicts(repositoryDirectory, sourceBranch, choices, nbtReaders, true);
    }

    private static LvcMergeConflictReport listConflicts(
            Path repositoryDirectory, String sourceBranch,
            Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices,
            LvcMergeNbtReaders nbtReaders, boolean always) throws IOException
    {
        Objects.requireNonNull(nbtReaders, "nbtReaders");
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");

        try (Git git = LvcGitBranchOps.openGit(repositoryDirectory);
             RevWalk revWalk = new RevWalk(git.getRepository()))
        {
            Repository repository = git.getRepository();
            MergeTips tips = MergeTips.resolve(repository, revWalk, sourceBranch);
            LvcMergeDecisions decisions = LvcMergeDecisions.each(choices).collectingAutomatic();
            RevCommit base = null;

            if (always || !revWalk.isMergedInto(tips.source(), tips.current()) &&
                    !revWalk.isMergedInto(tips.current(), tips.source()))
            {
                base = requireMergeBase(repository, tips);
                LvcSemanticMergeEngine.plan(repository, base, tips.current(), tips.source(), decisions, nbtReaders);
            }

            LvcMergeConflictReport report = new LvcMergeConflictReport(
                    tips.targetBranch(), tips.sourceBranch(), base == null ? null : base.getName(),
                    tips.current().getName(), tips.source().getName(),
                    decisions.conflicts(), decisions.unresolved(),
                    decisions.automatic(), decisions.automaticEntities(), decisions.regions());
            LvcDiagnostics.debug("LvcBranchMergeOps: listed conflicts repo='{}' target='{}' source='{}' conflicts={} unresolved={} complete={}",
                    repositoryDirectory, tips.targetBranch(), tips.sourceBranch(),
                    report.conflicts().size(), report.unresolved().size(), report.complete());
            return report;
        }
    }

    /** Merges with one choice per conflict. Every conflict needs a choice, entity conflicts included. */
    public static LvcBranchMergeResult mergeBranch(
            Path repositoryDirectory, LvcMergeConflictReport report, LvcPlayerIdentity player,
            Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices,
            LvcMergeNbtReaders nbtReaders) throws IOException, GitAPIException
    {
        Objects.requireNonNull(report, "report");
        return mergeBranch(repositoryDirectory, report.sourceBranch(), player,
                LvcMergeDecisions.each(choices), report, nbtReaders);
    }

    private static LvcBranchMergeResult mergeBranch(
            Path repositoryDirectory, String sourceBranch, LvcPlayerIdentity player,
            LvcMergeDecisions decisions, @Nullable LvcMergeConflictReport report,
            LvcMergeNbtReaders nbtReaders) throws IOException, GitAPIException
    {
        Objects.requireNonNull(nbtReaders, "nbtReaders");
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        Objects.requireNonNull(player, "player");

        try (Git git = LvcGitBranchOps.openGit(repositoryDirectory);
             RevWalk revWalk = new RevWalk(git.getRepository()))
        {
            Repository repository = git.getRepository();
            MergeTips tips = MergeTips.resolve(repository, revWalk, sourceBranch);
            String targetBranch = tips.targetBranch();
            String normalizedSourceBranch = tips.sourceBranch();
            RevCommit currentCommit = tips.current();
            RevCommit sourceCommit = tips.source();

            if (LvcGitBranchOps.hasUncommittedChanges(repositoryDirectory))
            {
                throw new IOException("Commit or discard changes before merging");
            }

            if (report != null && !tips.matches(report))
            {
                throw new IOException("The branches changed after the merge conflicts were listed");
            }

            LvcDiagnostics.debug(
                    "LvcBranchMergeOps: merge start repo='{}' target='{}' targetCommit='{}' source='{}' sourceCommit='{}'",
                    repositoryDirectory,
                    targetBranch,
                    currentCommit.getName(),
                    normalizedSourceBranch,
                    sourceCommit.getName()
            );

            if (revWalk.isMergedInto(sourceCommit, currentCommit))
            {
                LvcManifest manifest = LvcSemanticRepository.readCommitManifest(repository, currentCommit);
                LvcDiagnostics.debug("LvcBranchMergeOps: merge up-to-date repo='{}' target='{}' source='{}'", repositoryDirectory, targetBranch, normalizedSourceBranch);
                return new LvcBranchMergeResult(
                        LvcBranchMergeStatus.UP_TO_DATE,
                        targetBranch,
                        normalizedSourceBranch,
                        currentCommit.getName(),
                        currentCommit.getName(),
                        manifest.sites().stream().mapToInt(site -> site.regions().size()).sum(),
                        0
                );
            }

            if (revWalk.isMergedInto(currentCommit, sourceCommit))
            {
                writeMergeJournal(repositoryDirectory, sourceCommit.getName(), targetBranch, normalizedSourceBranch, currentCommit.getName(),
                        LvcOperationJournal.PHASE_MERGE_GIT);
                git.reset().setMode(ResetCommand.ResetType.HARD).setRef(sourceCommit.getName()).call();
                writeMergeJournal(repositoryDirectory, sourceCommit.getName(), targetBranch, normalizedSourceBranch, currentCommit.getName(), "restore");
                LvcManifest manifest = LvcSemanticRepository.readCommitManifest(repository, sourceCommit);
                LvcDiagnostics.debug("LvcBranchMergeOps: merge fast-forward repo='{}' target='{}' source='{}' commit='{}'",
                        repositoryDirectory, targetBranch, normalizedSourceBranch, sourceCommit.getName());
                return new LvcBranchMergeResult(
                        LvcBranchMergeStatus.FAST_FORWARD,
                        targetBranch,
                        normalizedSourceBranch,
                        sourceCommit.getName(),
                        currentCommit.getName(),
                        manifest.sites().stream().mapToInt(site -> site.regions().size()).sum(),
                        0
                );
            }

            RevCommit mergeBase = requireMergeBase(repository, tips);
            LvcManifest currentManifest = LvcSemanticRepository.readCommitManifest(repository, currentCommit);
            LvcSemanticMergePlan mergePlan = LvcSemanticMergeEngine.plan(
                    repository, mergeBase, currentCommit, sourceCommit, decisions, nbtReaders);
            List<LvcMergeConflict> unresolved = decisions.unresolved();

            if (!unresolved.isEmpty())
            {
                throw LvcMergeConflictException.unresolved(unresolved);
            }

            LvcSemanticMergeResult semanticMerge = mergePlan.write(repositoryDirectory);
            writeMergeJournal(repositoryDirectory, null, targetBranch, normalizedSourceBranch, currentCommit.getName(),
                    LvcOperationJournal.PHASE_MERGE_GIT);
            LvcSemanticRepository.writeVersionedProjectFiles(repositoryDirectory, semanticMerge.manifest());
            LvcSemanticObjectPruner.pruneChangedObjects(repositoryDirectory, currentManifest, semanticMerge.manifest());
            RevCommit mergeCommit = LvcRepository.commitFilePatternsWithParents(
                    repositoryDirectory,
                    player,
                    "Merge branch '" + normalizedSourceBranch + "' into " + targetBranch,
                    List.of(LvcSemanticRepository.MANIFEST, LvcHashIndexCodec.INDEXES_DIRECTORY, LvcChunkStore.OBJECTS_DIRECTORY),
                    List.of(currentCommit.getId(), sourceCommit.getId()),
                    true
            );

            if (mergeCommit == null)
            {
                throw new IOException("Failed to create LVC merge commit");
            }

            writeMergeJournal(repositoryDirectory, mergeCommit.getName(), targetBranch, normalizedSourceBranch, currentCommit.getName(), "restore");
            LvcDiagnostics.debug("LvcBranchMergeOps: merge commit created repo='{}' target='{}' source='{}' base='{}' commit='{}' mergedChunks={}",
                    repositoryDirectory, targetBranch, normalizedSourceBranch, mergeBase.getName(), mergeCommit.getName(), semanticMerge.mergedChunks());
            return new LvcBranchMergeResult(
                    LvcBranchMergeStatus.MERGED,
                    targetBranch,
                    normalizedSourceBranch,
                    mergeCommit.getName(),
                    currentCommit.getName(),
                    semanticMerge.manifest().sites().stream().mapToInt(site -> site.regions().size()).sum(),
                    semanticMerge.mergedChunks()
            );
        }
    }

    private static void writeMergeJournal(Path repositoryDirectory, @Nullable String targetCommit,
                                          String targetBranch, String sourceBranch, String previousHead,
                                          String phase) throws IOException
    {
        LvcOperationJournal.write(repositoryDirectory, LvcOperationJournal.Operation.MERGE,
                targetCommit, targetBranch, sourceBranch, previousHead, phase);
        LvcDiagnostics.debug("LvcBranchMergeOps: wrote merge journal repo='{}' phase='{}' target='{}' source='{}' previousHead='{}'",
                repositoryDirectory, phase, targetCommit, sourceBranch, previousHead);
    }

    private static String sourceRefName(Repository repository, String sourceBranch) throws IOException
    {
        if (repository.exactRef(Constants.R_HEADS + sourceBranch) != null)
        {
            return Constants.R_HEADS + sourceBranch;
        }

        if (repository.exactRef(Constants.R_REMOTES + sourceBranch) != null)
        {
            return Constants.R_REMOTES + sourceBranch;
        }

        throw new IllegalArgumentException("Branch does not exist: " + sourceBranch);
    }

    private static RevCommit requireMergeBase(Repository repository, MergeTips tips) throws IOException
    {
        try (RevWalk mergeWalk = new RevWalk(repository))
        {
            mergeWalk.setRevFilter(RevFilter.MERGE_BASE);
            mergeWalk.markStart(mergeWalk.parseCommit(tips.current().getId()));
            mergeWalk.markStart(mergeWalk.parseCommit(tips.source().getId()));
            RevCommit mergeBase = mergeWalk.next();

            if (mergeBase == null)
            {
                throw new LvcMergeConflictException(LvcMergeConflictException.Reason.NO_MERGE_BASE, "No merge base for LVC branches");
            }

            return mergeBase;
        }
    }

    private record MergeTips(String targetBranch, String sourceBranch, RevCommit current, RevCommit source)
    {
        private static MergeTips resolve(Repository repository, RevWalk revWalk, String sourceBranch) throws IOException
        {
            String normalizedSourceBranch = LvcGitBranchOps.normalizeLocalBranchName(sourceBranch);
            String targetFullBranch = repository.getFullBranch();

            if (targetFullBranch == null || !targetFullBranch.startsWith(Constants.R_HEADS))
            {
                throw new IOException("Cannot merge while HEAD is detached");
            }

            String targetBranch = targetFullBranch.substring(Constants.R_HEADS.length());

            if (targetBranch.equals(normalizedSourceBranch))
            {
                throw new IllegalArgumentException("Cannot merge a branch into itself");
            }

            ObjectId sourceId = repository.resolve(sourceRefName(repository, normalizedSourceBranch) + "^{commit}");
            ObjectId headId = repository.resolve(Constants.HEAD + "^{commit}");

            if (headId == null)
            {
                throw new LvcUserActionException(LvcUserActionException.Reason.MISSING_HEAD,
                        "LVC repository has no HEAD commit to merge into");
            }

            if (sourceId == null)
            {
                throw new IOException("Branch has no commit: " + normalizedSourceBranch);
            }

            return new MergeTips(targetBranch, normalizedSourceBranch,
                    revWalk.parseCommit(headId), revWalk.parseCommit(sourceId));
        }

        private boolean matches(LvcMergeConflictReport report)
        {
            return this.targetBranch.equals(report.targetBranch()) &&
                    this.current.getName().equals(report.currentCommitId()) &&
                    this.source.getName().equals(report.sourceCommitId());
        }
    }
}
