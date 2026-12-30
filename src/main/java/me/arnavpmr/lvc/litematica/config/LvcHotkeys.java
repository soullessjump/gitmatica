package me.arnavpmr.lvc.litematica.config;

import java.util.List;
import com.google.common.collect.ImmutableList;
import me.arnavpmr.lvc.core.LvcReference;

import fi.dy.masa.malilib.config.options.ConfigHotkey;

public final class LvcHotkeys
{
    private static final String HOTKEYS_KEY = LvcReference.MOD_ID + ".config.hotkeys";

    public static final ConfigHotkey OPEN_PROJECT_BROWSER = new ConfigHotkey("openProjectBrowser", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey OPEN_PROJECT_MANAGER = new ConfigHotkey("openProjectManager", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey OPEN_PROJECT_EDITOR = new ConfigHotkey("openProjectEditor", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey CONFIGURE_SUB_REGION = new ConfigHotkey("configureSubRegion", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey DISCARD_CHANGES = new ConfigHotkey("discardChanges", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey CLEAR_AREA = new ConfigHotkey("clearArea", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey SAVE_VERSION = new ConfigHotkey("saveVersion", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey UNDO_LAST_SAVE = new ConfigHotkey("undoLastSave", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey PREVIOUS_VERSION = new ConfigHotkey("previousVersion", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey NEXT_VERSION = new ConfigHotkey("nextVersion", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey PREVIOUS_BRANCH = new ConfigHotkey("previousBranch", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey NEXT_BRANCH = new ConfigHotkey("nextBranch", "").apply(HOTKEYS_KEY);
    public static final ConfigHotkey CREATE_BRANCH = new ConfigHotkey("createBranch", "").apply(HOTKEYS_KEY);

    public static final ConfigHotkey TOGGLE_PLACEMENT_LOCK = new ConfigHotkey("togglePlacementLock", "G,L").apply(HOTKEYS_KEY);
    public static final ConfigHotkey SWITCH_COMPARED_VERSION = new ConfigHotkey("switchComparedVersion", "G,V").apply(HOTKEYS_KEY);
    public static final ConfigHotkey END_COMPARISON = new ConfigHotkey("endComparison", "G,X").apply(HOTKEYS_KEY);

    public static final List<ConfigHotkey> HOTKEY_LIST = ImmutableList.of(
            OPEN_PROJECT_BROWSER,
            OPEN_PROJECT_MANAGER,
            OPEN_PROJECT_EDITOR,
            CONFIGURE_SUB_REGION,
            DISCARD_CHANGES,
            CLEAR_AREA,
            SAVE_VERSION,
            UNDO_LAST_SAVE,
            PREVIOUS_VERSION,
            NEXT_VERSION,
            PREVIOUS_BRANCH,
            NEXT_BRANCH,
            CREATE_BRANCH,
            TOGGLE_PLACEMENT_LOCK,
            SWITCH_COMPARED_VERSION,
            END_COMPARISON
    );

    private LvcHotkeys()
    {
    }
}
