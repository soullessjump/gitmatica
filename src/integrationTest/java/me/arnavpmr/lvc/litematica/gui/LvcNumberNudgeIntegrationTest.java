package me.arnavpmr.lvc.litematica.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

public final class LvcNumberNudgeIntegrationTest
{
    private LvcNumberNudgeIntegrationTest()
    {
    }

    public static void runAll()
    {
        run("number steps keep the modifier rules and refuse text", LvcNumberNudgeIntegrationTest::steps);
        run("fast scrolling applies the first and the last value", LvcNumberNudgeIntegrationTest::coalesces);
        run("a pending scroll is applied on closing and dropped by a newer edit", LvcNumberNudgeIntegrationTest::flushesAndCancels);
    }

    private static void steps()
    {
        assertEquals(1, LvcNumberNudge.multiplier(false, false, false), "plain");
        assertEquals(100, LvcNumberNudge.multiplier(true, false, false), "ctrl");
        assertEquals(10, LvcNumberNudge.multiplier(false, true, false), "shift");
        assertEquals(5, LvcNumberNudge.multiplier(false, false, true), "alt");
        assertEquals(5000, LvcNumberNudge.multiplier(true, true, true), "all");
        assertEquals(OptionalInt.of(-1), LvcNumberNudge.add(" 0 ", -1), "below zero");
        assertEquals(OptionalInt.of(Integer.MAX_VALUE), LvcNumberNudge.add("2147483647", 1), "no wrap-around");
        assertEquals(OptionalInt.empty(), LvcNumberNudge.add("-", 1), "unfinished number");
        assertEquals(OptionalInt.empty(), LvcNumberNudge.add("", 1), "empty");
    }

    private static void coalesces()
    {
        long[] now = {1000};
        List<Integer> applied = new ArrayList<>();
        LvcCoalescedUpdate<Integer> updates = new LvcCoalescedUpdate<>(100, () -> now[0], applied::add);

        for (int value = 1; value <= 50; value++)
        {
            updates.submit(value);
            updates.tick();
        }

        assertEquals(List.of(1), applied, "first at once");
        now[0] += 99;
        updates.tick();
        assertEquals(List.of(1), applied, "still waiting");
        now[0]++;
        updates.tick();
        updates.tick();
        assertEquals(List.of(1, 50), applied, "newest once");
    }

    private static void flushesAndCancels()
    {
        List<Integer> applied = new ArrayList<>();
        LvcCoalescedUpdate<Integer> updates = new LvcCoalescedUpdate<>(100, () -> 0, applied::add);
        updates.submit(1);
        updates.submit(2);
        updates.flush();
        updates.flush();
        assertEquals(List.of(1, 2), applied, "closing applies the last value");
        updates.submit(3);
        updates.cancel();
        updates.flush();
        assertEquals(List.of(1, 2), applied, "a dropped value is not applied");
    }

    private static void run(String name, Runnable test)
    {
        try
        {
            test.run();
            System.out.println("[PASS] " + name);
        }
        catch (Throwable throwable)
        {
            System.err.println("[FAIL] " + name);
            throw throwable;
        }
    }

    private static void assertEquals(Object expected, Object actual, String label)
    {
        if (!expected.equals(actual))
        {
            throw new AssertionError(label + " expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
