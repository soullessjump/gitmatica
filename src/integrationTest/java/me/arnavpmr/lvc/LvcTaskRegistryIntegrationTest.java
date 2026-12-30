package me.arnavpmr.lvc;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.litematica.task.LvcTaskEpochAssertions;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskOutcome;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.gui.LvcUnsavedChanges;
import me.arnavpmr.lvc.litematica.task.LvcTaskWorldFence;

final class LvcTaskRegistryIntegrationTest
{
    private static final String LOAD_OVERLAY = "LVC Load Overlay";

    private LvcTaskRegistryIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("overlay loading blocks foreground operations",
                LvcTaskRegistryIntegrationTest::overlayLoadingBlocksForegroundOperations);
        IntegrationTestSupport.run("foreground operations block overlay loading",
                LvcTaskRegistryIntegrationTest::foregroundOperationsBlockOverlayLoading);
        IntegrationTestSupport.run("world unload clears foreground and background ownership",
                LvcTaskRegistryIntegrationTest::worldUnloadClearsOperationOwnership);
        IntegrationTestSupport.run("world unload invalidates callbacks from the previous task epoch",
                LvcTaskEpochAssertions::assertWorldUnloadInvalidatesPreviousEpoch);
        IntegrationTestSupport.run("specialized LVC tasks participate in world unload fencing",
                LvcTaskEpochAssertions::assertSpecializedTasksAreWorldBound);
        IntegrationTestSupport.run("task outcome releases the lock and delivers the result once",
                LvcTaskRegistryIntegrationTest::taskOutcomeReleasesTheLockAndDeliversOnce);
        IntegrationTestSupport.run("task outcome drops callbacks from before a world unload",
                LvcTaskRegistryIntegrationTest::taskOutcomeDropsCallbacksFromBeforeAWorldUnload);
        IntegrationTestSupport.run("only operations that allow it can be ended early",
                LvcTaskRegistryIntegrationTest::onlyOperationsThatAllowItCanBeEndedEarly);
        IntegrationTestSupport.run("what follows saving or discarding runs only in the world it was chosen in",
                LvcTaskRegistryIntegrationTest::followingStepStaysInItsWorld);
        IntegrationTestSupport.run("an ending is forgotten when its operation is over",
                LvcTaskRegistryIntegrationTest::endingIsForgottenWhenItsOperationIsOver);
    }

    private static void followingStepStaysInItsWorld()
    {
        List<String> runs = new ArrayList<>();
        Runnable next = LvcUnsavedChanges.inSameWorld(() -> runs.add("next"));
        next.run();
        IntegrationTestSupport.assertEquals(List.of("next"), runs, "the next step runs in the same world");
        LvcTaskRegistry.abortActiveOperationForWorldUnload(() -> {});
        next.run();
        IntegrationTestSupport.assertEquals(List.of("next"), runs, "the next step is dropped after leaving the world");
    }

    private static void overlayLoadingBlocksForegroundOperations()
    {
        Path repository = Path.of("build", "integration-test", "overlay-operation-lock");
        LvcOperationHandle overlay = LvcTaskRegistry.tryAcquireBackground(LOAD_OVERLAY, repository).orElseThrow();

        try
        {
            IntegrationTestSupport.assertTrue(LvcTaskRegistry.hasActiveOperation(),
                    "overlay loading should count as an active operation");
            IntegrationTestSupport.assertEquals("Load Overlay", LvcTaskRegistry.activeOperationName(),
                    "overlay loading should identify the blocking operation without the internal LVC prefix");
            IntegrationTestSupport.assertTrue(LvcTaskRegistry.tryAcquire("LVC Checkout", repository).isEmpty(),
                    "checkout must wait for overlay loading to finish");
        }
        finally
        {
            LvcTaskRegistry.release(overlay);
        }

        LvcOperationHandle checkout = LvcTaskRegistry.tryAcquire("LVC Checkout", repository).orElseThrow();
        IntegrationTestSupport.assertEquals("Checkout", LvcTaskRegistry.activeOperationName(),
                "foreground operation messages should omit the internal LVC prefix");
        LvcTaskRegistry.release(checkout);
    }

    private static void foregroundOperationsBlockOverlayLoading()
    {
        Path repository = Path.of("build", "integration-test", "foreground-operation-lock");
        LvcOperationHandle checkout = LvcTaskRegistry.tryAcquire("LVC Checkout", repository).orElseThrow();

        try
        {
            IntegrationTestSupport.assertTrue(LvcTaskRegistry.tryAcquireBackground(LOAD_OVERLAY, repository).isEmpty(),
                    "overlay loading must wait for checkout to finish");
        }
        finally
        {
            LvcTaskRegistry.release(checkout);
        }

        LvcOperationHandle overlay = LvcTaskRegistry.tryAcquireBackground(LOAD_OVERLAY, repository).orElseThrow();
        LvcTaskRegistry.release(overlay);
    }

    private static void worldUnloadClearsOperationOwnership()
    {
        Path repository = Path.of("build", "integration-test", "world-unload-operation-lock");
        LvcTaskRegistry.tryAcquire("LVC Checkout", repository).orElseThrow();

        LvcTaskWorldFence.abortActiveOperationForWorldUnload();

        IntegrationTestSupport.assertTrue(!LvcTaskRegistry.hasActiveOperation(),
                "world unload should synchronously release foreground ownership");
        LvcTaskRegistry.tryAcquireBackground(LOAD_OVERLAY, repository).orElseThrow();

        LvcTaskWorldFence.abortActiveOperationForWorldUnload();

        IntegrationTestSupport.assertTrue(!LvcTaskRegistry.hasActiveOperation(),
                "world unload should synchronously release background ownership");
        LvcOperationHandle checkout = LvcTaskRegistry.tryAcquire("LVC Checkout", repository).orElseThrow();
        LvcTaskRegistry.release(checkout);
    }

    private static void taskOutcomeReleasesTheLockAndDeliversOnce()
    {
        Path repository = Path.of("build", "integration-test", "task-outcome-lock");
        LvcOperationHandle handle = LvcTaskRegistry.tryAcquire("LVC Checkout", repository).orElseThrow();
        List<String> events = new ArrayList<>();
        LvcTaskOutcome<String> outcome = new LvcTaskOutcome<>(handle, "LVC Checkout", LvcTaskCallbacks.of(
                value -> events.add("success " + value), failure -> events.add("failure"), () -> events.add("aborted")), true);

        outcome.succeed("done", "LVC Checkout");
        outcome.deliver(Runnable::run, "LVC Checkout");
        outcome.deliver(Runnable::run, "LVC Checkout");

        IntegrationTestSupport.assertEquals(List.of("success done"), events, "callbacks delivered");
        IntegrationTestSupport.assertTrue(!LvcTaskRegistry.hasActiveOperation(), "lock released on success");
    }

    private static void taskOutcomeDropsCallbacksFromBeforeAWorldUnload()
    {
        Path repository = Path.of("build", "integration-test", "task-outcome-stale");
        LvcOperationHandle handle = LvcTaskRegistry.tryAcquire("LVC Checkout", repository).orElseThrow();
        List<String> events = new ArrayList<>();
        LvcTaskOutcome<String> outcome = new LvcTaskOutcome<>(handle, "LVC Checkout", LvcTaskCallbacks.of(
                value -> events.add("success"), failure -> events.add("failure"), () -> events.add("aborted")), false);

        LvcTaskRegistry.abortActiveOperationForWorldUnload(() -> events.add("scheduled tasks removed"));
        outcome.fail(new IllegalStateException("late"), "LVC Checkout");
        outcome.deliver(Runnable::run, "LVC Checkout");

        IntegrationTestSupport.assertTrue(!outcome.isCurrentWorld(), "outcome belongs to the previous world");
        IntegrationTestSupport.assertEquals(List.of("scheduled tasks removed"), events, "stale callbacks dropped");
    }

    private static void onlyOperationsThatAllowItCanBeEndedEarly()
    {
        Path repository = Path.of("build", "integration-test", "operation-ending");
        IntegrationTestSupport.assertTrue(LvcTaskRegistry.blockingOperation().isEmpty(), "nothing blocks at first");

        LvcOperationHandle checkout = LvcTaskRegistry.tryAcquire("LVC Checkout", repository).orElseThrow();
        IntegrationTestSupport.assertEquals(checkout, LvcTaskRegistry.blockingOperation().orElseThrow(), "foreground operation blocks");
        IntegrationTestSupport.assertTrue(LvcTaskRegistry.endingOf(checkout).isEmpty(), "checkout can only be waited for");
        LvcTaskRegistry.release(checkout);

        LvcOperationHandle compare = LvcTaskRegistry.tryAcquireBackground("LVC Compare Versions", repository).orElseThrow();
        LvcTaskRegistry.allowEnding(compare, () -> LvcTaskRegistry.release(compare));
        LvcTaskRegistry.Ending ending = LvcTaskRegistry.endingOf(LvcTaskRegistry.blockingOperation().orElseThrow()).orElseThrow();
        IntegrationTestSupport.assertTrue(!ending.stepsAside(), "a comparison is ended only after asking");
        ending.action().run();
        IntegrationTestSupport.assertTrue(!LvcTaskRegistry.hasActiveOperation(), "ending frees the way");

        LvcOperationHandle scan = LvcTaskRegistry.tryAcquire("LVC Status Scan", repository).orElseThrow();
        LvcTaskRegistry.allowSteppingAside(scan, () -> LvcTaskRegistry.release(scan));
        IntegrationTestSupport.assertTrue(LvcTaskRegistry.endingOf(scan).orElseThrow().stepsAside(), "the status scan steps aside");
        LvcTaskRegistry.release(scan);
    }

    private static void endingIsForgottenWhenItsOperationIsOver()
    {
        Path repository = Path.of("build", "integration-test", "operation-ending-over");
        LvcOperationHandle released = LvcTaskRegistry.tryAcquireBackground("LVC Pull", repository).orElseThrow();
        LvcTaskRegistry.allowEnding(released, () -> {});
        LvcTaskRegistry.release(released);
        IntegrationTestSupport.assertTrue(LvcTaskRegistry.endingOf(released).isEmpty(), "release forgets the ending");

        LvcTaskRegistry.allowEnding(released, () -> {});
        IntegrationTestSupport.assertTrue(LvcTaskRegistry.endingOf(released).isEmpty(), "a finished operation gets no ending");

        LvcOperationHandle unloaded = LvcTaskRegistry.tryAcquire("LVC Export", repository).orElseThrow();
        LvcTaskRegistry.allowEnding(unloaded, () -> {});
        LvcTaskWorldFence.abortActiveOperationForWorldUnload();
        IntegrationTestSupport.assertTrue(LvcTaskRegistry.endingOf(unloaded).isEmpty(), "world unload forgets the ending");
    }
}
