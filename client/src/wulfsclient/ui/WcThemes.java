package wulfsclient.ui;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.ui.*;
import wulfsclient.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/**
 * UI themes. A theme is a handful of base colours (background, border, accent, warning, text); every panel,
 * button, check box and highlight colour of the restyled UI is worked out from them. "Vanilla" turns the restyle off.
 * Settings: wc-theme (theme id), wc-theme-custom (bg,border,accent,warn,text hex), wc-ui-opacity (panel opacity %).
 */
public class WcThemes{
    public static final OrderedMap<String, Theme> themes = new OrderedMap<>();

    static{
        add("nyfalis", "151913", "3b4a31", "657a4e", "a6c47a", "c0612a", "a7aab2");
        add("vanilla", "000000", "454545", "454545", "ffd37f", "e55454", "ffffff");
        add("midnight", "0f1320", "28324f", "3f5487", "7fb2ff", "ff6b6b", "aab3c8");
        add("ember", "1a1310", "4a2a1a", "7a3e1e", "ff9a4d", "ff5a5a", "c8b4a6");
        add("frost", "141b20", "2f4450", "4f7484", "a8e6ff", "ff7a8a", "b8c8d0");
        add("amethyst", "18121f", "3d2a52", "644287", "c39bff", "ff7096", "b9aec8");
        add("sakura", "1f1418", "52303d", "8a4d63", "ffadc8", "ff6b6b", "d0b8c0");
        add("contrast", "000000", "8a8a8a", "c8c8c8", "ffe14d", "ff4d4d", "ffffff");
        add("terminal", "050a05", "1b3d1b", "2f6b2f", "4dff6a", "ff5040", "9fd49f");
        add("custom", "151913", "3b4a31", "657a4e", "a6c47a", "c0612a", "a7aab2");
    }

    static void add(String id, String bg, String borderDark, String border, String accent, String warn, String text){
        themes.put(id, new Theme(id, bg, borderDark, border, accent, warn, text));
    }

    public static String current(){
        return Core.settings.getString("wc-theme", "nyfalis");
    }

    public static Theme theme(){
        String id = current();
        if(id.equals("custom")) return custom();
        return themes.get(id, themes.get("nyfalis"));
    }

    static Theme custom(){
        String[] c = Core.settings.getString("wc-theme-custom", "151913,3b4a31,657a4e,a6c47a,c0612a,a7aab2").split(",");
        Theme base = themes.get("nyfalis");
        if(c.length < 6) return base;
        try{
            return new Theme("custom", c[0], c[1], c[2], c[3], c[4], c[5]);
        }catch(Throwable t){
            return base;
        }
    }

    static Color[] originals;
    static Color[] all(){
        return new Color[]{stoneFill, stoneFillSolid, stoneHover, stoneDown, mossDark, moss, mossLight, rust, rustDark, stoneText, panelDarkFill, onFill, rustFill,
            WcStyle.stoneBlack, WcStyle.stonePanel, WcStyle.stonePanelDark, WcStyle.stoneOver, WcStyle.stoneDisabled, WcStyle.borderDisabled};
    }

    /** Copies a theme into the shared palette colours. Everything drawn from them updates on the next frame. */
    public static void fill(Theme t){
        Color[] all = all();
        if(originals == null){
            originals = new Color[all.length];
            for(int i = 0; i < all.length; i++) originals[i] = all[i].cpy();
            //older versions had an on/off switch for the restyle
            if(!Core.settings.has("wc-theme") && !Core.settings.getBool("wc-nyfalis-style", true)) Core.settings.put("wc-theme", "vanilla");
        }
        float alpha = Core.settings.getInt("wc-ui-opacity", 90) / 100f;
        if(t.id.equals("nyfalis")){
            //the approved Nyfalis colours exactly; only the opacity setting changes them
            for(int i = 0; i < all.length; i++) all[i].set(originals[i]);
            float scale = alpha / 0.9f;
            for(Color c : new Color[]{stoneFill, stoneFillSolid, stoneHover, stoneDown, panelDarkFill, onFill, rustFill}) c.a = Math.min(1f, c.a * scale);
            Colors.put("wcaccent", mossLight);
            Colors.put("wcwarn", rust);
            Colors.put("wcmoss", moss);
            return;
        }
        stoneFill.set(t.bg).a(alpha * 0.95f);
        stoneFillSolid.set(t.bg).a(Math.min(1f, alpha + 0.05f));
        stoneHover.set(t.bg).lerp(t.border, 0.25f).a(Math.min(1f, alpha + 0.05f));
        stoneDown.set(t.bg).mul(0.7f).a(Math.min(1f, alpha + 0.05f));
        mossDark.set(t.borderDark);
        moss.set(t.border);
        mossLight.set(t.accent);
        rust.set(t.warn);
        rustDark.set(t.warn).mul(0.6f).a(1f);
        stoneText.set(t.text);
        panelDarkFill.set(t.bg).mul(0.85f).a(Math.min(1f, alpha + 0.1f));
        onFill.set(t.bg).lerp(t.border, 0.35f).a(Math.min(1f, alpha + 0.05f));
        rustFill.set(t.bg).lerp(t.warn, 0.06f).a(Math.min(1f, alpha + 0.05f));

        WcStyle.stoneBlack.set(t.bg).mul(0.55f).a(1f);
        WcStyle.stonePanel.set(t.bg).lerp(t.borderDark, 0.3f).a(1f);
        WcStyle.stonePanelDark.set(t.bg).mul(0.85f).a(1f);
        WcStyle.stoneOver.set(t.bg).lerp(t.border, 0.35f).a(1f);
        WcStyle.stoneDisabled.set(t.bg).mul(0.7f).a(0.7f);
        WcStyle.borderDisabled.set(t.borderDark).mul(0.6f).a(1f);

        Colors.put("wcaccent", mossLight);
        Colors.put("wcwarn", rust);
        Colors.put("wcmoss", moss);
    }

