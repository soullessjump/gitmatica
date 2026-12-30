package me.arnavpmr.lvc.litematica.gui.widgets;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.litematica.compare.LvcSchematicOverrideTarget;
import me.arnavpmr.lvc.litematica.diff.LvcVerifierDiffGroups.Entry;
import me.arnavpmr.lvc.litematica.preview.LvcChangeScenes;
import me.arnavpmr.lvc.mc.preview.LvcPreviewRenderState;
import me.arnavpmr.lvc.mc.preview.LvcPreviewRenderer;
import me.arnavpmr.lvc.mc.preview.LvcPreviewStop;

import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier.BlockMismatch;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.widgets.WidgetBase;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;

/** Draws the surroundings of the selected changes; drag to turn, scroll to zoom. */
public class WidgetLvcChangePreview extends WidgetBase
{
    private static final int MIN_WIDTH = 120;
    private static final int MAX_WIDTH = 320;
    private static final int GAP = 4;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_HEIGHT = BUTTON_HEIGHT + 2;
    private static final float BLOCKS_ACROSS = 26.0F;
    private static final float MIN_ZOOM = 0.5F;
    private static final float ZOOM_STEP = 1.2F;

    // Null until the player shows or hides the preview; their choice then holds until the game closes.
    @Nullable private static Boolean chosenVisible;

    private Map<BlockPos, BlockMismatch> changes = Map.of();
    private List<LvcPreviewStop> stops = List.of();
    private int stop;
    private float yaw = 35.0F;
    private float pitch = 30.0F;
    private float zoom = 1.0F;
    private boolean showSchematic;
    private boolean dragging;
    private boolean visible;
    private boolean hovered;
    @Nullable private SchematicPlacement placement;
    @Nullable private LvcSchematicOverrideTarget comparedBlocks;
    @Nullable private LvcChangeScenes scenes;
    @Nullable private CompletableFuture<LvcChangeScenes> loading;
    @Nullable private ButtonGeneric worldButton;
    @Nullable private ButtonGeneric schematicButton;
    @Nullable private ButtonGeneric previousButton;
    @Nullable private ButtonGeneric nextButton;

    public WidgetLvcChangePreview()
    {
        super(0, 0, 0, 0);
    }

    /** The width the preview takes beside the list, or 0 while it is hidden. */
    public static int widthBeside(int listWidth, int availableWidth)
    {
        int width = Math.clamp(availableWidth / 3, MIN_WIDTH, MAX_WIDTH) + GAP;
        boolean visible = chosenVisible != null ? chosenVisible : listWidth + width <= availableWidth;
        return visible ? width : 0;
    }

    public static void setVisible(boolean visible)
    {
        chosenVisible = visible;
    }

    public void addTo(GuiBase gui, int right, int y, int widthBeside, int height)
    {
        this.visible = widthBeside > 0;
        this.dragging = false;
        this.hovered = false;

        if (!this.visible)
        {
            return;
        }

        this.width = widthBeside - GAP;
        this.height = height - 2 * ROW_HEIGHT;
        this.setPosition(right - this.width, y);
        gui.addWidget(this);

        int half = (this.width - 2) / 2;
        int rowY = y + this.height + 2;
        this.worldButton = this.addButton(gui, this.x, rowY, half,
                StringUtils.translate("gitmatica.gui.button.lvc_change_viewer.preview_world"), () -> this.showSchematic = false);
        this.schematicButton = this.addButton(gui, this.x + this.width - half, rowY, half,
                StringUtils.translate("gitmatica.gui.button.lvc_change_viewer.preview_schematic"), () -> this.showSchematic = true);
        rowY += ROW_HEIGHT;
        this.previousButton = this.addButton(gui, this.x, rowY, 20, "<", () -> this.goTo(this.stop - 1));
        this.nextButton = this.addButton(gui, this.x + this.width - 20, rowY, 20, ">", () -> this.goTo(this.stop + 1));
        this.previousButton.setHoverStrings("gitmatica.gui.button.lvc_change_viewer.preview_previous");
        this.nextButton.setHoverStrings("gitmatica.gui.button.lvc_change_viewer.preview_next");
        this.updateButtons();
    }

