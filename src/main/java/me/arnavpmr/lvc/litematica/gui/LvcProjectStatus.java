package me.arnavpmr.lvc.litematica.gui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.eclipse.jgit.lib.ObjectId;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.litematica.config.LvcConfigs;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcGitRemoteOps;
import me.arnavpmr.lvc.core.git.LvcVersionRules;
import me.arnavpmr.lvc.core.git.auth.LvcGitHubTokenStore;
import me.arnavpmr.lvc.core.semantic.LvcSemanticScanResult;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.litematica.task.LvcSemanticScanTask;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.task.LvcTaskScheduling;
import me.arnavpmr.lvc.mc.world.LvcWorldAccess;

import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.util.StringUtils;

final class LvcProjectStatus
{
    private static final String SCAN_OPERATION = "LVC Status Scan";
    private static final String SEPARATOR = "  |  ";
    static final String SEPARATOR_PATTERN = java.util.regex.Pattern.quote(SEPARATOR);
    private static final long RETRY_INTERVAL_MILLIS = 1000L;

    private final GuiLvcProjectManager gui;
    private ScanState scanState = ScanState.NONE;
    private int dirtyChunks;
    private boolean nothingToSave;
    @Nullable private Runnable afterScan;
    @Nullable private String scannedHead;
    private boolean scanStale = true;
    private RemoteState remoteState = RemoteState.NOT_CHECKED;
    @Nullable private LvcGitRemoteOps.AheadBehind aheadBehind;
    @Nullable private String headId;
    private long lastRetryMillis;
    @Nullable private LvcOperationHandle activeScan;

    LvcProjectStatus(GuiLvcProjectManager gui)
    {
        this.gui = gui;
    }

    void markStale()
    {
        this.scanStale = true;
    }

    void readRepository()
    {
        Path repository = this.gui.repositoryDirectory;
        this.aheadBehind = null;

        try
        {
            ObjectId head = LvcRepository.resolveHead(repository);
            this.headId = head != null ? head.name() : null;
            this.aheadBehind = this.gui.remoteUrl != null ? LvcGitRemoteOps.aheadBehind(repository) : null;
        }
        catch (Exception e)
        {
            LvcDiagnostics.debug("LvcProjectStatus: reading repository state failed repo='{}': {}", repository, e.getMessage());
        }
    }

    void refresh()
    {
        if (this.scanState != ScanState.SCANNING && (this.scanStale || !Objects.equals(this.headId, this.scannedHead)))
        {
            this.startScan();
        }

        if (this.remoteState == RemoteState.NOT_CHECKED && this.gui.remoteUrl != null &&
                LvcConfigs.Generic.CHECK_REMOTE_ON_OPEN.getBooleanValue())
        {
            this.startRemoteCheck();
        }
    }

    @Nullable
    String headId()
    {
        return this.headId;
    }

    int dirtyChunks()
    {
        return this.scanState == ScanState.DONE ? this.dirtyChunks : 0;
    }

    boolean nothingToSave()
    {
        return this.scanState == ScanState.DONE && this.nothingToSave && !this.scanStale &&
                Objects.equals(this.headId, this.scannedHead);
    }

    LvcVersionRules.PushAvailability pushAvailability()
    {
        boolean remoteKnown = this.remoteState != RemoteState.CHECKING && this.remoteState != RemoteState.FAILED;
        return LvcVersionRules.pushAvailability(this.gui.remoteUrl, remoteKnown, this.aheadBehind);
    }

    void remoteUpdated()
    {
        this.remoteState = RemoteState.CHECKED;
        this.redraw();
    }

    boolean scanThen(Runnable afterScan)
    {
        this.readRepository();
        this.startScan();

        if (this.scanState != ScanState.SCANNING)
        {
            return false;
        }

        this.afterScan = afterScan;
        return true;
    }

    int ahead()
    {
        return this.aheadBehind != null ? this.aheadBehind.ahead() : 0;
    }

    int behind()
    {
        return this.aheadBehind != null ? this.aheadBehind.behind() : 0;
    }

