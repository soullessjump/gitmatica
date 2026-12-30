package me.arnavpmr.lvc.litematica.task;

import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlay;
import me.arnavpmr.lvc.core.compare.LvcComparePlan;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayRevision;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayRevisionResolver;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayRevisionTarget;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingSubRegionSelection;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayManifestResolver;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticSchematicBuilder;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.litematica.diff.LvcSubRegionStructuralDiff;
import me.arnavpmr.lvc.litematica.diff.LvcSubRegionStructuralDiffLoader;
import me.arnavpmr.lvc.litematica.overlay.LvcSubRegionStructuralDiffRegistry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.interfaces.ICompletionListener;
import fi.dy.masa.malilib.util.StringUtils;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;

public final class LvcSemanticOverlayTask extends LvcChunkedTaskBase<LvcTrackingOverlay>
{
    public static final String OPERATION_NAME = "LVC Load Overlay";
    private static final long OVERLAY_BUILD_BUDGET_NANOS = 6_000_000L;

    private final Path repositoryDirectory;
    private final String projectName;
    @Nullable private final ClientLevel clientLevel;
    @Nullable private final ICompletionListener completionListener;
    private final boolean startVerifier;
    private final boolean forceRebuild;
    @Nullable private final LvcTrackingOverlayRevision requestedRevision;
    @Nullable private LvcComparePlan.Side comparedSide;
    @Nullable private LvcTrackingOverlayRevisionTarget revisionTarget;
    @Nullable private LvcManifest manifest;
    @Nullable private LvcSitePlacement placementState;
    @Nullable private String siteId;
    @Nullable private String overlayName;
    @Nullable private ServerLevel lootPreviewWorld;
    @Nullable private LvcSemanticSchematicBuilder.BuildSession buildSession;
    @Nullable private LvcTrackingOverlay overlay;
    @Nullable private LitematicaSchematic cachedSchematic;
    @Nullable private Path cacheFile;
    @Nullable private Git git;
    @Nullable private RevWalk revWalk;
    @Nullable private RevCommit sourceCommit;
    @Nullable private String selectedSubRegionName;
    @Nullable private LvcSubRegionStructuralDiffLoader structuralDiffLoader;
    private LvcSubRegionStructuralDiff structuralDiff =
            LvcSubRegionStructuralDiff.empty();
    private boolean committedHeadSource;
    private boolean workingDefinitionSource;
    private boolean structuralDiffResolved;
    private boolean yieldAfterStep;
    private Phase phase = Phase.BUILD;

    public LvcSemanticOverlayTask(LvcOperationHandle handle, Path repositoryDirectory, String projectName,
                                  @Nullable ClientLevel clientLevel, @Nullable ICompletionListener completionListener,
                                  boolean startVerifier,
                                  LvcTaskCallbacks<LvcTrackingOverlay> callbacks)
    {
        this(handle, repositoryDirectory, projectName, clientLevel, completionListener, startVerifier, false,
                null, true, callbacks);
    }

    public LvcSemanticOverlayTask(LvcOperationHandle handle, Path repositoryDirectory, String projectName,
                                  @Nullable ClientLevel clientLevel, @Nullable ICompletionListener completionListener,
                                  boolean startVerifier, boolean forceRebuild,
                                  LvcTaskCallbacks<LvcTrackingOverlay> callbacks)
    {
        this(handle, repositoryDirectory, projectName, clientLevel, completionListener, startVerifier, forceRebuild,
                null, true, callbacks);
    }

    public LvcSemanticOverlayTask(LvcOperationHandle handle, Path repositoryDirectory, String projectName,
                                  @Nullable ClientLevel clientLevel, @Nullable ICompletionListener completionListener,
                                  boolean startVerifier, LvcTrackingOverlayRevision requestedRevision,
                                  LvcTaskCallbacks<LvcTrackingOverlay> callbacks)
    {
        this(handle, repositoryDirectory, projectName, clientLevel, completionListener, startVerifier, true,
                Objects.requireNonNull(requestedRevision, "requestedRevision"), true, callbacks);
    }

