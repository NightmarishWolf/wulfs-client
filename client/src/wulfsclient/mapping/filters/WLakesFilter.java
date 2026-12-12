package wulfsclient.mapping.filters;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/** Round-ish lakes and ponds with a deep middle, shallow edge and shore. Keeps away from cores and spawns. */
public class WLakesFilter extends WFilter{
    public float count = 8, minR = 5, maxR = 18, spacing = 6, shallowEdge = 3, shore = 2, wobble = 0.35f, deepChance = 1f;
    public Block deep = Blocks.deepwater, shallow = Blocks.water, shoreFloor = Blocks.sand, bed = Blocks.air;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.slider("amount", () -> count, f -> count = f, 1f, 60f, 1f),
            Opt.slider("w-minradius", () -> minR, f -> minR = f, 2f, 60f),
            Opt.slider("w-maxradius", () -> maxR, f -> maxR = f, 2f, 80f),
            Opt.slider("w-spacing", () -> spacing, f -> spacing = f, 0f, 40f),
            Opt.slider("w-wobble", () -> wobble, f -> wobble = f, 0f, 1f),
            Opt.slider("w-shallowedge", () -> shallowEdge, f -> shallowEdge = f, 0f, 15f),
            Opt.slider("w-deepchance", () -> deepChance, f -> deepChance = f, 0f, 1f),
            Opt.slider("w-shore", () -> shore, f -> shore = f, 0f, 10f),
            Opt.block("w-deep", () -> deep, b -> deep = b, Opt.floorsOpt),
            Opt.block("w-shallow", () -> shallow, b -> shallow = b, Opt.floorsOpt),
            Opt.block("w-shorefloor", () -> shoreFloor, b -> shoreFloor = b, Opt.floorsOpt),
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
        Seq<float[]> lakes = new Seq<>();
        int want = (int)count;
        float lo = Math.min(minR, maxR), hi = Math.max(minR, maxR);
        for(int tries = 0; tries < want * 60 && lakes.size < want; tries++){
            float r = rand.random(lo, hi);
            float x = rand.random(r + 2, W - r - 2), y = rand.random(r + 2, H - r - 2);
            if(W < r * 2 + 4 || H < r * 2 + 4) break;
            boolean bad = false;
            for(Point2 a : anchors) if(Mathf.dst(x, y, a.x, a.y) < r + shore + 10) bad = true;
            for(float[] l : lakes) if(Mathf.dst(x, y, l[0], l[1]) < r + l[2] + spacing + shore * 2) bad = true;
            if(bad) continue;
            lakes.add(new float[]{x, y, r, rand.random(1f) < deepChance ? 1 : 0, rand.random(1000f)});
        }
        for(float[] l : lakes){
            float r = l[2], reach = r * (1 + wobble) + shore + 2;
            boolean hasDeep = l[3] > 0;
            for(int x = (int)(l[0] - reach); x <= l[0] + reach; x++){
                for(int y = (int)(l[1] - reach); y <= l[1] + reach; y++){
                    if(!in(x, y)) continue;
                    int i = idx(x, y);
                    if(src.block[i].synthetic()) continue;
                    float ang = Angles.angle(l[0], l[1], x, y);
                    float wob = 1f + (snoise((int)l[4], Mathf.cosDeg(ang) * 3f + l[4], Mathf.sinDeg(ang) * 3f, 2.2f, 2, 0.5f) - 0.5f) * 2f * wobble;
                    float d = Mathf.dst(x, y, l[0], l[1]) / wob + (snoise(31, x, y, 5f, 2, 0.5f) - 0.5f);
                    if(d < r){
                        if(hasDeep && d < r - shallowEdge && deep != Blocks.air) water(x, y, deep, bed);
                        else if(shallow != Blocks.air) water(x, y, shallow, bed);
                    }else if(d < r + shore && shoreFloor != Blocks.air && !src.liquid(i)){
                        setFloor(x, y, shoreFloor);
                        if(src.solid(i) && d < r + shore * 0.5f) setBlock(x, y, Blocks.air);
                    }
                }
            }
        }
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.liquid;
    }
}
