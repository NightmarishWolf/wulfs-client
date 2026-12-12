package wulfsclient.mapping.tools;

import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import wulfsclient.mapping.*;

import static mindustry.Vars.*;

/** Rectangles, ellipses and polygons, filled or outlined, with the block picked in the vanilla block list. */
public class ShapeTool extends WTool{
    public static int shape = 0;
    public static boolean filled = true, square = false;
    public static float thickness = 1;
    float sx, sy, ex, ey;
    boolean dragging;
    final Seq<Vec2> poly = new Seq<>();

    public ShapeTool(){
        super("shape", Icon.diagonal);
    }

    @Override
    public void down(float x, float y){
        if(shape == 2){
            // polygon: each tap adds a corner; tapping the first corner closes it
            if(poly.size >= 3 && Mathf.dst(tx(x), tx(y), tx(poly.first().x), tx(poly.first().y)) <= 1.5f){
                finishPoly();
                return;
            }
            poly.add(new Vec2(tx(x) + 0.5f, tx(y) + 0.5f));
            return;
        }
        sx = ex = x;
        sy = ey = y;
        dragging = true;
    }

    @Override
    public void drag(float x, float y){
        ex = x;
        ey = y;
    }

    @Override
    public void up(float x, float y){
        if(shape == 2 || !dragging) return;
        dragging = false;
        ex = x;
        ey = y;
        int x0 = tx(sx), y0 = tx(sy), x1 = tx(ex), y1 = tx(ey);
        if(square){
            int d = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
            x1 = x0 + d * Mathf.sign(x1 - x0 == 0 ? 1 : x1 - x0);
            y1 = y0 + d * Mathf.sign(y1 - y0 == 0 ? 1 : y1 - y0);
        }
        boolean[] m = mask(Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1));
        paint(m, shape == 0 ? "rect" : "ellipse");
    }

    boolean[] mask(int x0, int y0, int x1, int y1){
        int w = editor.width(), h = editor.height();
        boolean[] m = new boolean[w * h];
        float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f, rx = (x1 - x0) / 2f + 0.5f, ry = (y1 - y0) / 2f + 0.5f;
        for(int x = Math.max(0, x0); x <= Math.min(w - 1, x1); x++){
            for(int y = Math.max(0, y0); y <= Math.min(h - 1, y1); y++){
                boolean inside;
                if(shape == 0){
                    inside = true;
                }else{
                    float dx = (x - cx) / rx, dy = (y - cy) / ry;
                    inside = dx * dx + dy * dy <= 1f;
                }
                m[x + y * w] = inside;
            }
        }
        return outline(m, w, h);
    }

    boolean[] outline(boolean[] m, int w, int h){
        if(filled) return m;
        // keep only tiles within `thickness` of the outside
        int t = Math.max(1, (int)thickness);
        boolean[] out = new boolean[w * h];
        for(int x = 0; x < w; x++){
            for(int y = 0; y < h; y++){
                if(!m[x + y * w]) continue;
                boolean edge = false;
                for(int dx = -t; dx <= t && !edge; dx++){
                    for(int dy = -t; dy <= t && !edge; dy++){
                        if(Math.abs(dx) + Math.abs(dy) > t + (t > 1 ? 1 : 0)) continue;
                        int nx = x + dx, ny = y + dy;
                        if(nx < 0 || ny < 0 || nx >= w || ny >= h || !m[nx + ny * w]) edge = true;
                    }
                }
                out[x + y * w] = edge;
            }
        }
        return out;
    }

    void finishPoly(){
        if(poly.size < 3){
            poly.clear();
            return;
        }
        int w = editor.width(), h = editor.height();
        float[] verts = new float[poly.size * 2];
        for(int i = 0; i < poly.size; i++){
            verts[i * 2] = poly.get(i).x;
            verts[i * 2 + 1] = poly.get(i).y;
        }
        boolean[] m = new boolean[w * h];
        for(int x = 0; x < w; x++){
            for(int y = 0; y < h; y++){
                m[x + y * w] = Intersector.isInPolygon(verts, 0, verts.length, x + 0.5f, y + 0.5f);
            }
        }
        paint(outline(m, w, h), "polygon");
        poly.clear();
    }

    void paint(boolean[] m, String what){
        int w = editor.width(), h = editor.height();
        var block = editor.drawBlock;
        boolean[] done = new boolean[w * h];
        for(int i = 0; i < m.length; i++){
            if(!m[i]) continue;
            Sym.each(i % w, i / w, (x, y) -> {
                if(!Paint.inBounds(x, y) || done[x + y * w]) return;
                done[x + y * w] = true;
                if(block.isMultiblock()){
                    if((x % block.size) == 0 && (y % block.size) == 0) Paint.place(x, y, block);
                }else{
                    Paint.place(x, y, block);
                }
            });
        }
        Paint.commit(name() + ": " + arc.Core.bundle.get("wme.shape." + what) + " (" + block.localizedName + ")");
    }

    @Override
    public void cancel(){
        dragging = false;
        poly.clear();
    }

    @Override
    public void deactivated(){
        cancel();
    }

    @Override
    public void draw(Overlay o){
        Draw.color(Pal.accent);
        Lines.stroke(2f);
        if(dragging){
            int x0 = tx(sx), y0 = tx(sy), x1 = tx(ex), y1 = tx(ey);
            if(square){
                int d = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
                x1 = x0 + d * Mathf.sign(x1 - x0 == 0 ? 1 : x1 - x0);
                y1 = y0 + d * Mathf.sign(y1 - y0 == 0 ? 1 : y1 - y0);
            }
            int ax = Math.min(x0, x1), ay = Math.min(y0, y1), bx = Math.max(x0, x1), by = Math.max(y0, y1);
            if(shape == 0){
                o.tileRect(ax, ay, bx - ax + 1, by - ay + 1);
            }else{
                Lines.ellipse(o.sx((ax + bx + 1) / 2f), o.sy((ay + by + 1) / 2f), 1f, (bx - ax + 1) / 2f * o.ts(), (by - ay + 1) / 2f * o.ts(), 0f);
            }
            o.label((bx - ax + 1) + " × " + (by - ay + 1), ex + 1, ey + 1);
        }
        if(poly.size > 0){
            for(int i = 0; i < poly.size; i++){
                Vec2 a = poly.get(i);
                Fill.circle(o.sx(a.x), o.sy(a.y), 4f);
                if(i > 0) Lines.line(o.sx(poly.get(i - 1).x), o.sy(poly.get(i - 1).y), o.sx(a.x), o.sy(a.y));
            }
            Draw.color(Pal.accent, 0.5f);
            if(poly.size > 2) Lines.line(o.sx(poly.peek().x), o.sy(poly.peek().y), o.sx(poly.first().x), o.sy(poly.first().y));
            Lines.circle(o.sx(poly.first().x), o.sy(poly.first().y), Math.max(o.ts() * 1.5f, 8f));
        }
        Draw.reset();
    }

    @Override
    public void options(Table t){
        Overlay.blockInfo(t);
        Overlay.choice(t, "@wme.shape", () -> shape, i -> { shape = i; poly.clear(); }, "@wme.shape.rect", "@wme.shape.ellipse", "@wme.shape.polygon");
        t.check("@wme.shape.filled", filled, b -> filled = b).left().pad(4).row();
        t.check("@wme.shape.square", square, b -> square = b).left().pad(4).row();
        Overlay.slider(t, "@wme.thickness", 1, 10, 1, () -> thickness, f -> thickness = f);
        if(shape == 2){
            t.add("@wme.shape.polyhelp").wrap().color(arc.graphics.Color.lightGray).growX().row();
            t.table(b -> {
                Overlay.action(b, "@wme.finish", Icon.ok, this::finishPoly);
                Overlay.action(b, "@cancel", Icon.cancel, poly::clear);
            }).growX().row();
        }
    }
}
