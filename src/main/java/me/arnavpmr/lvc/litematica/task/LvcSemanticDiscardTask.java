package me.arnavpmr.lvc.litematica.task;

import me.arnavpmr.lvc.mc.task.LvcServerTickBudget;
import me.arnavpmr.lvc.mc.task.LvcTickFreezeScope;
import me.arnavpmr.lvc.core.task.LvcCommitChunkCache;
import me.arnavpmr.lvc.core.task.LvcRefreshMarker;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcOperationJournal;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.capture.LvcSiteWorkPlan;
import me.arnavpmr.lvc.core.capture.LvcRetiredCoveragePlan;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.util.StringUtils;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;

public final class LvcSemanticDiscardTask extends LvcChunkedTaskBase<LvcSemanticDiscardTask.Result>
{
    private static final String DISPLAY_NAME = "LVC Discard Changes";

    private final Path repositoryDirectory;
    private final Level world;
    private final LvcOperationJournal.Operation journalOperation;
    @Nullable private final String journalTargetBranch;
    @Nullable private final String journalSourceBranch;
    @Nullable private final String journalPreviousHead;
    @Nullable private final String retiredCoverageSourceCommitId;
    @Nullable private String requestedCommitId;
    @Nullable private Git git;
    @Nullable private RevWalk revWalk;
    @Nullable private RevCommit commit;
    @Nullable private LvcManifest.Site site;
    @Nullable private LvcSitePlacement placement;
    @Nullable private LvcPlacementFrame frame;
    @Nullable private LvcSiteWorkPlan workPlan;
    @Nullable private LvcCommitChunkCache chunkCache;
    private final Set<String> affectedRegionNames = new HashSet<>();
    private List<Map.Entry<String, String>> chunkRefs = List.of();
    private List<RegionBounds> regionBounds = List.of();
    @Nullable private LvcSemanticRestoreEngine restoreEngine;
    private boolean hasGitChanges;
    private boolean journalWritten;
    private boolean gitReset;
    private boolean operationWillDiscard;
    private boolean restoreComplete;
    private boolean regionDefinitionsChanged;
    @Nullable private LvcTickFreezeScope tickFreezeScope;

    public LvcSemanticDiscardTask(LvcOperationHandle handle, Path repositoryDirectory, Level world,
                                  @Nullable String commitId, LvcTaskCallbacks<Result> callbacks)
    {
        this(handle, repositoryDirectory, world, commitId, callbacks, DISPLAY_NAME, LvcOperationJournal.Operation.DISCARD);
    }

    public LvcSemanticDiscardTask(LvcOperationHandle handle, Path repositoryDirectory, Level world,
                                  @Nullable String commitId, LvcTaskCallbacks<Result> callbacks,
                                  String displayName, LvcOperationJournal.Operation journalOperation)
    {
        this(handle, repositoryDirectory, world, commitId, callbacks, displayName, journalOperation, null, null, null);
    }

    public LvcSemanticDiscardTask(LvcOperationHandle handle, Path repositoryDirectory, Level world,
                                  @Nullable String commitId, LvcTaskCallbacks<Result> callbacks,
                                  String displayName, LvcOperationJournal.Operation journalOperation,
                                  @Nullable String journalTargetBranch, @Nullable String journalSourceBranch,
                                  @Nullable String journalPreviousHead)
    {
        super(handle, displayName, callbacks, true, LITEMATICA_DIRECT_PASTE_BUDGET_NANOS);
        this.repositoryDirectory = Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        this.world = Objects.requireNonNull(world, "world");
        this.journalOperation = Objects.requireNonNull(journalOperation, "journalOperation");
        this.journalTargetBranch = normalizeNullable(journalTargetBranch);
        this.journalSourceBranch = normalizeNullable(journalSourceBranch);
        this.journalPreviousHead = normalizeNullable(journalPreviousHead);
        this.retiredCoverageSourceCommitId = journalOperation == LvcOperationJournal.Operation.MERGE ?
                this.journalPreviousHead : null;
        this.requestedCommitId = commitId;
    }

