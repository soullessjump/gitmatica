package me.arnavpmr.lvc.litematica.gui;

import java.util.Arrays;
import java.util.List;

import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcActionMenu;
import fi.dy.masa.malilib.util.StringUtils;

enum LvcBranchMenuAction
{
    CREATE("gitmatica.gui.button.lvc_project.branch_action_create"),
    DELETE("gitmatica.gui.button.lvc_project.branch_action_delete"),
    RENAME("gitmatica.gui.button.lvc_project.branch_action_rename"),
    MERGE("gitmatica.gui.button.lvc_project.branch_action_merge");

    private final String translationKey;

    LvcBranchMenuAction(String translationKey)
    {
        this.translationKey = translationKey;
    }

    static List<WidgetLvcActionMenu.Entry<LvcBranchMenuAction>> menuEntries()
    {
        return Arrays.stream(values())
                .map(action -> new WidgetLvcActionMenu.Entry<>(action, StringUtils.translate(action.translationKey), false))
                .toList();
    }
}
