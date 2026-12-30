package me.arnavpmr.lvc.litematica.gui;

import java.util.List;
import net.minecraft.client.input.MouseButtonEvent;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcActionMenu;

import fi.dy.masa.malilib.gui.widgets.WidgetBase;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;

class WidgetLvcUnsavedChangesRow extends WidgetBase
{
    static final int HEIGHT = 18;
    private static final int TEXT_PADDING = 4;
    private static final int BACKGROUND = 0xA0202838;
    private static final int HOVER_BACKGROUND = 0xA0405070;
    private static final int TEXT_COLOR = 0xFFFFD36A;
    private static final int IDLE_TEXT_COLOR = 0xFF8A8A8A;
    private static final int SELECTED_OUTLINE = 0xFFE0E0E0;
    private static final GuiLvcProjectButtonType[] MENU_ACTIONS = {
            GuiLvcProjectButtonType.SAVE_VERSION,
            GuiLvcProjectButtonType.VIEW_CHANGES,
            GuiLvcProjectButtonType.DISCARD_CHANGES,
            GuiLvcProjectButtonType.CLEAR_AREA
    };

    private final GuiLvcProjectManager gui;

    private final LvcDoubleClickTracker<WidgetLvcUnsavedChangesRow> doubleClicks = new LvcDoubleClickTracker<>();

    WidgetLvcUnsavedChangesRow(int x, int y, int width, GuiLvcProjectManager gui)
    {
        super(x, y, width, HEIGHT);
        this.gui = gui;
    }

    @Override
    protected boolean onMouseClickedImpl(MouseButtonEvent click, boolean doubleClick)
    {
        if (click.isRightMouse())
        {
            this.gui.selectUnsavedChanges();
            this.gui.openContextMenu((int) click.x(), (int) click.y(), this.menuEntries(), this.gui::runProjectAction);
            return true;
        }

        if (this.doubleClicks.click(this, click))
        {
            this.gui.runProjectAction(GuiLvcProjectButtonType.VIEW_CHANGES);
            return true;
        }

        this.gui.selectUnsavedChanges();
        return true;
    }

    private List<WidgetLvcActionMenu.Entry<GuiLvcProjectButtonType>> menuEntries()
    {
        return java.util.Arrays.stream(MENU_ACTIONS).map(this::menuEntry).toList();
    }

    private WidgetLvcActionMenu.Entry<GuiLvcProjectButtonType> menuEntry(GuiLvcProjectButtonType type)
    {
        if (type == GuiLvcProjectButtonType.SAVE_VERSION && this.gui.status.nothingToSave())
        {
            String reason = StringUtils.translate("gitmatica.gui.label.project_status.no_changes");
            return new WidgetLvcActionMenu.Entry<>(type, type.getLabel("") + " - " + reason, false, false);
        }

        return new WidgetLvcActionMenu.Entry<>(type, type.getLabel(""),
                type == GuiLvcProjectButtonType.DISCARD_CHANGES || type == GuiLvcProjectButtonType.CLEAR_AREA);
    }

    @Override
    public void render(GuiContext ctx, boolean selected)
    {
        int mouseX = ctx.mouseX();
        int mouseY = ctx.mouseY();
        boolean hovered = this.isMouseOver(mouseX, mouseY);
        RenderUtils.drawRect(ctx, this.x, this.y, this.width, this.height, hovered ? HOVER_BACKGROUND : BACKGROUND);

        if (this.gui.isUnsavedChangesSelected())
        {
            RenderUtils.drawOutline(ctx, this.x, this.y, this.width, this.height, SELECTED_OUTLINE);
        }

        LvcProjectStatus status = this.gui.status;
        String text = StringUtils.translate("gitmatica.gui.label.unsaved_changes_row", status.changesText());
        int color = status.dirtyChunks() > 0 ? TEXT_COLOR : IDLE_TEXT_COLOR;
        this.drawString(ctx, this.x + TEXT_PADDING, this.y + (this.height - this.fontHeight) / 2 + 1, color, text);
    }
}
