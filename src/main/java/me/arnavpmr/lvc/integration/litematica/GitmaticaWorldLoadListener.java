package me.arnavpmr.lvc.integration.litematica;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import fi.dy.masa.malilib.interfaces.IWorldLoadListener;
import me.arnavpmr.lvc.gui.LvcInterruptedOperationPrompts;
import me.arnavpmr.lvc.integration.litematica.selection.LvcSubRegionEditSession;
import me.arnavpmr.lvc.overlay.LvcPersistedStructuralDiffRestorer;
import me.arnavpmr.lvc.overlay.LvcManualOriginMarkerRegistry;
import me.arnavpmr.lvc.overlay.LvcSubRegionStructuralDiffRegistry;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.task.LvcTaskWorldFence;

final class GitmaticaWorldLoadListener implements IWorldLoadListener
{
    @Override
    public void onWorldLoadPre(
            @Nullable ClientLevel worldBefore,
            @Nullable ClientLevel worldAfter,
            Minecraft minecraft)
    {
        if (worldBefore != null)
        {
            LvcSubRegionEditSession.clear();
            LvcPersistedStructuralDiffRestorer.clear();
            LvcManualOriginMarkerRegistry.clear();
            LvcSubRegionStructuralDiffRegistry.clear();
            LvcTaskWorldFence.abortActiveOperationForWorldUnload();
        }
    }

    @Override
    public void onWorldLoadPost(
            @Nullable ClientLevel worldBefore,
            @Nullable ClientLevel worldAfter,
            Minecraft minecraft)
    {
        if (worldAfter != null)
        {
            LvcManualOriginMarkerRegistry.refreshAllLoaded();
            LvcInterruptedOperationPrompts.cancelInterruptedNonWorldOperationsOnWorldJoin(minecraft);
        }
    }
}
