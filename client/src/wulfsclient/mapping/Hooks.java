package wulfsclient.mapping;

import arc.*;
import arc.graphics.*;
import arc.input.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.editor.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.mapping.tools.*;

import static mindustry.Vars.*;

/** Puts everything into the vanilla editor: a row under the vanilla tools, an options panel, the overlay and input. */
public class Hooks{
    public static final Seq<WTool> tools = new Seq<>();
    public static WTool active;
    static Overlay overlay;
    static Table optionsPanel, popup;
    static boolean optionsOpen = true;
    static final Vec2 v = new Vec2();

    public static MapView view(){
        return Reflect.get(MapEditorDialog.class, ui.editor, "view");
    }

    @SuppressWarnings("unchecked")
    public static <T extends WTool> T tool(Class<T> type){
        return (T)tools.find(t -> t.getClass() == type);
    }

    public static void init(){
        tools.addAll(new SelectTool(), new StampTool(), new ShapeTool(), new ScatterTool(), new SmoothTool(), new PathTool(), new LinesTool(), new MeasureTool());

        History.install();
        installInput();
        ui.editor.shown(Hooks::afterBuild);
        ui.editor.hidden(() -> select(null));
        addMenuButtons();
        GenHooks.install();
    }

    public static void select(WTool tool){
        if(active == tool) return;
        if(active != null) active.deactivated();
        active = tool;
        if(tool != null){
            tool.activated();
            // park the vanilla tool on "pick" so it doesn't draw a brush or pan
            view().setTool(EditorTool.pick);
            optionsOpen = true;
        }else if(view().getTool() == EditorTool.pick){
            view().setTool(EditorTool.pencil);
        }
        rebuildOptions();
    }

    // ---- UI ----

    static void afterBuild(){
        Table tools = findTools(ui.editor);
        if(tools == null){
            Log.err("[Wülfs Mapping Editor] couldn't find the editor's tool table");
            return;
        }
        float size = mobile ? 50f : 58f;
        tools.image(Tex.whiteui, Pal.accent).colspan(3).height(3f).width(size * 3f + 3f).padTop(2).row();

        ImageButton pal = new ImageButton(Icon.add, Styles.squareTogglei);
        pal.update(() -> {
            pal.setChecked(active != null);
            pal.getStyle().imageUp = active == null ? Icon.add : active.icon;
        });
        pal.clicked(() -> showPalette(pal));
        tools.add(pal).size(size).tooltip("@wme.tools");

        ImageButton opts = new ImageButton(Icon.settings, Styles.squareTogglei);
        opts.update(() -> opts.setChecked(optionsPanel != null && optionsPanel.visible));
        opts.clicked(() -> {
            optionsOpen = !optionsOpen;
            rebuildOptions();
        });
        tools.add(opts).size(size).tooltip("@wme.options");

        ImageButton more = new ImageButton(Icon.layers, Styles.squareTogglei);
        more.update(() -> more.setChecked(Sym.on() || Analysis.enabled));
        more.clicked(() -> showMore(more));
        tools.add(more).size(size).tooltip("@wme.more");
        tools.row();

        overlay = new Overlay(view());
        ui.editor.addChild(overlay);

        optionsPanel = new Table(Styles.black8);
        ui.editor.addChild(optionsPanel);
        rebuildOptions();
    }

    static Table findTools(Group root){
        for(Element e : root.getChildren()){
            if(e instanceof ImageButton b && b.getStyle().imageUp == Icon.undo && b.parent instanceof Table t) return t;
            if(e instanceof Group g){
                Table t = findTools(g);
                if(t != null) return t;
            }
        }
        return null;
    }

    public static float panelWidth(){
        return mobile ? 250f : 290f;
    }

