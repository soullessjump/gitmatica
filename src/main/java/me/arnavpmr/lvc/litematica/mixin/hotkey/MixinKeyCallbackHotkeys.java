package me.arnavpmr.lvc.litematica.mixin.hotkey;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fi.dy.masa.litematica.config.Hotkeys;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.hotkeys.IKeybind;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.litematica.gui.GuiLvcChangeViewer;
import me.arnavpmr.lvc.litematica.gui.LvcGuiMessages;
import me.arnavpmr.lvc.litematica.gui.LvcScreens;
import me.arnavpmr.lvc.litematica.gui.GuiLvcProjectEditor;
import me.arnavpmr.lvc.litematica.integration.placement.LvcPlacementLockGuard;
import me.arnavpmr.lvc.litematica.integration.selection.LvcSubRegionEditSession;
import me.arnavpmr.lvc.litematica.integration.tool.LvcToolModes;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;

@Mixin(targets = "fi.dy.masa.litematica.event.KeyCallbacks$KeyCallbackHotkeys")
abstract class MixinKeyCallbackHotkeys
{
    @Inject(method = "onKeyAction", at = @At("HEAD"), cancellable = true)
    private void gitmatica$handleTrackingHotkeys(
            KeyAction action,
            IKeybind key,
            CallbackInfoReturnable<Boolean> callbackInfo)
    {
        if (LvcToolModes.isEditProjectActive() &&
                key == Hotkeys.EXECUTE_OPERATION.getKeybind())
        {
            if (fi.dy.masa.malilib.util.GuiUtils.getCurrentScreen() instanceof
                    GuiLvcProjectEditor ||
                    (LvcSubRegionEditSession.canApplyCurrentEdit() &&
                     LvcSubRegionEditSession.applyCurrentEdit()))
            {
                callbackInfo.setReturnValue(true);
                return;
            }
        }

        if (LvcToolModes.isEditProjectActive() &&
                key == Hotkeys.TOOL_SELECT_ELEMENTS.getKeybind() &&
                LvcSubRegionEditSession.selectOtherTargetAtCrosshair(200))
        {
            callbackInfo.setReturnValue(true);
            return;
        }

        SchematicPlacement placement =
                DataManager.getSchematicPlacementManager().getSelectedSchematicPlacement();

        if ((key == Hotkeys.SCHEMATIC_PLACEMENT_ROTATION.getKeybind() ||
                key == Hotkeys.SCHEMATIC_PLACEMENT_MIRROR.getKeybind()) &&
                placement != null && LvcPlacementLockGuard.lockableProject(placement) != null)
        {
            LvcGuiMessages.show(MessageType.WARNING, "gitmatica.message.placement_lock.no_turning");
            callbackInfo.setReturnValue(true);
            return;
        }

        if (key != Hotkeys.OPEN_GUI_SCHEMATIC_VERIFIER.getKeybind())
        {
            return;
        }

        if (placement != null && LvcTrackingOverlayService.isSemanticTrackingPlacement(placement))
        {
            LvcDiagnostics.info(
                    "opening Gitmatica Change Viewer for placement='{}'",
                    placement.getName());
            LvcScreens.open(new GuiLvcChangeViewer(placement));
            callbackInfo.setReturnValue(true);
        }
    }
}
