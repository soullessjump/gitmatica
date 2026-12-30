package me.arnavpmr.lvc.litematica.integration.selection;

import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import java.nio.file.Path;
import java.util.List;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.model.LvcManifest;

import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;

public final class LvcEditDraftGuardIntegrationTest
{
    private static final Path REPOSITORY = Path.of("build", "draft-guard", "repo");
    private static final Path OTHER_REPOSITORY = Path.of("build", "draft-guard", "other");

    private LvcEditDraftGuardIntegrationTest()
    {
    }

    public static void runAll()
    {
        run("an unchanged edit draft does not block repository changes",
                LvcEditDraftGuardIntegrationTest::unchangedDraftDoesNotBlock);
        run("a changed subregion draft blocks only its own repository",
                LvcEditDraftGuardIntegrationTest::changedRegionDraftBlocksItsRepository);
        run("a changed manual origin draft blocks repository changes",
                LvcEditDraftGuardIntegrationTest::changedManualOriginDraftBlocks);
        run("cancelling the draft releases the block",
                LvcEditDraftGuardIntegrationTest::cancellingDraftReleasesBlock);
    }

    private static void unchangedDraftDoesNotBlock()
    {
        startRegionDraft();
        assertFalse(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY), "fresh subregion draft");
        startOriginDraft();
        assertFalse(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY), "fresh manual origin draft");
        LvcSubRegionEditSession.clear();
    }

    private static void changedRegionDraftBlocksItsRepository()
    {
        AreaSelection selection = startRegionDraft();
        Box box = selection.getAllSubRegionBoxes().getFirst();
        BlockPos originalCorner = box.getPos2();
        box.setPos2(originalCorner.offset(2, 0, 0));
        assertTrue(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY), "resized draft");
        assertTrue(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY.resolve("..").resolve("repo")),
                "same repository through another path");
        assertFalse(LvcSubRegionEditSession.hasChangedDraftFor(OTHER_REPOSITORY), "other repository");

        BlockPos first = box.getPos1();
        box.setPos1(originalCorner);
        box.setPos2(first);
        assertFalse(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY),
                "draft dragged back to the same bounds with swapped corners");
        LvcSubRegionEditSession.clear();
    }

    private static void changedManualOriginDraftBlocks()
    {
        AreaSelection selection = startOriginDraft();
        selection.setExplicitOrigin(new BlockPos(-4, 70, 8));
        assertTrue(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY), "moved manual origin");
        LvcSubRegionEditSession.clear();
    }

    private static void cancellingDraftReleasesBlock()
    {
        AreaSelection selection = startRegionDraft();
        selection.getAllSubRegionBoxes().getFirst().setPos1(new BlockPos(0, 0, 0));
        assertTrue(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY), "changed draft before cancel");
        LvcSubRegionEditSession.clear();
        assertFalse(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY), "after world unload clear");

        selection = startOriginDraft();
        selection.setExplicitOrigin(new BlockPos(1, 2, 3));
        LvcSubRegionEditSession.discardManualOriginDraft(REPOSITORY);
        assertFalse(LvcSubRegionEditSession.hasChangedDraftFor(REPOSITORY), "after discarding the origin draft");
    }

    private static AreaSelection startRegionDraft()
    {
        LvcManifest.Region region = new LvcManifest.Region("Storage", List.of(2, 3, 4), List.of(5, 6, 7));
        LvcTransientSubRegionSelection.WorldBounds bounds =
                LvcTransientSubRegionSelection.worldBounds(region, LvcPlacementFrame.at(new LvcIntPosition(100, 64, -20)));
        JsonArray boxes = new JsonArray();
        boxes.add(new Box(bounds.min(), bounds.max(), region.name()).toJson());
        JsonObject json = new JsonObject();
        json.add("boxes", boxes);
        AreaSelection selection = AreaSelection.fromJson(json);
        LvcSubRegionEditSession.startEdit(REPOSITORY, null, "Draft",
                LvcSubRegionEditSession.EditTarget.SUB_REGION, "Storage", selection);
        return selection;
    }

    private static AreaSelection startOriginDraft()
    {
        AreaSelection selection = new AreaSelection();
        selection.setExplicitOrigin(new BlockPos(100, 64, -20));
        LvcSubRegionEditSession.startEdit(REPOSITORY, null, "Draft",
                LvcSubRegionEditSession.EditTarget.MANUAL_ORIGIN, null, selection);
        return selection;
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
        finally
        {
            LvcSubRegionEditSession.clear();
        }
    }

    private static void assertTrue(boolean condition, String message)
    {
        if (!condition)
        {
            throw new AssertionError(message);
        }
    }

    private static void assertFalse(boolean condition, String message)
    {
        assertTrue(!condition, message);
    }
}