    public static void rebuildOptions(){
        if(optionsPanel == null) return;
        optionsPanel.clear();
        boolean show = optionsOpen && (active != null || Analysis.enabled);
        optionsPanel.visible = show;
        if(!show) return;
        optionsPanel.margin(8f);
        optionsPanel.table(head -> {
            head.left();
            if(active != null){
                head.image(active.icon).size(24f).padRight(6);
                head.add(active.name()).color(Pal.accent).growX().left();
            }else{
                head.image(Icon.map).size(24f).padRight(6);
                head.add("@wme.analysis").color(Pal.accent).growX().left();
            }
            head.button(Icon.cancel, Styles.cleari, 24f, () -> {
                optionsOpen = false;
                rebuildOptions();
            }).size(36f);
        }).growX().row();
        Table body = new Table();
        body.top().left().defaults().left();
        if(active != null){
            String desc = active.description();
            if(!desc.isEmpty()) body.add(desc).color(Color.lightGray).wrap().growX().padBottom(4).row();
            active.options(body);
        }
        if(Analysis.enabled){
            if(active != null) body.add("@wme.analysis").color(Pal.accent).padTop(10).row();
            Analysis.options(body);
        }
        ScrollPane pane = new ScrollPane(body, Styles.smallPane);
        pane.setScrollingDisabled(true, false);
        pane.setFadeScrollBars(false);
        optionsPanel.add(pane).width(panelWidth()).maxHeight(Core.graphics.getHeight() / Scl.scl(1f) - 120f).growY();
        optionsPanel.update(() -> {
            MapView view = view();
            if(view.getScene() == null) return;
            Vec2 p = view.localToStageCoordinates(Tmp.v1.set(0, view.getHeight()));
            optionsPanel.pack();
            float maxH = view.getHeight() - 16f;
            if(optionsPanel.getHeight() > maxH){
                optionsPanel.setHeight(maxH);
                optionsPanel.layout();
            }
            optionsPanel.setPosition(p.x + 8f, p.y - 8f, Align.topLeft);
        });
        optionsPanel.toFront();
    }

