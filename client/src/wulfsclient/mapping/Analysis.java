package wulfsclient.mapping;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.storage.*;

import static mindustry.Vars.*;

/** Route and chokepoint analysis: how enemies get from each spawn to the cores, and how wide the way is. */
public class Analysis{
    public static boolean enabled = false, showRoutes = true, showWidth = false, showDistance = false, showOres = false, showNaval = true;
    public static float chokeWidth = 7;

    static int W, H;
    static int[] groundDist, navalDist;
    static boolean[] gBlocked;
    static final Seq<Route> routes = new Seq<>();
    static final ObjectIntMap<Block> oreCounts = new ObjectIntMap<>();
    static int lastChanges = -1, coreCount;
    static long lastTime;
    static Texture widthTex, distTex, oreTex;
    static boolean texDirty = true;

    public static class Route{
        public boolean naval;
        public int spawnX, spawnY;
        public IntSeq path = new IntSeq();
        public float length;
        public int narrowest = 999, narrowX, narrowY;
        public Seq<Point2> chokes = new Seq<>();
        public IntSeq chokeWidths = new IntSeq();
        public boolean reachable;
    }

    static int changes(){
        return world.tileChanges + world.floorChanges * 31;
    }

    public static void update(){
        if(!enabled || editor.width() == 0) return;
        if(changes() != lastChanges && Time.timeSinceMillis(lastTime) > 400){
            compute();
        }
    }

    static boolean blockedGround(Tile t){
        Block b = t.block();
        return (b.solid && !b.synthetic()) || t.floor().isDeep();
    }

    static boolean blockedNaval(Tile t){
        Block b = t.block();
        return (b.solid && !b.synthetic()) || !t.floor().isLiquid;
    }

    public static void compute(){
        lastChanges = changes();
        lastTime = Time.millis();
        W = editor.width();
        H = editor.height();
        int n = W * H;
        boolean[] gb = new boolean[n], nb = new boolean[n];
        IntSeq cores = new IntSeq(), spawns = new IntSeq();
        oreCounts.clear();
        for(int y = 0; y < H; y++){
            for(int x = 0; x < W; x++){
                Tile t = editor.tile(x, y);
                int i = x + y * W;
                gb[i] = blockedGround(t);
                nb[i] = blockedNaval(t);
                if(t.block() instanceof CoreBlock){
                    cores.add(i);
                    gb[i] = nb[i] = false;
                }
                if(t.overlay() == Blocks.spawn) spawns.add(i);
                if(Paint.isOre(t.overlay())) oreCounts.increment(t.overlay());
            }
        }
        coreCount = cores.size;
        groundDist = dijkstra(gb, cores);
        navalDist = dijkstra(nb, cores);
        gBlocked = gb;

        routes.clear();
        for(int k = 0; k < spawns.size; k++){
            int s = spawns.get(k);
            routes.add(trace(s, groundDist, false));
            if(navalDist[s] < Integer.MAX_VALUE) routes.add(trace(s, navalDist, true));
        }
        texDirty = true;
    }

    static Route trace(int s, int[] dist, boolean naval){
        Route r = new Route();
        r.naval = naval;
        r.spawnX = s % W;
        r.spawnY = s / W;
        r.reachable = dist[s] < Integer.MAX_VALUE;
        if(!r.reachable) return r;
        r.length = dist[s] / 10f;
        int cur = s;
        int guard = W * H;
        while(dist[cur] > 0 && guard-- > 0){
            r.path.add(cur);
            int x = cur % W, y = cur / W, best = cur;
            for(int k = 0; k < 8; k++){
                int nx = x + Geometry.d8[k].x, ny = y + Geometry.d8[k].y;
                if(nx < 0 || ny < 0 || nx >= W || ny >= H) continue;
                int j = nx + ny * W;
                if(dist[j] < dist[best]) best = j;
            }
            if(best == cur) break;
            cur = best;
        }
        r.path.add(cur);
        if(!naval){
            // narrowest points along the route, ignoring the first/last few tiles at the spawn and core
            int skip = 6;
            int lastChoke = -999;
            for(int k = skip; k < r.path.size - skip; k++){
                int i = r.path.get(k);
                int w = width(i);
                if(w < r.narrowest){
                    r.narrowest = w;
                    r.narrowX = i % W;
                    r.narrowY = i / W;
                }
                if(w <= chokeWidth){
                    // local minimum, spaced out along the route
                    boolean min = true;
                    for(int o = -4; o <= 4; o++){
                        int kk = k + o;
                        if(kk < 0 || kk >= r.path.size || o == 0) continue;
                        if(width(r.path.get(kk)) < w) min = false;
                    }
                    if(min){
                        if(k - lastChoke > 15){
                            r.chokes.add(new Point2(i % W, i / W));
                            r.chokeWidths.add(w);
                            lastChoke = k;
                        }else if(r.chokeWidths.size > 0 && w < r.chokeWidths.peek()){
                            r.chokes.peek().set(i % W, i / W);
                            r.chokeWidths.set(r.chokeWidths.size - 1, w);
                        }
                    }
                }
            }
        }
        return r;
    }

