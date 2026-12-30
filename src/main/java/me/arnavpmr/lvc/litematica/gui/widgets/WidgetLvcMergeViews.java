package me.arnavpmr.lvc.litematica.gui.widgets;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.litematica.gui.LvcGuiText;
import me.arnavpmr.lvc.litematica.merge.LvcMergeConflictText;
import me.arnavpmr.lvc.litematica.merge.LvcMergeRow;
import me.arnavpmr.lvc.litematica.merge.LvcMergeScenes;
import me.arnavpmr.lvc.litematica.merge.LvcMergeSession;
import me.arnavpmr.lvc.mc.preview.LvcPreviewRenderState;
import me.arnavpmr.lvc.mc.preview.LvcPreviewRenderer;
import me.arnavpmr.lvc.mc.preview.LvcPreviewScene;
import me.arnavpmr.lvc.mc.preview.LvcPreviewStop;

import fi.dy.masa.malilib.gui.widgets.WidgetBase;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;

/**
 * Yours, Base and Incoming side by side with the merge result below, all seen from the same angle. What has no
 * place in the world is compared in words instead.
 */
public class WidgetLvcMergeViews extends WidgetBase
{
    public static final int GAP = 4;
    private static final int COLUMNS = 3;
    private static final int TEXT_COLOR = 0xFFC0C0C0;
    private static final int WARNING_COLOR = 0xFFFFAA40;
    private static final int SPLIT_SHOWN = 3;
    private static final float BLOCKS_ACROSS = 26.0F;
    private static final float MIN_ZOOM = 0.5F;
    private static final float ZOOM_STEP = 1.2F;

    private final LvcMergeSession session;
    private List<Place> places = List.of();
    private Map<String, Map<BlockPos, LvcMergeConflict>> conflicts = Map.of();
    private Map<String, Map<BlockPos, Integer>> automaticColors = Map.of();
    private List<BlockPos> splitStructures = List.of();
    private int place;
    private float yaw = 35.0F;
    private float pitch = 30.0F;
    private float zoom = 1.0F;
    private boolean dragging;
    private boolean failed;
    private boolean container;
    @Nullable private LvcMergeRow row;
    @Nullable private LvcMergeConflictText.Sides text;
    @Nullable private LvcMergeScenes.Lookup lookup;
    @Nullable private LvcMergeScenes scenes;
    @Nullable private CompletableFuture<LvcMergeScenes> loading;

    public WidgetLvcMergeViews(LvcMergeSession session)
    {
        super(0, 0, 0, 0);
        this.session = session;
    }

    public void place(int x, int y, int width, int height)
    {
        this.setPosition(x, y);
        this.width = width;
        this.height = height;
        this.dragging = false;
    }

    public int columnX(int column)
    {
        return this.x + column * (this.columnWidth() + GAP);
    }

    public int columnWidth()
    {
        return (this.width - (COLUMNS - 1) * GAP) / COLUMNS;
    }

    /** Shows what the row is about; null shows a hint. */
    public void show(@Nullable LvcMergeRow row, LvcMergeScenes.Lookup lookup)
    {
        boolean sameRow = row != null && row.equals(this.row);
        this.row = row;
        this.lookup = lookup;
        this.text = row == null ? null : row.conflicts().size() == 1 ? LvcMergeConflictText.sides(row.conflicts().getFirst()) :
                row.type() == LvcMergeRow.Type.AUTOMATIC_ENTITIES ? LvcMergeConflictText.sides(row.automaticEntities().getFirst().sides()) : null;
        this.container = row != null && row.conflicts().size() == 1 && LvcMergeConflictText.inventories(row.conflicts().getFirst()) != null;
        this.conflicts = new TreeMap<>();
        this.automaticColors = new TreeMap<>();

        if (row != null)
        {
            for (LvcMergeConflict conflict : row.conflicts())
            {
                if (conflict instanceof LvcMergeConflict.Block block)
                {
                    this.conflicts.computeIfAbsent(block.siteId(), ignored -> new HashMap<>())
                            .put(LvcMergeSession.blockPos(block.position()), block);
                }
            }

            row.automatic().forEach(change -> this.automaticColors.computeIfAbsent(change.siteId(), ignored -> new HashMap<>())
                    .put(LvcMergeSession.blockPos(change.position()), WidgetLvcMergeRow.sideColor(change.from())));
        }

        List<Place> found = new ArrayList<>();
        this.conflicts.forEach((site, blocks) -> cover(site, blocks, found));
        this.automaticColors.forEach((site, blocks) -> cover(site, blocks, found));
        this.places = found;
        this.place = sameRow ? Math.clamp(this.place, 0, Math.max(0, found.size() - 1)) : 0;
        this.load();
    }

