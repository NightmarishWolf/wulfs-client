package wulfsclient.mapping.tools;

import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import wulfsclient.mapping.*;

import static mindustry.Vars.*;

/** Brush that rounds off jagged walls and floor borders where you drag. */
public class SmoothTool extends WTool{
    public static float radius = 6, strength = 1, bias = 0;
    public static boolean walls = true, floors = true;
    float lx, ly, hx = -1, hy = -1;

    public SmoothTool(){
        super("smooth", Icon.waves);
    }

    @Override
    public void down(float x, float y){
        lx = x;
        ly = y;
        Sym.each(tx(x), tx(y), this::smooth);
    }

    @Override
    public void drag(float x, float y){
        hx = x;
        hy = y;
        if(Mathf.dst(x, y, lx, ly) >= Math.max(radius / 3f, 1f)){
            lx = x;
            ly = y;
            Sym.each(tx(x), tx(y), this::smooth);
        }
    }

    @Override
    public void up(float x, float y){
        Paint.commit(name());
    }

    @Override
    public void hover(float x, float y){
        hx = x;
        hy = y;
    }

    void smooth(int cx, int cy){
        int r = (int)Math.ceil(radius);
        int size = r * 2 + 1;
        for(int pass = 0; pass < (int)strength; pass++){
            Block[] nf = new Block[size * size], nb = new Block[size * size];
            ObjectIntMap<Block> counts = new ObjectIntMap<>(), wallCounts = new ObjectIntMap<>();
            for(int dx = -r; dx <= r; dx++){
                for(int dy = -r; dy <= r; dy++){
                    if(Mathf.len(dx, dy) > radius) continue;
                    int x = cx + dx, y = cy + dy;
                    if(!Paint.inBounds(x, y)) continue;
                    Tile t = editor.tile(x, y);
                    counts.clear();
                    wallCounts.clear();
                    int total = 0, solid = 0;
                    Block bestWall = null;
                    int bw = 0;
                    for(int ox = -1; ox <= 1; ox++){
                        for(int oy = -1; oy <= 1; oy++){
                            if(!Paint.inBounds(x + ox, y + oy)) continue;
                            Tile o = editor.tile(x + ox, y + oy);
                            total++;
                            counts.increment(o.floor());
                            if(o.block() != Blocks.air && o.block().solid && !o.block().synthetic() && o.block() != Blocks.cliff){
                                solid++;
                                int c = wallCounts.increment(o.block(), 1) + 1;
                                if(c > bw){ bw = c; bestWall = o.block(); }
                            }
                        }
                    }
                    int li = (dx + r) + (dy + r) * size;
                    if(floors){
                        Block best = t.floor();
                        int bc = counts.get(best, 0);
                        for(var e : counts) if(e.value > bc){ best = e.key; bc = e.value; }
                        if(best != t.floor()) nf[li] = best;
                    }
                    if(walls && !t.block().synthetic() && t.block() != Blocks.cliff){
                        float need = total / 2f + bias;
                        if(solid > need && t.block() == Blocks.air && bestWall != null) nb[li] = bestWall;
                        else if(solid < need && t.block() != Blocks.air && t.block().solid) nb[li] = Blocks.air;
                    }
                }
            }
            for(int dx = -r; dx <= r; dx++){
                for(int dy = -r; dy <= r; dy++){
                    int li = (dx + r) + (dy + r) * size;
                    int x = cx + dx, y = cy + dy;
                    if(!Paint.inBounds(x, y)) continue;
                    Tile t = editor.tile(x, y);
                    if(nf[li] != null) t.setFloor((Floor)nf[li]);
                    if(nb[li] != null) Paint.setBlock(t, nb[li], t.team(), 0);
                }
            }
        }
    }

    @Override
    public void draw(Overlay o){
        if(hx < 0) return;
        Draw.color(Pal.accent);
        Lines.stroke(2f);
        Lines.circle(o.sx(tx(hx) + 0.5f), o.sy(tx(hy) + 0.5f), radius * o.ts());
        Draw.reset();
    }

    @Override
    public void options(Table t){
        Overlay.slider(t, "@wme.radius", 1, 30, 1, () -> radius, f -> radius = f);
        Overlay.slider(t, "@wme.strength", 1, 5, 1, () -> strength, f -> strength = f);
        Overlay.slider(t, "@wme.erode", -3, 3, 1, () -> bias, f -> bias = f);
        t.check("@wme.smooth.walls", walls, b -> walls = b).left().pad(4).row();
        t.check("@wme.smooth.floors", floors, b -> floors = b).left().pad(4).row();
    }
}
