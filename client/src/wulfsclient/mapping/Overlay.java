package wulfsclient.mapping;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.editor.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.world.*;

import static mindustry.Vars.*;

/** Draws on top of the editor's map view: selection, tool previews, analysis, symmetry axes, tile info. */
public class Overlay extends Element{
    MapView view;
    float ox, oy, tsize;
    Texture selTex;
    public static boolean showInfo = true;
    public static float mouseX = -1, mouseY = -1;

    public Overlay(MapView view){
        this.view = view;
        touchable = Touchable.disabled;
        setFillParent(true);
    }

    /** Recomputes where the map is drawn. Same maths as MapView. */
    void layoutMap(){
        float zoom = Reflect.get(MapView.class, view, "zoom"), offx = Reflect.get(MapView.class, view, "offsetx"), offy = Reflect.get(MapView.class, view, "offsety");
        float ratio = 1f / ((float)editor.width() / editor.height());
        float size = Math.min(view.getWidth(), view.getHeight());
        float sclw = size * zoom, sclh = size * zoom * ratio;
        Vec2 base = view.localToStageCoordinates(Tmp.v1.set(0, 0));
        Vec2 local = stageToLocalCoordinates(Tmp.v2.set(base));
        float cx = local.x + view.getWidth() / 2f + offx * zoom, cy = local.y + view.getHeight() / 2f + offy * zoom;
        ox = x + cx - sclw / 2f;
        oy = y + cy - sclh / 2f;
        tsize = sclw / editor.width();
    }

    /** Tile coordinate to screen. */
    public float sx(float tx){
        return ox + tx * tsize;
    }

    public float sy(float ty){
        return oy + ty * tsize;
    }

    public float ts(){
        return tsize;
    }

    public void tileRect(int x, int y, int w, int h){
        Lines.rect(sx(x), sy(y), w * tsize, h * tsize);
    }

    public void full(Texture tex){
        Draw.rect(Draw.wrap(tex), sx(editor.width() / 2f), sy(editor.height() / 2f), editor.width() * tsize, editor.height() * tsize);
    }

    public void label(String text, float tx, float ty){
        if(text.startsWith("@")) text = Core.bundle.get(text.substring(1));
        Fonts.outline.draw(text, sx(tx), sy(ty), Color.white, 0.9f, false, Align.bottomLeft);
    }

    /** Converts a position in the view's own coordinates to tiles. */
    public static Vec2 toTile(MapView view, float lx, float ly, Vec2 out){
        float zoom = Reflect.get(MapView.class, view, "zoom"), offx = Reflect.get(MapView.class, view, "offsetx"), offy = Reflect.get(MapView.class, view, "offsety");
        float ratio = 1f / ((float)editor.width() / editor.height());
        float size = Math.min(view.getWidth(), view.getHeight());
        float sclw = size * zoom, sclh = size * zoom * ratio;
        return out.set((lx - view.getWidth() / 2f + sclw / 2f - offx * zoom) / sclw * editor.width(), (ly - view.getHeight() / 2f + sclh / 2f - offy * zoom) / sclh * editor.height());
    }

    @Override
    public void act(float delta){
        super.act(delta);
        Analysis.update();
        Hooks.keys();
    }

    @Override
    public void draw(){
        if(editor.width() == 0 || view.getScene() == null) return;
        layoutMap();
        Vec2 base = stageToLocalCoordinates(view.localToStageCoordinates(Tmp.v3.set(0, 0)));
        if(!ScissorStack.push(Tmp.r1.set(x + base.x + Core.scene.marginLeft, y + base.y + Core.scene.marginBottom, view.getWidth(), view.getHeight()))) return;

        Analysis.draw(this);

        Sel.ensure();
        if(Sel.dirty){
            Sel.dirty = false;
            if(selTex != null){
                selTex.dispose();
                selTex = null;
            }
            if(Sel.count > 0){
                Pixmap p = new Pixmap(Sel.w, Sel.h);
                Sel.fill(p);
                selTex = new Texture(p);
                p.dispose();
            }
        }
        if(selTex != null && Sel.count > 0){
            Draw.color();
            full(selTex);
        }

        if(Sym.on()){
            Draw.color(Pal.accent, 0.55f);
            Lines.stroke(2f);
            float cx = sx(Sym.centerX() + 0.5f), cy = sy(Sym.centerY() + 0.5f);
            float w = editor.width() * tsize, h = editor.height() * tsize;
            switch(Sym.mode){
                case 1 -> Lines.line(cx, oy, cx, oy + h);
                case 2 -> Lines.line(ox, cy, ox + w, cy);
                case 3 -> { Lines.line(cx, oy, cx, oy + h); Lines.line(ox, cy, ox + w, cy); }
                case 4, 5 -> {
                    Fill.circle(cx, cy, 5f);
                    if(Sym.mode == 5) for(int k = 0; k < Sym.radial; k++){
                        float a = 360f / Sym.radial * k + 90f;
                        Lines.line(cx, cy, cx + arc.math.Mathf.cosDeg(a) * Math.max(w, h), cy + arc.math.Mathf.sinDeg(a) * Math.max(w, h));
                    }
                }
            }
            Draw.reset();
        }

        if(Hooks.active != null) Hooks.active.draw(this);
        Draw.reset();
        ScissorStack.pop();

        if(showInfo) drawInfo(base);
    }