    private static void cover(String site, Map<BlockPos, ?> blocks, List<Place> places)
    {
        BlockPos first = blocks.keySet().stream().min(BlockPos::compareTo).orElseThrow();
        LvcPreviewStop.cover(blocks.keySet(), first).forEach(stop -> places.add(new Place(site, stop)));
    }

    /** Draws the current place again after a choice. */
    public void refresh(LvcMergeScenes.Lookup lookup)
    {
        this.lookup = lookup;
        this.load();
    }

    public void setSplitStructures(List<BlockPos> splitStructures)
    {
        this.splitStructures = splitStructures;
    }

    public int placeCount()
    {
        return this.places.size();
    }

    public int placeNumber()
    {
        return this.place + 1;
    }

    public void move(int step)
    {
        this.place = Math.floorMod(this.place + step, this.places.size());
        this.load();
    }

    private void load()
    {
        this.failed = false;

        if (this.places.isEmpty())
        {
            this.scenes = null;
            this.loading = null;
            return;
        }

        Place shown = this.places.get(this.place);
        Map<BlockPos, LvcMergeConflict> blocks = this.conflicts.getOrDefault(shown.siteId(), Map.of());
        Map<BlockPos, Integer> automatic = this.automaticColors.getOrDefault(shown.siteId(), Map.of());
        Map<BlockPos, Integer> colors = new HashMap<>();
        shown.stop().changes().forEach(pos -> colors.put(pos, blocks.containsKey(pos) ?
                WidgetLvcMergeRow.sideColor(this.session.choice(blocks.get(pos))) : automatic.get(pos)));
        this.loading = LvcMergeScenes.read(this.lookup, shown.siteId(), shown.stop(), colors);
    }

    private void finishLoading()
    {
        if (this.loading == null || !this.loading.isDone())
        {
            return;
        }

        try
        {
            this.scenes = this.loading.join();
        }
        catch (RuntimeException e)
        {
            this.scenes = null;
            this.failed = true;
            LvcDiagnostics.error("merge preview failed", e);
        }

        this.loading = null;
    }

    @Override
    public void render(GuiContext ctx, boolean selected)
    {
        this.finishLoading();

        if (this.scenes != null && this.loading == null && this.scenes.isOutdated())
        {
            this.load();
        }

        if (this.places.isEmpty())
        {
            this.renderText(ctx);
        }
        else
        {
            this.renderScenes(ctx);
        }
    }

    private void renderText(GuiContext ctx)
    {
        if (this.text == null)
        {
            this.drawLines(ctx, List.of(StringUtils.translate("gitmatica.gui.label.lvc_merge.hint")), this.x, this.y, this.width, this.height, TEXT_COLOR);
            return;
        }

        List<List<String>> columns = List.of(this.text.yours(), this.text.base(), this.text.incoming());

        for (int column = 0; column < COLUMNS; column++)
        {
            this.drawPanel(ctx, this.columnX(column), this.y, this.height);
            this.drawLines(ctx, columns.get(column), this.columnX(column) + 4, this.y + 4, this.columnWidth() - 8, this.height - 8, TEXT_COLOR);
        }
    }

    private void renderScenes(GuiContext ctx)
    {
        int panelHeight = this.panelHeight();
        int resultY = this.y + panelHeight + GAP;

        for (int view = 0; view <= COLUMNS; view++)
        {
            int panelX = this.columnX(view % COLUMNS);
            int panelY = view == COLUMNS ? resultY : this.y;
            this.drawPanel(ctx, panelX, panelY, panelHeight);

            if (this.scenes != null)
            {
                LvcPreviewScene scene = this.scenes.all().get(view);
                ctx.addSpecialElement(new LvcPreviewRenderState(view, scene, this.yaw, this.pitch,
                        Math.min(this.fittingScale() * this.zoom, this.maxScale()), panelX + 1, panelY + 1,
                        panelX + this.columnWidth() - 1, panelY + panelHeight - 1, ctx.peekLastScissor()));
            }
        }

        ctx.nextStratum();
        this.drawString(ctx, this.x + 4, resultY + 4, 0xFFFFFFFF, StringUtils.translate("gitmatica.gui.label.lvc_merge.result"));

        if (this.failed)
        {
            this.drawLines(ctx, List.of(StringUtils.translate("gitmatica.gui.label.lvc_change_viewer.preview_failed")),
                    this.x + 4, this.y + 4, this.columnWidth() - 8, panelHeight - 8, TEXT_COLOR);
        }

        this.renderDetails(ctx, this.columnX(1) + 4, resultY, this.columnWidth() * 2 + GAP - 6, panelHeight);
    }

