package wulfsclient.sprites;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.files.*;
import arc.struct.*;
import arc.util.*;

public class SpriteUtil{
    /** Copies a texture region's pixels back from the GPU (works for any atlas region, even after pixmaps were freed). */
    public static Pixmap readRegion(TextureRegion r){
        int w = r.width, h = r.height;
        if(w <= 0 || h <= 0) return new Pixmap(1, 1);
        Draw.flush();
        Mat prev = new Mat(Draw.proj());
        FrameBuffer buf = new FrameBuffer(w, h);
        buf.begin(Color.clear);
        Draw.proj(0, 0, w, h);
        Draw.blend(Blending.disabled);
        Draw.color();
        Draw.rect(r, w / 2f, h / 2f, w, h);
        Draw.flush();
        Pixmap out = ScreenUtils.getFrameBufferPixmap(0, 0, w, h, true);
        Draw.blend();
        buf.end();
        Draw.proj(prev);
        buf.dispose();
        return out;
    }

    public static void floodFill(Pixmap pix, int sx, int sy, int color, boolean mirrorX, boolean mirrorY){
        if(!pix.in(sx, sy)) return;
        int target = pix.get(sx, sy);
        if(target == color) return;
        IntSeq stack = new IntSeq();
        stack.add(Point2.pack(sx, sy));
        while(!stack.isEmpty()){
            int p = stack.pop();
            int x = Point2.x(p), y = Point2.y(p);
            if(!pix.in(x, y) || pix.get(x, y) != target) continue;
            pix.set(x, y, color);
            stack.add(Point2.pack(x + 1, y));
            stack.add(Point2.pack(x - 1, y));
            stack.add(Point2.pack(x, y + 1));
            stack.add(Point2.pack(x, y - 1));
        }
    }

    public interface PixelCons{ void get(int x, int y); }

