package me.arnavpmr.lvc.litematica.mixin.inventory;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import fi.dy.masa.malilib.render.GuiContext;
import me.arnavpmr.lvc.litematica.integration.verifier.VerifierInventoryOverlay;

@Mixin(SlotWidget.class)
abstract class MixinSlotWidgetInventory
{
    @Shadow @Final private Slot slot;

    @ModifyExpressionValue(
            method = "extractWidgetRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/inventory/Slot;getItem()Lnet/minecraft/world/item/ItemStack;",
                    ordinal = 0))
    private ItemStack gitmatica$drawInventoryDiffSlot(
            ItemStack stack,
            @Local(argsOnly = true) GuiGraphicsExtractor graphics)
    {
        return VerifierInventoryOverlay.drawScreenStack(
                GuiContext.fromGuiGraphics(graphics),
                this.slot,
                stack);
    }

    @Inject(method = "extractWidgetRenderState", at = @At("RETURN"))
    private void gitmatica$finishInventoryDiffSlot(CallbackInfo callbackInfo)
    {
        VerifierInventoryOverlay.finalizeDrawStack();
    }

    @WrapMethod(method = "updateTooltip")
    private void gitmatica$exposeGhostItemToTooltipProviders(Operation<Void> original)
    {
        ItemStack previous = this.slot.getItem();

        if (this.slot.hasItem() || !VerifierInventoryOverlay.setSlotToExpectedItem(this.slot))
        {
            original.call();
            return;
        }

        try
        {
            original.call();
        }
        finally
        {
            this.slot.setByPlayer(previous);
        }
    }
}
