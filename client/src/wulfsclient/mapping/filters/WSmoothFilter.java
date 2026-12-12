package wulfsclient.mapping.filters;

import arc.struct.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/** Smoothing / erosion: rounds off blocky walls and noisy floor borders, like cellular-automata caves. */
public class WSmoothFilter extends WFilter{
    public float passes = 3, radius = 1, bias = 0f;
    public boolean walls = true, floors = true;

    @Override
    public FilterOption[] options(){
        return new FilterOption[]{
            Opt.slider("w-passes", () -> passes, f -> passes = f, 1f, 10f, 1f),
            Opt.slider("radius", () -> radius, f -> radius = f, 1f, 3f, 1f),
            Opt.slider("w-erode", () -> bias, f -> bias = f, -3f, 3f, 1f),
            Opt.toggle("w-smoothwalls", () -> walls, b -> walls = b),
            Opt.toggle("w-smoothfloors", () -> floors, b -> floors = b)
        };
    }

    @Override
    protected boolean global(){
        return true;
    }

    @Override
    protected void prepare(GenerateInput in){
        Src s = new Src(in);
        int n = W * H, r = (int)radius;
        Block[] fl = s.floor.clone(), bl = s.block.clone();
        boolean[] fixed = new boolean[n];
        for(int i = 0; i < n; i++) fixed[i] = bl[i].synthetic() || bl[i] == Blocks.cliff;

        ObjectIntMap<Block> counts = new ObjectIntMap<>();
        for(int p = 0; p < (int)passes; p++){
            Block[] nfl = fl.clone(), nbl = bl.clone();
            for(int y = 0; y < H; y++){
                for(int x = 0; x < W; x++){
                    int i = idx(x, y);
                    int total = 0, solid = 0;
                    counts.clear();
                    Block bestWall = null;
                    int bestWallCount = 0;
                    ObjectIntMap<Block> wallCounts = null;
                    for(int dx = -r; dx <= r; dx++){
                        for(int dy = -r; dy <= r; dy++){
                            int nx = x + dx, ny = y + dy;
                            if(!in(nx, ny)) continue;
                            int j = idx(nx, ny);
                            total++;
                            if(floors) counts.increment(fl[j]);
                            if(bl[j] != Blocks.air && bl[j].solid && !fixed[j]){
                                solid++;
                                if(walls){
                                    if(wallCounts == null) wallCounts = new ObjectIntMap<>();
                                    int c = wallCounts.increment(bl[j], 1) + 1;
                                    if(c > bestWallCount){ bestWallCount = c; bestWall = bl[j]; }
                                }
                            }
                        }
                    }
                    if(floors){
                        Block best = fl[i];
                        int bc = counts.get(best, 0);
                        for(var e : counts){
                            if(e.value > bc){
                                best = e.key;
                                bc = e.value;
                            }
                        }
                        nfl[i] = best;
                    }
                    if(walls && !fixed[i]){
                        float need = total / 2f + bias;
                        if(solid > need && bestWall != null){
                            if(bl[i] == Blocks.air) nbl[i] = bestWall;
                        }else if(solid < need){
                            if(bl[i] != Blocks.air && bl[i].solid) nbl[i] = Blocks.air;
                        }
                    }
                }
            }
            fl = nfl;
            bl = nbl;
        }
        for(int i = 0; i < n; i++){
            if(fl[i] != s.floor[i]){ outFloor[i] = fl[i]; touched[i] = true; }
            if(bl[i] != s.block[i]){ outBlock[i] = bl[i]; touched[i] = true; }
        }
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.waves;
    }
}