    String text()
    {
        return String.join(SEPARATOR, this.summaryLines());
    }

    List<String> summaryLines()
    {
        List<String> parts = new ArrayList<>();
        parts.add(StringUtils.translate("gitmatica.gui.label.project_status.branch",
                this.gui.detachedHead ? StringUtils.translate("gitmatica.gui.label.project_status.detached") : this.gui.headPointerName));
        parts.add(StringUtils.translate("gitmatica.gui.label.project_status.version", this.versionText()));
        parts.add(this.changesText());
        parts.add(this.remoteText());
        LvcGitHubTokenStore store = LvcConfigs.gitHubTokenStore();
        Optional<LvcGitHubTokenStore.StoredLogin> login = Optional.empty();

        try
        {
            login = store.load();
        }
        catch (Exception ignored)
        {
        }

        parts.add(login.map(l -> StringUtils.translate("gitmatica.gui.label.project_status.github", l.login()))
                .orElseGet(() -> StringUtils.translate("gitmatica.gui.label.project_status.github_signed_out")));
        return parts;
    }

    private String versionText()
    {
        if (this.headId == null)
        {
            return StringUtils.translate("gitmatica.gui.label.project_status.no_version");
        }

        String shortId = this.headId.substring(0, Math.min(7, this.headId.length()));

        for (LvcCommitInfo commit : this.gui.historyForLookup())
        {
            if (commit.id().equals(this.headId))
            {
                return shortId + " " + commit.message();
            }
        }

        return shortId;
    }

    String changesText()
    {
        return switch (this.scanState)
        {
            case NONE -> StringUtils.translate("gitmatica.gui.label.project_status.changes_unknown");
            case SCANNING -> StringUtils.translate("gitmatica.gui.label.project_status.scanning");
            case PARTIAL -> StringUtils.translate("gitmatica.gui.label.project_status.changes_partial");
            case DONE -> this.dirtyChunks == 0
                    ? StringUtils.translate("gitmatica.gui.label.project_status.no_changes")
                    : StringUtils.translate("gitmatica.gui.label.project_status.changes", this.dirtyChunks);
        };
    }

    private String remoteText()
    {
        if (this.gui.remoteUrl == null)
        {
            return StringUtils.translate("gitmatica.gui.label.project_status.remote_not_set");
        }

        if (this.remoteState == RemoteState.CHECKING)
        {
            return StringUtils.translate("gitmatica.gui.label.project_status.remote_checking");
        }

        if (this.remoteState == RemoteState.FAILED)
        {
            return StringUtils.translate("gitmatica.gui.label.project_status.remote_failed");
        }

        if (this.aheadBehind == null)
        {
            return StringUtils.translate("gitmatica.gui.label.project_status.remote_no_branch");
        }

        return StringUtils.translate("gitmatica.gui.label.project_status.remote", this.aheadBehind.ahead(), this.aheadBehind.behind());
    }

    private void startScan()
    {
        Level world = Minecraft.getInstance().level;

        if (world == null || LvcTaskRegistry.hasActiveOperation())
        {
            this.scanState = ScanState.NONE;
            this.scanStale = true;
            return;
        }

        Optional<LvcOperationHandle> handle = LvcTaskRegistry.tryAcquire(SCAN_OPERATION, this.gui.repositoryDirectory);

        if (handle.isEmpty())
        {
            this.scanState = ScanState.NONE;
            this.scanStale = true;
            return;
        }

        String scanHead = this.headId;
        LvcTaskRegistry.allowSteppingAside(handle.get(), this::stepAside);

        this.activeScan = handle.get();

        try
        {
            Level scanWorld = LvcWorldAccess.resolveSemanticCaptureWorld(world);
            LvcSemanticScanTask task = new LvcSemanticScanTask(handle.get(), this.gui.repositoryDirectory, scanWorld,
                    LvcTaskCallbacks.of(
                            result -> this.onScanned(scanHead, result),
                            e -> this.onScanEnded(scanHead),
                            () -> this.onScanCancelled(handle.get())
                    ),
                    true);
            this.scanState = ScanState.SCANNING;
            this.scanStale = false;
            LvcTaskScheduling.scheduleForWorld(scanWorld, task);
        }
        catch (Exception e)
        {
            LvcTaskRegistry.release(handle.get());
            this.scanState = ScanState.NONE;
            LvcDiagnostics.debug("LvcProjectStatus: status scan failed to start repo='{}': {}", this.gui.repositoryDirectory, e.getMessage());
        }
    }