    @Override
    public void init()
    {
        try
        {
            if (!(this.world instanceof ServerLevel serverWorld))
            {
                throw new LvcUserActionException(LvcUserActionException.Reason.NO_AUTHORITATIVE_WORLD,
                        "Semantic LVC discard requires server-authoritative world access");
            }

            this.git = Git.open(this.repositoryDirectory.toFile());
            Repository repository = this.git.getRepository();
            this.chunkCache = new LvcCommitChunkCache(repository);
            this.revWalk = new RevWalk(repository);
            String commitId = this.resolveCommitId();
            this.commit = LvcGitTreeReader.resolveCommit(repository, this.revWalk, commitId);
            this.requestedCommitId = this.commit.getName();
            LvcManifest workingManifest = LvcSemanticRepository.readManifest(this.repositoryDirectory);
            LvcManifest manifest = LvcSemanticRepository.readCommitManifest(repository, this.commit);
            this.regionDefinitionsChanged =
                    !LvcSemanticRepository.sameRegionDefinitions(workingManifest, manifest);
            String siteId = LvcSemanticRepository.defaultSiteId(manifest);
            this.site = manifest.site(siteId);
            LvcRetiredCoveragePlan retiredCoverage = this.createRetiredCoveragePlan(
                    repository, this.revWalk, siteId, this.site);
            this.placement = LvcTrackingOverlayService.requireCurrentOrCachedSitePlacement(this.repositoryDirectory, this.site);

            LvcSemanticTaskContext.validatePlacementDimension(this.placement, this.world);
            this.frame = this.placement.frame();
            this.workPlan = LvcSiteWorkPlan.create(this.site, this.placement);
            this.chunkRefs = List.copyOf(this.site.fullHashes().entrySet());
            this.regionBounds = this.site.regions().stream().map(RegionBounds::of).toList();
            this.hasGitChanges = LvcGitBranchOps.hasUncommittedChanges(this.repositoryDirectory);
            this.restoreEngine = new LvcSemanticRestoreEngine(
                    serverWorld,
                    this.site,
                    this.frame,
                    this.chunkRefs,
                    this::readChunk,
                    retiredCoverage,
                    this::prepareWorldMutation,
                    this::markAffectedRegions,
                    LvcSemanticRestoreEngine.Options.discard(this.requestedCommitId));
            if (this.journalOperation == LvcOperationJournal.Operation.DISCARD)
            {
                this.tickFreezeScope = LvcTickFreezeScope.acquire(serverWorld, this.handle());
            }
            LvcDiagnostics.debug(this.handle(), "semantic discard initialized site={} commit={} dimension={} origin={} chunks={} trackedBlocks={} retiredChunks={} retiredBlocks={} gitDirty={} regionDefinitionsChanged={}",
                    siteId, this.requestedCommitId, this.placement.dimension(), this.placement.origin(),
                    this.chunkRefs.size(), this.workPlan.blockCount(), retiredCoverage.chunkCount(),
                    retiredCoverage.blockCount(), this.hasGitChanges, this.regionDefinitionsChanged);
            this.updateProgressHud();
        }
        catch (Exception e)
        {
            this.fail(e instanceof Exception exception ? exception : new RuntimeException(e));
        }
    }

    @Override
    protected long executionDeadlineNanos()
    {
        return this.world instanceof ServerLevel serverWorld ?
                LvcServerTickBudget.deadlineNanos(serverWorld, LITEMATICA_DIRECT_PASTE_BUDGET_NANOS) :
                super.executionDeadlineNanos();
    }

    @Override
    protected boolean shouldContinueWithinTick()
    {
        LvcSemanticRestoreEngine engine = this.restoreEngine;
        return engine == null || !engine.shouldYieldAfterStep();
    }

    @Override
    protected boolean step() throws Exception
    {
        if (!this.restoreComplete)
        {
            this.restoreComplete = this.requireRestoreEngine().processNextStep();

            if (!this.restoreComplete)
            {
                return false;
            }
        }

        if (!this.hasGitChanges && !this.operationWillDiscard)
        {
            return true;
        }

        this.resetGitIfNeeded();
        return true;
    }