    /** Width of the passable area through a tile, measured across the narrowest of 4 directions. */
    static int width(int i){
        int x = i % W, y = i / W;
        int best = 999;
        int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
        for(int[] d : dirs){
            int c = 1;
            for(int s = 1; s < 60; s++){
                int nx = x + d[0] * s, ny = y + d[1] * s;
                if(nx < 0 || ny < 0 || nx >= W || ny >= H || groundBlocked(nx + ny * W)) break;
                c++;
            }
            for(int s = 1; s < 60; s++){
                int nx = x - d[0] * s, ny = y - d[1] * s;
                if(nx < 0 || ny < 0 || nx >= W || ny >= H || groundBlocked(nx + ny * W)) break;
                c++;
            }
            float len = (d[0] != 0 && d[1] != 0) ? c * 1.414f : c;
            best = Math.min(best, Math.round(len));
        }
        return best;
    }

    static boolean groundBlocked(int i){
        return gBlocked[i];
    }

    /** 8-way Dijkstra from the cores; straight steps cost 10, diagonal 14, no cutting corners. */
    static int[] dijkstra(boolean[] blocked, IntSeq sources){
        int n = W * H;
        int[] dist = new int[n];
        java.util.Arrays.fill(dist, Integer.MAX_VALUE);
        LongHeap heap = new LongHeap(n / 4 + 16);
        for(int k = 0; k < sources.size; k++){
            int s = sources.get(k);
            dist[s] = 0;
            heap.push(s);
        }
        while(heap.size > 0){
            long top = heap.pop();
            int d = (int)(top >>> 32), i = (int)top;
            if(d > dist[i]) continue;
            int x = i % W, y = i / W;
            for(int k = 0; k < 8; k++){
                int dx = Geometry.d8[k].x, dy = Geometry.d8[k].y;
                int nx = x + dx, ny = y + dy;
                if(nx < 0 || ny < 0 || nx >= W || ny >= H) continue;
                int j = nx + ny * W;
                if(blocked[j]) continue;
                boolean diag = dx != 0 && dy != 0;
                if(diag && (blocked[nx + y * W] || blocked[x + ny * W])) continue;
                int nd = d + (diag ? 14 : 10);
                if(nd < dist[j]){
                    dist[j] = nd;
                    heap.push(((long)nd << 32) | j);
                }
            }
        }
        return dist;
    }

    static class LongHeap{
        long[] a;
        int size;

        LongHeap(int cap){
            a = new long[Math.max(cap, 16)];
        }

        void push(long v){
            if(size == a.length) a = java.util.Arrays.copyOf(a, size * 2);
            int i = size++;
            a[i] = v;
            while(i > 0){
                int p = (i - 1) >> 1;
                if(a[p] <= a[i]) break;
                long t = a[p]; a[p] = a[i]; a[i] = t;
                i = p;
            }
        }

        long pop(){
            long top = a[0];
            a[0] = a[--size];
            int i = 0;
            while(true){
                int l = i * 2 + 1, r = l + 1, m = i;
                if(l < size && a[l] < a[m]) m = l;
                if(r < size && a[r] < a[m]) m = r;
                if(m == i) break;
                long t = a[m]; a[m] = a[i]; a[i] = t;
                i = m;
            }
            return top;
        }
    }

    // ---- drawing ----

    static void textures(){
        if(!texDirty || groundDist == null) return;
        texDirty = false;
        if(widthTex != null){ widthTex.dispose(); widthTex = null; }
        if(distTex != null){ distTex.dispose(); distTex = null; }
        if(oreTex != null){ oreTex.dispose(); oreTex = null; }
        if(showWidth){
            Pixmap p = new Pixmap(W, H);
            Color c = new Color();
            for(int i = 0; i < W * H; i++){
                if(groundDist[i] == Integer.MAX_VALUE) continue;
                int w = width(i);
                float f = Mathf.clamp((w - 2f) / 16f);
                c.set(Color.scarlet).lerp(Color.yellow, Mathf.clamp(f * 2f)).lerp(Color.green, Mathf.clamp(f * 2f - 1f));
                c.a = 0.45f;
                p.set(i % W, H - 1 - i / W, c.rgba());
            }
            widthTex = new Texture(p);
            p.dispose();
        }
        if(showDistance){
            Pixmap p = new Pixmap(W, H);
            for(int i = 0; i < W * H; i++){
                if(groundDist[i] == Integer.MAX_VALUE) continue;
                int band = groundDist[i] / 10 / 20;
                p.set(i % W, H - 1 - i / W, band % 2 == 0 ? Color.rgba8888(0.3f, 0.6f, 1f, 0.28f) : Color.rgba8888(0.1f, 0.2f, 0.5f, 0.12f));
            }
            distTex = new Texture(p);
            p.dispose();
        }
        if(showOres){
            Pixmap p = new Pixmap(W, H);
            for(int y = 0; y < H; y++){
                for(int x = 0; x < W; x++){
                    Tile t = editor.tile(x, y);
                    if(!Paint.isOre(t.overlay())) continue;
                    Item item = t.overlay().itemDrop;
                    Color c = item == null ? Color.magenta : item.color;
                    p.set(x, H - 1 - y, Color.rgba8888(c.r, c.g, c.b, 1f));
                }
            }
            oreTex = new Texture(p);
            p.dispose();
        }
    }

