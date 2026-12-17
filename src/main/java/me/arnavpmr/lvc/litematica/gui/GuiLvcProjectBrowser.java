package me.arnavpmr.lvc.litematica.gui;

import me.arnavpmr.lvc.litematica.Gitmatica;
import me.arnavpmr.lvc.core.git.LvcGitRemoteOps;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticProjectOperations;
import me.arnavpmr.lvc.core.semantic.LvcEmptyProjectResult;
import me.arnavpmr.lvc.litematica.project.LvcProjectSelectionStorage;
import me.arnavpmr.lvc.litematica.project.LvcProjectPaths;
import me.arnavpmr.lvc.litematica.project.LvcProjectCatalog;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.LvcFriendlyErrors.Operation;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcProjectRepositoryBrowser;
import me.arnavpmr.lvc.core.LvcReference;
import fi.dy.masa.litematica.gui.GuiMainMenu;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.gui.GuiListBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.button.ButtonBase;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.button.IButtonActionListener;
import fi.dy.masa.malilib.gui.interfaces.ISelectionListener;
import fi.dy.masa.malilib.gui.widgets.WidgetDirectoryEntry;
import fi.dy.masa.malilib.gui.widgets.WidgetFileBrowserBase.DirectoryEntry;
import fi.dy.masa.malilib.gui.widgets.WidgetFileBrowserBase.DirectoryEntryType;
import fi.dy.masa.malilib.interfaces.IConfirmationListener;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.StringUtils;