    public static LvcSemanticOverlayTask workingTreeRebuild(
            LvcOperationHandle handle, Path repositoryDirectory, String projectName,
            @Nullable ClientLevel clientLevel, @Nullable ICompletionListener completionListener,
            boolean startVerifier, LvcTaskCallbacks<LvcTrackingOverlay> callbacks)
    {
        return new LvcSemanticOverlayTask(handle, repositoryDirectory, projectName, clientLevel,
                completionListener, startVerifier, true, null, true, callbacks);
    }

    public static LvcSemanticOverlayTask compared(
            LvcOperationHandle handle, Path repositoryDirectory, LvcComparePlan.Side side, ClientLevel clientLevel,
            @Nullable ICompletionListener completionListener, boolean startVerifier, boolean releaseLockOnSuccess,
            LvcTaskCallbacks<LvcTrackingOverlay> callbacks)
    {
        LvcSemanticOverlayTask task = new LvcSemanticOverlayTask(handle, repositoryDirectory, side.manifest().name(), clientLevel,
                completionListener, startVerifier, true, LvcTrackingOverlayRevision.COMPARED, releaseLockOnSuccess, callbacks);
        task.comparedSide = side;
        return task;
    }

    private LvcSemanticOverlayTask(LvcOperationHandle handle, Path repositoryDirectory, String projectName,
                                   @Nullable ClientLevel clientLevel, @Nullable ICompletionListener completionListener,
                                   boolean startVerifier, boolean forceRebuild,
                                   @Nullable LvcTrackingOverlayRevision requestedRevision, boolean releaseLockOnSuccess,
                                   LvcTaskCallbacks<LvcTrackingOverlay> callbacks)
    {
        super(handle, OPERATION_NAME, callbacks, releaseLockOnSuccess, OVERLAY_BUILD_BUDGET_NANOS);
        this.repositoryDirectory = Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        this.projectName = Objects.requireNonNull(projectName, "projectName");
        this.clientLevel = clientLevel;
        this.completionListener = completionListener;
        this.startVerifier = startVerifier;
        this.forceRebuild = forceRebuild;
        this.requestedRevision = requestedRevision;
    }

