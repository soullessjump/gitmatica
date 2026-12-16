package me.arnavpmr.lvc.litematica.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Group;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups.Kind;
import me.arnavpmr.lvc.litematica.diff.LvcVerifierDiffGroups.Entry;
import me.arnavpmr.lvc.litematica.gui.widgets.LvcChangeEntry;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcActionMenu;
import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier.BlockMismatch;

import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.StringUtils;

enum LvcChangeEntryMenu
{
    TOGGLE("gitmatica.gui.button.lvc_change_viewer.menu.toggle", false),
    HIDE("gitmatica.gui.button.lvc_change_viewer.menu.hide", true),
    COPY_POSITION("gitmatica.gui.button.lvc_change_viewer.menu.copy_position", false);

    private final String translationKey;
    private final boolean warning;

    LvcChangeEntryMenu(String translationKey, boolean warning)
    {
        this.translationKey = translationKey;
        this.warning = warning;
    }

    static List<WidgetLvcActionMenu.Entry<LvcChangeEntryMenu>> entries(LvcChangeEntry entry)
    {
        List<WidgetLvcActionMenu.Entry<LvcChangeEntryMenu>> entries = new ArrayList<>();

        for (LvcChangeEntryMenu action : values())
        {
            if (action.appliesTo(entry))
            {
                entries.add(new WidgetLvcActionMenu.Entry<>(action, StringUtils.translate(action.translationKey), action.warning));
            }
        }

        return entries;
    }

    private boolean appliesTo(LvcChangeEntry entry)
    {
        return switch (entry.type())
        {
            case GROUP, KIND -> this != COPY_POSITION || entry.groupAnchor() != null;
            case DATA -> this != TOGGLE;
            default -> false;
        };
    }

    void run(GuiLvcChangeViewer viewer, LvcChangeEntry entry)
    {
        switch (this)
        {
            case TOGGLE -> viewer.toggleExpanded(entry);
            case HIDE -> viewer.hideMismatches(mismatches(viewer, entry));
            case COPY_POSITION -> copyPosition(entry);
        }
    }

    private static List<BlockMismatch> mismatches(GuiLvcChangeViewer viewer, LvcChangeEntry entry)
    {
        if (entry.type() == LvcChangeEntry.Type.DATA)
        {
            return entry.mismatch() != null ? List.of(entry.mismatch()) : List.of();
        }

        List<BlockMismatch> mismatches = new ArrayList<>();

        for (Group<Entry> group : viewer.spatialGroups())
        {
            if (!group.anchor().equals(entry.groupAnchor()))
            {
                continue;
            }

            for (Kind kind : Kind.values())
            {
                if ((entry.kind() == null || entry.kind() == kind) && viewer.isKindVisible(kind))
                {
                    group.entries(kind).forEach(data -> mismatches.add(data.mismatch()));
                }
            }
        }

        return mismatches;
    }

    private static void copyPosition(LvcChangeEntry entry)
    {
        BlockPos position = entry.data() != null && !entry.data().positions().isEmpty()
                ? entry.data().positions().getFirst()
                : entry.groupAnchor();

        if (position == null)
        {
            return;
        }

        String text = position.getX() + " " + position.getY() + " " + position.getZ();
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_change_viewer.position_copied", text);
    }
}
