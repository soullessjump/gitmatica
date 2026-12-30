package me.arnavpmr.lvc.litematica.gui.widgets;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.client.input.MouseButtonEvent;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.git.LvcMergeAutoChange;
import me.arnavpmr.lvc.core.git.LvcMergeAutoEntities;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.litematica.gui.GitmaticaIcons;
import me.arnavpmr.lvc.litematica.gui.LvcGuiText;
import me.arnavpmr.lvc.litematica.integration.verifier.VerifierInventoryOverlay;
import me.arnavpmr.lvc.litematica.integration.verifier.VerifierInventorySide;
import me.arnavpmr.lvc.litematica.merge.LvcMergeConflictText;
import me.arnavpmr.lvc.litematica.merge.LvcMergeRow;
import me.arnavpmr.lvc.litematica.merge.LvcMergeSession;

import fi.dy.masa.litematica.gui.Icons;
import fi.dy.masa.malilib.gui.interfaces.IGuiIcon;
import fi.dy.masa.malilib.gui.widgets.WidgetListEntryBase;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;

public class WidgetLvcMergeRow extends WidgetListEntryBase<LvcMergeRow>
{
    private static final int INDENT = 10;
    private static final int ARROW_SPACE = 14;
    private static final int MIXED_COLOR = 0xFFC0C0C0;

    private final LvcMergeSession session;
    private final Runnable toggle;
    private final boolean isOdd;
    private final String label;
    private boolean inventoriesRead;
    @Nullable private LvcMergeConflictText.Inventories inventories;
    @Nullable private VerifierInventorySide merged;

    public WidgetLvcMergeRow(int x, int y, int width, int height, boolean isOdd, LvcMergeRow entry, int listIndex,
                             LvcMergeSession session, boolean compareOnly, Runnable toggle)
    {
        super(x, y, width, height, entry, listIndex);
        this.isOdd = isOdd;
        this.session = session;
        this.toggle = toggle;
        this.label = label(entry, compareOnly);
    }

    public static int sideColor(@Nullable LvcBranchMergeConflictResolution side)
    {
        return switch (side)
        {
            case null -> 0xFFFF6060;
            case YOURS -> 0xFF60B0FF;
            case BASE -> 0xFFC0C0C0;
            case INCOMING -> 0xFF60E060;
            case SLOTS -> 0xFFFFD060;
        };
    }

    public static String sideName(LvcBranchMergeConflictResolution side)
    {
        return StringUtils.translate("gitmatica.gui.button.lvc_project.merge_accept_" + side.name().toLowerCase(Locale.ROOT));
    }

    private static String label(LvcMergeRow row, boolean compareOnly)
    {
        return switch (row.type())
        {
            case STRUCTURE -> StringUtils.translate("gitmatica.gui.label.lvc_merge.section_structure");
            case BLOCKS -> StringUtils.translate("gitmatica.gui.label.lvc_merge.section_blocks", row.conflicts().size());
            case ENTITIES -> StringUtils.translate("gitmatica.gui.label.lvc_merge.section_entities");
            case AUTOMATIC -> StringUtils.translate(compareOnly ?
                    "gitmatica.gui.label.lvc_merge.section_one_side" : "gitmatica.gui.label.lvc_merge.section_automatic",
                    row.automatic().size() + row.automaticEntities().size());
            case GROUP -> StringUtils.translate("gitmatica.gui.label.lvc_merge.group", row.number(), row.conflicts().size());
            case AUTOMATIC_GROUP -> StringUtils.translate("gitmatica.gui.label.lvc_merge.group", row.number(), row.automatic().size());
            case AUTOMATIC_ENTITIES -> LvcMergeConflictText.title(row.automaticEntities().getFirst().sides());
            case CONFLICT, GROUP_CONFLICT, CONTAINER, SLOT -> LvcMergeConflictText.title(row.conflicts().getFirst());
        };
    }

    @Override
    protected boolean onMouseClickedImpl(MouseButtonEvent click, boolean doubleClick)
    {
        if (click.isLeftMouse() && this.isOverArrow(click))
        {
            this.toggle.run();
            return true;
        }

        return super.onMouseClickedImpl(click, doubleClick);
    }

    @Override
    public boolean canSelectAt(MouseButtonEvent click)
    {
        return click.isLeftMouse() && !this.isOverArrow(click) && super.canSelectAt(click);
    }

    private int textX()
    {
        return this.x + 4 + this.entry.type().depth() * INDENT;
    }

