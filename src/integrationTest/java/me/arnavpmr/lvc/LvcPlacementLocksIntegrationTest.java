package me.arnavpmr.lvc;

import java.nio.file.Path;
import me.arnavpmr.lvc.core.placement.LvcPlacementLocks;
import me.arnavpmr.lvc.core.placement.LvcPlacementLocks.State;

import static me.arnavpmr.lvc.IntegrationTestSupport.assertEquals;
import static me.arnavpmr.lvc.IntegrationTestSupport.assertTrue;
import static me.arnavpmr.lvc.IntegrationTestSupport.run;

final class LvcPlacementLocksIntegrationTest
{
    private static final Path HOUSE = Path.of("repos", "house");
    private static final Path FARM = Path.of("repos", "farm");

    private LvcPlacementLocksIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        run("projects start locked and toggle one at a time", LvcPlacementLocksIntegrationTest::toggles);
        run("projects cannot be unlocked or moved while an operation runs", LvcPlacementLocksIntegrationTest::busy);
        run("the editor moves a locked project without unlocking it", LvcPlacementLocksIntegrationTest::moveDespiteLock);
        run("leaving the world locks every project", LvcPlacementLocksIntegrationTest::lockAll);
    }

    private static void toggles()
    {
        LvcPlacementLocks locks = new LvcPlacementLocks(() -> false);
        assertEquals(State.LOCKED, locks.state(HOUSE), "default");
        assertEquals(State.UNLOCKED, locks.toggle(HOUSE), "first toggle");
        assertEquals(State.UNLOCKED, locks.state(Path.of("repos", "x", "..", "house")), "same folder");
        assertEquals(State.LOCKED, locks.state(FARM), "other project");
        assertEquals(State.LOCKED, locks.toggle(HOUSE), "second toggle");
        assertEquals(State.LOCKED, locks.state(HOUSE), "locked again");
    }

    private static void busy()
    {
        boolean[] busy = {true};
        LvcPlacementLocks locks = new LvcPlacementLocks(() -> busy[0]);
        assertEquals(State.BUSY, locks.toggle(HOUSE), "unlock while busy");
        assertTrue(!locks.isUnlocked(HOUSE), "stays locked");
        busy[0] = false;
        locks.toggle(HOUSE);
        busy[0] = true;
        assertEquals(State.BUSY, locks.state(HOUSE), "no moving while busy");
        assertTrue(locks.isUnlocked(HOUSE), "keeps its lock state through the operation");
        assertEquals(State.LOCKED, locks.toggle(HOUSE), "locking is always possible");
    }

    private static void moveDespiteLock()
    {
        LvcPlacementLocks locks = new LvcPlacementLocks(() -> false);
        locks.moveDespiteLock(() -> assertEquals(State.UNLOCKED, locks.state(HOUSE), "during the move"));
        assertEquals(State.LOCKED, locks.state(HOUSE), "after the move");

        try
        {
            locks.moveDespiteLock(() -> { throw new IllegalStateException(); });
        }
        catch (IllegalStateException expected)
        {
        }

        assertEquals(State.LOCKED, locks.state(HOUSE), "after a failed move");
    }

    private static void lockAll()
    {
        LvcPlacementLocks locks = new LvcPlacementLocks(() -> false);
        locks.toggle(HOUSE);
        locks.toggle(FARM);
        locks.lock(FARM);
        assertEquals(State.LOCKED, locks.state(FARM), "closed project");
        locks.lockAll();
        assertEquals(State.LOCKED, locks.state(HOUSE), "after leaving");
    }
}
