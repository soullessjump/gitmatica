package me.arnavpmr.lvc.mc.mixin;

import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import me.arnavpmr.lvc.mc.preview.LvcPreviewRenderer;

@Mixin(GuiRenderer.class)
abstract class MixinGuiRenderer
{
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static List<PictureInPictureRenderer<?>> gitmatica$addPreviewRenderer(List<PictureInPictureRenderer<?>> renderers)
    {
        List<PictureInPictureRenderer<?>> all = new ArrayList<>(renderers);
        all.add(new LvcPreviewRenderer());
        return all;
    }
}
