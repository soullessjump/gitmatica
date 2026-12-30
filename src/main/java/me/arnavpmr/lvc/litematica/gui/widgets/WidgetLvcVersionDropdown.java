package me.arnavpmr.lvc.litematica.gui.widgets;

import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;

import fi.dy.masa.malilib.render.GuiContext;

public class WidgetLvcVersionDropdown extends WidgetLvcSearchableListDropdown<LvcCommitInfo>
{
    public WidgetLvcVersionDropdown(int x, int y, int width, int height, int maxVisibleRows, List<LvcCommitInfo> versions,
                                    @Nullable LvcCommitInfo selected, Consumer<LvcCommitInfo> selectionConsumer)
    {
        super(x, y, width, height, maxVisibleRows, versions, selected, selectionConsumer);
    }

    @Override
    protected boolean isValidItem(@Nullable LvcCommitInfo item)
    {
        return item != null;
    }

    @Override
    protected String itemLabel(LvcCommitInfo item)
    {
        return item.shortId() + "  " + item.message();
    }

    @Override
    protected String emptyListText()
    {
        return "-";
    }

    @Override
    protected String noSelectionText()
    {
        return "-";
    }

    @Override
    protected void renderClosedIcon(GuiContext ctx, int x, int y)
    {
    }

    @Override
    protected void renderRowIcon(GuiContext ctx, LvcCommitInfo item, int x, int y)
    {
    }

    @Override
    protected List<String> closedTooltipLines()
    {
        return List.of();
    }

    @Override
    protected int iconSize()
    {
        return 0;
    }
}
