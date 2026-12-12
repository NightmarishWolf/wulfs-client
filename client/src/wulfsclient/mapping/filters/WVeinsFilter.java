package wulfsclient.mapping.filters;

import arc.math.*;
import arc.math.geom.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

/** Ore veins and clusters instead of plain noise blobs, only on the floors you allow. */
public class WVeinsFilter extends WFilter{
    public float density = 4f, length = 30f, thickness = 1.5f, branch = 0.3f, turn = 25f, clusters = 0.3f;
    public Block ore = Blocks.oreCopper, onFloor = Blocks.air, onFloor2 = Blocks.air;
    public boolean avoidCores = true;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.block("ore", () -> ore, b -> ore = b, Opt.oresAndWallOres),
            Opt.slider("w-density", () -> density, f -> density = f, 0f, 30f),
            Opt.slider("w-length", () -> length, f -> length = f, 2f, 150f),
            Opt.slider("w-thickness", () -> thickness, f -> thickness = f, 0.5f, 6f),
            Opt.slider("w-turn", () -> turn, f -> turn = f, 0f, 90f),
            Opt.slider("w-branch", () -> branch, f -> branch = f, 0f, 1f),
            Opt.slider("w-clusters", () -> clusters, f -> clusters = f, 0f, 1f),
            Opt.block("w-onfloor", () -> onFloor, b -> onFloor = b, Opt.floorsOpt),
            Opt.block("w-onfloor2", () -> onFloor2, b -> onFloor2 = b, Opt.floorsOpt),
            Opt.toggle("w-avoidcores", () -> avoidCores, b -> avoidCores = b)
        );
    }

    @Override
    protected boolean global(){
        return true;
    }

    transient Src src;

    boolean allowed(int i){
        Block f = src.floor[i];
        if(onFloor != Blocks.air || onFloor2 != Blocks.air){
            if(f != onFloor && f != onFloor2) return false;
        }
        if(src.liquid(i) && !(f instanceof Floor fl && fl.supportsOverlay)) return false;
        if(ore instanceof OverlayFloor o && o.wallOre){
            return src.solid(i) && src.block[i].isStatic() && src.block[i] != Blocks.cliff;
        }
        if(src.solid(i)) return false;
        return src.overlay[i] != Blocks.spawn;
    }

    @Override
    protected void prepare(GenerateInput in){
        if(ore == Blocks.air) return;
        src = new Src(in);
        Rand rand = new Rand(seed);
        int veins = (int)(density * W * H / 10000f);
        var anchors = src.anchors();
        for(int v = 0; v < veins; v++){
            float x = rand.random(W - 1), y = rand.random(H - 1);
            boolean bad = false;
            if(avoidCores) for(Point2 a : anchors) if(Mathf.dst(x, y, a.x, a.y) < 10) bad = true;
            if(bad) continue;
            if(rand.chance(clusters)){
                blob(x, y, thickness * rand.random(1.5f, 3f), rand);
            }else{
                walk(x, y, rand.random(360f), length * rand.random(0.5f, 1.3f), thickness, rand, 2);
            }
        }
        src = null;
    }

    void walk(float x, float y, float angle, float len, float th, Rand rand, int depth){
        for(float s = 0; s < len; s += 0.7f){
            angle += rand.range(turn) * 0.35f;
            x += Mathf.cosDeg(angle) * 0.7f;
            y += Mathf.sinDeg(angle) * 0.7f;
            float t = th * (0.6f + 0.6f * Mathf.sin(s / len * Mathf.PI));
            paint(x, y, t);
            if(depth > 0 && rand.chance(branch * 0.04f)){
                walk(x, y, angle + rand.range(70f), len * 0.4f, th * 0.7f, rand, depth - 1);
            }
        }
    }

    void blob(float cx, float cy, float r, Rand rand){
        for(int k = 0; k < 5; k++){
            paint(cx + rand.range(r * 0.6f), cy + rand.range(r * 0.6f), r * rand.random(0.4f, 0.8f));
        }
    }

    void paint(float cx, float cy, float r){
        disk(cx, cy, Math.max(r, 0.5f), (i, x, y, d) -> {
            if(allowed(i)) setOverlay(x, y, ore);
        });
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.production;
    }
}