    @Override
    protected Result result() throws Exception
    {
        LvcRefreshMarker.write(this.repositoryDirectory, this.journalOperation.name().toLowerCase(java.util.Locale.ROOT), this.requireCommitId());
        LvcOperationJournal.delete(this.repositoryDirectory);
        LvcCommitChunkCache.Stats cacheStats = this.requireChunkCache().stats();
        LvcSemanticRestoreEngine engine = this.requireRestoreEngine();
        int restoredRegionCount = this.affectedRegionNames.isEmpty() &&
                (engine.restoredBlocks() > 0 || engine.changedEntities() > 0) ?
                this.requireSite().regions().size() : this.affectedRegionNames.size();
        LvcDiagnostics.debug(this.handle(),
                "semantic discard complete commit={} restoredBlocks={} changedChunks={} affectedRegions={} totalRegions={} blockEntityRewrites={} clearedEntities={} spawnedEntities={} discarded={} chunkCacheCommitHits={} chunkCacheObjectHits={} chunkCacheMisses={} chunkCacheCommitEntries={} chunkCacheObjectEntries={}",
                this.requireCommitId(), engine.restoredBlocks(), engine.changedChunks(), restoredRegionCount,
                this.requireSite().regions().size(), engine.blockEntityRewrites(), engine.clearedEntities(),
                engine.spawnedEntities(), this.hasGitChanges || this.operationWillDiscard,
                cacheStats.commitHits(), cacheStats.objectHits(), cacheStats.misses(),
                cacheStats.commitEntries(), cacheStats.objectEntries());
        return new Result(this.requireCommitId(), restoredRegionCount, engine.restoredBlocks(),
                engine.blockEntityRewrites(), this.hasGitChanges || this.operationWillDiscard,
                this.regionDefinitionsChanged);
    }

    @Override
    protected void updateProgressHud()
    {
        this.infoHudLines.clear();
        this.infoHudLines.add(GuiBase.TXT_WHITE + GuiBase.TXT_BOLD + this.getDisplayName() + GuiBase.TXT_RST);
        LvcSemanticRestoreEngine engine = this.restoreEngine;
        this.infoHudLines.add(StringUtils.translate("gitmatica.gui.label.lvc_project.task_phase", engine == null ? "restore" : engine.phaseLabel()));
        this.infoHudLines.add(StringUtils.translate("gitmatica.gui.label.lvc_project.task_chunks",
                engine == null ? 0 : engine.currentProgress(), engine == null ? this.chunkRefs.size() : engine.currentTotal()));
        this.infoHudLines.add("Restored blocks: " + (engine == null ? 0 : engine.restoredBlocks()));
        this.infoHudLines.add("Refreshed entities: " + (engine == null ? 0 : engine.changedEntities()));
        this.infoHudLines.add("Changed subchunks: " + (engine == null ? 0 : engine.changedChunks()));
    }

    @Override
    public void stop()
    {
        try
        {
            if (this.tickFreezeScope != null)
            {
                this.tickFreezeScope.close();
                this.tickFreezeScope = null;
            }
        }
        finally
        {
            try
            {
                super.stop();
            }
            finally
            {
                if (this.revWalk != null)
                {
                    this.revWalk.close();
                }

                if (this.git != null)
                {
                    this.git.close();
                }
            }
        }
    }

    private void resetGitIfNeeded() throws Exception
    {
        if (!this.gitReset && this.hasGitChanges)
        {
            this.markOperationWillDiscard();
            LvcGitBranchOps.resetWorkingTreeToHead(this.repositoryDirectory);
            this.gitReset = true;
        }
    }

    private void markOperationWillDiscard() throws Exception
    {
        this.operationWillDiscard = true;

        this.writeJournalIfNeeded();
    }