    public boolean isForRepository(Path repositoryDirectory)
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        return this.repositoryDirectory.toAbsolutePath().normalize().equals(repositoryDirectory.toAbsolutePath().normalize());
    }

    @Override
    public void init()
    {
        try
        {
            this.selectedSubRegionName = LvcTrackingSubRegionSelection.get(this.repositoryDirectory);
            if (this.requestedRevision == null)
            {
                this.structuralDiffLoader =
                        LvcSubRegionStructuralDiffLoader.open(this.repositoryDirectory);
            }

            if (this.comparedSide != null)
            {
                ObjectId head = Objects.requireNonNull(LvcRepository.resolveHead(this.repositoryDirectory), "head");
                this.revisionTarget = new LvcTrackingOverlayRevisionTarget(head.getName(), this.comparedSide.commitId(), false);
                this.committedHeadSource = true;
                this.openCommittedSource(this.comparedSide.commitId());
                this.manifest = this.comparedSide.manifest();
            }
            else if (this.requestedRevision != null)
            {
                this.revisionTarget = LvcTrackingOverlayRevisionResolver.resolve(
                        this.repositoryDirectory, this.requestedRevision);
                this.committedHeadSource = true;
                String sourceCommitId = this.revisionTarget.sourceCommitId() != null ?
                        this.revisionTarget.sourceCommitId() : this.revisionTarget.headCommitId();
                this.manifest = this.readCommittedManifest(sourceCommitId);
            }
            else
            {
                this.resolveCurrentSource();
            }

            this.siteId = LvcSemanticRepository.defaultSiteId(this.manifest);
            this.placementState = LvcTrackingOverlayService.resolveSitePlacementForTrackingOverlay(
                    this.repositoryDirectory,
                    this.manifest.site(this.siteId)
            );

            this.overlayName = this.revisionTarget != null ?
                    LvcTrackingOverlayRevisionResolver.displayName(this.manifest.name(), this.revisionTarget) :
                    LvcTrackingOverlayService.trackingOverlayDisplayName(this.repositoryDirectory, this.manifest.name());
            this.lootPreviewWorld = LvcTrackingOverlayService.resolveLootPreviewWorld(this.clientLevel, this.placementState);

            if (this.revisionTarget != null && this.revisionTarget.airSchematic())
            {
                this.cachedSchematic = LvcSemanticSchematicBuilder.buildAirSchematic(
                        this.manifest, this.siteId, this.placementState);
                this.phase = Phase.WRITE_CACHE;
            }
            else if (!this.forceRebuild && !this.committedHeadSource &&
                    LvcTrackingOverlayService.isSemanticTrackingCacheCurrent(this.repositoryDirectory))
            {
                this.phase = Phase.LOAD_CACHE;
            }
            else
            {
                this.buildSession = LvcSemanticSchematicBuilder.beginSchematicBuild(
                        this.manifest,
                        this.siteId,
                        this.placementState,
                        this::readSourceObject,
                        this.lootPreviewWorld
                );
                this.phase = Phase.BUILD;
            }
            me.arnavpmr.lvc.core.LvcDiagnostics.debug(this.handle(), "semantic overlay initialized source={} commit='{}' site={} chunks={} forceRebuild={}",
                    this.overlaySourceDescription(),
                    this.revisionTarget != null && this.revisionTarget.airSchematic() ? "<air>" :
                            this.sourceCommit == null ? "<working-tree>" : this.sourceCommit.getName(),
                    this.siteId,
                    this.buildSession == null ? 0 : this.buildSession.totalChunks(),
                    this.forceRebuild);

            this.updateProgressHud();
        }
        catch (Exception e)
        {
            this.fail(e instanceof Exception exception ? exception : new RuntimeException(e));
        }
    }

    @Override
    protected boolean step() throws Exception
    {
        this.yieldAfterStep = false;

        if (this.structuralDiffLoader != null &&
                !this.structuralDiffLoader.isComplete())
        {
            this.structuralDiffLoader.processNextChunk();
            return false;
        }

        if (this.structuralDiffLoader != null && !this.structuralDiffResolved)
        {
            this.structuralDiff = this.structuralDiffLoader.result();
            this.structuralDiffResolved = true;
        }

        if (this.phase == Phase.LOAD_CACHE)
        {
            long started = Util.getNanos();
            LvcTrackingOverlayService.removeTrackingOverlay(this.repositoryDirectory);
            LitematicaSchematic schematic = LvcTrackingOverlayService.reloadLitematicaSchematic(
                    LvcTrackingOverlayService.semanticTrackingCachePath(this.repositoryDirectory)
            );
            this.yieldAfterStep = true;

            if (schematic == null)
            {
                this.phase = Phase.BUILD;
                this.buildSession = LvcSemanticSchematicBuilder.beginSchematicBuild(
                        this.requireManifest(),
                        this.requireSiteId(),
                        this.requirePlacementState(),
                        this::readSourceObject,
                        this.lootPreviewWorld
                );
                return false;
            }

            schematic.getMetadata().setName(this.requireOverlayName());
            this.cachedSchematic = schematic;
            this.phase = Phase.ADD_OVERLAY;
            me.arnavpmr.lvc.core.LvcDiagnostics.debug(this.handle(), "semantic overlay cache loaded repo='{}' elapsedMs={}",
                    this.repositoryDirectory, elapsedMillis(started));
            return false;
        }

        if (this.phase == Phase.BUILD)
        {
            LvcSemanticSchematicBuilder.BuildSession session = this.requireBuildSession();

            if (!session.isComplete())
            {
                session.processNextChunk();
                return false;
            }

            this.phase = Phase.WRITE_CACHE;
            this.yieldAfterStep = true;
            return false;
        }

        if (this.phase == Phase.WRITE_CACHE)
        {
            this.validateRevisionHead();
            long started = Util.getNanos();
            LitematicaSchematic schematic = this.buildSession != null ?
                    this.buildSession.result() : this.requireCachedSchematic();
            schematic.getMetadata().setName(this.requireOverlayName());
            this.cacheFile = LvcTrackingOverlayService.writeSemanticTrackingCacheFile(this.repositoryDirectory, schematic);
            this.phase = Phase.RELOAD_CACHE;
            this.yieldAfterStep = true;
            me.arnavpmr.lvc.core.LvcDiagnostics.debug(this.handle(), "semantic overlay cache written repo='{}' file='{}' elapsedMs={}",
                    this.repositoryDirectory, this.cacheFile, elapsedMillis(started));
            return false;
        }

        if (this.phase == Phase.RELOAD_CACHE)
        {
            this.validateRevisionHead();
            long started = Util.getNanos();
            LvcTrackingOverlayService.removeTrackingOverlay(this.repositoryDirectory);
            LitematicaSchematic reloaded = LvcTrackingOverlayService.reloadLitematicaSchematic(this.requireCacheFile());

            if (reloaded == null)
            {
                throw new IllegalStateException("Failed to reload LVC tracking schematic cache: " + this.requireCacheFile());
            }

            reloaded.getMetadata().setName(this.requireOverlayName());
            this.cachedSchematic = reloaded;
            this.phase = Phase.ADD_OVERLAY;
            this.yieldAfterStep = true;
            me.arnavpmr.lvc.core.LvcDiagnostics.debug(this.handle(), "semantic overlay cache reloaded repo='{}' file='{}' elapsedMs={}",
                    this.repositoryDirectory, this.requireCacheFile(), elapsedMillis(started));
            return false;
        }

        if (this.phase == Phase.ADD_OVERLAY)
        {
            this.validateRevisionHead();
            long started = Util.getNanos();

            if (this.requestedRevision != null)
            {
                LvcTrackingOverlayRevisionTarget target = this.requireRevisionTarget();
                String descriptorCommitId = target.sourceCommitId() != null ?
                        target.sourceCommitId() : target.headCommitId();
                this.overlay = LvcTrackingOverlayService.addSemanticTrackingOverlayForRevision(
                        this.repositoryDirectory,
                        this.requireCachedSchematic(),
                        this.requireSiteId(),
                        this.requirePlacementState(),
                        this.requireOverlayName(),
                        this.clientLevel,
                        this.completionListener,
                        this.startVerifier,
                        this.requestedRevision,
                        descriptorCommitId
                );
            }
            else
            {
                this.overlay = LvcTrackingOverlayService.addSemanticTrackingOverlay(
                        this.repositoryDirectory,
                        this.requireCachedSchematic(),
                        this.requireSiteId(),
                        this.requirePlacementState(),
                        this.requireOverlayName(),
                        this.clientLevel,
                        this.completionListener,
                        this.startVerifier
                );
            }

            this.restoreSelectedSubRegion();

            if (this.requestedRevision == null)
            {
                LvcSubRegionStructuralDiffRegistry.bind(
                        this.repositoryDirectory,
                        this.overlay.placement(),
                        this.structuralDiff
                );
            }

            this.phase = Phase.DONE;
            me.arnavpmr.lvc.core.LvcDiagnostics.debug(this.handle(), "semantic overlay placement added repo='{}' startVerifier={} elapsedMs={}",
                    this.repositoryDirectory, this.startVerifier, elapsedMillis(started));
            return true;
        }

        return true;
    }

    @Override
    protected boolean shouldContinueWithinTick()
    {
        return !this.yieldAfterStep;
    }

    @Override
    protected LvcTrackingOverlay result()
    {
        return Objects.requireNonNull(this.overlay, "overlay");
    }

    @Override
    public void stop()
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

            if (this.structuralDiffLoader != null)
            {
                this.structuralDiffLoader.close();
                this.structuralDiffLoader = null;
            }
        }
    }

    @Override
    protected void updateProgressHud()
    {
        this.infoHudLines.clear();
        this.infoHudLines.add(GuiBase.TXT_WHITE + GuiBase.TXT_BOLD + this.getDisplayName() + GuiBase.TXT_RST);
        this.infoHudLines.add(StringUtils.translate("gitmatica.gui.label.lvc_project.task_phase", this.phase.label));

        if (this.phase == Phase.BUILD && this.buildSession != null)
        {
            this.infoHudLines.add(StringUtils.translate("gitmatica.gui.label.lvc_project.task_chunks", this.buildSession.processedChunks(), this.buildSession.totalChunks()));
        }
    }

    private LvcSemanticSchematicBuilder.BuildSession requireBuildSession()
    {
        return Objects.requireNonNull(this.buildSession, "buildSession");
    }

    private LvcManifest requireManifest()
    {
        return Objects.requireNonNull(this.manifest, "manifest");
    }

    private LvcSitePlacement requirePlacementState()
    {
        return Objects.requireNonNull(this.placementState, "placementState");
    }

    private LitematicaSchematic requireCachedSchematic()
    {
        return Objects.requireNonNull(this.cachedSchematic, "cachedSchematic");
    }

    private Path requireCacheFile()
    {
        return Objects.requireNonNull(this.cacheFile, "cacheFile");
    }

    private String requireSiteId()
    {
        return Objects.requireNonNull(this.siteId, "siteId");
    }

    private String requireOverlayName()
    {
        return Objects.requireNonNull(this.overlayName, "overlayName");
    }

    private LvcManifest readCommittedManifest(String commitId) throws Exception
    {
        this.openCommittedSource(commitId);
        return LvcSemanticRepository.readCommitManifest(this.requireRepository(), this.requireSourceCommit());
    }

    private void openCommittedSource(String commitId) throws Exception
    {
        if (this.git == null)
        {
            this.git = Git.open(this.repositoryDirectory.toFile());
        }

        Repository repository = this.git.getRepository();
        this.revWalk = new RevWalk(repository);
        this.sourceCommit = LvcGitTreeReader.resolveCommit(repository, this.revWalk, commitId);
    }

    private LvcTrackingOverlayRevisionTarget requireRevisionTarget()
    {
        return Objects.requireNonNull(this.revisionTarget, "revisionTarget");
    }

    private String overlaySourceDescription()
    {
        if (this.revisionTarget != null)
        {
            return this.revisionTarget.airSchematic() ? "parent-air" :
                    this.requestedRevision.name().toLowerCase(java.util.Locale.ROOT) + "-commit";
        }

        if (this.workingDefinitionSource)
        {
            return "working-definitions+committed-content";
        }

        return this.committedHeadSource ? "committed-head" : "working-tree";
    }

    private void restoreSelectedSubRegion()
    {
        String selected = this.selectedSubRegionName;

        if (selected != null && this.requireManifest().site(this.requireSiteId()).regions().stream()
                .anyMatch(region -> region.name().equals(selected)))
        {
            LvcTrackingSubRegionSelection.set(this.repositoryDirectory, selected);
        }
        else
        {
            LvcTrackingSubRegionSelection.set(this.repositoryDirectory, null);
        }
    }

    private void resolveCurrentSource() throws Exception
    {
        LvcTrackingOverlayManifestResolver.Source source =
                LvcTrackingOverlayManifestResolver.resolve(this.repositoryDirectory);
        this.manifest = source.manifest();
        this.committedHeadSource = source.committedHead();
        this.workingDefinitionSource = source.workingDefinitions();

        if (source.commitId() != null)
        {
            this.openCommittedSource(source.commitId());
        }
    }

    private void validateRevisionHead() throws IOException
    {
        if (this.revisionTarget == null)
        {
            return;
        }

        ObjectId currentHead = LvcRepository.resolveHead(this.repositoryDirectory);

        if (currentHead == null || !this.revisionTarget.headCommitId().equals(currentHead.getName()))
        {
            throw new IOException("The project commit changed while switching the diff overlay");
        }
    }

    private byte[] readSourceObject(String objectId) throws java.io.IOException
    {
        if (!this.committedHeadSource)
        {
            return LvcChunkStore.readObject(this.repositoryDirectory, objectId);
        }

        byte[] bytes = LvcGitTreeReader.readCommitFile(this.requireRepository(), this.requireSourceCommit(),
                LvcChunkStore.objectRepositoryPath(objectId));

        if (bytes == null)
        {
            throw new java.io.IOException("Commit " + this.requireSourceCommit().getName() + " is missing LVC object: " + objectId);
        }

        return bytes;
    }

    private static long elapsedMillis(long startedNanos)
    {
        return (Util.getNanos() - startedNanos) / 1_000_000L;
    }

    private Repository requireRepository()
    {
        if (this.git == null)
        {
            throw new IllegalStateException("LVC overlay task has no open Git repository");
        }

        return this.git.getRepository();
    }

    private RevCommit requireSourceCommit()
    {
        return Objects.requireNonNull(this.sourceCommit, "sourceCommit");
    }

    private enum Phase
    {
        LOAD_CACHE("load cache"),
        BUILD("build overlay"),
        WRITE_CACHE("write cache"),
        RELOAD_CACHE("reload cache"),
        ADD_OVERLAY("add overlay"),
        DONE("done");

        private final String label;

        Phase(String label)
        {
            this.label = label;
        }
    }
}