    private boolean isOverArrow(MouseButtonEvent click)
    {
        return this.entry.type().expandable() && click.x() < this.textX() + ARROW_SPACE;
    }

    @Override
    public void render(GuiContext ctx, boolean selected)
    {
        int background = selected ? 0xA0707070 : this.isMouseOver(ctx.mouseX(), ctx.mouseY()) ? 0xA0505050 :
                this.isOdd ? 0xA0101010 : 0xA0303030;
        RenderUtils.drawRect(ctx, this.x, this.y, this.width, this.height, background);

        if (selected)
        {
            RenderUtils.drawOutline(ctx, this.x, this.y, this.width, this.height, 0xFFE0E0E0);
        }

        int textX = this.textX();
        int textY = this.y + (this.height - this.fontHeight) / 2 + 1;

        if (this.entry.type().expandable())
        {
            IGuiIcon icon = this.session.isExpanded(this.entry) ? Icons.ARROW_DOWN : GitmaticaIcons.ARROW_RIGHT;
            icon.renderAt(ctx, textX, this.y + (this.height - icon.getHeight()) / 2, true, false);
            textX += ARROW_SPACE;
        }

        boolean open = this.session.openConflicts(this.entry.conflicts()) > 0;
        LvcBranchMergeConflictResolution side = open ? null : this.side();
        String status = side != null ? sideName(side) : this.openText();
        int statusX = this.x + this.width - this.getStringWidth(status) - 4;
        this.drawString(ctx, textX, textY, 0xFFFFFFFF, LvcGuiText.ellipsizeToWidth(this.label, statusX - textX - 4, this::getStringWidth));
        this.drawString(ctx, statusX, textY, side == null && !open ? MIXED_COLOR : sideColor(side), status);
        super.render(ctx, selected);
    }

    @Nullable
    private LvcBranchMergeConflictResolution side()
    {
        if (!this.entry.conflicts().isEmpty())
        {
            return this.session.commonChoice(this.entry.conflicts());
        }

        List<LvcBranchMergeConflictResolution> sides = Stream.concat(
                this.entry.automatic().stream().map(LvcMergeAutoChange::from),
                this.entry.automaticEntities().stream().map(LvcMergeAutoEntities::from)).distinct().toList();
        return sides.size() == 1 ? sides.getFirst() : null;
    }

    private String openText()
    {
        List<LvcMergeConflict> conflicts = this.entry.conflicts();
        int open = this.session.openConflicts(conflicts);
        return conflicts.isEmpty() || open == 0 ? StringUtils.translate("gitmatica.gui.label.lvc_merge.mixed") :
                StringUtils.translate("gitmatica.gui.label.lvc_merge.open", open);
    }

    /** MaLiLib does not tell list rows that they are hovered, so the screen calls this last. */
    public void renderInventories(GuiContext ctx)
    {
        if (!this.isMouseOver(ctx.mouseX(), ctx.mouseY()) || this.entry.conflicts().size() != 1 ||
                this.entry.type().depth() < LvcMergeRow.Type.GROUP_CONFLICT.depth())
        {
            return;
        }

        if (!this.inventoriesRead)
        {
            this.inventoriesRead = true;
            this.inventories = LvcMergeConflictText.inventories(this.entry.conflicts().getFirst());
        }

        if (this.inventories != null)
        {
            VerifierInventoryOverlay.renderMergeTooltip(ctx, this.inventories.pos(), this.inventories.yours(),
                    this.inventories.base(), this.inventories.incoming(), this.mergedInventory(), ctx.mouseX(), ctx.mouseY());
        }
    }

    // Choosing a side makes the rows anew, so what is shown here never gets old.
    @Nullable
    private VerifierInventorySide mergedInventory()
    {
        LvcMergeConflict conflict = this.entry.conflicts().getFirst();
        LvcMergeConflict.Block block = conflict instanceof LvcMergeConflict.Slot slot ? slot.block() : (LvcMergeConflict.Block) conflict;

        if (this.merged == null && this.session.choice(block) == LvcBranchMergeConflictResolution.SLOTS)
        {
            try
            {
                this.merged = LvcMergeConflictText.inventory(this.inventories.pos(), this.session.mergedContainer(block));
            }
            catch (IOException e)
            {
                LvcDiagnostics.warn("Merged container cannot be shown pos={} error='{}'", block.position(), e.getMessage());
            }
        }

        return this.merged;
    }
}
