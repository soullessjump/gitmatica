package me.arnavpmr.lvc.litematica.gui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import org.apache.commons.lang3.exception.ExceptionUtils;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.core.git.LvcMergeConflictException;
import me.arnavpmr.lvc.core.git.LvcMergeConflictReport;
import me.arnavpmr.lvc.core.git.LvcMergeSides;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetListLvcMergeRows;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcMergeRow;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcMergeViews;
import me.arnavpmr.lvc.litematica.merge.LvcMergeRow;
import me.arnavpmr.lvc.litematica.merge.LvcMergeScenes;
import me.arnavpmr.lvc.litematica.merge.LvcMergeSession;
import me.arnavpmr.lvc.mc.git.LvcMinecraftBranchMerge;

import fi.dy.masa.malilib.gui.GuiListBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.interfaces.ISelectionListener;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.input.ScanCodes;

/**
 * Lists the conflicts of a merge and lets the player pick a side for each; nothing is written until Merge. Without a
 * merge action it only compares the branches.
 */
public class GuiLvcMergeConflicts extends GuiListBase<LvcMergeRow, WidgetLvcMergeRow, WidgetListLvcMergeRows>
        implements ISelectionListener<LvcMergeRow>
{
    private static final int MARGIN = 10;
    private static final int TOP = 24;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BOTTOM = BUTTON_HEIGHT + 8;
    private static final int MIN_LIST_WIDTH = 130;
    private static final int MAX_LIST_WIDTH = 260;
    private static final int NAVIGATION_WIDTH = 50;
    private static final List<LvcBranchMergeConflictResolution> COLUMNS = List.of(LvcBranchMergeConflictResolution.YOURS,
            LvcBranchMergeConflictResolution.BASE, LvcBranchMergeConflictResolution.INCOMING);

    private final Path repositoryDirectory;
    private final String sourceBranch;
    @Nullable private final MergeAction mergeAction;
    private final Runnable cancelAction;
    private final LvcMergeSession session;
    private final WidgetLvcMergeViews views;
    private final Map<LvcBranchMergeConflictResolution, ButtonGeneric> sideButtons = new EnumMap<>(LvcBranchMergeConflictResolution.class);
    @Nullable private LvcMergeRow selected;
    @Nullable private LvcMergeSides sides;
    @Nullable private CompletableFuture<Listing> listing;
    @Nullable private CompletableFuture<List<BlockPos>> splitCheck;
    @Nullable private ButtonGeneric previousButton;
    @Nullable private ButtonGeneric nextButton;
    @Nullable private ButtonGeneric slotsButton;
    @Nullable private ButtonGeneric mergeButton;
    private boolean handled;

    public GuiLvcMergeConflicts(@Nullable Screen parent, Path repositoryDirectory, String sourceBranch,
                                @Nullable MergeAction mergeAction, Runnable cancelAction)
    {
        super(MARGIN, TOP);
        this.setParent(parent);
        this.useTitleHierarchy = false;
        this.title = StringUtils.translate(mergeAction == null ?
                "gitmatica.gui.title.lvc_merge.compare" : "gitmatica.gui.title.lvc_merge", sourceBranch);
        this.repositoryDirectory = repositoryDirectory;
        this.sourceBranch = sourceBranch;
        this.mergeAction = mergeAction;
        this.cancelAction = cancelAction;
        this.session = new LvcMergeSession(repositoryDirectory);
        this.views = new WidgetLvcMergeViews(this.session);
        this.startListing();
    }

    @Override
    protected int getBrowserWidth()
    {
        return Math.clamp(this.getScreenWidth() / 3 - MARGIN, MIN_LIST_WIDTH, MAX_LIST_WIDTH);
    }

    @Override
    protected int getBrowserHeight()
    {
        return this.getScreenHeight() - TOP - BOTTOM;
    }

    @Override
    protected WidgetListLvcMergeRows createListWidget(int listX, int listY)
    {
        return new WidgetListLvcMergeRows(listX, listY, this.getBrowserWidth(), this.getBrowserHeight(), this.session,
                this.mergeAction == null, this);
    }

    @Override
    protected ISelectionListener<LvcMergeRow> getSelectionListener()
    {
        return this;
    }

    @Override
    public void initGui()
    {
        super.initGui();
        int viewsX = MARGIN + this.getBrowserWidth() + WidgetLvcMergeViews.GAP;
        int viewsY = TOP + BUTTON_HEIGHT + 2;
        this.views.place(viewsX, viewsY, this.getScreenWidth() - MARGIN - viewsX, this.getScreenHeight() - BOTTOM - viewsY);
        this.addWidget(this.views);

        for (int column = 0; column < COLUMNS.size(); column++)
        {
            LvcBranchMergeConflictResolution side = COLUMNS.get(column);
            ButtonGeneric button = new ButtonGeneric(this.views.columnX(column), TOP, this.views.columnWidth(), BUTTON_HEIGHT, "");
            this.sideButtons.put(side, this.addButton(button, (ignored, ignoredMouseButton) ->
            {
                this.choose(side);
                return true;
            }));
        }

        int y = this.getScreenHeight() - BUTTON_HEIGHT - 4;
        this.previousButton = this.addNavigationButton(viewsX, y, "<", -1);
        this.nextButton = this.addNavigationButton(viewsX + 20 + NAVIGATION_WIDTH, y, ">", 1);
        String slots = StringUtils.translate("gitmatica.gui.button.lvc_merge.slots");
        this.slotsButton = this.addButton(new ButtonGeneric(this.nextButton.getX() + 24, y, this.getStringWidth(slots) + 16, BUTTON_HEIGHT, slots,
                "gitmatica.gui.button.lvc_merge.slots.hover"), (ignored, ignoredMouseButton) ->
        {
            this.choose(LvcBranchMergeConflictResolution.SLOTS);
            return true;
        });
        String cancel = StringUtils.translate(this.mergeAction == null ? "gitmatica.gui.button.lvc_merge.close" : "malilib.gui.button.cancel");
        String merge = StringUtils.translate("gitmatica.gui.button.lvc_merge.merge");
        int cancelWidth = this.getStringWidth(cancel) + 20;
        int mergeWidth = this.getStringWidth(merge) + 20;
        int x = this.getScreenWidth() - MARGIN - cancelWidth;
        this.addButton(new ButtonGeneric(x, y, cancelWidth, BUTTON_HEIGHT, cancel), (ignored, ignoredMouseButton) ->
        {
            this.closeGui(true);
            return true;
        });

        if (this.mergeAction != null)
        {
            this.mergeButton = this.addButton(new ButtonGeneric(x - mergeWidth - 4, y, mergeWidth, BUTTON_HEIGHT, merge),
                    (ignored, ignoredMouseButton) ->
                    {
                        this.merge();
                        return true;
                    });
        }

        this.restoreSelection();
        this.updateButtons();
    }

    private ButtonGeneric addNavigationButton(int x, int y, String label, int step)
    {
        ButtonGeneric button = new ButtonGeneric(x, y, 20, BUTTON_HEIGHT, label);
        button.setHoverStrings("gitmatica.gui.button.lvc_change_viewer.preview_" + (step < 0 ? "previous" : "next"));
        return this.addButton(button, (ignored, ignoredMouseButton) ->
        {
            this.views.move(step);
            return true;
        });
    }

    private void restoreSelection()
    {
        List<LvcMergeRow> rows = this.getListWidget().getCurrentEntries();
        int index = this.selected == null ? -1 : rows.indexOf(this.selected);

        if (index >= 0)
        {
            this.getListWidget().setLastSelectedEntry(rows.get(index), index);
        }
    }

    @Override
    public void onSelectionChange(@Nullable LvcMergeRow row)
    {
        this.selected = row;
        this.showSelection();
    }

    private void showSelection()
    {
        if (this.sides != null)
        {
            this.views.show(this.selected, this.lookup());
        }

        this.updateButtons();
    }

    private LvcMergeScenes.Lookup lookup()
    {
        return new LvcMergeScenes.Lookup(this.sides, this.session.report(), this.session.choices());
    }

    private void choose(LvcBranchMergeConflictResolution side)
    {
        if (this.selected == null || this.selected.conflicts().isEmpty() || this.sides == null)
        {
            return;
        }

        this.session.choose(this.selected.conflicts(), side);
        this.getListWidget().refreshEntries();
        this.views.refresh(this.lookup());
        this.checkSplitStructures();

        if (this.session.needsListing() && this.listing == null)
        {
            this.startListing();
        }

        this.updateButtons();
    }

    private void checkSplitStructures()
    {
        this.splitCheck = LvcMergeScenes.findSplitStructures(this.lookup(), this.session.report().conflicts());
    }

    private void startListing()
    {
        Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices = this.session.choices();
        this.listing = CompletableFuture.supplyAsync(() ->
        {
            try
            {
                return new Listing(this.mergeAction == null ?
                        LvcMinecraftBranchMerge.compare(this.repositoryDirectory, this.sourceBranch, choices) :
                        LvcMinecraftBranchMerge.findConflicts(this.repositoryDirectory, this.sourceBranch, choices), choices);
            }
            catch (IOException e)
            {
                throw new UncheckedIOException(e);
            }
        }, Util.backgroundExecutor());
    }

    private void finishBackgroundWork()
    {
        if (this.listing != null && this.listing.isDone())
        {
            this.finishListing();
        }

        if (this.splitCheck != null && this.splitCheck.isDone())
        {
            try
            {
                this.views.setSplitStructures(this.splitCheck.join());
            }
            catch (RuntimeException e)
            {
                LvcDiagnostics.error("merge split-structure check failed", e);
            }

            this.splitCheck = null;
        }
    }

    private void finishListing()
    {
        Listing finished;

        try
        {
            finished = this.listing.join();
        }
        catch (RuntimeException e)
        {
            this.listing = null;
            LvcDiagnostics.error("listing merge conflicts failed repo='{}'", this.repositoryDirectory, e);
            this.giveUpListing(e);
            return;
        }

        this.listing = null;

        if (finished.report().baseCommitId() == null)
        {
            this.giveUpListing(null);
            return;
        }

        this.session.update(finished.report(), finished.choices());
        this.sides = new LvcMergeSides(this.repositoryDirectory, finished.report());

        if (this.session.needsListing())
        {
            this.startListing();
        }

        List<LvcMergeRow> rows = this.session.visibleRows();

        if (this.selected == null || !rows.contains(this.selected))
        {
            this.selected = rows.stream()
                    .filter(row -> switch (row.type())
                    {
                        case GROUP, CONFLICT, AUTOMATIC_GROUP, AUTOMATIC_ENTITIES -> true;
                        default -> false;
                    })
                    .findFirst().orElse(null);
        }

        this.initGui();
        this.checkSplitStructures();
    }

    private void giveUpListing(@Nullable RuntimeException error)
    {
        boolean unrelated = error != null && ExceptionUtils.getRootCause(error) instanceof LvcMergeConflictException conflict &&
                conflict.reason() == LvcMergeConflictException.Reason.NO_MERGE_BASE;
        LvcGuiMessages.show(MessageType.ERROR, unrelated ?
                "gitmatica.error.lvc_merge.no_common_version" : "gitmatica.error.lvc_merge.listing_failed");
        this.mc.schedule(() -> this.closeGui(true));
    }

    private void updateButtons()
    {
        List<LvcMergeConflict> conflicts = this.selected == null ? List.of() : this.selected.conflicts();
        LvcBranchMergeConflictResolution chosen = this.session.commonChoice(conflicts);

        this.sideButtons.forEach((side, button) ->
        {
            button.setDisplayString((side == chosen ? TXT_GREEN + TXT_BOLD : "") + WidgetLvcMergeRow.sideName(side) + TXT_RST);
            button.setEnabled(!conflicts.isEmpty());
        });

        if (this.slotsButton != null)
        {
            this.slotsButton.setEnabled(conflicts.stream().anyMatch(LvcMergeSession::canMergeBySlot));
            this.previousButton.setEnabled(this.views.placeCount() > 1);
            this.nextButton.setEnabled(this.views.placeCount() > 1);
        }

        if (this.mergeButton != null)
        {
            this.mergeButton.setEnabled(this.listing == null && this.session.canMerge());
        }
    }

    private void merge()
    {
        if (this.handled || this.listing != null || !this.session.canMerge())
        {
            return;
        }

        this.handled = true;
        this.closeGui(true);
        this.mergeAction.merge(this.session.report(), this.session.choices());
    }

    // Every other way of leaving the screen, also the ones the game decides, gives the merge up.
    @Override
    public void removed()
    {
        super.removed();

        if (!this.handled)
        {
            this.handled = true;
            this.mc.schedule(this.cancelAction);
        }
    }

    @Override
    public boolean onKeyTyped(KeyEvent input)
    {
        if (input.key() == ScanCodes.SCAN_ESCAPE)
        {
            this.closeGui(true);
            return true;
        }

        return super.onKeyTyped(input);
    }

    @Override
    public void drawContents(GuiContext ctx)
    {
        this.finishBackgroundWork();
        super.drawContents(ctx);
        int y = this.getScreenHeight() - BUTTON_HEIGHT - 4 + 6;
        this.drawString(ctx, LvcGuiText.ellipsizeToWidth(this.statusText(), this.getBrowserWidth(), this::getStringWidth),
                MARGIN + 2, y, 0xFFF0F0F0);

        if (this.views.placeCount() > 0)
        {
            String place = this.views.placeNumber() + " / " + this.views.placeCount();
            this.drawString(ctx, place, this.previousButton.getX() + 20 + (NAVIGATION_WIDTH - this.getStringWidth(place)) / 2, y, 0xFFF0F0F0);
        }
    }

    @Override
    public void drawHoveredWidget(GuiContext ctx)
    {
        super.drawHoveredWidget(ctx);
        ctx.nextStratum();
        this.getListWidget().renderHoveredInventories(ctx);
    }

    private String statusText()
    {
        LvcMergeConflictReport report = this.session.report();

        if (this.listing != null || report == null)
        {
            return StringUtils.translate("gitmatica.gui.label.lvc_merge.listing");
        }

        if (this.session.visibleRows().isEmpty())
        {
            return StringUtils.translate("gitmatica.gui.label.lvc_merge.same");
        }

        int open = this.session.openConflicts(report.conflicts());
        int total = this.session.choiceCount(report.conflicts());

        if (this.mergeAction == null && total == 0)
        {
            return StringUtils.translate("gitmatica.gui.label.lvc_merge.no_conflicts");
        }

        String key = report.complete() ? "chosen" : "chosen_incomplete";
        return StringUtils.translate("gitmatica.gui.label.lvc_merge." + key, total - open, total);
    }

    private record Listing(LvcMergeConflictReport report, Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices)
    {
    }

    @FunctionalInterface
    public interface MergeAction
    {
        void merge(LvcMergeConflictReport report, Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices);
    }
}
