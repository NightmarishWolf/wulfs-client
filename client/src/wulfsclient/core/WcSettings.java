package wulfsclient.core;

import arc.*;
import arc.scene.ui.layout.*;
import mindustry.gen.*;
import mindustry.ui.dialogs.SettingsMenuDialog.*;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable.*;
import wulfsclient.*;
import wulfsclient.player.*;
import wulfsclient.ui.*;

import static mindustry.Vars.*;

/** The "Wülfs Client" page in the game's settings, split into sections. */
public class WcSettings{
    public static void load(){
        ui.settings.addCategory(WulfsClient.bundle("name"), Icon.wrench, t -> {
            header(t, "themes");
            custom(t, WcThemes::picker);
            t.sliderPref("wc-ui-opacity", 90, 40, 100, 5, i -> i + "%", i -> WcThemes.apply());

            header(t, "interface");
            t.checkPref("wc-dock", true);
            t.checkPref("wc-info-shown", true);
            if(mindustry.Vars.mobile) t.sliderPref("wc-info-offset-mobile", 0, 0, 400, 10, i -> i + "");
            else t.sliderPref("wc-info-offset", 105, 0, 600, 10, i -> i + "");
            t.checkPref("wc-core-rates", false);
            t.checkPref("wc-players-ids", true);

            header(t, "graphics");
            t.sliderPref("wc-zoomout", 1, 1, 6, i -> i == 1 ? "vanilla" : i + "x");
            t.sliderPref("wc-effects", 100, 0, 100, 10, i -> i + "%", i -> Tweaks.readPrefs());
            t.sliderPref("wc-fire-effects", 100, 0, 100, 10, i -> i + "%", i -> Tweaks.readPrefs());
            t.sliderPref("wc-weather-opacity", 100, 0, 100, 10, i -> i + "%");
            t.checkPref("wc-fullbright", false);
            t.checkPref("wc-ranges-units", true);
            t.checkPref("wc-ranges-own", true);
            t.checkPref("wc-ranges-harmless", false);

            header(t, "movement");
            t.checkPref("wc-autoboost", false);
            t.checkPref("wc-instant-turn", false);
            t.sliderPref("wc-follow-distance", 4, 2, 15, i -> i + "");
            t.checkPref("wc-keep-plans", true);
            t.sliderPref("wc-build-radius", 40, 10, 150, 5, i -> i + "");
            t.checkPref("wc-build-rebuild", true);
            t.checkPref("wc-build-assist", true);
            t.checkPref("wc-build-unfinished", true);

            header(t, "warnings");
            t.sliderPref("wc-warn-reactor-dist", 20, 5, 60, 5, i -> i + "");
            t.checkPref("wc-warn-reactor-sound", true);
            t.checkPref("wc-remove-core-reactors", false);
            t.sliderPref("wc-warn-incinerator-dist", 10, 0, 40, 2, i -> i == 0 ? "off" : i + "");
            t.checkPref("wc-warn-incinerator-sound", true);
            t.checkPref("wc-warn-slag", true);
            t.sliderPref("wc-warn-slag-dist", 10, 2, 40, 2, i -> i + "");
            t.checkPref("wc-warn-slag-sound", true);
            t.checkPref("wc-warn-break", true);
            t.checkPref("wc-warn-power", true);
            t.checkPref("wc-warn-virus", true);
            t.checkPref("wc-warn-broadcast-core", false);

            header(t, "chat");
            t.checkPref("wc-chat-clear-new-game", false);
            t.checkPref("wc-chat-log", false);
            t.checkPref("wc-chat-markers", true);
            t.checkPref("wc-signed-chat", true);
            t.checkPref("wc-highlight-wulfs", true);

            header(t, "modding");
            t.checkPref("wc-live-reload", false, v -> wulfsclient.editors.LiveReload.on = v);
            t.textPref("wc-reload-folder", "");
            t.sliderPref("wc-capture-fps", 15, 5, 30, 5, i -> i + " fps");
            t.sliderPref("wc-capture-scale", 2, 1, 4, i -> i == 1 ? "full size" : "1/" + i);
            t.sliderPref("wc-capture-seconds", 10, 5, 60, 5, i -> i + " s");

            header(t, "modules");
            for(WcModule m : WulfsClient.modules){
                t.checkPref("wc-module-" + m.id, true);
            }
        });
    }

    /** A section title with a line under it. */
    public static void header(SettingsTable t, String key){
        t.pref(new Setting("wc-section-" + key){
            {
                title = WulfsClient.bundle("section." + key);
            }

            @Override
            public void add(SettingsTable table){
                table.add("[wcaccent]" + title).left().padTop(16f).padLeft(4f).row();
                table.image(Tex.whiteui).color(WcPalette.moss).height(2f).growX().padBottom(6f).row();
            }
        });
    }

    /** Any custom row (the theme picker, for example). */
    public static void custom(SettingsTable t, arc.func.Cons<Table> builder){
        t.pref(new Setting("wc-custom-" + t.getSettings().size){
            @Override
            public void add(SettingsTable table){
                table.table(builder).left().growX().row();
            }
        });
    }

    /** Jumps the open settings dialog to our page. */
    public static void openCategory(){
        var cats = ui.settings.getCategories();
        for(int i = 0; i < cats.size; i++){
            if(cats.get(i).name.equals(WulfsClient.bundle("name"))){
                try{
                    arc.util.Reflect.invoke(mindustry.ui.dialogs.SettingsMenuDialog.class, ui.settings, "visible", new Object[]{4 + i}, int.class);
                }catch(Throwable ignored){}
            }
        }
    }
}