    private void renderDetails(GuiContext ctx, int detailsX, int detailsY, int detailsWidth, int detailsHeight)
    {
        RenderUtils.drawRect(ctx, detailsX - 4, detailsY, detailsWidth + 4, detailsHeight, 0xA0000000);
        int lineY = detailsY + 4;
        int bottom = detailsY + detailsHeight;

        if (!this.splitStructures.isEmpty())
        {
            List<String> shown = this.splitStructures.stream().limit(SPLIT_SHOWN).map(BlockPos::toShortString).toList();
            lineY = this.drawLines(ctx, List.of(StringUtils.translate("gitmatica.gui.label.lvc_merge.split_structures",
                            this.splitStructures.size(), String.join("; ", shown))),
                    detailsX, lineY, detailsWidth, bottom - lineY, WARNING_COLOR) + 2;
        }

        if (this.text == null)
        {
            this.drawLines(ctx, List.of(StringUtils.translate("gitmatica.gui.label.lvc_merge.controls")),
                    detailsX, lineY, detailsWidth, bottom - lineY, TEXT_COLOR);
            return;
        }

        List<String> lines = new ArrayList<>();
        lines.add(sideLine("yours", this.text.yours()));
        lines.add(sideLine("base", this.text.base()));
        lines.add(sideLine("incoming", this.text.incoming()));

        if (this.container)
        {
            lines.add(StringUtils.translate("gitmatica.gui.label.lvc_merge.hover_container"));
        }

        this.drawLines(ctx, lines, detailsX, lineY, detailsWidth, bottom - lineY, TEXT_COLOR);
    }

    private static String sideLine(String side, List<String> lines)
    {
        return StringUtils.translate("gitmatica.gui.button.lvc_project.merge_accept_" + side) + ": " + String.join(", ", lines);
    }

    private void drawPanel(GuiContext ctx, int panelX, int panelY, int panelHeight)
    {
        RenderUtils.drawRect(ctx, panelX, panelY, this.columnWidth(), panelHeight, 0xFF181C20);
        RenderUtils.drawOutline(ctx, panelX, panelY, this.columnWidth(), panelHeight, 0xFF999999);
    }

    private int drawLines(GuiContext ctx, List<String> lines, int textX, int textY, int textWidth, int textHeight, int color)
    {
        int bottom = textY + textHeight;

        for (String line : lines)
        {
            for (String part : LvcGuiText.wrapTextToWidth(line, textWidth, this::getStringWidth))
            {
                if (textY + this.fontHeight > bottom)
                {
                    return textY;
                }

                this.drawString(ctx, textX, textY, color, part);
                textY += this.fontHeight + 1;
            }
        }

        return textY;
    }

    private int panelHeight()
    {
        return (this.height - GAP) / 2;
    }

    private float fittingScale()
    {
        return Math.min(this.columnWidth(), this.panelHeight()) / BLOCKS_ACROSS;
    }

    private float maxScale()
    {
        return LvcPreviewRenderer.maxScale(this.mc.getWindow().getGuiScale());
    }

    @Override
    protected boolean onMouseClickedImpl(MouseButtonEvent click, boolean doubleClick)
    {
        this.dragging = click.isLeftMouse() && !this.places.isEmpty();
        return true;
    }

    @Override
    public void onMouseReleasedImpl(MouseButtonEvent click)
    {
        this.dragging = false;
    }

    @Override
    public boolean onMouseDragged(MouseButtonEvent click, double dragX, double dragY)
    {
        if (!this.dragging)
        {
            return false;
        }

        this.yaw = Mth.wrapDegrees(this.yaw + (float) dragX);
        this.pitch = Math.clamp(this.pitch + (float) dragY, -90.0F, 90.0F);
        return true;
    }

    @Override
    public boolean onMouseScrolledImpl(double mouseX, double mouseY, double horizontalAmount, double verticalAmount)
    {
        float zoomed = this.zoom * (float) Math.pow(ZOOM_STEP, verticalAmount);
        this.zoom = Math.clamp(zoomed, MIN_ZOOM, Math.max(1.0F, this.maxScale() / this.fittingScale()));
        return true;
    }

    private record Place(String siteId, LvcPreviewStop stop)
    {
    }
}
