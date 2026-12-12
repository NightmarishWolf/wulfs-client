package wulfsclient.mapping;

import arc.func.*;
import arc.graphics.*;
import arc.math.geom.*;
import arc.struct.*;
import mindustry.world.*;

import static mindustry.Vars.*;

/** The current selection: a tile mask, any shape. */
public class Sel{
    public static boolean[] mask;
    public static int w, h, count;
    public static int minX, minY, maxX, maxY;
    public static boolean dirty = true;

    public static void ensure(){
        if(mask == null || w != editor.width() || h != editor.height()){
            w = editor.width();
            h = editor.height();
            mask = new boolean[w * h];
            count = 0;
            dirty = true;
        }
    }

    public static boolean any(){
        ensure();
        return count > 0;
    }

    public static boolean has(int x, int y){
        ensure();
        return x >= 0 && y >= 0 && x < w && y < h && mask[x + y * w];
    }

    public static void clear(){
        ensure();
        java.util.Arrays.fill(mask, false);
        count = 0;
        dirty = true;
    }

    /** mode: 0 replace, 1 add, 2 subtract */
    public static void apply(int mode, Boolf2 test, int x0, int y0, int x1, int y1){
        ensure();
        if(mode == 0) java.util.Arrays.fill(mask, false);
        x0 = Math.max(0, x0); y0 = Math.max(0, y0); x1 = Math.min(w - 1, x1); y1 = Math.min(h - 1, y1);
        for(int x = x0; x <= x1; x++){
            for(int y = y0; y <= y1; y++){
                if(test.get(x, y)) mask[x + y * w] = mode != 2;
            }
        }
        recount();
    }

    public interface Boolf2{
        boolean get(int x, int y);
    }

    public static void rect(int mode, int x0, int y0, int x1, int y1){
        apply(mode, (x, y) -> true, Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1));
    }

    public static void lasso(int mode, Seq<Vec2> poly){
        if(poly.size < 3) return;
        float ax = Float.MAX_VALUE, ay = Float.MAX_VALUE, bx = -1, by = -1;
        for(Vec2 v : poly){
            ax = Math.min(ax, v.x); ay = Math.min(ay, v.y); bx = Math.max(bx, v.x); by = Math.max(by, v.y);
        }
        float[] verts = new float[poly.size * 2];
        for(int i = 0; i < poly.size; i++){
            verts[i * 2] = poly.get(i).x;
            verts[i * 2 + 1] = poly.get(i).y;
        }
        apply(mode, (x, y) -> Intersector.isInPolygon(verts, 0, verts.length, x, y), (int)ax, (int)ay, (int)bx + 1, (int)by + 1);
    }

    /** match: 0 same floor, 1 same block, 2 same ore, 3 same everything */
    public static void wand(int mode, int sx, int sy, int match, boolean contiguous){
        ensure();
        if(sx < 0 || sy < 0 || sx >= w || sy >= h) return;
        Tile st = editor.tile(sx, sy);
        Boolf<Tile> same = t -> switch(match){
            case 0 -> t.floor() == st.floor();
            case 1 -> t.block() == st.block();
            case 2 -> t.overlay() == st.overlay();
            default -> t.floor() == st.floor() && t.block() == st.block() && t.overlay() == st.overlay();
        };
        if(mode == 0) java.util.Arrays.fill(mask, false);
        boolean val = mode != 2;
        if(!contiguous){
            for(int i = 0; i < w * h; i++) if(same.get(editor.tile(i % w, i / w))) mask[i] = val;
        }else{
            boolean[] seen = new boolean[w * h];
            IntQueue q = new IntQueue();
            q.addLast(sx + sy * w);
            seen[sx + sy * w] = true;
            while(!q.isEmpty()){
                int i = q.removeFirst(), x = i % w, y = i / w;
                mask[i] = val;
                for(Point2 d : Geometry.d4){
                    int nx = x + d.x, ny = y + d.y;
                    if(nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int j = nx + ny * w;
                    if(seen[j]) continue;
                    seen[j] = true;
                    if(same.get(editor.tile(nx, ny))) q.addLast(j);
                }
            }
        }
        recount();
    }

    public static void all(){
        ensure();
        java.util.Arrays.fill(mask, true);
        recount();
    }

    public static void invert(){
        ensure();
        for(int i = 0; i < mask.length; i++) mask[i] = !mask[i];
        recount();
    }

    public static void recount(){
        count = 0;
        minX = minY = Integer.MAX_VALUE;
        maxX = maxY = -1;
        for(int i = 0; i < mask.length; i++){
            if(!mask[i]) continue;
            count++;
            int x = i % w, y = i / w;
            minX = Math.min(minX, x); minY = Math.min(minY, y);
            maxX = Math.max(maxX, x); maxY = Math.max(maxY, y);
        }
        dirty = true;
    }

    public static void each(Intc2 cons){
        ensure();
        for(int y = Math.max(minY, 0); y <= maxY; y++){
            for(int x = Math.max(minX, 0); x <= maxX; x++){
                if(mask[x + y * w]) cons.get(x, y);
            }
        }
    }

    /** Selection drawn as a texture: tint inside, bright edge. */
    public static void fill(Pixmap p){
        int fillc = Color.rgba8888(1f, 0.83f, 0.3f, 0.22f), edge = Color.rgba8888(1f, 0.85f, 0.3f, 0.95f);
        for(int y = 0; y < h; y++){
            for(int x = 0; x < w; x++){
                int c = 0;
                if(mask[x + y * w]){
                    boolean e = x == 0 || y == 0 || x == w - 1 || y == h - 1 || !mask[x - 1 + y * w] || !mask[x + 1 + y * w] || !mask[x + (y - 1) * w] || !mask[x + (y + 1) * w];
                    c = e ? edge : fillc;
                }
                p.set(x, h - 1 - y, c);
            }
        }
    }
}