    private void onScanned(@Nullable String scanHead, LvcSemanticScanResult result)
    {
        this.scannedHead = scanHead;
        this.dirtyChunks = result.dirtyChunks();
        this.scanState = result.unknownChunks() > 0 ? ScanState.PARTIAL : ScanState.DONE;
        this.nothingToSave = LvcVersionRules.nothingToSave(result, this.hasUncommittedFiles());
        this.redraw();
        this.runAfterScan();
    }

    private void onScanEnded(@Nullable String scanHead)
    {
        this.scannedHead = scanHead;
        this.scanState = ScanState.NONE;
        this.redraw();
        this.runAfterScan();
    }

    // The task reports its end a moment later, so the lock is freed here for whoever is waiting.
    private void stepAside()
    {
        LvcOperationHandle scan = this.activeScan;
        LvcTaskScheduling.cancel(scan);
        LvcTaskRegistry.release(scan);
    }

    // No redraw here: it would start the next scan at once, and that one would be in the way again.
    private void onScanCancelled(LvcOperationHandle scan)
    {
        if (scan != this.activeScan)
        {
            return;
        }

        this.scanState = ScanState.NONE;
        this.scanStale = true;
        this.lastRetryMillis = System.currentTimeMillis();
        this.afterScan = null;
    }

    private void runAfterScan()
    {
        Runnable action = this.afterScan;
        this.afterScan = null;

        if (action != null)
        {
            action.run();
        }
    }

    // Undoing a version while keeping its changes leaves a clean scan with files still to save.
    private boolean hasUncommittedFiles()
    {
        try
        {
            return LvcGitBranchOps.hasUncommittedChanges(this.gui.repositoryDirectory);
        }
        catch (Exception e)
        {
            LvcDiagnostics.debug("LvcProjectStatus: reading uncommitted files failed repo='{}': {}", this.gui.repositoryDirectory, e.getMessage());
            return true;
        }
    }

    // Retries a scan that was skipped because another operation (such as the initial overlay load) held the lock.
    void retryIfWaiting()
    {
        long now = System.currentTimeMillis();

        if (this.scanState != ScanState.NONE || !this.scanStale || now - this.lastRetryMillis < RETRY_INTERVAL_MILLIS)
        {
            return;
        }

        this.lastRetryMillis = now;

        if (!LvcTaskRegistry.hasActiveOperation())
        {
            this.startScan();
        }
    }

    private void startRemoteCheck()
    {
        this.remoteState = RemoteState.CHECKING;
        Path repository = this.gui.repositoryDirectory;
        Minecraft minecraft = Minecraft.getInstance();
        Thread thread = new Thread(() ->
        {
            RemoteState state = RemoteState.CHECKED;

            try
            {
                LvcGitRemoteOps.fetchOrigin(repository);
            }
            catch (Exception e)
            {
                state = RemoteState.FAILED;
                LvcDiagnostics.debug("LvcProjectStatus: remote check failed repo='{}': {}", repository, e.getMessage());
            }

            RemoteState finalState = state;
            minecraft.schedule(() ->
            {
                this.remoteState = finalState;
                this.redraw();
            });
        }, "Gitmatica remote status");
        thread.setDaemon(true);
        thread.start();
    }

    private void redraw()
    {
        if (GuiUtils.getCurrentScreen() == this.gui)
        {
            this.gui.initGui();
        }
    }

    private enum ScanState
    {
        NONE,
        SCANNING,
        PARTIAL,
        DONE
    }

    private enum RemoteState
    {
        NOT_CHECKED,
        CHECKING,
        CHECKED,
        FAILED
    }
}
