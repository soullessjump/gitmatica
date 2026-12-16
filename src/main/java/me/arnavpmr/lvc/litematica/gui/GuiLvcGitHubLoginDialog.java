package me.arnavpmr.lvc.litematica.gui;

import java.net.URI;
import java.util.List;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import me.arnavpmr.lvc.litematica.config.LvcConfigs;
import me.arnavpmr.lvc.core.git.auth.LvcGitHubAuth;
import me.arnavpmr.lvc.core.git.auth.LvcGitHubDeviceFlow;
import me.arnavpmr.lvc.core.git.auth.LvcGitHubLoginSession;

import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.input.ScanCodes;
import fi.dy.masa.malilib.util.StringUtils;

class GuiLvcGitHubLoginDialog extends GuiLvcPanelDialog
{
    private static final String FALLBACK_VERIFICATION_URI = "https://github.com/login/device";
    private static final int DIALOG_WIDTH = 340;
    private static final int DIALOG_HEIGHT = 150;
    private static final int PADDING = 10;
    private static final int BUTTON_HEIGHT = 20;
    private static final int LINE_HEIGHT = 12;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int CODE_COLOR = 0xFFFFFF55;
    private static final int SUCCESS_COLOR = 0xFF55FF55;
    private static final int ERROR_COLOR = 0xFFFF5555;

    private final LvcGitHubLoginSession session;
    private ButtonGeneric openPageButton;
    private ButtonGeneric copyCodeButton;

    GuiLvcGitHubLoginDialog(Screen parent)
    {
        super(parent, "gitmatica.gui.title.github_login", DIALOG_WIDTH, DIALOG_HEIGHT, PADDING);
        this.session = new LvcGitHubLoginSession(new LvcGitHubDeviceFlow(LvcGitHubAuth.CLIENT_ID), LvcConfigs.gitHubTokenStore());
        this.session.start(code -> Minecraft.getInstance().execute(() ->
        {
            copyCode(code);
            openPage(code);
        }));
    }

    @Override
    public void initGui()
    {
        this.clearElements();
        this.setWidthAndHeight(DIALOG_WIDTH, DIALOG_HEIGHT);
        this.centerOnScreen();

        int y = this.dialogTop + this.dialogHeight - PADDING - BUTTON_HEIGHT;
        LvcButtonRowLayout buttons = new LvcButtonRowLayout(
                this.dialogLeft + PADDING, y, BUTTON_HEIGHT, 4, 50, 18, this::getStringWidth);
        this.openPageButton = this.addButton(buttons.next(StringUtils.translate("gitmatica.gui.button.github.open_page")),
                (button, mouseButton) -> { this.withCode(GuiLvcGitHubLoginDialog::openPage); return true; });
        this.copyCodeButton = this.addButton(buttons.next(StringUtils.translate("gitmatica.gui.button.github.copy_code")),
                (button, mouseButton) -> { this.withCode(GuiLvcGitHubLoginDialog::copyCode); return true; });
        this.addButton(buttons.next(StringUtils.translate("gitmatica.gui.button.github.close")),
                (button, mouseButton) -> { this.closeGui(true); return true; });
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
    protected void closeGui(boolean showParent)
    {
        this.session.cancel();
        super.closeGui(showParent);
    }

    @Override
    public void removed()
    {
        this.session.cancel();
        super.removed();
    }

    @Override
    protected void drawPanelContents(GuiContext ctx, int mouseX, int mouseY)
    {
        LvcGitHubLoginSession.Snapshot snapshot = this.session.snapshot();
        boolean waiting = snapshot.phase() == LvcGitHubLoginSession.Phase.WAITING;
        this.openPageButton.setEnabled(waiting);
        this.copyCodeButton.setEnabled(waiting);

        int x = this.dialogLeft + PADDING;
        int y = this.dialogTop + 28;

        switch (snapshot.phase())
        {
            case REQUESTING -> this.drawLines(ctx, "gitmatica.gui.label.github_login.requesting", TEXT_COLOR, x, y);
            case WAITING ->
            {
                y = this.drawLines(ctx, "gitmatica.gui.label.github_login.waiting", TEXT_COLOR, x, y) + 6;
                String code = snapshot.code() != null ? snapshot.code().userCode() : "";
                this.drawStringWithShadow(ctx, code, this.dialogLeft + (this.dialogWidth - this.getStringWidth(code)) / 2, y, CODE_COLOR);
            }
            case AUTHORIZED -> this.drawLines(ctx, "gitmatica.gui.label.github_login.authorized", SUCCESS_COLOR, x, y, snapshot.login());
            case EXPIRED -> this.drawLines(ctx, "gitmatica.gui.label.github_login.expired", ERROR_COLOR, x, y);
            case DENIED -> this.drawLines(ctx, "gitmatica.gui.label.github_login.denied", ERROR_COLOR, x, y);
            case FAILED -> this.drawLines(ctx, "gitmatica.gui.label.github_login.failed", ERROR_COLOR, x, y, snapshot.error());
            case CANCELLED ->
            {
            }
        }
    }

    private int drawLines(GuiContext ctx, String key, int color, int x, int y, Object... args)
    {
        List<String> lines = LvcGuiText.wrapTextToWidth(StringUtils.translate(key, args), this.dialogWidth - PADDING * 2, this::getStringWidth);

        for (String line : lines)
        {
            this.drawStringWithShadow(ctx, line, x, y, color);
            y += LINE_HEIGHT;
        }

        return y;
    }

    private void withCode(java.util.function.Consumer<LvcGitHubDeviceFlow.DeviceCode> action)
    {
        LvcGitHubDeviceFlow.DeviceCode code = this.session.snapshot().code();

        if (code != null)
        {
            action.accept(code);
        }
    }

    private static void copyCode(LvcGitHubDeviceFlow.DeviceCode code)
    {
        Minecraft.getInstance().keyboardHandler.setClipboard(code.userCode());
    }

    private static void openPage(LvcGitHubDeviceFlow.DeviceCode code)
    {
        String uri = code.verificationUri();
        Blaze3D.openUri(URI.create(uri.startsWith("https://github.com/") ? uri : FALLBACK_VERIFICATION_URI));
    }
}
