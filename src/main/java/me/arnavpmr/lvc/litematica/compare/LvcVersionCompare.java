package me.arnavpmr.lvc.litematica.compare;

import me.arnavpmr.lvc.litematica.gui.LvcBusyOperation;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.compare.LvcComparePlan;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.core.task.LvcRefreshMarker;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskEpoch;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.gui.LvcGuiMessages;
import me.arnavpmr.lvc.litematica.integration.verifier.GitmaticaVerifier;
import me.arnavpmr.lvc.litematica.integration.verifier.GitmaticaVerifierStartGuard;
import me.arnavpmr.lvc.litematica.integration.verifier.GitmaticaVerifiers;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlay;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayRevision;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.litematica.task.LvcSemanticOverlayTask;
import me.arnavpmr.lvc.litematica.task.LvcTaskScheduling;
import me.arnavpmr.lvc.mc.world.LvcClientWorldOverride;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.litematica.overlay.LvcPlacementFrames;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier.BlockMismatch;
import fi.dy.masa.litematica.util.SchematicWorldRefresher;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.malilib.gui.Message.MessageType;

public final class LvcVersionCompare
{
    public static final String OPERATION_NAME = "LVC Compare Versions";
    private static final long OVERRIDE_BUDGET_NANOS = 8_000_000L;
    private static final int RESULT_REFRESH_TICKS = 20;
    private static final int LEFTOVER_CHECK_TICKS = 60;

    @Nullable private static LvcVersionCompare current;
    private static int ticksInWorld;

    private final LvcComparePlan plan;
    private final ClientLevel level;
    private final LvcTaskEpoch epoch = LvcTaskEpoch.capture();
    @Nullable private LvcOperationHandle handle;
    @Nullable private LvcTrackingOverlay overlay;
    @Nullable private LvcSchematicOverrideTarget beforeBlocks;
    @Nullable private LvcSchematicOverrideTarget afterBlocks;
    @Nullable private LvcPlacementFrame frame;
    @Nullable private Runnable afterEnd;
    private Map<BlockPos, BlockMismatch> changes = Map.of();
    private Phase phase = Phase.LOADING;
    private boolean showingBefore;
    private boolean blocksChanged;
    private boolean reloadOverlay = true;
    private boolean loading;
    private boolean verified;
    private int lastErrors = -1;
    private int ticks;
    @Nullable private BlockPos nearestChange;

    private LvcVersionCompare(LvcComparePlan plan, ClientLevel level, LvcOperationHandle handle)
    {
        this.plan = plan;
        this.level = level;
        this.handle = handle;
    }

    @Nullable
    public static LvcVersionCompare current()
    {
        return current;
    }

    public static boolean isComparing(Path repositoryDirectory)
    {
        return current != null && current.plan.repositoryDirectory().toAbsolutePath().normalize()
                .equals(repositoryDirectory.toAbsolutePath().normalize());
    }

    /** The newer of the compared versions, or null when that is the world itself or nothing is compared. */
    @Nullable
    public static LvcSchematicOverrideTarget afterBlocks(Path repositoryDirectory)
    {
        return isComparing(repositoryDirectory) ? current.afterBlocks : null;
    }

    public static void start(LvcComparePlan plan)
    {
        ClientLevel level = Minecraft.getInstance().level;

        if (level == null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.no_world");
            return;
        }

        if (current != null)
        {
            end(() -> start(plan));
            return;
        }

        Optional<LvcOperationHandle> handle = LvcTaskRegistry.tryAcquireBackground(OPERATION_NAME, plan.repositoryDirectory());

        if (handle.isEmpty())
        {
            LvcBusyOperation.ask(() -> start(plan));
            return;
        }

        LvcTaskRegistry.allowEnding(handle.get(), () -> end(null));
        current = new LvcVersionCompare(plan, level, handle.get());
        current.loadOverlay();
    }

    public static void end(@Nullable Runnable afterEnd)
    {
        if (current != null)
        {
            current.beginEnd(afterEnd, true);
        }
        else if (afterEnd != null)
        {
            afterEnd.run();
        }
    }

    public static void endWithoutOverlay(Runnable afterEnd)
    {
        if (current != null)
        {
            current.beginEnd(afterEnd, false);
        }
    }

    public static void onWorldUnload()
    {
        LvcClientWorldOverride.clear();
        current = null;
        ticksInWorld = 0;
    }

    public static void onClientTick(Minecraft minecraft)
    {
        if (current != null)
        {
            current.tick();
        }
        else if (minecraft.level != null && ++ticksInWorld == LEFTOVER_CHECK_TICKS)
        {
            replaceLeftoverOverlay(minecraft.level);
        }
    }

