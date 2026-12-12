package wulfsclient.mapping.filters;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/** Cliff-rimmed sinkholes and craters; some can hold water (cenotes). */
public class WSinkholesFilter extends WFilter{
    public float count = 12, minR = 4, maxR = 12, spacing = 8, waterChance = 0.3f, wobble = 0.3f, waterSize = 0.7f;
    public Block inside = Blocks.air, water = Blocks.water, bed = Blocks.air;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.slider("amount", () -> count, f -> count = f, 1f, 80f, 1f),
            Opt.slider("w-minradius", () -> minR, f -> minR = f, 2f, 40f),
            Opt.slider("w-maxradius", () -> maxR, f -> maxR = f, 2f, 60f),
            Opt.slider("w-spacing", () -> spacing, f -> spacing = f, 0f, 40f),
            Opt.slider("w-wobble", () -> wobble, f -> wobble = f, 0f, 1f),
            Opt.slider("w-waterchance", () -> waterChance, f -> waterChance = f, 0f, 1f),
            Opt.slider("w-watersize", () -> waterSize, f -> waterSize = f, 0.1f, 1f),
            Opt.block("w-insidefloor", () -> inside, b -> inside = b, Opt.floorsOpt),
            Opt.block("w-water", () -> water, b -> water = b, Opt.floorsOpt),
            Opt.block("w-bed", () -> bed, b -> bed = b, Opt.floorsOpt)
        );
    }

    @Override
    protected boolean global(){
        return true;
    }

    @Override
    protected void prepare(GenerateInput in){
        Src src = new Src(in);
        Seq<Point2> anchors = src.anchors();
        Rand rand = new Rand(seed);
        boolean[] high = new boolean[W * H];
        java.util.Arrays.fill(high, true);
        Seq<float[]> holes = new Seq<>();
        float lo = Math.min(minR, maxR), hi = Math.max(minR, maxR);
        for(int t = 0; t < count * 60 && holes.size < (int)count; t++){
            float r = rand.random(lo, hi);
            if(W < r * 2 + 6 || H < r * 2 + 6) break;
            float x = rand.random(r + 3, W - r - 3), y = rand.random(r + 3, H - r - 3);
            boolean bad = false;
            for(Point2 a : anchors) if(Mathf.dst(x, y, a.x, a.y) < r + 10) bad = true;
            for(float[] h : holes) if(Mathf.dst(x, y, h[0], h[1]) < r + h[2] + spacing + 2) bad = true;
            if(bad) continue;
            holes.add(new float[]{x, y, r, rand.random(1f) < waterChance ? 1 : 0, rand.random(1000f)});
        }
        for(float[] h : holes){
            float r = h[2], reach = r * (1 + wobble) + 2;
            for(int x = (int)(h[0] - reach); x <= h[0] + reach; x++){
                for(int y = (int)(h[1] - reach); y <= h[1] + reach; y++){
                    if(!in(x, y)) continue;
                    int i = idx(x, y);
                    if(src.block[i].synthetic()) continue;
                    float ang = Angles.angle(h[0], h[1], x, y);
                    float wob = 1f + (snoise((int)h[4], Mathf.cosDeg(ang) * 3f + h[4], Mathf.sinDeg(ang) * 3f, 2.2f, 2, 0.5f) - 0.5f) * 2f * wobble;
                    float d = Mathf.dst(x, y, h[0], h[1]) / wob;
                    if(d < r){
                        high[i] = false;
                        setBlock(x, y, Blocks.air);
                        if(h[3] > 0 && d < r * waterSize && water != Blocks.air){
                            water(x, y, water, bed);
                        }else if(inside != Blocks.air){
                            setFloor(x, y, inside);
                        }
                    }
                }
            }
        }
        // only the tiles around holes become cliffs; everything else stays as it was
        boolean[] ring = new boolean[W * H];
        for(int y = 0; y < H; y++) for(int x = 0; x < W; x++){
            int i = idx(x, y);
            if(!high[i]) continue;
            for(int k = 0; k < 8; k++){
                int nx = x + Geometry.d8[k].x, ny = y + Geometry.d8[k].y;
                if(in(nx, ny) && !high[idx(nx, ny)]){ ring[i] = true; break; }
            }
        }
        for(int y = 0; y < H; y++) for(int x = 0; x < W; x++){
            int i = idx(x, y);
            if(!ring[i] || src.block[i].synthetic()) continue;
            int mask = 0;
            for(int k = 0; k < 8; k++){
                int nx = x + Geometry.d8[k].x, ny = y + Geometry.d8[k].y;
                if(in(nx, ny) && !high[idx(nx, ny)]) mask |= 1 << k;
            }
            outBlock[i] = Blocks.cliff;
            outData[i] = (byte)mask;
            touched[i] = true;
        }
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.terrain;
    }
}
