package wulfsclient.mapping.tools;

import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.*;
import wulfsclient.mapping.*;

import static mindustry.Vars.*;

/** Big soft brush that scatters the picked block (boulders, shrubs, ores, floor patches) at a set density. */
public class ScatterTool extends WTool{
    public static float radius = 8, density = 0.08f;
    public static boolean keepFloor = false, skipWalls = true, edgeFade = true;
    float lx, ly, hx = -1, hy = -1;
    Block startFloor;
    long seed;

    public ScatterTool(){
        super("scatter", Icon.spray1);
    }

    @Override
    public void down(float x, float y){
        Tile t = Paint.inBounds(tx(x), tx(y)) ? editor.tile(tx(x), tx(y)) : null;
        startFloor = t == null ? null : t.floor();
        lx = x;
        ly = y;
        seed = Mathf.rand.nextLong();
        stamp(x, y);
    }

    @Override
    public void drag(float x, float y){
        hx = x;
        hy = y;
        if(Mathf.dst(x, y, lx, ly) >= Math.max(radius / 3f, 1f)){
            lx = x;
            ly = y;
            stamp(x, y);
        }
    }

    @Override
    public void up(float x, float y){
        Paint.commit(name() + " (" + editor.drawBlock.localizedName + ")");
    }

    @Override
    public void hover(float x, float y){
        hx = x;
        hy = y;
    }

    void stamp(float cx, float cy){
        Block b = editor.drawBlock;
        int r = (int)Math.ceil(radius);
        for(int dx = -r; dx <= r; dx++){
            for(int dy = -r; dy <= r; dy++){
                float d = Mathf.len(dx, dy) / radius;
                if(d > 1f) continue;
                float chance = density / 3f * (edgeFade ? 1f - d * d : 1f);
                if(!Mathf.chance(chance)) continue;
                int x = tx(cx) + dx, y = tx(cy) + dy;
                Sym.each(x, y, (mx, my) -> {
                    if(!Paint.inBounds(mx, my)) return;
                    Tile t = editor.tile(mx, my);
                    if(keepFloor && startFloor != null && t.floor() != startFloor) return;
                    if(skipWalls && t.block() != Blocks.air && !b.isFloor()) return;
                    if(skipWalls && t.block().solid && b.isOverlay() && !b.asFloor().wallOre) return;
                    Paint.place(mx, my, b);
                });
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
        Overlay.blockInfo(t);
        Overlay.slider(t, "@wme.radius", 1, 40, 1, () -> radius, f -> radius = f);
        Overlay.slider(t, "@wme.density", 0.01f, 1f, 0.01f, () -> density, f -> density = f);
        t.check("@wme.scatter.edgefade", edgeFade, b -> edgeFade = b).left().pad(4).row();
        t.check("@wme.scatter.samefloor", keepFloor, b -> keepFloor = b).left().pad(4).row();
        t.check("@wme.scatter.skipwalls", skipWalls, b -> skipWalls = b).left().pad(4).row();
    }
}