    // Litematica restores its placements when a world is joined, also one left over from a comparison.
    private static void replaceLeftoverOverlay(ClientLevel level)
    {
        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            Path repository = LvcTrackingOverlayService.semanticTrackingRepositoryDirectory(placement.getSchematicFile());

            if (repository != null && LvcTrackingOverlayService.trackingOverlayRevision(repository, placement) == LvcTrackingOverlayRevision.COMPARED)
            {
                if (!loadCurrentOverlay(repository, level, () -> {}))
                {
                    ticksInWorld = 0;
                }

                return;
            }
        }
    }

    public void toggleShownVersion()
    {
        if (this.phase == Phase.SHOWING && this.afterBlocks != null && this.beforeBlocks != null)
        {
            this.showingBefore = !this.showingBefore;
            LvcClientWorldOverride.show(this.showingBefore ? this.beforeBlocks : this.afterBlocks);
            this.blocksChanged = true;
        }
    }

    public LvcComparePlan plan()
    {
        return this.plan;
    }

    public boolean ready()
    {
        return this.phase == Phase.SHOWING;
    }

    public boolean ending()
    {
        return this.phase == Phase.ENDING;
    }

    public boolean showingBefore()
    {
        return this.showingBefore;
    }

    public Map<BlockPos, BlockMismatch> changes()
    {
        return this.changes;
    }

    @Nullable
    public BlockPos nearestChange()
    {
        return this.nearestChange;
    }

    private void loadOverlay()
    {
        this.loading = true;
        LvcSemanticOverlayTask task = LvcSemanticOverlayTask.compared(this.handle, this.plan.repositoryDirectory(),
                this.plan.before(), this.level, null, false, false,
                LvcTaskCallbacks.of(this::onOverlayLoaded, this::onStartFailed, () -> this.onStartFailed(null)));
        LvcTaskScheduling.scheduleForWorld(this.level, task);
    }

    private void onOverlayLoaded(LvcTrackingOverlay loaded)
    {
        this.loading = false;
        this.overlay = loaded;
        this.frame = LvcPlacementFrames.of(loaded.placement());

        if (this.phase == Phase.ENDING)
        {
            return;
        }

        if (this.plan.after() == null)
        {
            LvcTaskRegistry.release(this.handle);
            this.handle = null;
            this.startVerifier();
            return;
        }

        LvcPlacementFrame placementFrame = this.frame;
        Minecraft minecraft = Minecraft.getInstance();
        Thread thread = new Thread(() ->
        {
            try
            {
                LvcSchematicOverrideTarget before = LvcSchematicOverrideTarget.build(this.plan.repositoryDirectory(), this.plan.before(), placementFrame);
                LvcSchematicOverrideTarget after = LvcSchematicOverrideTarget.build(this.plan.repositoryDirectory(), this.plan.after(), placementFrame);
                minecraft.schedule(() -> this.onBlocksRead(before, after));
            }
            catch (Exception | LinkageError | OutOfMemoryError e)
            {
                minecraft.schedule(() -> this.onStartFailed(e));
            }
        }, "Gitmatica compare versions");
        thread.setDaemon(true);
        thread.start();
    }

    private void onBlocksRead(LvcSchematicOverrideTarget before, LvcSchematicOverrideTarget after)
    {
        if (current != this || this.phase == Phase.ENDING || !this.epoch.isCurrent())
        {
            return;
        }

        this.beforeBlocks = before;
        this.afterBlocks = after;
        this.phase = Phase.APPLYING;
        LvcClientWorldOverride.begin(this.level, after, LvcVersionCompare::warnInteraction);
        this.blocksChanged = true;
    }

    private void onStartFailed(@Nullable Throwable failure)
    {
        if (current != this)
        {
            return;
        }

        this.loading = false;
        LvcDiagnostics.warn("LvcVersionCompare: start failed repo='{}' error='{}'", this.plan.repositoryDirectory(), String.valueOf(failure));

        if (failure != null)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.version_compare.failed", failure.getMessage());
        }

        this.beginEnd(null, true);
    }

    private void startVerifier()
    {
        SchematicPlacement placement = this.overlay.placement();
        var schematicWorld = SchematicWorldHandler.getSchematicWorld();

        if (schematicWorld == null)
        {
            this.onStartFailed(new IllegalStateException("schematic world not loaded"));
            return;
        }

        GitmaticaVerifierStartGuard.runDirectly(() ->
                placement.getSchematicVerifier().startVerification(this.level, schematicWorld, placement, this.completionListener()));
        GitmaticaVerifiers.extension(placement.getSchematicVerifier()).gitmatica$setChangeInfoHud(true);
        this.phase = Phase.SHOWING;
    }

    private fi.dy.masa.malilib.interfaces.ICompletionListener completionListener()
    {
        return () ->
        {
            if (current == this && this.phase == Phase.SHOWING && !this.verified)
            {
                this.refreshChanges();
                this.verified = true;
                LvcGuiMessages.show(MessageType.SUCCESS, this.afterBlocks != null ?
                        "gitmatica.message.version_compare.ready" : "gitmatica.message.version_compare.ready_world", this.changes.size());
            }
        };
    }

    private void refreshChanges()
    {
        GitmaticaVerifier verifier = GitmaticaVerifiers.extension(this.overlay.verifier());
        Map<BlockPos, BlockMismatch> found = new LinkedHashMap<>(verifier.gitmatica$getBlockMismatchesByPosition());
        verifier.gitmatica$getInventoryMismatchesByPosition().forEach(found::putIfAbsent);

        this.lastErrors = this.overlay.verifier().getTotalErrors();

        this.changes = Map.copyOf(found);
    }

    private void tick()
    {
        if (!this.epoch.isCurrent())
        {
            onWorldUnload();
            return;
        }

        boolean idle = LvcClientWorldOverride.process(OVERRIDE_BUDGET_NANOS);

        if (idle && this.blocksChanged)
        {
            this.blocksChanged = false;
            this.redrawSchematicOverlay();
        }

        if (this.phase == Phase.ENDING)
        {
            if (idle && !this.loading && !LvcClientWorldOverride.isActive())
            {
                this.finishEnd();
            }

            return;
        }

        if (this.phase == Phase.APPLYING && idle)
        {
            this.startVerifier();
        }

        if (this.overlay != null && !this.placementUnchanged())
        {
            this.beginEnd(null, true);
        }
        else if (this.phase == Phase.SHOWING && ++this.ticks % RESULT_REFRESH_TICKS == 0)
        {
            if (this.overlay.verifier().getTotalErrors() != this.lastErrors)
            {
                this.refreshChanges();
            }

            this.findNearestChange();
        }
    }

    private void redrawSchematicOverlay()
    {
        for (long chunk : this.afterBlocks.chunks())
        {
            ChunkPos position = ChunkPos.unpack(chunk);
            SchematicWorldRefresher.INSTANCE.markSchematicChunksForRenderUpdate(position.x(), position.z());
        }
    }

    private void findNearestChange()
    {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null)
        {
            return;
        }

        BlockPos player = minecraft.player.blockPosition();
        this.nearestChange = this.changes.keySet().stream().min(Comparator.comparingDouble(player::distSqr)).orElse(null);
    }

    private boolean placementUnchanged()
    {
        return LvcPlacementFrames.of(this.overlay.placement()).equals(this.frame) &&
                DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().contains(this.overlay.placement());
    }

    private void beginEnd(@Nullable Runnable afterEnd, boolean reloadOverlay)
    {
        this.afterEnd = afterEnd;
        this.reloadOverlay = reloadOverlay;

        if (this.phase != Phase.ENDING)
        {
            this.phase = Phase.ENDING;
            this.changes = Map.of();

            if (this.overlay != null)
            {
                this.overlay.verifier().reset();
            }

            this.blocksChanged |= LvcClientWorldOverride.isActive();
            LvcClientWorldOverride.restore();
        }
    }

    private void finishEnd()
    {
        current = null;

        if (this.handle != null)
        {
            LvcTaskRegistry.release(this.handle);
        }

        if (this.reloadOverlay && this.overlay != null &&
                DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().contains(this.overlay.placement()))
        {
            loadCurrentOverlay(this.plan.repositoryDirectory(), this.level, this.afterEnd != null ? this.afterEnd : () -> {});
        }
        else if (this.afterEnd != null)
        {
            this.afterEnd.run();
        }
    }

    private static boolean loadCurrentOverlay(Path repository, ClientLevel level, Runnable done)
    {
        Optional<LvcOperationHandle> reloadHandle = LvcTaskRegistry.tryAcquireBackground(LvcSemanticOverlayTask.OPERATION_NAME, repository);

        if (reloadHandle.isEmpty())
        {
            return false;
        }

        LvcTaskScheduling.scheduleForWorld(level, LvcSemanticOverlayTask.workingTreeRebuild(reloadHandle.get(), repository,
                repository.getFileName().toString(), level, null, true, LvcTaskCallbacks.of(
                        ignored ->
                        {
                            clearRefreshMarker(repository);
                            done.run();
                        },
                        e -> LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.tracking_failed", e.getMessage()),
                        () -> {})));
        return true;
    }

    private static void clearRefreshMarker(Path repository)
    {
        try
        {
            LvcRefreshMarker.delete(repository);
        }
        catch (Exception e)
        {
            LvcDiagnostics.warn("LvcVersionCompare: failed to clear refresh marker repo='{}' error='{}'", repository, e.getMessage());
        }
    }

    private static void warnInteraction()
    {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null)
        {
            minecraft.player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("gitmatica.message.version_compare.blocked"));
        }
    }

    private enum Phase
    {
        LOADING,
        APPLYING,
        SHOWING,
        ENDING
    }
}
