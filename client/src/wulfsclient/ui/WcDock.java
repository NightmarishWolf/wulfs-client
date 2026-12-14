package wulfsclient.ui;

import arc.*;
import arc.func.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;
import wulfsclient.WulfsClient.*;
import wulfsclient.player.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/**
 * The tool dock on the left edge of the HUD: the buttons you picked, in rows, with a fold tab and a cog to choose
 * which buttons it shows. Settings: wc-dock-buttons (action ids in order), wc-dock-rows, wc-dock-open.
 */
public class WcDock{
    public static final String defaultButtons = "palette,ranges,timers,history,hideunits,navigate,automine,autobuild,marker,players,inspector,debug,sandbox,sprites,paint,atlas,profiler,capture,console";

    /** Which actions show as "on" in the dock. */
    static final ObjectMap<String, Boolp> states = new ObjectMap<>();

    static{
        states.put("ranges", () -> RangeOverlay.shown);
        states.put("timers", () -> BlockTimers.shown);
        states.put("history", () -> TileHistory.hover);
        states.put("hideunits", () -> WulfsClient.hideUnits);
        states.put("navigate", Navigation::active);
        states.put("automine", () -> Automation.mining);
        states.put("autobuild", () -> Automation.building);
        states.put("debug", () -> DebugOverlays.panelShown);
        states.put("sandbox", () -> Sandbox.panelShown);
        states.put("paint", () -> wulfsclient.sprites.Sprites.brush != null && wulfsclient.sprites.Sprites.brush.active);
        states.put("profiler", () -> Profiler.panelShown);
        states.put("capture", () -> Capture.recording);
        states.put("livereload", () -> wulfsclient.editors.LiveReload.on);
    }

    boolean open;
    Table buttons;

    public void build(Group parent){
        open = Core.settings.getBool("wc-dock-open", true);
        parent.fill(t -> {
            t.name = "wc-dock";
            t.top().left();
            t.visible(() -> ui.hudfrag.shown && state.isGame());
            t.update(() -> t.marginTop(topOffset()));
            t.table(col -> {
                col.left();
                buttons = new Table(panel);
                buttons.margin(2f);
                col.add(buttons).left().visible(() -> Core.settings.getBool("wc-dock", true)).row();
                col.add(InfoCorner.panel).left().padTop(4f);
            });
        });
        rebuild();
    }

    public static Seq<String> chosen(){
        Seq<String> out = new Seq<>();
        for(String raw : Core.settings.getString("wc-dock-buttons", defaultButtons).split(",")){
            String id = raw.trim();
            if(!id.isEmpty() && WulfsClient.actions.contains(a -> a.id.equals(id)) && !out.contains(id)) out.add(id);
        }
        return out;
    }

    /** Lays the dock out again: fold tab, the chosen buttons in rows, and the cog. Closed, only the fold tab shows. */
    public void rebuild(){
        if(buttons == null) return;
        buttons.clear();
        buttons.left().top();
        ImageButton fold = buttons.button(open ? Icon.leftOpen : Icon.rightOpen, dockButton, 22f, () -> {
            open = !open;
            Core.settings.put("wc-dock-open", open);
            rebuild();
        }).size(40f).pad(1f).top().get();
        fold.addListener(new Tooltip(tt -> tt.background(panelSolid).margin(6f).label(() -> WulfsClient.bundle(open ? "dock.fold" : "dock.unfold"))));
        if(!open){
            buttons.pack();
            return;
        }

        Seq<String> ids = chosen();
        int rows = Math.max(1, Core.settings.getInt("wc-dock-rows", 2));
        //the cog takes the last spot
        int total = ids.size + 1, perRow = Math.max(1, Mathf.ceil(total / (float)rows));
        buttons.table(grid -> {
            grid.left().top().defaults().size(40f).pad(1f);
            int i = 0;
            for(String id : ids){
                button(grid, id);
                if(++i % perRow == 0) grid.row();
            }
            ImageButton cog = grid.button(Icon.settings, dockButton, 22f, () -> new Customize().show()).get();
            cog.addListener(new Tooltip(tt -> tt.background(panelSolid).margin(6f).add(WulfsClient.bundle("dock.customize"))));
        }).top();
        buttons.pack();
    }

