package me.arnavpmr.lvc.litematica.gui;

import java.nio.file.Path;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.litematica.compare.LvcVersionCompare;
import me.arnavpmr.lvc.litematica.config.LvcHotkeys;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.litematica.integration.placement.LvcPlacementLockGuard;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingSubRegionSelection;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.hotkeys.IKeybind;

public final class LvcHotkeyActions
{
    private LvcHotkeyActions()
    {
    }

    public static boolean handle(IKeybind keybind)
    {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null || minecraft.level == null)
        {
            return false;
        }

        boolean switchCompared = keybind == LvcHotkeys.SWITCH_COMPARED_VERSION.getKeybind();

        if (switchCompared || keybind == LvcHotkeys.END_COMPARISON.getKeybind())
        {
            LvcVersionCompare compare = LvcVersionCompare.current();

            if (compare == null)
            {
                return false;
            }

            if (switchCompared)
            {
                compare.toggleShownVersion();
            }
            else
            {
                LvcVersionCompare.end(null);
            }

            return true;
        }

        if (keybind == LvcHotkeys.OPEN_PROJECT_BROWSER.getKeybind())
        {
            LvcScreens.open(new GuiLvcProjectBrowser());
            return true;
        }

        Consumer<GuiLvcProjectController> versionAction = LvcVersionHotkeys.actionOf(keybind);
        SchematicPlacement placement = DataManager.getSchematicPlacementManager().getSelectedSchematicPlacement();
        Path repositoryDirectory = selectedRepositoryDirectory(placement);

        if (placement == null || repositoryDirectory == null)
        {
            if (keybind == LvcHotkeys.TOGGLE_PLACEMENT_LOCK.getKeybind() || versionAction != null)
            {
                LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.lvc_project.no_project_selected");
                return true;
            }

            return false;
        }

        if (keybind == LvcHotkeys.TOGGLE_PLACEMENT_LOCK.getKeybind())
        {
            LvcPlacementLockGuard.toggle(repositoryDirectory);
            return true;
        }

        if (keybind == LvcHotkeys.OPEN_PROJECT_MANAGER.getKeybind())
        {
            LvcSchematicPlacementRowActions.openProjectManager(placement);
            return true;
        }

        if (keybind == LvcHotkeys.OPEN_PROJECT_EDITOR.getKeybind())
        {
            LvcSchematicPlacementRowActions.openProjectEditor(placement);
            return true;
        }

        if (keybind == LvcHotkeys.CONFIGURE_SUB_REGION.getKeybind())
        {
            try
            {
                String selectedRegion = LvcTrackingSubRegionSelection.get(repositoryDirectory);

                if (!LvcSubRegionEditorWorkflow.openSelectedSubRegionDialog(
                        repositoryDirectory, selectedRegion))
                {
                    LvcGuiMessages.show(MessageType.ERROR,
                            "gitmatica.error.lvc_project_editor.select_sub_region");
                }
            }
            catch (Exception e)
            {
                LvcGuiMessages.show(MessageType.ERROR,
                        "gitmatica.error.lvc_project_editor.save_failed", e.getMessage());
            }

            return true;
        }

        if (versionAction != null && LvcBusyOperation.refuses())
        {
            return true;
        }

        boolean undoLastSave = keybind == LvcHotkeys.UNDO_LAST_SAVE.getKeybind();
        GuiLvcProjectButtonType action = projectAction(keybind);

        if (!undoLastSave && action == null && versionAction == null)
        {
            return false;
        }

        try
        {
            LvcManifest manifest = LvcSemanticRepository.readManifest(repositoryDirectory);
            GuiLvcProjectManager gui = new GuiLvcProjectManager(repositoryDirectory, manifest.name());

            if (versionAction != null)
            {
                gui.handleHotkey(versionAction);
            }
            else if (undoLastSave)
            {
                gui.handleHotkey(GuiLvcProjectController::promptDeleteLatestVersion);
            }
            else
            {
                gui.handleHotkeyAction(action);
            }

            return true;
        }
        catch (Exception e)
        {
            LvcDiagnostics.warn("Gitmatica hotkey action failed repo='{}' action={} error='{}'",
                    repositoryDirectory, action, e.getMessage());
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.lvc_project.open_from_placement_failed", e.getMessage());
            return true;
        }
    }

    @Nullable
    private static Path selectedRepositoryDirectory(@Nullable SchematicPlacement placement)
    {
        return placement != null ?
                LvcTrackingOverlayService.semanticTrackingRepositoryDirectory(placement.getSchematicFile()) : null;
    }

    @Nullable
    private static GuiLvcProjectButtonType projectAction(IKeybind keybind)
    {
        if (keybind == LvcHotkeys.DISCARD_CHANGES.getKeybind())
        {
            return GuiLvcProjectButtonType.DISCARD_CHANGES;
        }
        else if (keybind == LvcHotkeys.CLEAR_AREA.getKeybind())
        {
            return GuiLvcProjectButtonType.CLEAR_AREA;
        }
        else if (keybind == LvcHotkeys.SAVE_VERSION.getKeybind())
        {
            return GuiLvcProjectButtonType.SAVE_VERSION;
        }

        return null;
    }
}
