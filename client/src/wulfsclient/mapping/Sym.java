package wulfsclient.mapping;

import arc.*;
import arc.func.*;
import arc.math.*;
import arc.struct.*;

import static mindustry.Vars.*;

/** Symmetry for every tool, vanilla ones included. */
public class Sym{
    public static final String[] names = {"off", "mirrorx", "mirrory", "mirrorxy", "rot180", "radial"};
    public static int mode = 0, radial = 4;
    /** Centre in tiles; NaN = map centre. */
    public static float cx = Float.NaN, cy = Float.NaN;

    static final IntSeq tmp = new IntSeq();

    public static float centerX(){
        return Float.isNaN(cx) ? (editor.width() - 1) / 2f : cx;
    }

    public static float centerY(){
        return Float.isNaN(cy) ? (editor.height() - 1) / 2f : cy;
    }

    public static boolean on(){
        return mode != 0;
    }

    /** Number of transforms (including identity). */
    public static int count(){
        return switch(mode){
            case 1, 2, 4 -> 2;
            case 3 -> 4;
            case 5 -> radial;
            default -> 1;
        };
    }

    /** Applies transform k (0 = identity) to a tile position. */
    public static void apply(int k, int x, int y, arc.math.geom.Point2 out){
        float ox = centerX(), oy = centerY();
        out.set(x, y);
        if(k == 0) return;
        switch(mode){
            case 1 -> out.set(Math.round(2 * ox - x), y);
            case 2 -> out.set(x, Math.round(2 * oy - y));
            case 3 -> {
                if(k == 1) out.set(Math.round(2 * ox - x), y);
                else if(k == 2) out.set(x, Math.round(2 * oy - y));
                else out.set(Math.round(2 * ox - x), Math.round(2 * oy - y));
            }
            case 4 -> out.set(Math.round(2 * ox - x), Math.round(2 * oy - y));
            case 5 -> {
                float a = 360f / radial * k;
                float dx = x - ox, dy = y - oy;
                out.set(Math.round(ox + dx * Mathf.cosDeg(a) - dy * Mathf.sinDeg(a)), Math.round(oy + dx * Mathf.sinDeg(a) + dy * Mathf.cosDeg(a)));
            }
        }
    }

    static final arc.math.geom.Point2 tp = new arc.math.geom.Point2();

    /** Calls cons for the point and all its mirrored copies (no duplicates). */
    public static void each(int x, int y, Intc2 cons){
        tmp.clear();
        for(int k = 0; k < count(); k++){
            apply(k, x, y, tp);
            add(tp.x, tp.y);
        }
        int[] pts = tmp.toArray();
        for(int i = 0; i < pts.length; i += 2) cons.get(pts[i], pts[i + 1]);
    }

    /** Copies only (not the original point). */
    public static void copies(int x, int y, Intc2 cons){
        each(x, y, (mx, my) -> {
            if(mx != x || my != y) cons.get(mx, my);
        });
    }

    static void add(int x, int y){
        for(int i = 0; i < tmp.size; i += 2) if(tmp.get(i) == x && tmp.get(i + 1) == y) return;
        tmp.add(x, y);
    }

    public static String label(){
        String s = Core.bundle.get("wme.sym." + names[mode]);
        return mode == 5 ? s + " ×" + radial : s;
    }
}
