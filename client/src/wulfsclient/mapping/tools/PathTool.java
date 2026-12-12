package wulfsclient.mapping.tools;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import wulfsclient.mapping.*;
import wulfsclient.mapping.filters.*;
import wulfsclient.mapping.util.*;

import static mindustry.Vars.*;

/** Tap points, then draw a winding river or road (or a line of any block) through them. */
public class PathTool extends WTool{
    public static int mode = 0;
    public static float width = 5, meander = 4, wavelength = 40, shallowEdge = 2, bank = 1;
    public static Block deep = Blocks.deepwater, shallow = Blocks.water, bankFloor = Blocks.sand, bed = Blocks.air;
    final Seq<Vec2> points = new Seq<>();
    Seq<Vec2> preview;
    int previewSeed = 1;
    int dragIndex = -1;

    public PathTool(){
        super("path", Icon.distribution);
    }

    @Override
    public void down(float x, float y){
        // grab an existing point to move it, otherwise add one
        dragIndex = -1;
        for(int i = 0; i < points.size; i++){
            if(points.get(i).dst(x, y) < 2.5f){
                dragIndex = i;
                return;
            }
        }
        points.add(new Vec2(tx(x) + 0.5f, tx(y) + 0.5f));
        dragIndex = points.size - 1;
        rebuild();
    }

    @Override
    public void drag(float x, float y){
        if(dragIndex >= 0){
            points.get(dragIndex).set(tx(x) + 0.5f, tx(y) + 0.5f);
            rebuild();
        }
    }

    @Override
    public void up(float x, float y){
        dragIndex = -1;
    }

    void rebuild(){
        preview = points.size >= 2 ? Curve.meander(points, meander, wavelength, meander * 0.4f, previewSeed) : null;
    }

    void finish(){
        if(preview == null) return;
        int w = editor.width(), h = editor.height();
        float hw = width / 2f;
        float reach = hw + (mode == 0 ? bank : 0) + 2;
        float[] d = Curve.distance(preview, w, h, reach, null);
        Block draw = editor.drawBlock;
        boolean[] done = new boolean[w * h];
        for(int i = 0; i < w * h; i++){
            if(d[i] > reach) continue;
            float dd = d[i];
            Sym.each(i % w, i / w, (x, y) -> {
                if(!Paint.inBounds(x, y) || done[x + y * w]) return;
                done[x + y * w] = true;
                Tile t = editor.tile(x, y);
                if(t.block().synthetic()) return;
                if(mode == 0){
                    if(dd < hw){
                        Block f = dd < hw - shallowEdge ? deep : shallow;
                        if(f == Blocks.air) return;
                        if(t.block() != Blocks.air) Paint.setBlock(t, Blocks.air, t.team(), 0);
                        t.setFloor((Floor)f);
                        t.setOverlay(bed == Blocks.air ? Blocks.air : bed);
                    }else if(dd < hw + bank && bankFloor != Blocks.air && !t.floor().isLiquid){
                        t.setFloor((Floor)bankFloor);
                        if(t.block().solid && dd < hw + bank * 0.5f) Paint.setBlock(t, Blocks.air, t.team(), 0);
                    }
                }else if(dd < hw){
                    if(draw.isMultiblock()) return;
                    if(draw.isFloor() && !draw.isOverlay() && mode == 1 && t.block().solid && !t.block().synthetic()){
                        Paint.setBlock(t, Blocks.air, t.team(), 0);
                    }
                    Paint.place(x, y, draw);
                }
            });
        }
        Paint.commit(name() + " (" + (mode == 0 ? arc.Core.bundle.get("wme.path.river") : draw.localizedName) + ")");
        points.clear();
        preview = null;
        previewSeed++;
    }

    @Override
    public void cancel(){
        points.clear();
        preview = null;
    }

    @Override
    public void deactivated(){
        cancel();
    }

    @Override
    public void draw(Overlay o){
        float hw = width / 2f;
        if(preview != null){
            Draw.color(mode == 0 ? Color.valueOf("4e7dd6") : Pal.accent, 0.35f);
            Lines.stroke(Math.max(hw * 2f * o.ts(), 2f));
            for(int i = 1; i < preview.size; i += 1){
                Vec2 a = preview.get(i - 1), b = preview.get(i);
                Lines.line(o.sx(a.x), o.sy(a.y), o.sx(b.x), o.sy(b.y));
            }
            Draw.color(Pal.accent);
            Lines.stroke(1.5f);
            for(int i = 1; i < preview.size; i++){
                Vec2 a = preview.get(i - 1), b = preview.get(i);
                Lines.line(o.sx(a.x), o.sy(a.y), o.sx(b.x), o.sy(b.y));
            }
        }
        for(int i = 0; i < points.size; i++){
            Vec2 p = points.get(i);
            Draw.color(i == 0 ? Color.white : i == points.size - 1 ? Pal.remove : Pal.accent);
            Fill.circle(o.sx(p.x), o.sy(p.y), 6f);
            Draw.color(Color.black);
            Lines.stroke(1.5f);
            Lines.circle(o.sx(p.x), o.sy(p.y), 6f);
        }
        Draw.reset();
    }

    @Override
    public void options(Table t){
        Overlay.choice(t, "@wme.path.mode", () -> mode, i -> mode = i, "@wme.path.river", "@wme.path.road", "@wme.path.line");
        t.add("@wme.path.help").wrap().color(Color.lightGray).growX().left().row();
        if(mode != 0) Overlay.blockInfo(t);
        Overlay.slider(t, "@wme.width", 1, 40, 1, () -> width, f -> { width = f; });
        Overlay.slider(t, "@wme.meander", 0, 40, 1, () -> meander, f -> { meander = f; rebuild(); });
        Overlay.slider(t, "@wme.wavelength", 10, 150, 1, () -> wavelength, f -> { wavelength = f; rebuild(); });
        if(mode == 0) t.table(r -> {
            Overlay.slider(r, "@wme.shallowedge", 0, 10, 1, () -> shallowEdge, f -> shallowEdge = f);
            Overlay.slider(r, "@wme.bank", 0, 10, 1, () -> bank, f -> bank = f);
            r.table(b -> {
                Opt.block("w-deep", () -> deep, v -> deep = v, Opt.floorsOpt).build(b);
                b.row();
                Opt.block("w-shallow", () -> shallow, v -> shallow = v, Opt.floorsOpt).build(b);
                b.row();
                Opt.block("w-bank", () -> bankFloor, v -> bankFloor = v, Opt.floorsOpt).build(b);
                b.row();
                Opt.block("w-bed", () -> bed, v -> bed = v, Opt.floorsOpt).build(b);
            }).left().row();
        }).growX().row();
        t.table(b -> {
            Overlay.action(b, "@wme.finish", Icon.ok, this::finish);
            Overlay.action(b, "@wme.reroll", Icon.refresh, () -> { previewSeed++; rebuild(); });
            b.row();
            Overlay.action(b, "@wme.undopoint", Icon.undo, () -> { if(!points.isEmpty()) points.pop(); rebuild(); });
            Overlay.action(b, "@cancel", Icon.cancel, this::cancel);
        }).growX().row();
    }
}
