package me.arnavpmr.lvc.litematica.gui.widgets;

import javax.annotation.Nullable;
import net.minecraft.client.input.MouseButtonEvent;

import me.arnavpmr.lvc.core.git.LvcCommitGraph;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.litematica.gui.LvcGuiText;

import me.arnavpmr.lvc.litematica.gui.GitmaticaIcons;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.widgets.WidgetListEntryBase;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;

public class WidgetLvcCommitHistoryEntry extends WidgetListEntryBase<LvcCommitInfo>
{
    private static final int TITLE_MAX_WIDTH = 132;
    private static final int AUTHOR_MAX_WIDTH = 72;
    private static final int UNDO_BUTTON_SIZE = 16;
    private static final int UNDO_ICON_SIZE = 12;
    private static final int HASH_SCROLLBAR_GUTTER = 9;
    private static final int UNDO_SCROLLBAR_INSET = 20;
    private static final int GRAPH_LEFT = 2;
    private static final int LANE_WIDTH = 8;
    private static final int TAG_MAX_WIDTH = 70;
    private static final int BRANCH_TAG_COLOR = 0xFF66DD66;
    private static final int REMOTE_TAG_COLOR = 0xFF66AAFF;
    private static final int[] LANE_COLORS = {0xFF55CC55, 0xFF55AAFF, 0xFFFFAA33, 0xFFDD66DD, 0xFF55DDDD, 0xFFFF6666};

    private final WidgetLvcCommitHistoryList list;
    private final boolean isOdd;
    @Nullable private final ButtonGeneric undoButton;

    public WidgetLvcCommitHistoryEntry(int x, int y, int width, int height, boolean isOdd,
                                       LvcCommitInfo entry, int listIndex,
                                       WidgetLvcCommitHistoryList list)
    {
        super(x, y, width, height, entry, listIndex);
        this.list = list;
        this.isOdd = isOdd;

        if (this.list.canUndo(entry))
        {
            int buttonX = x + width - UNDO_SCROLLBAR_INSET;
            ButtonGeneric button = new ButtonGeneric(buttonX, y + 1, UNDO_BUTTON_SIZE, UNDO_BUTTON_SIZE, "",
                    StringUtils.translate("gitmatica.gui.label.lvc_project.delete_latest_version"));
            this.undoButton = this.addButton(button, (ignored, ignoredMouseButton) -> { this.list.undo(entry); return true; });
        }
        else
        {
            this.undoButton = null;
        }
    }

    @Override
    public boolean canSelectAt(MouseButtonEvent click)
    {
        return (this.undoButton == null || click.x() < this.undoButton.getX()) && super.canSelectAt(click);
    }

    @Override
    public void render(GuiContext ctx, boolean selected)
    {
        int mouseX = ctx.mouseX();
        int mouseY = ctx.mouseY();
        int color = this.isOdd ? 0xA0101010 : 0xA0303030;

        if (selected || this.isMouseOver(mouseX, mouseY))
        {
            color = 0xA0707070;
        }

        RenderUtils.drawRect(ctx, this.x, this.y, this.width, this.height, color);

        if (selected)
        {
            RenderUtils.drawOutline(ctx, this.x, this.y, this.width, this.height, 0xFFE0E0E0);
        }

        this.drawCommitText(ctx);
        super.render(ctx, selected);

        if (this.undoButton != null)
        {
            int iconX = this.undoButton.getX() + (UNDO_BUTTON_SIZE - UNDO_ICON_SIZE) / 2;
            int iconY = this.undoButton.getY() + (UNDO_BUTTON_SIZE - UNDO_ICON_SIZE) / 2;
            GitmaticaIcons.UNDO.renderScaledAt(ctx, iconX, iconY, UNDO_ICON_SIZE, UNDO_ICON_SIZE);
        }
    }

