package me.arnavpmr.lvc.litematica.gui.widgets;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Group;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Kind;
import me.arnavpmr.lvc.litematica.diff.LvcVerifierDiffGroups.Entry;

import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier;
import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier.BlockMismatch;
import me.arnavpmr.lvc.litematica.integration.verifier.VerifierInventoryPreview;

public interface LvcChangeViewerView
{
    List<Group<Entry>> spatialGroups();

    boolean isGroupVisible(Group<Entry> group);

    boolean isGroupExpanded(BlockPos groupAnchor);

    boolean isKindExpanded(BlockPos groupAnchor, Kind kind);

    boolean isKindVisible(Kind kind);

    void toggleExpanded(LvcChangeEntry entry);

    SchematicVerifier verifier();

    void hideMismatch(BlockMismatch mismatch);

    void openEntryMenu(LvcChangeEntry entry, int mouseX, int mouseY);

    @Nullable
    VerifierInventoryPreview lockedInventoryPreview();
}
