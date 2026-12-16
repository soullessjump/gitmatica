package me.arnavpmr.lvc.litematica.mixin.inventory;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import me.arnavpmr.lvc.litematica.integration.verifier.VerifierInventoryOverlay;

@Mixin(GuiGraphicsExtractor.class)
public class MixinGuiGraphicsExtractorVerifierInventory
{
    @ModifyArg(method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
               at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addItem(Lnet/minecraft/client/renderer/state/gui/GuiItemRenderState;)V"),
               index = 0)
    private GuiItemRenderState gitmatica_trackTransparentVerifierItem(GuiItemRenderState original)
    {
        if (VerifierInventoryOverlay.isRenderingTransparentItem)
        {
            VerifierInventoryOverlay.transparentItemStates.add(original);
        }

        return original;
    }

    @WrapMethod(method = "innerFill(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/client/gui/render/TextureSetup;IIIIILjava/lang/Integer;)V")
    private void gitmatica_fillTransparentVerifierItem(GuiPipeline pipeline, TextureSetup textureSetup, int x1, int y1, int x2, int y2, int color, Integer color2,
                                                        Operation<Void> original)
    {
        if (VerifierInventoryOverlay.isRenderingTransparentItem)
        {
            color = ARGB.color(Math.round(ARGB.alpha(color) * VerifierInventoryOverlay.MISSING_ITEM_ALPHA), color);

            if (color2 != null)
            {
                color2 = ARGB.color(Math.round(ARGB.alpha(color2) * VerifierInventoryOverlay.MISSING_ITEM_ALPHA), color2);
            }
        }

        original.call(pipeline, textureSetup, x1, y1, x2, y2, color, color2);
    }

    @WrapMethod(method = "innerBlit(Lnet/minecraft/client/gui/GuiPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V")
    private void gitmatica_blitTransparentVerifierItem(GuiPipeline pipeline, GpuTextureView atlasTexture, GpuSampler sampler,
                                                        int x0, int y0, int x1, int y1, float u0, float u1, float v0, float v1, int color,
                                                        Operation<Void> original)
    {
        if (VerifierInventoryOverlay.isRenderingTransparentItem)
        {
            ColorTargetState target = pipeline.pipeline().getColorTargetStates().getFirst();

            if (target.blendFunction().isPresent() &&
                target.blendFunction().get().alpha().destFactor() == BlendFactor.ZERO)
            {
                color = ARGB.scaleRGB(color, VerifierInventoryOverlay.MISSING_ITEM_ALPHA);
            }
            else
            {
                color = ARGB.color(Math.round(ARGB.alpha(color) * VerifierInventoryOverlay.MISSING_ITEM_ALPHA), color);
            }
        }

        original.call(pipeline, atlasTexture, sampler, x0, y0, x1, y1, u0, u1, v0, v1, color);
    }

    @WrapMethod(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V")
    private void gitmatica_textTransparentVerifierItem(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow,
                                                        Operation<Void> original)
    {
        if (VerifierInventoryOverlay.isRenderingTransparentItem)
        {
            color = ARGB.color(Math.round(ARGB.alpha(color) * VerifierInventoryOverlay.MISSING_ITEM_ALPHA), color);
        }

        original.call(font, text, x, y, color, shadow);
    }
}
