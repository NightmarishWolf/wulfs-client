package wulfsclient.mapping.filters;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;
import wulfsclient.mapping.util.*;

/** Winding paths or roads from every enemy spawn to the nearest core (and between cores). */
public class WPathsFilter extends WFilter{
    public float width = 3f, wiggle = 8f, wavelength = 50f, edge = 1f;
    public boolean clearWalls = true, betweenCores = false, bridgeWater = false;
    public Block floor = Blocks.dirt, edgeFloor = Blocks.air;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.slider("w-width", () -> width, f -> width = f, 1f, 20f),
            Opt.slider("w-wiggle", () -> wiggle, f -> wiggle = f, 0f, 40f),
            Opt.slider("w-wavelength", () -> wavelength, f -> wavelength = f, 10f, 200f),
            Opt.slider("w-edgewidth", () -> edge, f -> edge = f, 0f, 6f),
            Opt.block("floor", () -> floor, b -> floor = b, Opt.floorsOpt),
            Opt.block("w-edgefloor", () -> edgeFloor, b -> edgeFloor = b, Opt.floorsOpt),
            Opt.toggle("w-clearwalls", () -> clearWalls, b -> clearWalls = b),
            Opt.toggle("w-bridgewater", () -> bridgeWater, b -> bridgeWater = b),
            Opt.toggle("w-betweencores", () -> betweenCores, b -> betweenCores = b)
        );
    }

    @Override
    protected boolean global(){
        return true;
    }

    @Override
    protected void prepare(GenerateInput in){
        Src src = new Src(in);
        Seq<Point2> cores = src.cores(), spawns = src.spawns();
        if(cores.isEmpty()) return;
        Seq<Seq<Vec2>> lines = new Seq<>();
        int k = 0;
        for(Point2 s : spawns){
            Point2 best = cores.min(c -> Mathf.dst2(c.x, c.y, s.x, s.y));
            lines.add(Curve.meander(Seq.with(new Vec2(s.x, s.y), new Vec2(best.x, best.y)), wiggle, wavelength, wiggle * 0.5f, seed + k++ * 77));
        }
        if(betweenCores){
            for(int i = 0; i < cores.size - 1; i++){
                Point2 a = cores.get(i), b = cores.get(i + 1);
                lines.add(Curve.meander(Seq.with(new Vec2(a.x, a.y), new Vec2(b.x, b.y)), wiggle, wavelength, wiggle * 0.5f, seed + k++ * 77));
            }
        }
        float hw = width / 2f;
        for(Seq<Vec2> line : lines){
            float[] d = Curve.distance(line, W, H, hw + edge + 1, null);
            for(int i = 0; i < W * H; i++){
                if(d[i] > hw + edge) continue;
                if(src.block[i].synthetic()) continue;
                int x = i % W, y = i / W;
                boolean liquid = src.liquid(i);
                if(liquid && !bridgeWater) continue;
                if(d[i] <= hw){
                    if(floor != Blocks.air){
                        setFloor(x, y, floor);
                        setOverlay(x, y, Blocks.air);
                    }
                    if(clearWalls && src.solid(i)) setBlock(x, y, Blocks.air);
                }else if(edgeFloor != Blocks.air && !liquid){
                    if(outFloor[i] == null) setFloor(x, y, edgeFloor);
                    if(clearWalls && src.solid(i)) setBlock(x, y, Blocks.air);
                }
            }
        }
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.distribution;
    }
}
