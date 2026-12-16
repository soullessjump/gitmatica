package me.arnavpmr.lvc.litematica.gui;

import me.arnavpmr.lvc.litematica.Gitmatica;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import me.arnavpmr.lvc.core.LvcReference;
import me.arnavpmr.lvc.litematica.config.LvcConfigs;
import me.arnavpmr.lvc.litematica.config.LvcHotkeys;
import me.arnavpmr.lvc.core.git.auth.LvcGitHubTokenStore;

import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.GuiConfigsBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.button.ButtonBase;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.button.IButtonActionListener;
import fi.dy.masa.malilib.gui.interfaces.IConfigGuiAllTab;
import fi.dy.masa.malilib.util.StringUtils;

public class GuiLvcConfigs extends GuiConfigsBase implements IConfigGuiAllTab
{
    private ConfigGuiTab selectedTab = ConfigGuiTab.ALL;

    public GuiLvcConfigs()
    {
        super(10, 50, LvcReference.MOD_ID, null, "gitmatica.gui.title.configs", Gitmatica.MOD_VERSION);
    }

    @Override
    public void initGui()
    {
        super.initGui();
        this.clearOptions();

        int x = 10;
        int y = 26;

        for (ConfigGuiTab tab : ConfigGuiTab.values())
        {
            x += this.createButton(x, y, tab);
        }

        this.createGitHubButton(x + 8, y);
    }

    private void createGitHubButton(int x, int y)
    {
        LvcGitHubTokenStore store = LvcConfigs.gitHubTokenStore();
        Optional<LvcGitHubTokenStore.StoredLogin> login = store.load();
        String label = login.isPresent()
                ? StringUtils.translate("gitmatica.gui.button.github.sign_out", login.get().login())
                : StringUtils.translate("gitmatica.gui.button.github.sign_in");
        ButtonGeneric button = new ButtonGeneric(x, y, -1, 20, label);
        this.addButton(button, (btn, mouseButton) ->
        {
            if (login.isPresent())
            {
                this.signOut(store);
            }
            else
            {
                this.promptTokenFile(store);
            }

            return true;
        });
    }

    private void promptTokenFile(LvcGitHubTokenStore store)
    {
        GuiBase.openGui(new GuiLvcTextInputDialog(1024, "gitmatica.gui.title.github_token_file",
                store.file().toAbsolutePath().toString(), this, value -> null, value ->
        {
            LvcConfigs.Generic.GITHUB_TOKEN_FILE.setValueFromString(value.trim());
            LvcConfigs.saveToFile();
            GuiBase.openGui(new GuiLvcGitHubLoginDialog(this));
        }));
        LvcGuiMessages.show(MessageType.INFO, "gitmatica.message.github.token_file_hint");
    }

    private void signOut(LvcGitHubTokenStore store)
    {
        try
        {
            store.clear();
            LvcGuiMessages.show(MessageType.SUCCESS, "gitmatica.message.github.signed_out");
        }
        catch (Exception e)
        {
            LvcGuiMessages.show(MessageType.ERROR, "gitmatica.error.github.sign_out_failed", e.getMessage());
        }

        this.initGui();
    }

    @Override
    protected boolean useKeybindSearch()
    {
        return this.selectedTab == ConfigGuiTab.ALL || this.selectedTab == ConfigGuiTab.HOTKEYS;
    }

    @Override
    public List<ConfigOptionWrapper> getConfigs()
    {
        if (this.selectedTab == ConfigGuiTab.ALL)
        {
            return this.getAllConfigs();
        }

        List<? extends IConfigBase> configs;

        if (this.selectedTab == ConfigGuiTab.GENERIC)
        {
            configs = LvcConfigs.Generic.OPTIONS;
        }
        else
        {
            configs = LvcHotkeys.HOTKEY_LIST;
        }

        return ConfigOptionWrapper.createFor(configs);
    }

    @Override
    public boolean useAllTab()
    {
        return true;
    }

    @Override
    public List<ConfigOptionWrapper> getAllConfigs()
    {
        List<ConfigOptionWrapper> configs = new ArrayList<>();
        configs.addAll(ConfigOptionWrapper.createFor(LvcConfigs.Generic.OPTIONS));
        configs.addAll(ConfigOptionWrapper.createFor(LvcHotkeys.HOTKEY_LIST));
        return configs;
    }

    private int createButton(int x, int y, ConfigGuiTab tab)
    {
        ButtonGeneric button = new ButtonGeneric(x, y, -1, 20, tab.getDisplayName());
        button.setEnabled(this.selectedTab != tab);
        this.addButton(button, new ButtonListener(tab, this));
        return button.getWidth() + 2;
    }

    private enum ConfigGuiTab
    {
        ALL(IConfigGuiAllTab.getTranslationKey()),
        GENERIC("litematica.gui.button.config_gui.generic"),
        HOTKEYS("litematica.gui.button.config_gui.hotkeys");

        private final String translationKey;

        ConfigGuiTab(String translationKey)
        {
            this.translationKey = translationKey;
        }

        private String getDisplayName()
        {
            return StringUtils.translate(this.translationKey);
        }
    }

    private record ButtonListener(ConfigGuiTab tab, GuiLvcConfigs parent) implements IButtonActionListener
    {
        @Override
        public void actionPerformedWithButton(ButtonBase button, int mouseButton)
        {
            this.parent.selectedTab = this.tab;
            this.parent.reCreateListWidget();
            Objects.requireNonNull(this.parent.getListWidget()).resetScrollbarPosition();
            this.parent.initGui();
        }
    }
}
