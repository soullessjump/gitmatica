package me.arnavpmr.lvc.core.git.auth;

import java.io.IOException;
import java.util.Objects;
import java.util.function.Consumer;
import javax.annotation.Nullable;

public final class LvcGitHubLoginSession
{
    private final LvcGitHubDeviceFlow flow;
    private final LvcGitHubTokenStore store;
    private final long millisPerSecond;
    private volatile Snapshot snapshot = new Snapshot(Phase.REQUESTING, null, null, null);
    private volatile boolean cancelled;
    @Nullable private Thread thread;

    public LvcGitHubLoginSession(LvcGitHubDeviceFlow flow, LvcGitHubTokenStore store)
    {
        this(flow, store, 1000L);
    }

    LvcGitHubLoginSession(LvcGitHubDeviceFlow flow, LvcGitHubTokenStore store, long millisPerSecond)
    {
        this.flow = Objects.requireNonNull(flow, "flow");
        this.store = Objects.requireNonNull(store, "store");
        this.millisPerSecond = millisPerSecond;
    }

    public Snapshot snapshot()
    {
        return this.snapshot;
    }

    public synchronized void start(Consumer<LvcGitHubDeviceFlow.DeviceCode> onCode)
    {
        if (this.thread != null)
        {
            throw new IllegalStateException("Login session already started");
        }

        this.thread = new Thread(() -> this.run(onCode), "Gitmatica GitHub login");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    public synchronized void cancel()
    {
        this.cancelled = true;

        if (this.thread != null)
        {
            this.thread.interrupt();
        }

        if (!this.snapshot.phase().finished())
        {
            this.snapshot = new Snapshot(Phase.CANCELLED, this.snapshot.code(), null, null);
        }
    }

    void join(long millis) throws InterruptedException
    {
        Thread current = this.thread;

        if (current != null)
        {
            current.join(millis);
        }
    }

    void run(Consumer<LvcGitHubDeviceFlow.DeviceCode> onCode)
    {
        LvcGitHubDeviceFlow.DeviceCode code = null;

        try
        {
            code = this.flow.requestCode(LvcGitHubAuth.SCOPE);
            this.publish(new Snapshot(Phase.WAITING, code, null, null));

            if (!this.cancelled)
            {
                onCode.accept(code);
            }

            int interval = Math.max(1, code.intervalSeconds());
            long deadline = System.nanoTime() + code.expiresInSeconds() * this.millisPerSecond * 1_000_000L;

            while (!this.cancelled)
            {
                Thread.sleep(interval * this.millisPerSecond);

                if (System.nanoTime() - deadline > 0)
                {
                    this.publish(new Snapshot(Phase.EXPIRED, code, null, null));
                    return;
                }

                LvcGitHubDeviceFlow.PollResult result = this.flow.pollOnce(code, interval);
                interval = Math.max(1, result.nextIntervalSeconds());

                switch (result.status())
                {
                    case PENDING ->
                    {
                    }
                    case AUTHORIZED ->
                    {
                        this.finishAuthorized(code, result.token());
                        return;
                    }
                    case EXPIRED ->
                    {
                        this.publish(new Snapshot(Phase.EXPIRED, code, null, null));
                        return;
                    }
                    case DENIED ->
                    {
                        this.publish(new Snapshot(Phase.DENIED, code, null, null));
                        return;
                    }
                    case FAILED ->
                    {
                        this.publish(new Snapshot(Phase.FAILED, code, null, result.errorMessage()));
                        return;
                    }
                }
            }
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
        catch (IOException | RuntimeException e)
        {
            this.publish(new Snapshot(Phase.FAILED, code, null, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        }
    }

    private void finishAuthorized(LvcGitHubDeviceFlow.DeviceCode code, String token) throws IOException, InterruptedException
    {
        LvcGitHubDeviceFlow.GitHubUser user = this.flow.fetchUser(token);

        if (this.cancelled)
        {
            return;
        }

        this.store.save(new LvcGitHubTokenStore.StoredLogin(token, user.login(), user.id()));
        this.publish(new Snapshot(Phase.AUTHORIZED, code, user.login(), null));
    }

    private synchronized void publish(Snapshot next)
    {
        if (!this.cancelled)
        {
            this.snapshot = next;
        }
    }

    public enum Phase
    {
        REQUESTING,
        WAITING,
        AUTHORIZED,
        EXPIRED,
        DENIED,
        FAILED,
        CANCELLED;

        public boolean finished()
        {
            return this != REQUESTING && this != WAITING;
        }
    }

    public record Snapshot(Phase phase, @Nullable LvcGitHubDeviceFlow.DeviceCode code, @Nullable String login, @Nullable String error)
    {
    }
}