    /** Applies the chosen theme. Called on load and whenever a theme setting changes. */
    public static void apply(){
        Theme t = theme();
        fill(t);
        if(t.id.equals("vanilla")){
            WcStyle.set(false);
        }else if(WcStyle.loaded){
            WcStyle.set(false);
            WcStyle.set(true);
        }
    }

    public static void choose(String id){
        Core.settings.put("wc-theme", id);
        //Nyfalis ships the Nyfalis look itself; for any other theme ours has to take over
        var nyf = mods.getMod("olupis");
        if(!id.equals("nyfalis") && !id.equals("vanilla") && nyf != null && nyf.enabled() && Core.settings.getBool("nyfalis-ui-style", true)){
            Core.settings.put("nyfalis-ui-style", false);
            ui.showInfo(WulfsClient.bundle("theme.nyfalisnote"));
        }
        WcStyle.load();
        apply();
    }

    /** The theme picker shown in the settings page. */
    public static void picker(Table t){
        t.table(list -> {
            list.left();
            int i = 0;
            for(Theme th : themes.values()){
                Theme shown = th.id.equals("custom") ? custom() : th;
                Button b = new Button(Styles.flatTogglet);
                b.table(sw -> {
                    sw.add(new Swatch(shown.bg)).size(14f, 28f);
                    sw.add(new Swatch(shown.border)).size(14f, 28f);
                    sw.add(new Swatch(shown.accent)).size(14f, 28f);
                    sw.add(new Swatch(shown.warn)).size(14f, 28f);
                }).padRight(8f);
                b.add(WulfsClient.bundle("theme." + th.id)).left().growX();
                b.update(() -> b.setChecked(current().equals(th.id)));
                b.clicked(() -> choose(th.id));
                list.add(b).size(230f, 44f).pad(2f);
                if(++i % 3 == 0) list.row();
            }
        }).left().row();

        t.table(c -> {
            c.left();
            c.add(WulfsClient.bundle("theme.customlabel")).color(Color.lightGray).left().row();
            TextField field = c.field(Core.settings.getString("wc-theme-custom", "151913,3b4a31,657a4e,a6c47a,c0612a,a7aab2"), v -> {}).width(520f).left().get();
            c.button(Icon.ok, Styles.cleari, () -> {
                String v = field.getText().replace("#", "").replace(" ", "");
                if(custom(v) == null){
                    ui.showInfo(WulfsClient.bundle("theme.custombad"));
                    return;
                }
                Core.settings.put("wc-theme-custom", v);
                choose("custom");
            }).size(40f);
        }).left().padTop(4f).row();
    }

    static @Nullable Theme custom(String v){
        String[] c = v.split(",");
        if(c.length < 6) return null;
        try{
            return new Theme("custom", c[0], c[1], c[2], c[3], c[4], c[5]);
        }catch(Throwable t){
            return null;
        }
    }

    /** A flat colour square. Draws its own colour so UI restyles that recolour gold images can't change it. */
    static class Swatch extends arc.scene.Element{
        final Color colour;

        Swatch(Color colour){
            this.colour = colour.cpy();
        }

        @Override
        public void draw(){
            arc.graphics.g2d.Draw.color(colour.r, colour.g, colour.b, parentAlpha);
            arc.graphics.g2d.Fill.crect(x, y, width, height);
            arc.graphics.g2d.Draw.reset();
        }
    }

    public static class Theme{
        public final String id;
        public final Color bg, borderDark, border, accent, warn, text;

        Theme(String id, String bg, String borderDark, String border, String accent, String warn, String text){
            this.id = id;
            this.bg = Color.valueOf(bg);
            this.borderDark = Color.valueOf(borderDark);
            this.border = Color.valueOf(border);
            this.accent = Color.valueOf(accent);
            this.warn = Color.valueOf(warn);
            this.text = Color.valueOf(text);
        }
    }
}
