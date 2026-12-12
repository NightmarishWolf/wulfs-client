package wulfsclient.mapping.filters;

import arc.math.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/** Voronoi cells: patchwork floors, cracked ground, cell walls with gaps. */
public class WCellsFilter extends WFilter{
    public float size = 24f, jitter = 0.9f, edge = 1.2f, cellChance = 0.5f, gaps = 0.25f;
    public Block edgeFloor = Blocks.air, edgeWall = Blocks.air, cellFloor = Blocks.air, cellFloor2 = Blocks.air;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.slider("w-cellsize", () -> size, f -> size = f, 4f, 120f),
            Opt.slider("w-jitter", () -> jitter, f -> jitter = f, 0f, 1f),
            Opt.slider("w-edgewidth", () -> edge, f -> edge = f, 0f, 8f),
            Opt.slider("w-gaps", () -> gaps, f -> gaps = f, 0f, 1f),
            Opt.block("w-edgefloor", () -> edgeFloor, b -> edgeFloor = b, Opt.floorsOpt),
            Opt.block("w-edgewall", () -> edgeWall, b -> edgeWall = b, Opt.wallsOpt),
            Opt.block("w-cellfloor", () -> cellFloor, b -> cellFloor = b, Opt.floorsOpt),
            Opt.block("w-cellfloor2", () -> cellFloor2, b -> cellFloor2 = b, Opt.floorsOpt),
            Opt.slider("w-cellchance", () -> cellChance, f -> cellChance = f, 0f, 1f)
        );
    }

    float hash(int cx, int cy, int k){
        return Mathf.randomSeed(((long)cx * 73856093L) ^ ((long)cy * 19349663L) ^ ((long)seed * 83492791L) ^ k);
    }

    @Override
    protected void applyTile(GenerateInput in){
        float px = in.x / size, py = in.y / size;
        int bx = (int)Math.floor(px), by = (int)Math.floor(py);
        float d1 = 99f, d2 = 99f;
        int c1x = 0, c1y = 0, c2x = 0, c2y = 0;
        for(int ox = -1; ox <= 1; ox++){
            for(int oy = -1; oy <= 1; oy++){
                int cx = bx + ox, cy = by + oy;
                float fx = cx + 0.5f + (hash(cx, cy, 1) - 0.5f) * jitter, fy = cy + 0.5f + (hash(cx, cy, 2) - 0.5f) * jitter;
                float d = Mathf.dst(px, py, fx, fy);
                if(d < d1){
                    d2 = d1; c2x = c1x; c2y = c1y;
                    d1 = d; c1x = cx; c1y = cy;
                }else if(d < d2){
                    d2 = d; c2x = cx; c2y = cy;
                }
            }
        }
        boolean isEdge = (d2 - d1) * size < edge;
        if(isEdge){
            // gaps: each cell border (pair of cells) is open or closed as a whole, plus a little noise
            int ax = Math.min(c1x, c2x) * 31 + Math.max(c1x, c2x), ay = Math.min(c1y, c2y) * 31 + Math.max(c1y, c2y);
            boolean gap = hash(ax, ay, 9) < gaps;
            if(edgeFloor != Blocks.air) in.floor = edgeFloor;
            if(edgeWall != Blocks.air && !gap && !in.block.synthetic()) in.block = edgeWall;
        }else{
            if(hash(c1x, c1y, 3) < cellChance){
                if(cellFloor != Blocks.air) in.floor = cellFloor;
            }else if(cellFloor2 != Blocks.air){
                in.floor = cellFloor2;
            }
        }
    }
}