    /** A floating panel next to a button; closes when you tap anywhere else. */
    static void popup(Element anchor, Cons2<Table, Runnable> builder){
        if(popup != null) popup.remove();
        Table shade = new Table();
        shade.setFillParent(true);
        shade.touchable = Touchable.enabled;
        Table t = new Table(Styles.black9);
        t.margin(6f);
        Runnable close = () -> {
            shade.remove();
            if(popup == shade) popup = null;
        };
        shade.addListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(event.targetActor == shade){
                    // remove after the event finishes; removing it mid-event crashes the scene
                    Core.app.post(close);
                    return true;
                }
                return false;
            }
        });
        builder.get(t, close);
        t.pack();
        shade.addChild(t);
        // open to the right of the whole tool column, level with the button
        Element col = anchor.parent != null ? anchor.parent : anchor;
        Vec2 c = col.localToStageCoordinates(Tmp.v2.set(col.getWidth(), 0));
        Vec2 p = anchor.localToStageCoordinates(Tmp.v1.set(anchor.getWidth(), anchor.getHeight()));
        t.setPosition(c.x + 6f, Math.max(p.y, t.getHeight() + 4f), Align.topLeft);
        if(t.y + t.getHeight() > Core.graphics.getHeight()) t.y = Core.graphics.getHeight() - t.getHeight();
        ui.editor.addChild(shade);
        popup = shade;
    }

    interface Cons2<A, B>{
        void get(A a, B b);
    }

    static void showPalette(Element anchor){
        popup(anchor, (t, close) -> {
            t.defaults().size(mobile ? 210f : 240f, mobile ? 52f : 56f).pad(2);
            int i = 0;
            for(WTool tool : tools){
                t.button(b -> {
                    b.left().margin(6);
                    b.image(tool.icon).size(26f).padRight(8);
                    b.add(tool.name()).left().growX().wrap();
                }, Styles.flatTogglet, () -> {
                    select(active == tool ? null : tool);
                    close.run();
                }).checked(b -> active == tool);
                if(++i % 2 == 0) t.row();
            }
            if(active != null){
                if(i % 2 != 0) t.row();
                t.button(b -> {
                    b.left().margin(6);
                    b.image(Icon.cancel).size(26f).padRight(8);
                    b.add("@wme.backtovanilla").left().growX().wrap();
                }, Styles.flatt, () -> {
                    select(null);
                    view().setTool(EditorTool.pencil);
                    close.run();
                }).colspan(2).width(mobile ? 424f : 484f);
            }
        });
    }

    static void showMore(Element anchor){
        popup(anchor, (t, close) -> {
            t.defaults().size(mobile ? 280f : 300f, mobile ? 50f : 54f).pad(2);
            t.button(b -> {
                b.left().margin(6);
                b.image(Icon.flipX).size(26f).padRight(8);
                b.label(() -> Core.bundle.get("wme.symmetry") + ": " + Sym.label()).left().growX().wrap();
            }, Styles.flatt, () -> Sym.mode = (Sym.mode + 1) % Sym.names.length).row();
            t.table(r -> {
                r.visible(() -> Sym.mode == 5);
                r.defaults().size(60f, 44f).pad(2);
                r.button("-", Styles.flatt, () -> Sym.radial = Math.max(2, Sym.radial - 1));
                r.label(() -> "×" + Sym.radial).width(80f).center();
                r.button("+", Styles.flatt, () -> Sym.radial = Math.min(12, Sym.radial + 1));
            }).height(48f).row();
            t.button(b -> {
                b.left().margin(6);
                b.image(Icon.map).size(26f).padRight(8);
                b.add("@wme.analysis").left().growX().wrap();
            }, Styles.flatTogglet, () -> {
                Analysis.enabled = !Analysis.enabled;
                if(Analysis.enabled){
                    Analysis.compute();
                    optionsOpen = true;
                }
                rebuildOptions();
                close.run();
            }).checked(b -> Analysis.enabled).row();
            item(t, Icon.list, "@wme.history", () -> { close.run(); History.show(); });
            item(t, Icon.box, "@wme.stamps", () -> { close.run(); Stamps.show(); });
            item(t, Icon.refresh, "@wme.replace", () -> { close.run(); ReplaceDialog.show(); });
            t.button(b -> {
                b.left().margin(6);
                b.image(Icon.info).size(26f).padRight(8);
                b.add("@wme.showinfo").left().growX().wrap();
            }, Styles.flatTogglet, () -> Overlay.showInfo = !Overlay.showInfo).checked(b -> Overlay.showInfo).row();
            t.button(b -> {
                b.left().margin(6);
                b.image(Icon.production).size(26f).padRight(8);
                b.add("@wme.noores").left().growX().wrap();
            }, Styles.flatTogglet, () -> {
                if(noRandomOres()) editor.tags.remove("genfilters");
                else editor.tags.put("genfilters", "[]");
                ui.editor.resetSaved();
            }).checked(b -> noRandomOres()).row();
        });
    }

    static boolean noRandomOres(){
        String g = editor.tags.get("genfilters", "");
        return !g.isEmpty() && g.replace(" ", "").equals("[]");
    }

    static void item(Table t, Drawable icon, String text, Runnable run){
        t.button(b -> {
            b.left().margin(6);
            b.image(icon).size(26f).padRight(8);
            b.add(text).left().growX().wrap();
        }, Styles.flatt, run).row();
    }

    static void addMenuButtons(){
        BaseDialog menu = Reflect.get(MapEditorDialog.class, ui.editor, "menu");
        menu.cont.row();
        menu.cont.table(t -> {
            t.defaults().size(180f, 60f).padBottom(5).padRight(5).padLeft(5);
            t.button("@wme.history", Icon.list, () -> { menu.hide(); History.show(); });
            t.button("@wme.stamps", Icon.box, () -> { menu.hide(); Stamps.show(); });
            t.row();
            t.button("@wme.replace", Icon.refresh, () -> { menu.hide(); ReplaceDialog.show(); });
            t.button("@wme.analysis", Icon.map, () -> {
                menu.hide();
                Analysis.enabled = true;
                Analysis.compute();
                optionsOpen = true;
                rebuildOptions();
            });
        }).padTop(6);
    }

    // ---- input ----

    static int lastX, lastY, startX, startY;
    static boolean symDrawing;
    static EditorTool symTool;

    static void installInput(){
        MapView view = view();
        view.addCaptureListener(new InputListener(){
            boolean ours;

            @Override
            public boolean mouseMoved(InputEvent event, float x, float y){
                Overlay.toTile(view, x, y, v);
                Overlay.mouseX = v.x;
                Overlay.mouseY = v.y;
                if(active != null) active.hover(v.x, v.y);
                return false;
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Element toActor){
                if(pointer == -1) Overlay.mouseX = -1;
            }

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(pointer != 0) return false;
                ours = false;
                Overlay.toTile(view, x, y, v);
                Overlay.mouseX = v.x;
                Overlay.mouseY = v.y;
                if(active != null){
                    if(button == KeyCode.mouseMiddle) return false;
                    if(view.getTool() != EditorTool.pick){
                        // the person picked a vanilla tool: put ours away
                        select(null);
                        return false;
                    }
                    event.stop();
                    ours = true;
                    if(button == KeyCode.mouseRight){
                        active.cancel();
                        return true;
                    }
                    active.down(v.x, v.y);
                    return true;
                }
                // symmetry for vanilla tools
                symDrawing = false;
                if(Sym.on() && button != KeyCode.mouseMiddle){
                    EditorTool tool = button == KeyCode.mouseRight ? EditorTool.eraser : view.getTool();
                    if(tool == EditorTool.zoom || tool == EditorTool.pick) return false;
                    Point2 p = view.project(x, y);
                    lastX = startX = p.x;
                    lastY = startY = p.y;
                    symTool = tool;
                    symDrawing = true;
                    if(tool != EditorTool.line){
                        int px = p.x, py = p.y;
                        Sym.copies(px, py, tool::touched);
                    }
                    return true;
                }
                return false;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                Overlay.toTile(view, x, y, v);
                Overlay.mouseX = v.x;
                Overlay.mouseY = v.y;
                if(ours && active != null){
                    event.stop();
                    active.drag(v.x, v.y);
                    return;
                }
                if(symDrawing && symTool.draggable){
                    Point2 p = view.project(x, y);
                    int px = p.x, py = p.y;
                    if(px != lastX || py != lastY){
                        Bresenham2.line(lastX, lastY, px, py, (cx, cy) -> Sym.copies(cx, cy, symTool::touched));
                        lastX = px;
                        lastY = py;
                    }
                }
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                Overlay.toTile(view, x, y, v);
                if(ours && active != null){
                    event.stop();
                    ours = false;
                    if(button != KeyCode.mouseRight) active.up(v.x, v.y);
                    editor.flushOp();
                    return;
                }
                if(symDrawing){
                    symDrawing = false;
                    if(symTool == EditorTool.line){
                        Point2 p = view.project(x, y);
                        int ex = p.x, ey = p.y;
                        if(symTool.mode == 1){
                            if(Math.abs(ex - startX) > Math.abs(ey - startY)) ey = startY;
                            else ex = startX;
                        }
                        Point2 a = new Point2(), b = new Point2();
                        for(int k = 1; k < Sym.count(); k++){
                            Sym.apply(k, startX, startY, a);
                            Sym.apply(k, ex, ey, b);
                            symTool.touchedLine(a.x, a.y, b.x, b.y);
                        }
                    }
                }
            }
        });
    }

    /** Desktop shortcuts while the editor is open. */
    static void keys(){
        if(!ui.editor.isShown() || Core.scene.hasField() || Core.scene.hasDialog() && !ui.editor.isShown()) return;
        if(Core.scene.getKeyboardFocus() != null && !Core.scene.getKeyboardFocus().isDescendantOf(ui.editor)) return;
        boolean ctrl = Core.input.ctrl();
        if(ctrl && Core.input.keyTap(KeyCode.c)) Actions.copy();
        if(ctrl && Core.input.keyTap(KeyCode.x)) Actions.cut();
        if(ctrl && Core.input.keyTap(KeyCode.v)) Actions.pasteTool();
        if(ctrl && Core.input.keyTap(KeyCode.a)) Sel.all();
        if(ctrl && Core.input.keyTap(KeyCode.d)) Sel.clear();
        if((Core.input.keyTap(KeyCode.del) || Core.input.keyTap(KeyCode.forwardDel)) && Sel.any()) Actions.delete();
        if(ctrl && Core.input.keyTap(KeyCode.h)) History.show();
        if(ctrl && Core.input.keyTap(KeyCode.f)) ReplaceDialog.show();
        if(ctrl && Core.input.keyTap(KeyCode.m)) select(active instanceof SelectTool ? null : tool(SelectTool.class));
    }
}
