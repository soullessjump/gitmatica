package me.arnavpmr.lvc.litematica.gui;

import java.util.List;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;

import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;

record LvcManagerHeader(@Nullable String remoteUrl, String statusText, ToIntFunction<String> width, int fontHeight,
                        int titleRight, int titleTop, int rightX, int leftX, int statusY)
{
    private static final int REMOTE_LABEL_GAP = 16;
    private static final int REMOTE_LABEL_COLOR = 0xFFA0A0A0;
    private static final int STATUS_LINE_COLOR = 0xFFC0C0C0;
    private static final String ELLIPSIS = "...";

    void draw(GuiContext ctx)
    {
        String label = this.renderedRemoteLabel();

        if (!label.isEmpty())
        {
            ctx.drawString(ctx.fontRenderer(), label, this.remoteLabelX(label), this.titleTop, REMOTE_LABEL_COLOR, false);
        }

        ctx.drawString(ctx.fontRenderer(), this.renderedStatusLine(), this.leftX, this.statusY, STATUS_LINE_COLOR, false);
    }

    void drawHover(GuiContext ctx, int mouseX, int mouseY)
    {
        String label = this.renderedRemoteLabel();

        if (!label.isEmpty() && !label.equals(this.remoteLabel()) &&
                GuiBase.isMouseOver(mouseX, mouseY, this.remoteLabelX(label), this.titleTop, this.width.applyAsInt(label), this.fontHeight))
        {
            RenderUtils.drawHoverText(ctx, mouseX, mouseY, List.of(this.remoteLabel()));
        }

        String statusLine = this.renderedStatusLine();

        if (!statusLine.equals(this.statusText) &&
                GuiBase.isMouseOver(mouseX, mouseY, this.leftX, this.statusY, this.width.applyAsInt(statusLine), this.fontHeight))
        {
            RenderUtils.drawHoverText(ctx, mouseX, mouseY, List.of(this.statusText.split(LvcProjectStatus.SEPARATOR_PATTERN)));
        }
    }

    private String remoteLabel()
    {
        String value = this.remoteUrl == null || this.remoteUrl.isBlank()
                ? StringUtils.translate("gitmatica.gui.label.lvc_project.remote_not_set")
                : this.remoteUrl;
        return StringUtils.translate("gitmatica.gui.label.lvc_project.remote", value);
    }

    private String renderedRemoteLabel()
    {
        String full = this.remoteLabel();
        int available = this.rightX - this.titleRight - REMOTE_LABEL_GAP;

        if (this.width.applyAsInt(full) <= available)
        {
            return full;
        }

        for (int keep = full.length() - 1; keep > 0; keep--)
        {
            int head = keep / 2;
            String candidate = full.substring(0, head) + ELLIPSIS + full.substring(full.length() - (keep - head));

            if (this.width.applyAsInt(candidate) <= available)
            {
                return candidate;
            }
        }

        return "";
    }

    private int remoteLabelX(String label)
    {
        return this.rightX - this.width.applyAsInt(label);
    }

    private String renderedStatusLine()
    {
        int maxWidth = this.rightX - this.leftX;

        if (this.width.applyAsInt(this.statusText) <= maxWidth)
        {
            return this.statusText;
        }

        int end = this.statusText.length();

        while (end > 0 && this.width.applyAsInt(this.statusText.substring(0, end) + ELLIPSIS) > maxWidth)
        {
            end--;
        }

        return this.statusText.substring(0, end) + ELLIPSIS;
    }
}
