package wulfsclient.mapping.filters;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/**
 * Organic map outline: a union of warped blobs joined by winding necks, with bites out of the edges and a wavy
 * margin, so the playable area is never a box. Cores and spawns always stay inside and connected.
 */
public class WOutlineFilter extends WFilter{
    public float land = 0.6f, blobs = 8, wobble = 1f, bites = 4, margin = 1f, necks = 1f;
    public Block wall = Blocks.stoneWall, wallFloor = Blocks.air;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.slider("w-land", () -> land, f -> land = f, 0.25f, 0.9f),
            Opt.slider("w-blobs", () -> blobs, f -> blobs = f, 2f, 20f, 1f),
            Opt.slider("w-wobble", () -> wobble, f -> wobble = f, 0f, 2f),
            Opt.slider("w-necks", () -> necks, f -> necks = f, 0.3f, 2f),
            Opt.slider("w-bites", () -> bites, f -> bites = f, 0f, 12f, 1f),
            Opt.slider("w-margin", () -> margin, f -> margin = f, 0f, 3f),
            Opt.block("wall", () -> wall, b -> wall = b, Opt.walls),
            Opt.block("w-wallfloor", () -> wallFloor, b -> wallFloor = b, Opt.floorsOpt)
        );
    }

    @Override
    protected boolean global(){
        return true;
    }

    float noise(int s, float x, float y, float scl, int oct){
        return snoise(s, x, y, scl * unit, oct, 0.5f);
    }

    transient float unit;

    @Override
    protected void prepare(GenerateInput in){
        Src src = new Src(in);
        Seq<Point2> anchors = src.anchors();
        unit = Math.min(W, H) / 240f;

        boolean[] ok = null;
        float bestErr = 9f;
        boolean[] best = null;
        for(int t = 0; t < 8; t++){
            ok = make(seed + t * 1013, anchors);
            int c = 0;
            for(boolean b : ok) if(b) c++;
            float err = Math.abs(c / (float)(W * H) - land);
            if(err < bestErr){ bestErr = err; best = ok; }
            if(err < 0.06f) break;
        }
        for(int i = 0; i < W * H; i++){
            if(best[i]) continue;
            if(src.block[i].synthetic()) continue;
            outBlock[i] = wall;
            if(wallFloor != Blocks.air) outFloor[i] = wallFloor;
            touched[i] = true;
        }
    }

    boolean[] make(int sd, Seq<Point2> anchors){
        Rand rand = new Rand(sd);
        float u = unit;
        // blob size follows the wanted land fraction
        float sizeMul = Mathf.sqrt(land / 0.6f) * Mathf.sqrt(8f / Math.max(blobs, 1f));
        Seq<float[]> bl = new Seq<>();
        int n = (int)blobs;
        for(int k = 0; k < n; k++){
            float rx = rand.random(34f, 85f) * u * sizeMul;
            bl.add(new float[]{rand.random(W * 0.1f, W * 0.9f), rand.random(H * 0.12f, H * 0.88f), rx, rx * rand.random(0.4f, 0.95f), rand.random(180f)});
        }
        Seq<Vec2> nodes = new Seq<>();
        for(float[] b : bl) nodes.add(new Vec2(b[0], b[1]));
        for(Point2 a : anchors) nodes.add(new Vec2(a.x, a.y));

        Seq<Vec2[]> links = new Seq<>();
        if(nodes.size > 1){
            boolean[] inT = new boolean[nodes.size];
            inT[0] = true;
            for(int c = 1; c < nodes.size; c++){
                float bd = 1e9f;
                int ba = -1, bb = -1;
                for(int a = 0; a < nodes.size; a++) if(inT[a]) for(int b = 0; b < nodes.size; b++) if(!inT[b]){
                    float d = nodes.get(a).dst(nodes.get(b));
                    if(d < bd){ bd = d; ba = a; bb = b; }
                }
                inT[bb] = true;
                links.add(new Vec2[]{nodes.get(ba), nodes.get(bb)});
            }
        }

        float[] m = new float[W * H];
        for(int x = 0; x < W; x++) for(int y = 0; y < H; y++){
            float wx = x + (noise(1, x, y, 70, 3) - 0.5f) * 90f * u * wobble + (noise(2, x, y, 16, 2) - 0.5f) * 14f * u * wobble;
            float wy = y + (noise(3, x, y, 70, 3) - 0.5f) * 90f * u * wobble + (noise(4, x, y, 16, 2) - 0.5f) * 14f * u * wobble;
            float rough = (noise(5, x, y, 22, 3) - 0.5f) * 0.55f * Math.min(wobble, 1.2f);
            float v = 9f;
            for(float[] b : bl){
                float dx = wx - b[0], dy = wy - b[1];
                float c = Mathf.cosDeg(b[4]), s = Mathf.sinDeg(b[4]);
                float uu = (dx * c + dy * s) / b[2], vv = (-dx * s + dy * c) / b[3];
                v = Math.min(v, (float)Math.sqrt(uu * uu + vv * vv) + rough);
            }
            for(Vec2[] l : links){
                float r = (17f + noise(6, x, y, 40, 2) * 14f) * u * necks;
                v = Math.min(v, Intersector.distanceSegmentPoint(l[0].x, l[0].y, l[1].x, l[1].y, wx, wy) / r + rough);
            }
            m[x + y * W] = v;
        }

        int nb = (int)bites;
        for(int k = 0; k < nb; k++){
            float bx, by;
            int side = rand.random(3);
            float t = rand.random(1f), in2 = rand.random(-10f, 30f) * u;
            if(side == 0){ bx = t * W; by = in2; }
            else if(side == 1){ bx = t * W; by = H - in2; }
            else if(side == 2){ bx = in2; by = t * H; }
            else{ bx = W - in2; by = t * H; }
            float r = rand.random(22f, 50f) * u;
            for(int x = Math.max(0, (int)(bx - r * 1.5f)); x < Math.min(W, bx + r * 1.5f); x++) for(int y = Math.max(0, (int)(by - r * 1.5f)); y < Math.min(H, by + r * 1.5f); y++){
                float d = Mathf.dst(x, y, bx, by) / r + (noise(7, x, y, 14, 2) - 0.5f) * 0.5f;
                if(d < 1f) m[x + y * W] = Math.max(m[x + y * W], 1.5f);
            }
        }

        boolean[] ok = new boolean[W * H];
        for(int x = 0; x < W; x++) for(int y = 0; y < H; y++){
            int i = x + y * W;
            boolean o = m[i] < 1f;
            float ax = x + (noise(11, x, y, 26, 2) - 0.5f) * 26f * u, ay = y + (noise(12, x, y, 26, 2) - 0.5f) * 26f * u;
            for(Point2 a : anchors){
                if(Mathf.dst(ax, ay, a.x, a.y) < (22f + noise(9, x, y, 10, 2) * 8f) * u || Mathf.dst(x, y, a.x, a.y) < 14f * u + 3) o = true;
            }
            int edge = Math.min(Math.min(x, W - 1 - x), Math.min(y, H - 1 - y));
            if(edge < (4f + noise(13, x, y, 25, 3) * 22f) * u * margin) o = false;
            if(edge < 2) o = false;
            ok[i] = o;
        }

        // every anchor must connect to the first one; otherwise carve a winding neck to the nearest reached land
        if(anchors.size > 1){
            for(int pass = 0; pass < anchors.size; pass++){
                boolean[] seen = flood(ok, anchors.first());
                boolean all = true;
                for(Point2 a : anchors){
                    if(seen[a.x + a.y * W]) continue;
                    all = false;
                    int bi = -1;
                    float bd = 1e9f;
                    for(int i = 0; i < W * H; i++) if(seen[i]){
                        float d = Mathf.dst(i % W, i / W, a.x, a.y);
                        if(d < bd){ bd = d; bi = i; }
                    }
                    if(bi < 0) break;
                    float tx = bi % W, ty = bi / W;
                    for(float t = 0; t <= 1f; t += 0.5f / Math.max(bd, 1f)){
                        float px = Mathf.lerp(a.x, tx, t), py = Mathf.lerp(a.y, ty, t);
                        float r = (13f + noise(10, px, py, 20, 2) * 8f) * u + 2;
                        for(int x = (int)(px - r); x <= px + r; x++) for(int y = (int)(py - r); y <= py + r; y++)
                            if(x >= 2 && y >= 2 && x < W - 2 && y < H - 2 && Mathf.dst(x, y, px, py) <= r) ok[x + y * W] = true;
                    }
                }
                if(all) break;
            }
        }
        return ok;
    }

    boolean[] flood(boolean[] ok, Point2 from){
        boolean[] seen = new boolean[W * H];
        IntQueue q = new IntQueue();
        int st = from.x + from.y * W;
        if(!ok[st]) return seen;
        seen[st] = true;
        q.addLast(st);
        while(!q.isEmpty()){
            int i = q.removeFirst(), x = i % W, y = i / W;
            for(Point2 d : Geometry.d4){
                int nx = x + d.x, ny = y + d.y;
                if(nx < 0 || ny < 0 || nx >= W || ny >= H) continue;
                int j = nx + ny * W;
                if(seen[j] || !ok[j]) continue;
                seen[j] = true;
                q.addLast(j);
            }
        }
        return seen;
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.map;
    }
}
