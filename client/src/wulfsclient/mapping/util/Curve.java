package wulfsclient.mapping.util;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.noise.*;

/** Winding lines for rivers, roads and paths. */
public class Curve{

    /**
     * Samples a meandering line through the given control points (Catmull-Rom between them), offset sideways by a
     * sine wave whose wavelength drifts, so it never looks regular. Ends are not offset, so it starts and ends where asked.
     * @return points about 0.5 tiles apart
     */
    public static Seq<Vec2> meander(Seq<Vec2> control, float amp, float wavelength, float wander, int seed){
        Seq<Vec2> base = spline(control, 0.5f);
        Seq<Vec2> out = new Seq<>(base.size);
        if(base.size < 2) return base;
        float total = 0;
        float[] dist = new float[base.size];
        for(int i = 1; i < base.size; i++){
            total += base.get(i).dst(base.get(i - 1));
            dist[i] = total;
        }
        float phase = Mathf.randomSeed(seed, 0f, Mathf.PI2);
        Vec2 tan = new Vec2();
        for(int i = 0; i < base.size; i++){
            Vec2 p = base.get(i);
            int a = Math.max(i - 2, 0), b = Math.min(i + 2, base.size - 1);
            tan.set(base.get(b)).sub(base.get(a)).nor();
            float s = dist[i];
            if(i > 0){
                float ds = s - dist[i - 1];
                float lw = Math.max(wavelength, 4f) * (0.65f + 0.7f * Simplex.noise2d(seed + 3, 2, 0.5, 1f / 120f, s, 7));
                phase += Mathf.PI2 / lw * ds;
            }
            float taper = Mathf.clamp(Math.min(s, total - s) / Math.max(wavelength * 0.35f, 1f));
            float localAmp = amp * (0.6f + 0.8f * Simplex.noise2d(seed + 5, 2, 0.5, 1f / 90f, s, 3));
            float off = Mathf.sin(phase) * localAmp * taper;
            off += (Simplex.noise2d(seed + 9, 3, 0.5, 1f / 70f, s, 11) - 0.5f) * wander * 2f * taper;
            out.add(new Vec2(p.x - tan.y * off, p.y + tan.x * off));
        }
        return resample(out, 0.5f);
    }

    /** Catmull-Rom through the points, sampled every step tiles. */
    public static Seq<Vec2> spline(Seq<Vec2> pts, float step){
        Seq<Vec2> out = new Seq<>();
        if(pts.size == 0) return out;
        if(pts.size == 1){
            out.add(pts.first().cpy());
            return out;
        }
        for(int i = 0; i < pts.size - 1; i++){
            Vec2 p0 = pts.get(Math.max(i - 1, 0)), p1 = pts.get(i), p2 = pts.get(i + 1), p3 = pts.get(Math.min(i + 2, pts.size - 1));
            int steps = Math.max((int)(p1.dst(p2) / step), 1);
            for(int s = 0; s < steps; s++){
                float t = s / (float)steps, t2 = t * t, t3 = t2 * t;
                float x = 0.5f * ((2 * p1.x) + (-p0.x + p2.x) * t + (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2 + (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3);
                float y = 0.5f * ((2 * p1.y) + (-p0.y + p2.y) * t + (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2 + (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3);
                out.add(new Vec2(x, y));
            }
        }
        out.add(pts.peek().cpy());
        return out;
    }

    public static Seq<Vec2> resample(Seq<Vec2> in, float step){
        Seq<Vec2> out = new Seq<>();
        if(in.isEmpty()) return out;
        out.add(in.first().cpy());
        float carry = 0;
        for(int i = 1; i < in.size; i++){
            Vec2 a = in.get(i - 1), b = in.get(i);
            float len = a.dst(b);
            float pos = step - carry;
            while(pos <= len){
                out.add(new Vec2(a).lerp(b, pos / len));
                pos += step;
            }
            carry = len - (pos - step);
        }
        if(out.peek().dst(in.peek()) > 0.01f) out.add(in.peek().cpy());
        return out;
    }

    /**
     * Distance from every tile to the line. Also fills nearest[] with the index of the closest sample (-1 = out of reach),
     * and widthMul[] with a slowly varying width factor along the line.
     */
    public static float[] distance(Seq<Vec2> line, int w, int h, float reach, int[] nearest){
        float[] d = new float[w * h];
        java.util.Arrays.fill(d, Float.MAX_VALUE);
        if(nearest != null) java.util.Arrays.fill(nearest, -1);
        for(int k = 0; k < line.size; k++){
            Vec2 p = line.get(k);
            int x0 = Math.max(0, (int)(p.x - reach - 1)), x1 = Math.min(w - 1, (int)(p.x + reach + 1));
            int y0 = Math.max(0, (int)(p.y - reach - 1)), y1 = Math.min(h - 1, (int)(p.y + reach + 1));
            for(int x = x0; x <= x1; x++){
                for(int y = y0; y <= y1; y++){
                    float dd = Mathf.dst(x, y, p.x, p.y);
                    int i = x + y * w;
                    if(dd < d[i]){
                        d[i] = dd;
                        if(nearest != null) nearest[i] = k;
                    }
                }
            }
        }
        return d;
    }
}