    void button(Table t, String id){
        WcAction a = WulfsClient.actions.find(x -> x.id.equals(id));
        if(a == null) return;
        ImageButton b = t.button(a.icon, dockButton, 22f, a.run).get();
        ImageButton.ImageButtonStyle off = b.getStyle(), lit = new ImageButton.ImageButtonStyle(dockButtonOn);
        lit.imageUp = off.imageUp;
        Boolp on = states.get(id);
        if(on != null) b.update(() -> b.setStyle(on.get() ? lit : off));
        String key = a.key == null ? "" : " [gray](" + a.key.value.key.toString() + ")";
        b.addListener(new Tooltip(tt -> tt.background(panelSolid).margin(6f).add(a.name() + key)));
    }

    /** Pick which buttons the dock shows, their order and how many rows. */
    class Customize extends BaseDialog{
        Seq<String> picked = chosen();
        Table list = new Table();

        Customize(){
            super(WulfsClient.bundle("dock.customize"));
            addCloseButton();
            buttons.button("@wc.dock.reset", Icon.refresh, () -> {
                picked = Seq.with(defaultButtons.split(","));
                save();
                refill();
            }).size(210f, 64f);
            buttons.button("@wc.dock.allsettings", Icon.settings, () -> {
                hide();
                WulfsClient.openSettings();
            }).size(260f, 64f);

            cont.table(top -> {
                top.add(WulfsClient.bundle("dock.rows")).padRight(10f);
                for(int r = 1; r <= 4; r++){
                    int rr = r;
                    top.button(String.valueOf(r), Styles.flatTogglet, () -> {
                        Core.settings.put("wc-dock-rows", rr);
                        WcDock.this.rebuild();
                    }).size(48f).checked(b -> Core.settings.getInt("wc-dock-rows", 2) == rr).pad(2f);
                }
            }).left().row();
            cont.add(WulfsClient.bundle("dock.help")).color(arc.graphics.Color.lightGray).left().padTop(6f).row();
            cont.pane(list).growY().width(580f).padTop(6f);
            refill();
        }

        void refill(){
            list.clear();
            list.left().top().defaults().left().pad(2f);
            //picked buttons first, in dock order, then everything else
            Seq<WcAction> all = new Seq<>();
            for(String id : picked){
                WcAction a = WulfsClient.actions.find(x -> x.id.equals(id));
                if(a != null) all.add(a);
            }
            for(WcAction a : WulfsClient.actions) if(!all.contains(a)) all.add(a);

            for(WcAction a : all){
                boolean on = picked.contains(a.id);
                list.table(panel, row -> {
                    row.margin(4f).left();
                    row.check("", on, v -> {
                        if(v) picked.add(a.id);
                        else picked.remove(a.id);
                        save();
                        refill();
                    }).padRight(4f);
                    row.image(a.icon).size(26f).padRight(8f);
                    row.add(a.name()).width(350f).left().wrap();
                    if(on){
                        row.button(Icon.upOpen, Styles.cleari, () -> move(a.id, -1)).size(36f);
                        row.button(Icon.downOpen, Styles.cleari, () -> move(a.id, 1)).size(36f);
                    }
                }).growX().row();
            }
        }

        void move(String id, int dir){
            int i = picked.indexOf(id), j = i + dir;
            if(i < 0 || j < 0 || j >= picked.size) return;
            picked.swap(i, j);
            save();
            refill();
        }

        void save(){
            Core.settings.put("wc-dock-buttons", picked.toString(","));
            WcDock.this.rebuild();
        }
    }

    static final arc.math.geom.Vec2 tmpPos = new arc.math.geom.Vec2();

    /** On phones the wave panel moves around with screen size, so sit right under it; the setting adds to that. */
    static float topOffset(){
        if(!mindustry.Vars.mobile) return Core.settings.getInt("wc-info-offset", 105);
        int set = Core.settings.getInt("wc-info-offset-mobile", 0);
        arc.scene.Element status = Core.scene.find("statustable");
        if(status == null || !status.visible) return set;
        status.localToStageCoordinates(tmpPos.set(0f, 0f));
        float below = (Core.scene.getHeight() - tmpPos.y) / arc.scene.ui.layout.Scl.scl(1f);
        return below + 4f + set;
    }
}
