package wulfsclient.mapping.filters;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.noise.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.maps.filters.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.storage.*;

/**
 * Base for all Wülfs filters. Adds a seed lock, and helpers for "global" filters that need to see the whole map
 * before writing a tile (rivers, outlines, smoothing...). Vanilla runs every filter over the whole map in one pass
 * that always starts at (0, 0), so global filters rebuild their result there and then read from it.
 */
public abstract class WFilter extends GenerateFilter{
    public boolean lockSeed = false;

    protected transient int W, H;
    /** Result arrays written by {@link #prepare}. Air/null = keep. */
    protected transient Block[] outFloor, outBlock, outOverlay;
    protected transient byte[] outData;
    protected transient boolean[] touched;

    @Override
    public void randomize(){
        if(!lockSeed) super.randomize();
    }

    protected FilterOption[] withSeed(FilterOption... opts){
        FilterOption[] s = Opt.seed(this, () -> lockSeed, b -> lockSeed = b);
        FilterOption[] out = new FilterOption[opts.length + s.length];
        System.arraycopy(opts, 0, out, 0, opts.length);
        System.arraycopy(s, 0, out, opts.length, s.length);
        return out;
    }

    /** Override for global filters. Called once per pass, at tile (0, 0). Read the map with in.tile(x, y). */
    protected void prepare(GenerateInput in){}

    protected boolean global(){
        return false;
    }

    @Override
    public final void apply(GenerateInput in){
        if(global()){
            if((in.x == 0 && in.y == 0) || touched == null || W != in.width || H != in.height){
                W = in.width;
                H = in.height;
                int n = W * H;
                outFloor = new Block[n];
                outBlock = new Block[n];
                outOverlay = new Block[n];
                outData = new byte[n];
                touched = new boolean[n];
                prepare(in);
            }
            int i = in.x + in.y * W;
            if(i < 0 || i >= touched.length || !touched[i]) return;
            if(outFloor[i] != null) in.floor = outFloor[i];
            if(outOverlay[i] != null && in.overlay != Blocks.spawn) in.overlay = outOverlay[i];
            if(outBlock[i] != null){
                in.block = outBlock[i];
                if(in.block == Blocks.cliff){
                    in.packedData = PackedTileData.get(0, outData[i], (byte)0, (byte)0);
                }else{
                    in.packedData = 0;
                }
            }
        }else{
            applyTile(in);
        }
    }

    /** Per-tile filters override this. */
    protected void applyTile(GenerateInput in){}

    // ---- helpers for global filters ----

    protected int idx(int x, int y){
        return x + y * W;
    }

    protected boolean in(int x, int y){
        return x >= 0 && y >= 0 && x < W && y < H;
    }

    protected void setFloor(int x, int y, Block f){
        if(!in(x, y) || f == null || f == Blocks.air) return;
        int i = idx(x, y);
        outFloor[i] = f;
        touched[i] = true;
    }

    protected void setBlock(int x, int y, Block b){
        if(!in(x, y) || b == null) return;
        int i = idx(x, y);
        outBlock[i] = b;
        touched[i] = true;
    }

    protected void setOverlay(int x, int y, Block b){
        if(!in(x, y) || b == null) return;
        int i = idx(x, y);
        outOverlay[i] = b;
        touched[i] = true;
    }

    /** Snapshot of the source map, taken in prepare(). */
    protected static class Src{
        public Block[] floor, block, overlay;
        public int w, h;

        public Src(GenerateInput in){
            w = in.width;
            h = in.height;
            floor = new Block[w * h];
            block = new Block[w * h];
            overlay = new Block[w * h];
            for(int y = 0; y < h; y++){
                for(int x = 0; x < w; x++){
                    Tile t = in.tile(x, y);
                    int i = x + y * w;
                    floor[i] = t.floor();
                    block[i] = t.block();
                    overlay[i] = t.overlay();
                }
            }
        }

        public boolean solid(int i){
            return block[i] != Blocks.air && block[i].solid && !block[i].synthetic();
        }

        public boolean liquid(int i){
            return floor[i] instanceof Floor f && f.isLiquid;
        }

        public boolean deep(int i){
            return floor[i] instanceof Floor f && f.isDeep();
        }

        /** Cores and enemy spawns: things that should stay reachable. */
        public Seq<Point2> anchors(){
            Seq<Point2> out = new Seq<>();
            for(int i = 0; i < w * h; i++){
                if(block[i] instanceof CoreBlock || overlay[i] == Blocks.spawn){
                    Point2 p = new Point2(i % w, i / w);
                    boolean near = false;
                    for(Point2 o : out) if(Mathf.dst(o.x, o.y, p.x, p.y) < 6) near = true;
                    if(!near) out.add(p);
                }
            }
            return out;
        }

        public Seq<Point2> cores(){
            Seq<Point2> out = new Seq<>();
            for(int i = 0; i < w * h; i++){
                if(block[i] instanceof CoreBlock){
                    Point2 p = new Point2(i % w, i / w);
                    boolean near = false;
                    for(Point2 o : out) if(Mathf.dst(o.x, o.y, p.x, p.y) < 6) near = true;
                    if(!near) out.add(p);
                }
            }
            return out;
        }

        public Seq<Point2> spawns(){
            Seq<Point2> out = new Seq<>();
            for(int i = 0; i < w * h; i++){
                if(overlay[i] == Blocks.spawn) out.add(new Point2(i % w, i / w));
            }
            return out;
        }
    }

    protected float snoise(int off, float x, float y, float scl, float oct, float pers){
        return Simplex.noise2d(seed + off, oct, pers, 1f / Math.max(scl, 0.01f), x + 10, y + 10);
    }

    /** Turns "high ground" into Mindustry cliffs: high tiles next to low ones become cliffs facing the low side,
     * the rest of the high area is left open (plateau top). */
    protected void cliffs(boolean[] high){
        for(int y = 0; y < H; y++){
            for(int x = 0; x < W; x++){
                int i = idx(x, y);
                if(!high[i]) continue;
                int mask = 0;
                for(int k = 0; k < 8; k++){
                    Point2 d = Geometry.d8[k];
                    int nx = x + d.x, ny = y + d.y;
                    if(in(nx, ny) && !high[idx(nx, ny)]) mask |= 1 << k;
                }
                if(mask != 0){
                    outBlock[i] = Blocks.cliff;
                    outData[i] = (byte)mask;
                    touched[i] = true;
                }
            }
        }
    }

    /** Stamps a disk; the callback gets the tile index and the normalised distance (0 centre, 1 edge). */
    protected void disk(float cx, float cy, float r, DiskCons cons){
        for(int x = (int)(cx - r - 1); x <= cx + r + 1; x++){
            for(int y = (int)(cy - r - 1); y <= cy + r + 1; y++){
                if(!in(x, y)) continue;
                float d = Mathf.dst(x, y, cx, cy);
                if(d <= r) cons.get(idx(x, y), x, y, d / Math.max(r, 0.001f));
            }
        }
    }

    public interface DiskCons{
        void get(int i, int x, int y, float dist);
    }

    /** Chooses the floor for liquids: deep or shallow, plus the bed floor that shows under them. */
    protected void water(int x, int y, Block liquid, Block bed){
        setFloor(x, y, liquid);
        if(bed != null && bed != Blocks.air) setOverlay(x, y, bed);
        else setOverlay(x, y, Blocks.air);
        setBlock(x, y, Blocks.air);
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.terrain;
    }
}