    public void show(SchematicPlacement placement, @Nullable LvcSchematicOverrideTarget comparedBlocks, List<Entry> entries)
    {
        Map<BlockPos, BlockMismatch> shown = new HashMap<>();

        if (this.visible)
        {
            entries.forEach(entry -> entry.positions().forEach(pos -> shown.putIfAbsent(pos, entry.mismatch())));
        }

        if (!shown.keySet().equals(this.changes.keySet()))
        {
            this.stops = LvcPreviewStop.cover(shown.keySet(),
                    this.mc.player != null ? this.mc.player.blockPosition() : BlockPos.ZERO);
            this.stop = 0;
        }

        this.placement = placement;
        this.comparedBlocks = comparedBlocks;
        this.changes = shown;
        this.load();
    }

    public boolean isInUse()
    {
        return this.hovered || this.dragging;
    }

    private void goTo(int index)
    {
        this.stop = Math.floorMod(index, this.stops.size());
        this.load();
    }

    private void load()
    {
        if (this.stops.isEmpty() || this.placement == null || this.mc.level == null)
        {
            this.scenes = null;
            this.loading = null;
        }
        else
        {
            this.loading = LvcChangeScenes.read(this.mc.level, this.placement, this.comparedBlocks,
                    this.stops.get(this.stop), this.changes);
        }

        this.updateButtons();
    }

    // Keeps the last picture until the next one is ready, so that moving on does not flicker.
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
            LvcDiagnostics.error("change preview failed min={}", this.stops.get(this.stop).min(), e);
        }

        this.loading = null;
    }

    private ButtonGeneric addButton(GuiBase gui, int x, int y, int width, String label, Runnable action)
    {
        return gui.addButton(new ButtonGeneric(x, y, width, BUTTON_HEIGHT, label), (ignored, ignoredMouseButton) ->
        {
            action.run();
            this.updateButtons();
            return true;
        });
    }

    private void updateButtons()
    {
        if (this.nextButton != null)
        {
            this.worldButton.setEnabled(this.showSchematic);
            this.schematicButton.setEnabled(!this.showSchematic);
            this.previousButton.setEnabled(this.stops.size() > 1);
            this.nextButton.setEnabled(this.stops.size() > 1);
        }
    }

    @Override
    public void render(GuiContext ctx, boolean selected)
    {
        this.hovered = this.isMouseOver(ctx.mouseX(), ctx.mouseY());
        this.finishLoading();

        if (this.scenes != null && this.loading == null && this.scenes.isOutdated())
        {
            this.load();
        }

        RenderUtils.drawRect(ctx, this.x, this.y, this.width, this.height, 0xFF181C20);

        if (this.scenes != null)
        {
            ctx.addSpecialElement(new LvcPreviewRenderState(0, this.showSchematic ? this.scenes.schematic() : this.scenes.world(),
                    this.yaw, this.pitch, Math.min(this.fittingScale() * this.zoom, this.maxScale()), this.x, this.y,
                    this.x + this.width, this.y + this.height, ctx.peekLastScissor()));
        }

        ctx.nextStratum();
        RenderUtils.drawOutline(ctx, this.x, this.y, this.width, this.height, 0xFF999999);

        if (this.stops.isEmpty())
        {
            this.drawMessage(ctx, "gitmatica.gui.label.lvc_change_viewer.preview_empty");
            return;
        }

        if (this.scenes == null && this.loading == null)
        {
            this.drawMessage(ctx, "gitmatica.gui.label.lvc_change_viewer.preview_failed");
        }
        else if (this.scenes != null && this.scenes.incomplete())
        {
            this.drawMessage(ctx, "gitmatica.gui.label.lvc_change_viewer.preview_not_loaded");
        }

        this.drawCenteredString(ctx, this.x + this.width / 2, this.y + this.height + 2 + ROW_HEIGHT + 6, 0xFFFFFFFF,
                (this.stop + 1) + " / " + this.stops.size());
    }

    private void drawMessage(GuiContext ctx, String key)
    {
        int lineY = this.y + 4;

        for (FormattedCharSequence line : this.textRenderer.split(Component.translatable(key), this.width - 8))
        {
            ctx.drawString(line, this.x + 4, lineY, 0xFFC0C0C0);
            lineY += this.fontHeight + 1;
        }
    }

    private float fittingScale()
    {
        return Math.min(this.width, this.height) / BLOCKS_ACROSS;
    }

    private float maxScale()
    {
        return LvcPreviewRenderer.maxScale(this.mc.getWindow().getGuiScale());
    }

    @Override
    protected boolean onMouseClickedImpl(MouseButtonEvent click, boolean doubleClick)
    {
        this.dragging = click.isLeftMouse();
        return true;
    }

    @Override
    public void onMouseReleasedImpl(MouseButtonEvent click)
    {
        this.dragging = false;
    }

    // Keeps turning while the button is held, also once the mouse has left the preview.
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
}
