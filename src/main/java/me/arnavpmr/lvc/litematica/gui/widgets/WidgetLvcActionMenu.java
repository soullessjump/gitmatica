package me.arnavpmr.lvc.litematica.gui.widgets;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.input.MouseButtonEvent;

import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.interfaces.IGuiIcon;
import fi.dy.masa.malilib.gui.widgets.WidgetBase;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;

public class WidgetLvcActionMenu<T> extends WidgetBase
{
    private static final int ROW_HEIGHT = 22;
    private static final int ROW_GAP = 4;
    private static final int PANEL_PADDING = 4;
    private static final int BUTTON_TOP_GAP = 4;
    private static final int SCREEN_MARGIN = 10;
    private static final int MIN_WIDTH = 132;
    private static final int WARNING_MARK_WIDTH = 3;
    private static final int WARNING_COLOR = 0xFFE05050;

    private final List<Entry<T>> entries;
    private final Consumer<T> actionConsumer;

    public WidgetLvcActionMenu(int anchorX, int anchorY, int anchorWidth, int anchorHeight, int screenWidth, int screenHeight,
                               List<Entry<T>> entries, Consumer<T> actionConsumer)
    {
        super(0, 0, MIN_WIDTH, getPanelHeight(entries.size()));

        this.entries = List.copyOf(entries);
        this.actionConsumer = actionConsumer;
        this.width = Math.max(anchorWidth, this.getRequiredWidth());
        this.x = Math.clamp(anchorX, SCREEN_MARGIN, Math.max(SCREEN_MARGIN, screenWidth - this.width - SCREEN_MARGIN));
        this.y = this.getPanelY(anchorY, anchorHeight, screenHeight);
    }

    private int getPanelY(int anchorY, int anchorHeight, int screenHeight)
    {
        int yBelow = anchorY + anchorHeight + BUTTON_TOP_GAP;
        return Math.clamp(yBelow, SCREEN_MARGIN, Math.max(SCREEN_MARGIN, screenHeight - this.height - SCREEN_MARGIN));
    }

    @Override
    protected boolean onMouseClickedImpl(MouseButtonEvent click, boolean doubleClick)
    {
        Entry<T> entry = this.getEntryAt((int) click.y());

        if (entry != null && entry.enabled())
        {
            this.actionConsumer.accept(entry.value());
        }

        return true;
    }

    @Override
    public void render(GuiContext ctx, boolean selected)
    {
        int mouseX = ctx.mouseX();
        int mouseY = ctx.mouseY();
        super.render(ctx, selected);
        RenderUtils.drawOutlinedBox(ctx, this.x, this.y, this.width, this.height, 0xF0101010, 0xFFE0E0E0);

        int y = this.y + PANEL_PADDING;

        for (Entry<T> entry : this.entries)
        {
            ButtonGeneric button = new ButtonGeneric(this.x + PANEL_PADDING, y, this.width - PANEL_PADDING * 2, ROW_HEIGHT,
                    entry.label(), (IGuiIcon) null);
            button.setEnabled(entry.enabled());
            button.render(ctx, button.isMouseOver(mouseX, mouseY));

            if (entry.warning())
            {
                RenderUtils.drawRect(ctx, this.x + PANEL_PADDING + 1, y + 1, WARNING_MARK_WIDTH, ROW_HEIGHT - 2, WARNING_COLOR);
            }

            y += ROW_HEIGHT + ROW_GAP;
        }
    }

    private Entry<T> getEntryAt(int mouseY)
    {
        int y = this.y + PANEL_PADDING;

        for (Entry<T> entry : this.entries)
        {
            if (mouseY >= y && mouseY < y + ROW_HEIGHT)
            {
                return entry;
            }

            y += ROW_HEIGHT + ROW_GAP;
        }

        return null;
    }

    private int getRequiredWidth()
    {
        int width = MIN_WIDTH;

        for (Entry<T> entry : this.entries)
        {
            width = Math.max(width, this.getStringWidth(entry.label()) + PANEL_PADDING * 2 + 12);
        }

        return width;
    }

    private static int getPanelHeight(int count)
    {
        return PANEL_PADDING * 2 + count * ROW_HEIGHT + Math.max(0, count - 1) * ROW_GAP;
    }

    public record Entry<T>(T value, String label, boolean warning, boolean enabled)
    {
        public Entry(T value, String label, boolean warning)
        {
            this(value, label, warning, true);
        }
    }
}
