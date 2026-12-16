package me.arnavpmr.lvc;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.litematica.task.LvcTaskEpochAssertions;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskOutcome;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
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
}