    void drawInfo(Vec2 base){
        StringBuilder s = new StringBuilder();
        if(mouseX >= 0){
            int tx = (int)Math.floor(mouseX), ty = (int)Math.floor(mouseY);
            if(Paint.inBounds(tx, ty)){
                Tile t = editor.tile(tx, ty);
                s.append("[accent]").append(tx).append(", ").append(ty).append("[]  ").append(t.floor().localizedName);
                if(t.overlay() != Blocks.air) s.append(" / ").append(t.overlay().localizedName);
                if(t.block() != Blocks.air) s.append(" / ").append(t.block().localizedName);
            }
        }
        if(Sel.count > 0) s.append(s.length() > 0 ? "   " : "").append(Core.bundle.format("wme.info.selection", Sel.maxX - Sel.minX + 1, Sel.maxY - Sel.minY + 1));
        if(Sym.on()) s.append(s.length() > 0 ? "   " : "").append(Core.bundle.get("wme.symmetry")).append(": ").append(Sym.label());
        s.append(s.length() > 0 ? "   " : "").append(editor.width()).append(" × ").append(editor.height());
        Fonts.outline.draw(s.toString(), x + base.x + 8f, y + base.y + 8f + Fonts.outline.getLineHeight(), Color.white, 0.8f, false, Align.bottomLeft);
    }

    // ---- small UI helpers shared by the tools ----

    public static void choice(Table t, String title, Intp get, Intc set, String... names){
        t.add(title).left().color(Pal.accent).padTop(4).row();
        t.table(r -> {
            r.defaults().growX().height(42f).pad(1);
            for(int i = 0; i < names.length; i++){
                int idx = i;
                r.button(names[i], Styles.flatTogglet, () -> {
                    set.get(idx);
                    Core.app.post(Hooks::rebuildOptions);
                }).update(b -> b.setChecked(get.get() == idx)).get().getLabel().setWrap(true);
                if(names.length > 3 && i == 1) r.row();
            }
        }).growX().row();
    }

    public static void slider(Table t, String title, float min, float max, float step, Floatp get, Floatc set){
        Slider s = new Slider(min, max, step, false);
        s.setValue(get.get());
        s.moved(set);
        Table l = new Table();
        l.touchable = Touchable.disabled;
        l.add(title).style(Styles.outlineLabel).left().growX();
        l.label(() -> Strings.autoFixed(get.get(), 2)).style(Styles.outlineLabel).right();
        l.marginLeft(8).marginRight(8);
        t.stack(s, l).growX().height(42f).pad(2).row();
    }

    public static void action(Table t, String text, Drawable icon, Runnable run){
        float w = (Hooks.panelWidth() - 24f) / 2f;
        t.button(b -> {
            b.left().margin(4);
            b.image(icon).size(mobile ? 18f : 22f).padRight(mobile ? 2f : 4f);
            b.add(text).growX().left().wrap().fontScale(mobile ? 0.72f : 0.85f);
        }, Styles.flatBordert, run).width(w).height(46f).pad(2);
    }

    /** Shows which block the tool will use: the one picked in the vanilla block list. */
    public static void blockInfo(Table t){
        t.table(b -> {
            b.left();
            b.image().size(32f).update(i -> i.setDrawable(new TextureRegionDrawable(editor.drawBlock.uiIcon)));
            b.label(() -> editor.drawBlock.localizedName).padLeft(8).growX().left().wrap();
        }).growX().pad(4).row();
        t.add("@wme.usesblock").color(Color.lightGray).wrap().growX().left().row();
    }
}