    private int drawGraph(GuiContext ctx)
    {
        LvcCommitGraph graph = this.list.graph();
        int lanes = graph.laneCount();

        if (lanes == 0)
        {
            return this.x + 4;
        }

        LvcCommitGraph.Row row = graph.row(this.entry.id());
        int top = this.y;
        int mid = this.y + this.height / 2;
        int bottom = this.y + this.height;

        for (LvcCommitGraph.Edge edge : row.top())
        {
            drawLine(ctx, this.laneX(edge.from()), top, this.laneX(edge.to()), mid, laneColor(edge.from() == row.lane() ? row.lane() : edge.from()));
        }

        for (LvcCommitGraph.Edge edge : row.bottom())
        {
            drawLine(ctx, this.laneX(edge.from()), mid, this.laneX(edge.to()), bottom, laneColor(edge.to()));
        }

        int nodeX = this.laneX(row.lane());

        if (this.list.isHead(this.entry))
        {
            RenderUtils.drawRect(ctx, nodeX - 3, mid - 3, 7, 7, 0xFFFFFFFF);
        }

        RenderUtils.drawRect(ctx, nodeX - 2, mid - 2, 5, 5, laneColor(row.lane()));
        int x = this.x + GRAPH_LEFT + lanes * LANE_WIDTH + 2;

        if (this.list.isHead(this.entry))
        {
            x = this.drawTag(ctx, x, StringUtils.translate("gitmatica.gui.label.history.world"), 0xFFFFFFFF);
        }

        for (String ref : this.entry.refs())
        {
            x = this.drawTag(ctx, x, ref, ref.contains("/") ? REMOTE_TAG_COLOR : BRANCH_TAG_COLOR);
        }

        return x;
    }

    private int drawTag(GuiContext ctx, int x, String text, int color)
    {
        String clipped = LvcGuiText.ellipsizeToWidth(text, TAG_MAX_WIDTH, this::getStringWidth);
        int width = this.getStringWidth(clipped) + 4;
        RenderUtils.drawOutline(ctx, x, this.y + 3, width, this.height - 6, color);
        this.drawString(ctx, x + 2, this.y + 5, color, clipped);
        return x + width + 3;
    }

    private int laneX(int lane)
    {
        return this.x + GRAPH_LEFT + lane * LANE_WIDTH + LANE_WIDTH / 2;
    }

    private static int laneColor(int lane)
    {
        return LANE_COLORS[Math.floorMod(lane, LANE_COLORS.length)];
    }

    private static void drawLine(GuiContext ctx, int x1, int y1, int x2, int y2, int color)
    {
        if (x1 == x2)
        {
            RenderUtils.drawRect(ctx, x1, Math.min(y1, y2), 1, Math.abs(y2 - y1), color);
            return;
        }

        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));

        for (int k = 0; k <= steps; k++)
        {
            RenderUtils.drawRect(ctx, x1 + (x2 - x1) * k / steps, y1 + (y2 - y1) * k / steps, 1, 1, color);
        }
    }

    private void drawCommitText(GuiContext ctx)
    {
        int textX = this.drawGraph(ctx);
        int textY = this.y + 5;
        int hashRightX = this.undoButton != null ?
                this.undoButton.getX() - 4 :
                this.x + this.width - HASH_SCROLLBAR_GUTTER;
        int hashWidth = this.getStringWidth(this.entry.shortId());
        int hashX = hashRightX - hashWidth;
        int availableTextWidth = Math.max(20, hashX - textX - 6);
        String author = " " + this.entry.author();
        int authorMaxWidth = Math.min(AUTHOR_MAX_WIDTH, availableTextWidth);
        String clippedAuthor = LvcGuiText.ellipsizeToWidth(author, authorMaxWidth, this::getStringWidth);
        int clippedAuthorWidth = this.getStringWidth(clippedAuthor);
        int titleMaxWidth = Math.min(TITLE_MAX_WIDTH, Math.max(0, availableTextWidth - clippedAuthorWidth));
        String clippedTitle = titleMaxWidth > 0 ?
                LvcGuiText.ellipsizeToWidth(this.entry.message(), titleMaxWidth, this::getStringWidth) : "";

        this.drawString(ctx, textX, textY, 0xFFFFFFFF, clippedTitle);
        this.drawString(ctx, textX + this.getStringWidth(clippedTitle), textY, 0xFF7A7A7A, clippedAuthor);
        this.drawString(ctx, hashX, textY, 0xFFFFD36A, this.entry.shortId());
    }
}
