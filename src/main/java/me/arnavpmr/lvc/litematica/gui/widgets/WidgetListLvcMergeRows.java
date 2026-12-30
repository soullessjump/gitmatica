package me.arnavpmr.lvc.litematica.gui.widgets;

import java.util.Collection;
import me.arnavpmr.lvc.litematica.merge.LvcMergeRow;
import me.arnavpmr.lvc.litematica.merge.LvcMergeSession;

import fi.dy.masa.malilib.gui.interfaces.ISelectionListener;
import fi.dy.masa.malilib.gui.widgets.WidgetBase;
import fi.dy.masa.malilib.gui.widgets.WidgetListBase;
import fi.dy.masa.malilib.render.GuiContext;

public class WidgetListLvcMergeRows extends WidgetListBase<LvcMergeRow, WidgetLvcMergeRow>
{
    private final LvcMergeSession session;
    private final boolean compareOnly;

    public WidgetListLvcMergeRows(int x, int y, int width, int height, LvcMergeSession session, boolean compareOnly,
                                  ISelectionListener<LvcMergeRow> selectionListener)
    {
        super(x, y, width, height, selectionListener);
        this.compareOnly = compareOnly;
        this.browserEntryHeight = 18;
        this.session = session;
    }

    @Override
    protected Collection<LvcMergeRow> getAllEntries()
    {
        return this.session.visibleRows();
    }

    // MaLiLib compares the row widget itself with the selected entry, which never matches.
    @Override
    public boolean isSelected(WidgetBase widget)
    {
        return widget instanceof WidgetLvcMergeRow row && row.getEntry().equals(this.getLastSelectedEntry());
    }

    public void renderHoveredInventories(GuiContext ctx)
    {
        for (WidgetBase widget : this.widgets)
        {
            if (widget instanceof WidgetLvcMergeRow row)
            {
                row.renderInventories(ctx);
            }
        }
    }

    @Override
    protected WidgetLvcMergeRow createListEntryWidget(int x, int y, int listIndex, boolean isOdd, LvcMergeRow entry)
    {
        return new WidgetLvcMergeRow(x, y, this.browserEntryWidth, this.browserEntryHeight, isOdd, entry, listIndex, this.session, this.compareOnly,
                () ->
                {
                    this.session.toggleExpanded(entry);
                    this.refreshEntries();
                });
    }
}
