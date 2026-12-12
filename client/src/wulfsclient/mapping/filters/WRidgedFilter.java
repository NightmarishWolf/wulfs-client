package wulfsclient.mapping.filters;

import arc.util.noise.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/** Ridged noise: sharp ridge lines, for rocky spines, cracks and canyon walls. */
public class WRidgedFilter extends WFilter{
    public float scl = 50, threshold = 0.6f, octaves = 3, falloff = 0.5f, warp = 0f;
    public Block floor = Blocks.stone, wall = Blocks.stoneWall, ore = Blocks.air;
    public boolean invert = false;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.slider("scale", () -> scl, f -> scl = f, 5f, 300f),
            Opt.slider("threshold", () -> threshold, f -> threshold = f, 0f, 1f),
            Opt.slider("octaves", () -> octaves, f -> octaves = f, 1f, 6f, 1f),
            Opt.slider("falloff", () -> falloff, f -> falloff = f, 0f, 1f),
            Opt.slider("w-warp", () -> warp, f -> warp = f, 0f, 40f),
            Opt.toggle("w-invert", () -> invert, b -> invert = b),
            Opt.block("floor", () -> floor, b -> floor = b, Opt.floorsOpt),
            Opt.block("wall", () -> wall, b -> wall = b, Opt.wallsOpt),
            Opt.block("ore", () -> ore, b -> ore = b, Opt.oresOpt)
        );
    }

    @Override
    protected void applyTile(GenerateInput in){
        float x = in.x, y = in.y;
        if(warp > 0){
            x += (snoise(7, in.x, in.y, 40f, 2, 0.5f) - 0.5f) * warp * 2f;
            y += (snoise(8, in.x, in.y, 40f, 2, 0.5f) - 0.5f) * warp * 2f;
        }
        float v = Ridged.noise2d(seed + 1, (int)x, (int)y, Math.max((int)octaves, 1), falloff, 1f / scl);
        v = (v + 1f) / 2f;
        boolean hit = invert ? v < threshold : v > threshold;
        if(!hit) return;
        if(floor != Blocks.air) in.floor = floor;
        if(wall != Blocks.air && !in.block.synthetic()) in.block = wall;
        if(ore != Blocks.air) in.overlay = ore;
    }
}
