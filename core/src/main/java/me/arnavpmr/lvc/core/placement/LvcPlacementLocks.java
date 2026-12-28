package me.arnavpmr.lvc.core.placement;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

public final class LvcPlacementLocks
{
    private final Set<Path> unlocked = new HashSet<>();
    private final BooleanSupplier busy;
    private int allowedMoves;

    public LvcPlacementLocks(BooleanSupplier busy)
    {
        this.busy = busy;
    }

    public synchronized State state(Path repositoryDirectory)
    {
        if (this.allowedMoves > 0)
        {
            return State.UNLOCKED;
        }

        if (!this.unlocked.contains(key(repositoryDirectory)))
        {
            return State.LOCKED;
        }

        return this.busy.getAsBoolean() ? State.BUSY : State.UNLOCKED;
    }

    public synchronized boolean isUnlocked(Path repositoryDirectory)
    {
        return this.unlocked.contains(key(repositoryDirectory));
    }

    /** Locking always works; unlocking is refused with {@link State#BUSY} while an operation runs. */
    public synchronized State toggle(Path repositoryDirectory)
    {
        Path key = key(repositoryDirectory);

        if (this.unlocked.remove(key))
        {
            return State.LOCKED;
        }

        if (this.busy.getAsBoolean())
        {
            return State.BUSY;
        }

        this.unlocked.add(key);
        return State.UNLOCKED;
    }

    public synchronized void lock(Path repositoryDirectory)
    {
        this.unlocked.remove(key(repositoryDirectory));
    }

    public synchronized void lockAll()
    {
        this.unlocked.clear();
    }

    public synchronized void moveDespiteLock(Runnable move)
    {
        this.allowedMoves++;

        try
        {
            move.run();
        }
        finally
        {
            this.allowedMoves--;
        }
    }

    private static Path key(Path repositoryDirectory)
    {
        return repositoryDirectory.toAbsolutePath().normalize();
    }

    public enum State
    {
        LOCKED,
        UNLOCKED,
        BUSY
    }
}
