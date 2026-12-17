package me.arnavpmr.lvc.litematica.gui;

import java.util.Arrays;
import java.util.List;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcActionMenu;

import fi.dy.masa.malilib.util.StringUtils;

enum LvcProjectMenuAction
{
    OPEN("gitmatica.gui.button.lvc_project.open_project"),
    LOAD_AS_PLACEMENT("gitmatica.gui.button.lvc_project.load_as_placement");

    private final String translationKey;

    LvcProjectMenuAction(String translationKey)
    {
        this.translationKey = translationKey;
    }

    static List<WidgetLvcActionMenu.Entry<LvcProjectMenuAction>> entries()
    {
        return Arrays.stream(values())
                .map(action -> new WidgetLvcActionMenu.Entry<>(action, StringUtils.translate(action.translationKey), false))
                .toList();
    }
}
