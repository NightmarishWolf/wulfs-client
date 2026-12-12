package wulfsclient.mapping.tools;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.ui.*;
import wulfsclient.mapping.*;

import static mindustry.Vars.*;

/**
 * Named paths: polylines saved into the map's rules (tag "wc-paths") for any mod to read.
 * Format, one path per line: name|width|x,y;x,y;... (tile coordinates, may be fractional).
 */
public class LinesTool extends WTool{
    public static final String tag = "wc-paths";

    public static class NamedPath{
        public String name;
        public float width = 3f;
        public final FloatSeq points = new FloatSeq();
    }

    final Seq<NamedPath> paths = new Seq<>();
    int current = -1;
    float hx = -1, hy;

    public LinesTool(){
        super("lines", Icon.line);
    }

    /** Reads the paths stored in a rules tag value. Other mods can copy this. */
    public static Seq<NamedPath> parse(@Nullable String raw){
        Seq<NamedPath> out = new Seq<>();
        if(raw == null || raw.isEmpty()) return out;
        for(String line : raw.split("\n")){
            String[] parts = line.split("\\|");
            if(parts.length < 3) continue;
            NamedPath p = new NamedPath();
            p.name = parts[0];
            p.width = Strings.parseFloat(parts[1], 3f);
            for(String pt : parts[2].split(";")){
                String[] xy = pt.split(",");
                if(xy.length == 2) p.points.add(Strings.parseFloat(xy[0], 0f), Strings.parseFloat(xy[1], 0f));
            }
            out.add(p);
        }
        return out;
    }

    void load(){
        paths.clear();
        paths.addAll(parse(state.rules.tags.get(tag)));
        current = paths.isEmpty() ? -1 : 0;
    }

    void save(){
        StringBuilder b = new StringBuilder();
        for(NamedPath p : paths){
            if(p.points.size < 4) continue;
            if(b.length() > 0) b.append('\n');
            b.append(p.name.replace("|", "/").replace("\n", " ")).append('|').append(Strings.autoFixed(p.width, 1)).append('|');
            for(int i = 0; i < p.points.size; i += 2){
                if(i > 0) b.append(';');
                b.append(Strings.autoFixed(p.points.get(i), 1)).append(',').append(Strings.autoFixed(p.points.get(i + 1), 1));
            }
        }
        if(b.length() == 0) state.rules.tags.remove(tag);
        else state.rules.tags.put(tag, b.toString());
    }

    @Override
    public void activated(){
        load();
    }

    NamedPath newPath(){
        NamedPath p = new NamedPath();
        int n = paths.size + 1;
        while(true){
            String name = "path-" + n;
            if(!paths.contains(o -> o.name.equals(name))){ p.name = name; break; }
            n++;
        }
        paths.add(p);
        current = paths.size - 1;
        return p;
    }

    @Override
    public void down(float x, float y){
        NamedPath p = current < 0 || current >= paths.size ? newPath() : paths.get(current);
        p.points.add(Mathf.round(x * 2f) / 2f, Mathf.round(y * 2f) / 2f);
        save();
        Hooks.rebuildOptions();
    }

    @Override
    public void hover(float x, float y){
        hx = x;
        hy = y;
    }

    @Override
    public void cancel(){
        //finish this path; the next click starts a new one
        current = -1;
        Hooks.rebuildOptions();
    }

    @Override
    public void draw(Overlay o){
        for(int k = 0; k < paths.size; k++){
            NamedPath p = paths.get(k);
            boolean sel = k == current;
            Color c = sel ? Color.valueOf("a6c47a") : Color.valueOf("c0612a");
            Draw.color(c, sel ? 1f : 0.7f);
            Lines.stroke(sel ? 3f : 2f);
            for(int i = 2; i < p.points.size; i += 2){
                Lines.line(o.sx(p.points.get(i - 2)), o.sy(p.points.get(i - 1)), o.sx(p.points.get(i)), o.sy(p.points.get(i + 1)));
            }
            for(int i = 0; i < p.points.size; i += 2) Fill.square(o.sx(p.points.get(i)), o.sy(p.points.get(i + 1)), sel ? 4f : 3f, 45f);
            if(sel && p.points.size >= 2 && hx >= 0){
                Draw.color(c, 0.4f);
                Lines.stroke(1.5f);
                Lines.dashLine(o.sx(p.points.get(p.points.size - 2)), o.sy(p.points.get(p.points.size - 1)), o.sx(hx), o.sy(hy), 12);
            }
            Draw.reset();
            if(p.points.size >= 2) o.label(p.name, p.points.get(0) + 1, p.points.get(1) + 1);
        }
    }

    @Override
    public void options(Table t){
        t.add("@wme.lines.help").wrap().color(Color.lightGray).growX().left().row();
        t.button("@wme.lines.new", Icon.add, Styles.flatt, () -> { newPath(); Hooks.rebuildOptions(); }).growX().height(40f).row();
        for(int k = 0; k < paths.size; k++){
            int idx = k;
            NamedPath p = paths.get(k);
            t.table(row -> {
                row.left();
                row.button(b -> b.add((idx == current ? "[wcaccent]" : "") + p.name + " [gray](" + p.points.size / 2 + ")").left().growX(), Styles.flatt, () -> {
                    current = idx;
                    Hooks.rebuildOptions();
                }).growX().height(36f);
                row.button(Icon.pencil, Styles.clearNonei, () -> ui.showTextInput("@wme.lines.rename", "@name", 40, p.name, v -> {
                    p.name = v.isEmpty() ? p.name : v;
                    save();
                    Hooks.rebuildOptions();
                })).size(36f);
                row.button(Icon.trash, Styles.clearNonei, () -> {
                    paths.remove(idx);
                    if(current >= paths.size) current = paths.size - 1;
                    save();
                    Hooks.rebuildOptions();
                }).size(36f);
            }).growX().row();
        }
        if(current >= 0 && current < paths.size){
            NamedPath p = paths.get(current);
            t.table(w -> {
                w.add("@wme.lines.width").padRight(6f);
                w.slider(1f, 20f, 0.5f, p.width, v -> { p.width = v; save(); }).growX();
            }).growX().row();
            t.button("@wme.lines.undo", Icon.undo, Styles.flatt, () -> {
                if(p.points.size >= 2) p.points.size -= 2;
                save();
                Hooks.rebuildOptions();
            }).growX().height(40f).row();
        }
    }
}