public class GuiLvcProjectBrowser extends GuiListBase<DirectoryEntry, WidgetDirectoryEntry, WidgetLvcProjectRepositoryBrowser>
        implements ISelectionListener<DirectoryEntry>
{
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_ROW_GAP = 4;
    private static final int BUTTON_BOTTOM_MARGIN = 4;
    private static final int BUTTON_TEXTURE_HORIZONTAL_INSET = 2;
    private final LvcPopupMenuHost popup = new LvcPopupMenuHost();
    private int bottomActionRows = 1;

    public GuiLvcProjectBrowser()
    {
        super(10, 30);
        this.useTitleHierarchy = false;
        this.title = StringUtils.translate("gitmatica.gui.title.lvc_project_browser", Gitmatica.MOD_VERSION);
    }

    @Override
    protected int getBrowserWidth()
    {
        return this.getScreenWidth() - 20;
    }

    @Override
    protected int getBrowserHeight()
    {
        return Math.max(0, this.getBottomButtonY() - BUTTON_ROW_GAP - this.getListY());
    }

    @Override
    public void initGui()
    {
        this.bottomActionRows = this.calculateButtonRows(this.currentButtonTypes());
        super.initGui();
        this.createElements();
    }

    @Override
    public boolean onMouseClicked(MouseButtonEvent click, boolean doubleClick)
    {
        if (this.popup.handleClick(click, doubleClick))
        {
            return true;
        }

        if (click.isRightMouse() && this.openProjectMenu((int) click.x(), (int) click.y()))
        {
            return true;
        }

        return super.onMouseClicked(click, doubleClick);
    }

    @Override
    protected boolean shouldRenderHoverStuff()
    {
        return !this.popup.isOpen() && super.shouldRenderHoverStuff();
    }

    @Override
    public void drawContents(GuiContext ctx)
    {
        super.drawContents(ctx);
        this.popup.render(ctx, ctx.mouseX(), ctx.mouseY());
    }

    private boolean openProjectMenu(int mouseX, int mouseY)
    {
        DirectoryEntry entry = this.getListWidget() != null ? this.getListWidget().selectProjectAt(mouseX, mouseY) : null;

        if (entry == null)
        {
            return false;
        }

        this.popup.open(mouseX, mouseY, this.getScreenWidth(), this.getScreenHeight(), LvcProjectMenuAction.entries(), action ->
        {
            switch (action)
            {
                case OPEN -> this.openSelectedProject();
                case LOAD_AS_PLACEMENT -> LvcProjectPlacementLoader.load(entry.getFullPath(), entry.name());
            }
        });
        return true;
    }

    private void createElements()
    {
        this.createWrappedButtonRow(this.getBottomButtonY(), this.currentButtonTypes());
    }

    private ButtonListener.Type[] currentButtonTypes()
    {
        DirectoryEntry selected = this.getSelectedProjectEntry();

        if (selected != null)
        {
            return new ButtonListener.Type[] {
                    ButtonListener.Type.CLONE_PROJECT,
                    ButtonListener.Type.IMPORT_LITEMATIC,
                    ButtonListener.Type.OPEN_PROJECT,
                    ButtonListener.Type.DELETE_PROJECT,
                    ButtonListener.Type.LITEMATICA_MENU
            };
        }

        return new ButtonListener.Type[] {
                ButtonListener.Type.CLONE_PROJECT,
                ButtonListener.Type.IMPORT_LITEMATIC,
                ButtonListener.Type.LITEMATICA_MENU
        };
    }

    private int createButton(int x, int y, ButtonListener.Type type)
    {
        ButtonGeneric button = new ButtonGeneric(x, y, -1, false, type.translationKey);
        this.addButton(button, new ButtonListener(type, this));
        return button.getWidth() + 2;
    }

    private int calculateButtonRows(ButtonListener.Type[] types)
    {
        int startX = this.getButtonRowLeftX();
        int maxRightX = this.getLeftButtonMaxRightX(types);
        int x = startX;
        int rows = 1;

        for (ButtonListener.Type type : types)
        {
            if (this.shouldAnchorRight(type, types))
            {
                continue;
            }

            int width = this.getButtonWidth(type);

            if (x > startX && x + width > maxRightX)
            {
                rows++;
                x = startX;
            }

            x += width + 2;
        }

        return rows;
    }

    private void createWrappedButtonRow(int startY, ButtonListener.Type[] types)
    {
        int startX = this.getButtonRowLeftX();
        int maxRightX = this.getLeftButtonMaxRightX(types);
        int x = startX;
        int y = startY;

        if (this.shouldAnchorLitematicaMenu(types))
        {
            ButtonListener.Type menu = ButtonListener.Type.LITEMATICA_MENU;
            this.createButton(this.getMetadataButtonRightX() - this.getButtonWidth(menu), startY, menu);
        }

        for (ButtonListener.Type type : types)
        {
            if (this.shouldAnchorRight(type, types))
            {
                continue;
            }

            int width = this.getButtonWidth(type);

            if (x > startX && x + width > maxRightX)
            {
                x = startX;
                y += BUTTON_HEIGHT + BUTTON_ROW_GAP;
            }

            x += this.createButton(x, y, type);
        }
    }

    private int getButtonWidth(ButtonListener.Type type)
    {
        return new ButtonGeneric(0, 0, -1, false, type.translationKey).getWidth();
    }

    private int getLeftButtonMaxRightX(ButtonListener.Type[] types)
    {
        if (this.shouldAnchorLitematicaMenu(types))
        {
            return this.getMetadataButtonRightX() - this.getButtonWidth(ButtonListener.Type.LITEMATICA_MENU) - BUTTON_ROW_GAP;
        }

        return this.getBrowserButtonRightX();
    }

    private int getBrowserPanelRightX()
    {
        return this.getPanelLeftX() + WidgetLvcProjectRepositoryBrowser.getBrowserPanelWidthForTotalWidth(this.getBrowserWidth());
    }

    private int getMetadataPanelRightX()
    {
        return this.getPanelLeftX() + this.getBrowserWidth();
    }

    private int getPanelLeftX()
    {
        return this.getListX();
    }

    private int getButtonRowLeftX()
    {
        return this.getPanelLeftX() - BUTTON_TEXTURE_HORIZONTAL_INSET;
    }

    private int getBrowserButtonRightX()
    {
        return this.getBrowserPanelRightX() + BUTTON_TEXTURE_HORIZONTAL_INSET;
    }

    private int getMetadataButtonRightX()
    {
        return this.getMetadataPanelRightX() + BUTTON_TEXTURE_HORIZONTAL_INSET;
    }

    private boolean shouldAnchorRight(ButtonListener.Type type, ButtonListener.Type[] types)
    {
        return type == ButtonListener.Type.LITEMATICA_MENU && this.shouldAnchorLitematicaMenu(types);
    }

    private boolean shouldAnchorLitematicaMenu(ButtonListener.Type[] types)
    {
        return this.getBrowserWidth() >= 340 && this.hasButton(types, ButtonListener.Type.LITEMATICA_MENU);
    }

    private boolean hasButton(ButtonListener.Type[] types, ButtonListener.Type target)
    {
        for (ButtonListener.Type type : types)
        {
            if (type == target)
            {
                return true;
            }
        }

        return false;
    }

    private int getBottomButtonY()
    {
        return this.getScreenHeight() - BUTTON_BOTTOM_MARGIN - this.getButtonRowsHeight(this.bottomActionRows);
    }

    private int getButtonRowsHeight(int rows)
    {
        return rows * BUTTON_HEIGHT + Math.max(0, rows - 1) * BUTTON_ROW_GAP;
    }

    private void reCreateGuiElements()
    {
        this.clearWidgets();
        this.createElements();
    }

    @Override
    @Nullable
    protected ISelectionListener<DirectoryEntry> getSelectionListener()
    {
        return this;
    }

    @Override
    public void onSelectionChange(@Nullable DirectoryEntry entry)
    {
        this.reCreateGuiElements();
    }

    @Override
    protected WidgetLvcProjectRepositoryBrowser createListWidget(int listX, int listY)
    {
        WidgetLvcProjectRepositoryBrowser list = new WidgetLvcProjectRepositoryBrowser(listX, listY, 100, 100, this.getSelectionListener());
        list.setDoubleClickListener(entry -> this.openSelectedProject());
        return list;
    }

    @Nullable
    private DirectoryEntry getSelectedProjectEntry()
    {
        if (this.getListWidget() == null)
        {
            return null;
        }

        DirectoryEntry entry = this.getListWidget().getLastSelectedEntry();
        return entry != null && entry.type() == DirectoryEntryType.FILE ? entry : null;
    }

    private void openSelectedProject()
    {
        DirectoryEntry entry = this.getSelectedProjectEntry();

        if (entry == null)
        {
            this.addMessage(MessageType.INFO, "gitmatica.message.lvc_project_manager.no_project_selected");
            return;
        }

        GuiBase.openGui(new GuiLvcProjectManager(entry.getFullPath(), entry.name()));
    }

    private void confirmDeleteSelectedProject()
    {
        DirectoryEntry entry = this.getSelectedProjectEntry();

        if (entry == null)
        {
            this.addMessage(MessageType.INFO, "gitmatica.message.lvc_project_manager.no_project_selected");
            return;
        }

        ProjectDeleter deleter = new ProjectDeleter(entry.getFullPath(), entry.name(), this);
        GuiBase.openGui(new GuiLvcConfirmAction(
                420,
                "gitmatica.gui.title.lvc_project_manager.confirm_delete_project",
                deleter,
                this,
                "gitmatica.gui.message.lvc_project_manager.confirm_delete_project",
                entry.name()
        ));
    }

    private void promptCreateProject()
    {
        ProjectCreator creator = new ProjectCreator(this);
        GuiBase.openGui(new GuiLvcTextInputDialog(
                256,
                "gitmatica.gui.title.lvc_project_manager.create_project",
                "",
                this,
                creator::validateProjectName,
                (java.util.function.Consumer<String>) creator::createProject
        ));
    }

    private void promptCloneProject()
    {
        GuiBase.openGui(new GuiLvcTextInputDialog(
                512,
                "gitmatica.gui.title.lvc_project_manager.clone_project",
                "",
                this,
                value -> value.isBlank() ? StringUtils.translate("gitmatica.error.lvc_project_manager.clone_url_required") : null,
                (java.util.function.Consumer<String>) this::cloneProject
        ));
    }

    private void cloneProject(String remoteUrl)
    {
        Path gameDirectory = Minecraft.getInstance().gameDirectory.toPath();
        LvcRemoteJob.start("LVC Clone", "gitmatica.gui.title.remote_progress.clone", LvcProjectPaths.reposDirectory(gameDirectory), this,
                monitor -> LvcProjectCatalog.cloneProject(gameDirectory, remoteUrl.trim(), monitor),
                repositoryDirectory ->
                {
                    String projectName = repositoryDirectory.getFileName().toString();

                    if (GuiUtils.getCurrentScreen() instanceof GuiLvcProjectBrowser)
                    {
                        GuiBase.openGui(new GuiLvcProjectManager(repositoryDirectory, projectName));
                    }

                    LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project_manager.project_cloned", projectName);
                },
                e -> LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project_manager.clone_failed",
                        LvcGitRemoteOps.describeRemoteFailure(e)));
    }

    private void showNotImplemented(String key)
    {
        this.addMessage(MessageType.INFO, key);
    }

    private record ProjectDeleter(Path repositoryDirectory, String projectName, GuiLvcProjectBrowser gui) implements IConfirmationListener
    {
        @Override
        public boolean onActionConfirmed()
        {
            try
            {
                LvcProjectCatalog.deleteProject(Minecraft.getInstance().gameDirectory.toPath(), this.repositoryDirectory);
                WidgetLvcProjectRepositoryBrowser listWidget = this.gui.getListWidget();

                if (listWidget != null)
                {
                    listWidget.clearProjectSelection();
                    listWidget.refreshEntries();
                }

                this.gui.reCreateGuiElements();
                LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project_manager.project_deleted", this.projectName);
                return true;
            }
            catch (IOException | RuntimeException e)
            {
                LvcGuiMessages.showTaskError(Operation.PROJECT_BROWSER, "gitmatica.error.lvc_project_manager.delete_failed", e);
                return false;
            }
        }

        @Override
        public boolean onActionCancelled()
        {
            return false;
        }
    }

    private record ProjectCreator(GuiLvcProjectBrowser gui)
    {
        @Nullable
        private String validateProjectName(String projectName)
        {
            try
            {
                if (projectName == null || projectName.isBlank())
                {
                    LvcDiagnostics.debug("GuiLvcProjectBrowser: create project validation failed input='{}' error='missing name'",
                            projectName);
                    return StringUtils.translate("gitmatica.error.lvc_project_editor.project_name_required");
                }

                LvcProjectSelectionStorage.validateProjectName(projectName);
                Path repositoryDirectory = LvcProjectPaths.repositoryDirectory(
                        Minecraft.getInstance().gameDirectory.toPath(),
                        projectName
                );

                if (Files.exists(repositoryDirectory))
                {
                    LvcDiagnostics.debug("GuiLvcProjectBrowser: create project validation failed input='{}' path='{}' error='exists'",
                            projectName, repositoryDirectory);
                    return StringUtils.translate("gitmatica.error.lvc_project_manager.project_name_used");
                }

                return null;
            }
            catch (IllegalArgumentException e)
            {
                LvcDiagnostics.debug("GuiLvcProjectBrowser: create project validation failed input='{}' error='{}'",
                        projectName, e.getMessage());
                return e.getMessage();
            }
        }

        private void createProject(String projectName)
        {
            try
            {
                LvcEmptyProjectResult result = LvcSemanticProjectOperations.createEmptyProject(
                        Minecraft.getInstance().gameDirectory.toPath(),
                        projectName,
                        this.defaultDimension()
                );

                WidgetLvcProjectRepositoryBrowser listWidget = this.gui.getListWidget();

                if (listWidget != null)
                {
                    listWidget.refreshEntries();
                }

                this.gui.reCreateGuiElements();
                LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.lvc_project_manager.project_created", result.projectName());
            }
            catch (FileAlreadyExistsException e)
            {
                LvcDiagnostics.debug("GuiLvcProjectBrowser: create project failed after popup input='{}' error='exists'",
                        projectName);
                LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project_manager.project_name_used");
            }
            catch (Exception e)
            {
                LvcDiagnostics.debug("GuiLvcProjectBrowser: create project failed after popup input='{}' error='{}'",
                        projectName, e.getMessage());
                LvcGuiMessages.showTaskError(Operation.PROJECT_BROWSER, "gitmatica.error.lvc_project.create_failed", e);
            }
        }

        private String defaultDimension()
        {
            if (Minecraft.getInstance().level != null)
            {
                return LvcMinecraftWorldReader.dimensionId(Minecraft.getInstance().level);
            }

            return "minecraft:overworld";
        }
    }

    private record ButtonListener(Type type, GuiLvcProjectBrowser gui) implements IButtonActionListener
    {
        @Override
        public void actionPerformedWithButton(ButtonBase button, int mouseButton)
        {
            switch (this.type)
            {
                case CREATE_PROJECT -> this.gui.showNotImplemented("gitmatica.message.lvc_project_manager.create_project_not_implemented");
                case CLONE_PROJECT -> this.gui.promptCloneProject();
                case IMPORT_LITEMATIC -> GuiLvcImportLitematic.open(this.gui);
                case OPEN_PROJECT -> this.gui.openSelectedProject();
                case DELETE_PROJECT -> this.gui.confirmDeleteSelectedProject();
                case LITEMATICA_MENU -> GuiBase.openGui(new GuiMainMenu());
            }
        }

        private enum Type
        {
            CREATE_PROJECT("gitmatica.gui.button.lvc_project.create_short"),
            CLONE_PROJECT("gitmatica.gui.button.lvc_project.clone"),
            IMPORT_LITEMATIC("gitmatica.gui.button.lvc_project.import_litematic"),
            OPEN_PROJECT("gitmatica.gui.button.lvc_project.open_project"),
            DELETE_PROJECT("gitmatica.gui.button.lvc_project.delete"),
            LITEMATICA_MENU("gitmatica.gui.button.lvc_project.litematica_menu");

            private final String translationKey;

            Type(String translationKey)
            {
                this.translationKey = translationKey;
            }
        }
    }
}
