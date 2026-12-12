package wulfsclient.mapping.filters;

import arc.math.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/** Cliff-edged plateaus with automatic cliff edges, from noise or from the walls already on the map. */
public class WCliffsFilter extends WFilter{
    public int mode = 0;
    public float scl = 60, threshold = 0.62f, octaves = 3, ramps = 4, rampSize = 2, minSize = 30;
    public Block top = Blocks.air;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.choice("w-source", () -> mode, i -> mode = i, "w-source-noise", "w-source-walls"),
            Opt.slider("scale", () -> scl, f -> scl = f, 10f, 300f),
            Opt.slider("threshold", () -> threshold, f -> threshold = f, 0f, 1f),
            Opt.slider("octaves", () -> octaves, f -> octaves = f, 1f, 6f, 1f),
            Opt.slider("w-minsize", () -> minSize, f -> minSize = f, 0f, 400f, 1f),
            Opt.slider("w-ramps", () -> ramps, f -> ramps = f, 0f, 30f, 1f),
            Opt.slider("w-rampsize", () -> rampSize, f -> rampSize = f, 1f, 6f),
            Opt.block("w-topfloor", () -> top, b -> top = b, Opt.floorsOpt)
        );
    }

    @Override
    protected boolean global(){
        return true;
    }

    @Override
    protected void prepare(GenerateInput in){
        Src src = new Src(in);
        int n = W * H;
        boolean[] high = new boolean[n];
        for(int y = 0; y < H; y++){
            for(int x = 0; x < W; x++){
                int i = idx(x, y);
                if(src.block[i].synthetic()) continue;
                if(mode == 0){
                    high[i] = !src.liquid(i) && snoise(0, x, y, scl, octaves, 0.5f) > threshold;
                }else{
                    high[i] = src.solid(i) && src.block[i] != Blocks.cliff && src.block[i].isStatic();
                }
            }
        }
        // keep cores and spawns on open ground
        for(var an : src.anchors()){
            disk(an.x, an.y, 10f, (i, x, y, d) -> high[i] = false);
        }
        // drop tiny plateaus
        if(minSize > 0){
            boolean[] seen = new boolean[n];
            IntSeq region = new IntSeq();
            IntQueue q = new IntQueue();
            for(int s = 0; s < n; s++){
                if(!high[s] || seen[s]) continue;
                region.clear();
                q.addLast(s);
                seen[s] = true;
                while(!q.isEmpty()){
                    int i = q.removeFirst();
                    region.add(i);
                    int x = i % W, y = i / W;
                    for(int k = 0; k < 4; k++){
                        int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0), ny = y + (k == 2 ? 1 : k == 3 ? -1 : 0);
                        if(!in(nx, ny)) continue;
                        int j = idx(nx, ny);
                        if(high[j] && !seen[j]){
                            seen[j] = true;
                            q.addLast(j);
                        }
                    }
                }
                if(region.size < minSize && mode == 0){
                    for(int k = 0; k < region.size; k++) high[region.get(k)] = false;
                }
            }
        }
        // plateau tops: open ground
        for(int i = 0; i < n; i++){
            if(!high[i]) continue;
            outBlock[i] = Blocks.air;
            if(top != Blocks.air && !src.liquid(i)) outFloor[i] = top;
            touched[i] = true;
        }
        cliffs(high);
        // ramps: gaps in the cliff ring
        IntSeq edge = new IntSeq();
        for(int i = 0; i < n; i++) if(outBlock[i] == Blocks.cliff) edge.add(i);
        Rand rand = new Rand(seed);
        for(int r = 0; r < (int)ramps && edge.size > 0; r++){
            int c = edge.get(rand.random(edge.size - 1));
            disk(c % W, c / W, rampSize, (i, x, y, d) -> {
                if(outBlock[i] == Blocks.cliff){
                    outBlock[i] = Blocks.air;
                    outData[i] = 0;
                }
            });
        }
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.terrain;
    }
}
