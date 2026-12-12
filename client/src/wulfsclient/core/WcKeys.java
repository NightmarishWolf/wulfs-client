package wulfsclient.core;

import arc.input.*;
import arc.input.KeyBind.*;

/** Hotkeys, listed under "Wülfs Client" in the vanilla controls screen. */
public class WcKeys{
    public static final KeyBind
        palette = add("wc_palette", KeyCode.slash, "wulfs-client"),
        ranges = add("wc_ranges", KeyCode.backtick, null),
        timers = add("wc_timers", KeyCode.semicolon, null),
        history = add("wc_history", KeyCode.apostrophe, null),
        hideUnits = add("wc_hide_units", KeyCode.o, null),
        hideBlocks = add("wc_hide_blocks", KeyCode.i, null),
        console = add("wc_console", KeyCode.f7, null),
        navigate = add("wc_navigate", KeyCode.y, null),
        autoMine = add("wc_automine", KeyCode.k, null),
        autoBuild = add("wc_autobuild", KeyCode.l, null),
        inspector = add("wc_inspector", KeyCode.f9, null),
        sandbox = add("wc_sandbox", KeyCode.f10, null),
        marker = add("wc_marker", KeyCode.n, null),
        players = add("wc_players", KeyCode.f6, null),
        profiler = add("wc_profiler", KeyCode.f8, null),
        capture = add("wc_capture", KeyCode.f5, null);

    static KeyBind add(String name, KeyCode key, String category){
        KeyBind k = category == null ? KeyBind.add(name, key) : KeyBind.add(name, key, category);
        k.load();
        return k;
    }
}
