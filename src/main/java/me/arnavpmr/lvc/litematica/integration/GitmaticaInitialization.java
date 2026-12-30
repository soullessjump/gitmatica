package me.arnavpmr.lvc.litematica.integration;

import fi.dy.masa.malilib.config.ConfigManager;
import fi.dy.masa.malilib.event.InputEventHandler;
import fi.dy.masa.malilib.event.RenderEventHandler;
import fi.dy.masa.malilib.event.TickHandler;
import fi.dy.masa.malilib.event.WorldLoadHandler;
import fi.dy.masa.malilib.interfaces.IInitializationHandler;
import fi.dy.masa.malilib.registry.Registry;
import fi.dy.masa.malilib.util.data.ModInfo;
import me.arnavpmr.lvc.core.LvcReference;
import me.arnavpmr.lvc.litematica.config.LvcConfigs;
import me.arnavpmr.lvc.litematica.config.LvcInputHandler;
import me.arnavpmr.lvc.litematica.config.LvcKeyCallbacks;
import me.arnavpmr.lvc.core.git.LvcGitRemoteOps;
import me.arnavpmr.lvc.core.git.auth.LvcGitHubAuth;
import me.arnavpmr.lvc.litematica.compare.LvcVersionCompare;
import me.arnavpmr.lvc.litematica.gui.GuiLvcConfigs;
import me.arnavpmr.lvc.litematica.overlay.LvcPersistedStructuralDiffRestorer;
import me.arnavpmr.lvc.litematica.overlay.LvcSubRegionStructuralDiffRegistry;
import me.arnavpmr.lvc.core.storage.LvcRepository;

/**
 * Owns Gitmatica's public registrations. Litematica internals are integrated
 * separately through narrow mixins, never by replacing Litematica's initializer.
 */
public final class GitmaticaInitialization implements IInitializationHandler
{
    @Override
    public void registerModHandlers()
    {
        LvcConfigs.init();
        LvcGitRemoteOps.setCredentialsSource(remoteUrl -> LvcGitHubAuth.credentialsFor(remoteUrl, LvcConfigs.gitHubTokenStore()));
        LvcRepository.setAuthorSource(player -> LvcGitHubAuth.commitAuthor(player, LvcConfigs.gitHubTokenStore()));
        ConfigManager.getInstance().registerConfigHandler(LvcReference.MOD_ID, new LvcConfigs());
        Registry.CONFIG_SCREEN.registerConfigScreenFactory(
                new ModInfo(LvcReference.MOD_ID, LvcReference.MOD_NAME, GuiLvcConfigs::new));

        InputEventHandler.getKeybindManager().registerKeybindProvider(LvcInputHandler.getInstance());
        LvcKeyCallbacks.init();

        RenderEventHandler.getInstance().registerInGameGuiRenderer(new GitmaticaHudRenderer());
        TickHandler.getInstance().registerClientTickHandler(
                LvcSubRegionStructuralDiffRegistry::onClientTick);
        TickHandler.getInstance().registerClientTickHandler(
                LvcPersistedStructuralDiffRestorer::onClientTick);
        TickHandler.getInstance().registerClientTickHandler(LvcVersionCompare::onClientTick);
        GitmaticaWorldLoadListener worldLoadListener = new GitmaticaWorldLoadListener();
        WorldLoadHandler.getInstance().registerWorldLoadPreHandler(worldLoadListener);
        WorldLoadHandler.getInstance().registerWorldLoadPostHandler(worldLoadListener);
    }
}
