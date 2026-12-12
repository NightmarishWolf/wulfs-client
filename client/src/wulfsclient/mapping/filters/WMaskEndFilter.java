package wulfsclient.mapping.filters;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/**
 * Ends a mask started by "Mask start" (same slot). Outside the mask, tiles go back to how they were at the start.
 * All the conditions you turn on must be true for a tile to count as inside.
 */
public class WMaskEndFilter extends WFilter{
    public int slot = 1;
    public Block onFloor = Blocks.air, notFloor = Blocks.air;
    public float edgeMin = 0, edgeFade = 0, coreMin = 0, coreMax = 0, noiseScl = 40, noiseThreshold = 0, chance = 1f;
    public boolean invert = false;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.islider("w-slot", () -> slot, i -> slot = i, 1, 4),
            Opt.block("w-onfloor", () -> onFloor, b -> onFloor = b, Opt.floorsOpt),
            Opt.block("w-notfloor", () -> notFloor, b -> notFloor = b, Opt.floorsOpt),
            Opt.slider("w-edgemin", () -> edgeMin, f -> edgeMin = f, 0f, 100f, 1f),
            Opt.slider("w-edgefade", () -> edgeFade, f -> edgeFade = f, 0f, 100f, 1f),
            Opt.slider("w-coremin", () -> coreMin, f -> coreMin = f, 0f, 200f, 1f),
            Opt.slider("w-coremax", () -> coreMax, f -> coreMax = f, 0f, 400f, 1f),
            Opt.slider("w-noisethreshold", () -> noiseThreshold, f -> noiseThreshold = f, 0f, 1f),
            Opt.slider("w-noisescale", () -> noiseScl, f -> noiseScl = f, 5f, 200f),
            Opt.slider("chance", () -> chance, f -> chance = f, 0f, 1f),
            Opt.toggle("w-invert", () -> invert, b -> invert = b)
        );
    }

    @Override
    protected boolean global(){
        return true;
    }

    @Override
    protected void prepare(GenerateInput in){
        short[][] snap = WMaskStartFilter.get(slot, W, H);
        if(snap == null) return;
        Src src = new Src(in);
        Seq<Point2> anchors = src.anchors();
        float[] coreDist = null;
        if((coreMin > 0 || coreMax > 0)){
            coreDist = new float[W * H];
            for(int i = 0; i < W * H; i++){
                float best = 1e9f;
                int x = i % W, y = i / W;
                for(Point2 a : anchors) best = Math.min(best, Mathf.dst(x, y, a.x, a.y));
                coreDist[i] = best;
            }
        }
        for(int y = 0; y < H; y++){
            for(int x = 0; x < W; x++){
                int i = idx(x, y);
                boolean inside = true;
                Block startFloor = Vars.content.block(snap[0][i]);
                if(onFloor != Blocks.air && startFloor != onFloor) inside = false;
                if(notFloor != Blocks.air && startFloor == notFloor) inside = false;
                int edge = Math.min(Math.min(x, W - 1 - x), Math.min(y, H - 1 - y));
                if(edge < edgeMin) inside = false;
                if(edgeFade > 0 && inside){
                    float f = Mathf.clamp((edge - edgeMin) / edgeFade);
                    if(edgeChance(x, y) > f) inside = false;
                }
                if(coreDist != null && !anchors.isEmpty()){
                    if(coreMin > 0 && coreDist[i] < coreMin) inside = false;
                    if(coreMax > 0 && coreDist[i] > coreMax) inside = false;
                }
                if(noiseThreshold > 0 && snoise(3, x, y, noiseScl, 3, 0.5f) < noiseThreshold) inside = false;
                if(chance < 1f && Mathf.randomSeed(Pack.longInt(x, y + seed * 7)) > chance) inside = false;
                if(invert) inside = !inside;
                if(inside) continue;
                // restore
                Block f = Vars.content.block(snap[0][i]), b = Vars.content.block(snap[1][i]), o = Vars.content.block(snap[2][i]);
                if(src.floor[i] != f) outFloor[i] = f;
                if(src.block[i] != b && !src.block[i].synthetic() && !b.synthetic()) outBlock[i] = b;
                if(outBlock[i] == Blocks.cliff) outData[i] = (byte)snap[3][i];
                if(src.overlay[i] != o) outOverlay[i] = o;
                touched[i] = outFloor[i] != null || outBlock[i] != null || outOverlay[i] != null;
                if(outOverlay[i] == null && outFloor[i] != null) outOverlay[i] = o;
            }
        }
    }

    float edgeChance(int x, int y){
        return Mathf.randomSeed(Pack.longInt(x * 3 + 1, y + seed));
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.layers;
    }
}
