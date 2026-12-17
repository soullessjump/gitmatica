package me.arnavpmr.lvc.litematica.gui;

import java.util.Arrays;
import java.util.List;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcActionMenu;

import fi.dy.masa.malilib.util.StringUtils;

enum LvcProjectMenuAction
{
    OPEN("gitmatica.gui.button.lvc_project.open_project", false),
    LOAD_AS_PLACEMENT("gitmatica.gui.button.lvc_project.load_as_placement", false),
    PROJECT_EDITOR("gitmatica.gui.button.lvc_project.project_editor", false),
    DELETE("gitmatica.gui.button.lvc_project.delete", true);

    private final String translationKey;
    private final boolean warning;

    LvcProjectMenuAction(String translationKey, boolean warning)
    {
        this.translationKey = translationKey;
        this.warning = warning;
    }

    static List<WidgetLvcActionMenu.Entry<LvcProjectMenuAction>> entries()
    {
        return Arrays.stream(values())
                .map(action -> new WidgetLvcActionMenu.Entry<>(action, StringUtils.translate(action.translationKey), action.warning))
                .toList();
    }
}