    private LvcRetiredCoveragePlan createRetiredCoveragePlan(
            Repository repository, RevWalk walk, String siteId, LvcManifest.Site targetSite)
            throws Exception
    {
        if (this.retiredCoverageSourceCommitId == null)
        {
            return LvcRetiredCoveragePlan.empty();
        }

        RevCommit sourceCommit = LvcGitTreeReader.resolveCommit(
                repository, walk, this.retiredCoverageSourceCommitId);
        LvcManifest sourceManifest = LvcSemanticRepository.readCommitManifest(repository, sourceCommit);
        return LvcRetiredCoveragePlan.between(sourceManifest.site(siteId), targetSite);
    }

    private void prepareWorldMutation() throws Exception
    {
        this.markOperationWillDiscard();
        LvcTickFreezeScope freezeScope = this.tickFreezeScope;

        if (freezeScope != null)
        {
            freezeScope.clearScheduledActivity(this.requireSite().regions(), Objects.requireNonNull(this.frame, "frame"));
        }
    }

    private void writeJournalIfNeeded() throws IOException
    {
        if (!this.journalWritten)
        {
            if (this.journalOperation == LvcOperationJournal.Operation.MERGE)
            {
                LvcOperationJournal.write(this.repositoryDirectory, this.journalOperation, this.requireCommitId(),
                        this.journalTargetBranch, this.journalSourceBranch, this.journalPreviousHead, "restore");
            }
            else
            {
                LvcOperationJournal.write(this.repositoryDirectory, this.journalOperation, this.requireCommitId(), this.journalOperation.name().toLowerCase(java.util.Locale.ROOT));
            }

            this.journalWritten = true;
        }
    }

    @Nullable
    private static String normalizeNullable(@Nullable String value)
    {
        if (value == null || value.isBlank())
        {
            return null;
        }

        return value.trim();
    }

    private LvcChunk readChunk(String objectId) throws IOException
    {
        return this.requireChunkCache().read(this.requireCommit(), objectId);
    }

    private void markAffectedRegions(LvcIntPosition projectPos)
    {
        for (RegionBounds region : this.regionBounds)
        {
            if (region.contains(projectPos))
            {
                this.affectedRegionNames.add(region.name());
            }
        }
    }

    private String resolveCommitId() throws IOException
    {
        if (this.requestedCommitId != null && !this.requestedCommitId.isBlank())
        {
            return this.requestedCommitId;
        }

        ObjectId head = LvcRepository.resolveHead(this.repositoryDirectory);

        if (head == null)
        {
            throw new LvcUserActionException(LvcUserActionException.Reason.MISSING_HEAD,
                    "LVC repository has no HEAD commit to discard to");
        }

        return head.getName();
    }

    private RevCommit requireCommit()
    {
        return Objects.requireNonNull(this.commit, "commit");
    }

    private LvcCommitChunkCache requireChunkCache()
    {
        return Objects.requireNonNull(this.chunkCache, "chunkCache");
    }

    private String requireCommitId()
    {
        return Objects.requireNonNull(this.requestedCommitId, "requestedCommitId");
    }

    private LvcManifest.Site requireSite()
    {
        return Objects.requireNonNull(this.site, "site");
    }

    private LvcSemanticRestoreEngine requireRestoreEngine()
    {
        return Objects.requireNonNull(this.restoreEngine, "restoreEngine");
    }

    public record Result(String commitId, int restoredRegionCount, int restoredBlocks, int blockEntityRewrites,
                         boolean discarded, boolean regionDefinitionsChanged)
    {
    }

    private record RegionBounds(String name, LvcIntPosition min, LvcIntPosition size)
    {
        private static RegionBounds of(LvcManifest.Region region)
        {
            return new RegionBounds(region.name(),
                    LvcIntPosition.fromList(region.min()),
                    LvcIntPosition.fromList(region.size()));
        }

        private boolean contains(LvcIntPosition projectPos)
        {
            return projectPos.x() >= this.min.x() && projectPos.x() < this.min.x() + this.size.x() &&
                    projectPos.y() >= this.min.y() && projectPos.y() < this.min.y() + this.size.y() &&
                    projectPos.z() >= this.min.z() && projectPos.z() < this.min.z() + this.size.z();
        }
    }
}