    public static void line(int x0, int y0, int x1, int y1, PixelCons cons){
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        while(true){
            cons.get(x0, y0);
            if(x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if(e2 >= dy){ err += dy; x0 += sx; }
            if(e2 <= dx){ err += dx; y0 += sy; }
        }
    }

    static final String[] hueNames = {"red", "orange/brown", "yellow", "lime", "green", "teal", "cyan", "sky", "blue", "violet", "purple", "pink"};

    /** Counts distinct colours per hue family. Returns a coloured summary line; families over the limit are red. */
    public static String toneReport(Pixmap pix, int limit){
        ObjectMap<String, IntSet> fam = new OrderedMap<>();
        Color c = new Color();
        float[] hsv = new float[3];
        for(int x = 0; x < pix.width; x++){
            for(int y = 0; y < pix.height; y++){
                int v = pix.get(x, y);
                c.set(v);
                if(c.a < 0.05f) continue;
                c.toHsv(hsv);
                String key;
                if(hsv[1] < 0.12f || hsv[2] < 0.1f){
                    key = "grey";
                }else{
                    key = hueNames[(int)(((hsv[0] + 15f) % 360f) / 30f)];
                }
                fam.get(key, IntSet::new).add(v | 0xff);
            }
        }
        if(fam.isEmpty()) return "[lightgray]Empty sprite";
        StringBuilder b = new StringBuilder();
        int total = 0;
        for(var e : fam){
            int n = e.value.size;
            total += n;
            if(b.length() > 0) b.append("[lightgray], ");
            b.append(n > limit ? "[scarlet]" : "[white]").append(e.key).append(" ").append(n);
        }
        return "[lightgray]Tones: " + b + "[lightgray]  (" + total + " colours)";
    }

    public static Seq<Color> usedColors(Pixmap pix, int max){
        IntSet seen = new IntSet();
        Seq<Color> out = new Seq<>();
        for(int y = 0; y < pix.height && out.size < max; y++){
            for(int x = 0; x < pix.width && out.size < max; x++){
                int v = pix.get(x, y);
                if((v & 0xff) == 0) continue;
                if(seen.add(v)) out.add(new Color(v));
            }
        }
        float[] hsv = new float[3];
        out.sort(Structs.comparingFloat(col -> {
            col.toHsv(hsv);
            return (hsv[1] < 0.12f ? -1000f : Mathf_round(hsv[0] / 30f) * 10f) + hsv[2];
        }));
        return out;
    }

    static float Mathf_round(float f){ return Math.round(f); }

    public static Pixmap resize(Pixmap src, int w, int h){
        Pixmap out = new Pixmap(w, h);
        int dx = (w - src.width) / 2, dy = (h - src.height) / 2;
        out.draw(src, 0, 0, src.width, src.height, dx, dy, src.width, src.height, false, false);
        return out;
    }

    public static Pixmap copy(Pixmap src){
        Pixmap out = new Pixmap(src.width, src.height);
        out.draw(src, 0, 0, src.width, src.height, 0, 0, src.width, src.height, false, false);
        return out;
    }

    public static boolean sameSize(Pixmap a, Pixmap b){
        return a.width == b.width && a.height == b.height;
    }

    public static Texture texture(Pixmap pix){
        Texture t = new Texture(pix);
        t.setFilter(Texture.TextureFilter.nearest);
        return t;
    }


    /** Ellipse inside the box (x0,y0)-(x1,y1), after Alois Zingl's rasteriser. */
    public static void ellipse(int x0, int y0, int x1, int y1, boolean filled, PixelCons cons){
        if(x0 == x1 || y0 == y1){
            for(int x = x0; x <= x1; x++) for(int y = y0; y <= y1; y++) cons.get(x, y);
            return;
        }
        long a = Math.abs(x1 - x0), b = Math.abs(y1 - y0), b1 = b & 1;
        double dx = 4 * (1.0 - a) * b * b, dy = 4 * (b1 + 1) * a * a;
        double err = dx + dy + b1 * a * a, e2;
        if(x0 > x1){ x0 = x1; x1 += (int)a; }
        if(y0 > y1) y0 = y1;
        y0 += (int)((b + 1) / 2);
        y1 = y0 - (int)b1;
        long aa = 8 * a * a, bb = 8 * b * b;
        IntSet done = new IntSet();
        PixelCons once = (x, y) -> { if(done.add(Point2.pack(x, y))) cons.get(x, y); };
        do{
            if(filled){
                for(int x = x0; x <= x1; x++){ once.get(x, y0); once.get(x, y1); }
            }else{
                once.get(x1, y0); once.get(x0, y0); once.get(x0, y1); once.get(x1, y1);
            }
            e2 = 2 * err;
            if(e2 <= dy){ y0++; y1--; err += dy += aa; }
            if(e2 >= dx || 2 * err > dy){ x0++; x1--; err += dx += bb; }
        }while(x0 <= x1);
        while(y0 - y1 < b){
            if(filled){
                for(int x = x0 - 1; x <= x1 + 1; x++){ once.get(x, y0); once.get(x, y1); }
            }else{
                once.get(x0 - 1, y0); once.get(x1 + 1, y0); once.get(x0 - 1, y1); once.get(x1 + 1, y1);
            }
            y0++; y1--;
        }
    }

    public static boolean inPolygon(FloatSeq poly, float x, float y){
        boolean in = false;
        int n = poly.size / 2;
        for(int i = 0, j = n - 1; i < n; j = i++){
            float xi = poly.get(i * 2), yi = poly.get(i * 2 + 1), xj = poly.get(j * 2), yj = poly.get(j * 2 + 1);
            if(((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / (yj - yi) + xi)) in = !in;
        }
        return in;
    }

    public static String family(Color c){
        float[] hsv = c.toHsv(new float[3]);
        if(hsv[1] < 0.12f || hsv[2] < 0.1f) return "grey";
        return hueNames[(int)(((hsv[0] + 15f) % 360f) / 30f)];
    }

    static float luma(Color c){
        return c.r * 0.299f + c.g * 0.587f + c.b * 0.114f;
    }

    /** Next colour lighter/darker than {@code v} in the same hue family of the palette; v itself if none. */
    public static int shadeStep(int v, Seq<Color> pal, boolean darker){
        Color c = new Color(v);
        String fam = family(c);
        float l = luma(c);
        Color best = null;
        float bestL = 0;
        for(Color p : pal){
            if(p.a < 0.5f || !family(p).equals(fam)) continue;
            float pl = luma(p);
            if(darker ? pl < l - 0.001f && (best == null || pl > bestL) : pl > l + 0.001f && (best == null || pl < bestL)){
                best = p; bestL = pl;
            }
        }
        if(best == null) return v;
        int out = best.rgba8888();
        return (out & 0xffffff00) | (v & 0xff);
    }

    // ------------------------------------------------------------ transforms

    public static Pixmap flipX(Pixmap p){
        Pixmap o = new Pixmap(p.width, p.height);
        for(int x = 0; x < p.width; x++) for(int y = 0; y < p.height; y++) o.set(p.width - 1 - x, y, p.get(x, y));
        return o;
    }

    public static Pixmap flipY(Pixmap p){
        Pixmap o = new Pixmap(p.width, p.height);
        for(int x = 0; x < p.width; x++) for(int y = 0; y < p.height; y++) o.set(x, p.height - 1 - y, p.get(x, y));
        return o;
    }

    /** Rotates 90 degrees clockwise (as seen on screen). */
    public static Pixmap rotCW(Pixmap p){
        Pixmap o = new Pixmap(p.height, p.width);
        for(int x = 0; x < p.width; x++) for(int y = 0; y < p.height; y++) o.set(p.height - 1 - y, x, p.get(x, y));
        return o;
    }

    public static Pixmap rotCCW(Pixmap p){
        Pixmap o = new Pixmap(p.height, p.width);
        for(int x = 0; x < p.width; x++) for(int y = 0; y < p.height; y++) o.set(y, p.width - 1 - x, p.get(x, y));
        return o;
    }

    public static Pixmap scale(Pixmap p, int nw, int nh){
        nw = Math.max(1, nw); nh = Math.max(1, nh);
        Pixmap o = new Pixmap(nw, nh);
        for(int x = 0; x < nw; x++) for(int y = 0; y < nh; y++) o.set(x, y, p.get(x * p.width / nw, y * p.height / nh));
        return o;
    }

    public static boolean[] flipMaskX(boolean[] m, int w, int h){
        boolean[] o = new boolean[m.length];
        for(int x = 0; x < w; x++) for(int y = 0; y < h; y++) o[(w - 1 - x) + y * w] = m[x + y * w];
        return o;
    }

    public static boolean[] flipMaskY(boolean[] m, int w, int h){
        boolean[] o = new boolean[m.length];
        for(int x = 0; x < w; x++) for(int y = 0; y < h; y++) o[x + (h - 1 - y) * w] = m[x + y * w];
        return o;
    }

    public static boolean[] rotMaskCW(boolean[] m, int w, int h){
        boolean[] o = new boolean[m.length];
        for(int x = 0; x < w; x++) for(int y = 0; y < h; y++) o[(h - 1 - y) + x * h] = m[x + y * w];
        return o;
    }

    public static boolean[] rotMaskCCW(boolean[] m, int w, int h){
        boolean[] o = new boolean[m.length];
        for(int x = 0; x < w; x++) for(int y = 0; y < h; y++) o[y + (w - 1 - x) * h] = m[x + y * w];
        return o;
    }

    public static boolean[] scaleMask(boolean[] m, int w, int h, int nw, int nh){
        boolean[] o = new boolean[nw * nh];
        for(int x = 0; x < nw; x++) for(int y = 0; y < nh; y++) o[x + y * nw] = m[(x * w / nw) + (y * h / nh) * w];
        return o;
    }

    /**
     * Adds an outline around opaque pixels, like Mindustry's generated outlines (4-way by default).
     * Only outside pixels that are transparent are changed.
     */
    public static Pixmap outline(Pixmap p, int color, int thickness, boolean eight){
        Pixmap o = copy(p);
        for(int x = 0; x < p.width; x++) for(int y = 0; y < p.height; y++){
            if((p.get(x, y) & 0xff) != 0) continue;
            boolean near = false;
            for(int dx = -thickness; dx <= thickness && !near; dx++) for(int dy = -thickness; dy <= thickness && !near; dy++){
                if(dx == 0 && dy == 0) continue;
                if(!eight && Math.abs(dx) + Math.abs(dy) > thickness) continue;
                if(eight && Math.max(Math.abs(dx), Math.abs(dy)) > thickness) continue;
                int nx = x + dx, ny = y + dy;
                if(p.in(nx, ny) && (p.get(nx, ny) & 0xff) > 0x10) near = true;
            }
            if(near) o.set(x, y, color);
        }
        return o;
    }

    /** Hue shift (degrees), saturation and value multipliers. */
    public static int adjust(int v, float hue, float sat, float val){
        if((v & 0xff) == 0) return v;
        Color c = new Color(v);
        float[] hsv = c.toHsv(new float[3]);
        float a = c.a;
        c.fromHsv(((hsv[0] + hue) % 360f + 360f) % 360f, Math.min(1f, Math.max(0f, hsv[1] * sat)), Math.min(1f, Math.max(0f, hsv[2] * val)));
        c.a = a;
        return c.rgba8888();
    }

    // ------------------------------------------------------------ palettes

    /** Reads .hex (Lospec), .gpl (GIMP), .txt (Paint.NET) or any image (distinct colours in reading order). */
    public static Seq<Color> readPalette(arc.files.Fi f){
        Seq<Color> out = new Seq<>();
        String ext = f.extension().toLowerCase();
        if(ext.equals("png") || ext.equals("jpg") || ext.equals("jpeg")){
            Pixmap p = new Pixmap(f);
            IntSet seen = new IntSet();
            for(int y = 0; y < p.height && out.size < 256; y++) for(int x = 0; x < p.width && out.size < 256; x++){
                int v = p.get(x, y);
                if((v & 0xff) == 0) continue;
                if(seen.add(v)) out.add(new Color(v));
            }
            p.dispose();
            return out;
        }
        for(String line : f.readString().split("\\r?\\n")){
            line = line.trim();
            if(line.isEmpty() || line.startsWith(";") || line.startsWith("#") && line.length() != 7 && line.length() != 9) continue;
            try{
                if(ext.equals("gpl")){
                    String[] parts = line.split("\\s+");
                    if(parts.length >= 3 && parts[0].matches("\\d+")){
                        out.add(new Color(Integer.parseInt(parts[0]) / 255f, Integer.parseInt(parts[1]) / 255f, Integer.parseInt(parts[2]) / 255f, 1f));
                    }
                }else{
                    String hex = line.startsWith("#") ? line.substring(1) : line;
                    if(ext.equals("txt") && hex.length() == 8){ hex = hex.substring(2) + hex.substring(0, 2); } //Paint.NET AARRGGBB
                    if(hex.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) out.add(Color.valueOf(hex));
                }
            }catch(Throwable ignored){}
        }
        return out;
    }

    public static void writePalette(arc.files.Fi f, Seq<Color> pal){
        if(f.extension().equalsIgnoreCase("png")){
            Pixmap p = new Pixmap(Math.max(1, pal.size), 1);
            for(int i = 0; i < pal.size; i++) p.set(i, 0, pal.get(i).rgba8888());
            PixmapIO.writePng(f, p);
            p.dispose();
        }else{
            StringBuilder b = new StringBuilder();
            for(Color c : pal) b.append(c.toString(), 0, 6).append("\n");
            f.writeString(b.toString());
        }
    }

    public static void sortByHue(Seq<Color> pal){
        float[] hsv = new float[3];
        pal.sort(Structs.comparingFloat(col -> {
            col.toHsv(hsv);
            return (hsv[1] < 0.12f || hsv[2] < 0.1f ? -1000f : Math.round(((hsv[0] + 15f) % 360f) / 30f) * 10f) + luma(col);
        }));
    }
}