    public static void draw(Overlay o){
        if(!enabled || groundDist == null || W != editor.width() || H != editor.height()) return;
        textures();
        Draw.color();
        if(distTex != null) o.full(distTex);
        if(widthTex != null) o.full(widthTex);
        if(oreTex != null){
            o.full(oreTex);
        }
        if(showRoutes){
            for(Route r : routes){
                if(!r.reachable || (r.naval && !showNaval)) continue;
                Lines.stroke(r.naval ? 2f : 3f);
                for(int k = 1; k < r.path.size; k++){
                    int a = r.path.get(k - 1), b = r.path.get(k);
                    if(r.naval){
                        Draw.color(Color.valueOf("5fb4ff"));
                    }else{
                        int w = width(b);
                        float f = Mathf.clamp((w - 2f) / 14f);
                        Draw.color(Tmp.c1.set(Color.scarlet).lerp(Color.yellow, Mathf.clamp(f * 2f)).lerp(Color.green, Mathf.clamp(f * 2f - 1f)));
                    }
                    Lines.line(o.sx(a % W + 0.5f), o.sy(a / W + 0.5f), o.sx(b % W + 0.5f), o.sy(b / W + 0.5f));
                }
                if(!r.naval){
                    for(int k = 0; k < r.chokes.size; k++){
                        Point2 c = r.chokes.get(k);
                        Draw.color(Pal.remove);
                        Lines.stroke(2f);
                        Lines.circle(o.sx(c.x + 0.5f), o.sy(c.y + 0.5f), Math.max(r.chokeWidths.get(k) / 2f * o.ts(), 7f));
                        o.label(Core.bundle.format("wme.analysis.wide", r.chokeWidths.get(k)), c.x + 2, c.y + 2);
                    }
                }
            }
            for(Route r : routes){
                if(!r.reachable && !r.naval){
                    Draw.color(Pal.remove);
                    Lines.stroke(3f);
                    float cx = o.sx(r.spawnX + 0.5f), cy = o.sy(r.spawnY + 0.5f);
                    Lines.line(cx - 10, cy - 10, cx + 10, cy + 10);
                    Lines.line(cx - 10, cy + 10, cx + 10, cy - 10);
                    o.label("@wme.analysis.noroute", r.spawnX + 2, r.spawnY + 2);
                }
            }
        }
        Draw.reset();
    }

    public static void options(Table t){
        t.check("@wme.analysis.routes", showRoutes, b -> showRoutes = b).left().pad(3).row();
        t.check("@wme.analysis.naval", showNaval, b -> showNaval = b).left().pad(3).row();
        t.check("@wme.analysis.width", showWidth, b -> { showWidth = b; texDirty = true; }).left().pad(3).row();
        t.check("@wme.analysis.distance", showDistance, b -> { showDistance = b; texDirty = true; }).left().pad(3).row();
        t.check("@wme.analysis.ores", showOres, b -> { showOres = b; texDirty = true; }).left().pad(3).row();
        Overlay.slider(t, "@wme.analysis.choke", 2, 20, 1, () -> chokeWidth, f -> { chokeWidth = f; lastChanges = -1; });
        t.label(Analysis::summary).color(Color.lightGray).wrap().growX().left().padTop(6).row();
    }

    static String summary(){
        if(groundDist == null) return "";
        StringBuilder s = new StringBuilder();
        int k = 1;
        boolean any = false;
        for(Route r : routes){
            if(r.naval) continue;
            any = true;
            if(!r.reachable){
                s.append(Core.bundle.format("wme.analysis.spawnnone", k)).append('\n');
            }else{
                s.append(Core.bundle.format("wme.analysis.spawn", k, (int)r.length, r.narrowest == 999 ? "-" : r.narrowest + "", r.chokes.size)).append('\n');
            }
            for(Route nr : routes){
                if(nr.naval && nr.spawnX == r.spawnX && nr.spawnY == r.spawnY && nr.reachable){
                    s.append("  ").append(Core.bundle.format("wme.analysis.navalroute", (int)nr.length)).append('\n');
                }
            }
            k++;
        }
        if(!any) s.append(Core.bundle.get("wme.analysis.nospawns")).append('\n');
        if(coreCount == 0) s.append(Core.bundle.get("wme.analysis.nocores")).append('\n');
        if(oreCounts.size == 0){
            s.append(Core.bundle.get("wme.analysis.noores"));
        }else{
            s.append(Core.bundle.get("wme.analysis.orecount"));
            for(var e : oreCounts) s.append("\n  ").append(e.key.localizedName).append(": ").append(e.value);
        }
        return s.toString();
    }
}
