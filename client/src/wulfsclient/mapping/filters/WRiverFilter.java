package wulfsclient.mapping.filters;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.graphics.*;
import mindustry.maps.filters.*;
import mindustry.world.*;
import wulfsclient.mapping.util.*;

/** A meandering river between two points, with deep middle, shallow edges, banks, fords and a riverbed floor. */
public class WRiverFilter extends WFilter{
    public float x1 = 0f, y1 = 0.5f, x2 = 1f, y2 = 0.5f, mid = 0.5f;
    public float width = 9f, shallowEdge = 2f, bank = 2f, meander = 14f, wavelength = 60f, wander = 10f, fords = 2f;
    public Block deep = Blocks.deepwater, shallow = Blocks.water, bankFloor = Blocks.sand, bed = Blocks.air, ford = Blocks.sandWater;

    @Override
    public FilterOption[] options(){
        return withSeed(
            Opt.slider("w-startx", () -> x1, f -> x1 = f, 0f, 1f),
            Opt.slider("w-starty", () -> y1, f -> y1 = f, 0f, 1f),
            Opt.slider("w-endx", () -> x2, f -> x2 = f, 0f, 1f),
            Opt.slider("w-endy", () -> y2, f -> y2 = f, 0f, 1f),
            Opt.slider("w-bend", () -> mid, f -> mid = f, 0f, 1f),
            Opt.slider("w-width", () -> width, f -> width = f, 1f, 40f),
            Opt.slider("w-shallowedge", () -> shallowEdge, f -> shallowEdge = f, 0f, 10f),
            Opt.slider("w-bankwidth", () -> bank, f -> bank = f, 0f, 10f),
            Opt.slider("w-meander", () -> meander, f -> meander = f, 0f, 60f),
            Opt.slider("w-wavelength", () -> wavelength, f -> wavelength = f, 10f, 200f),
            Opt.slider("w-wander", () -> wander, f -> wander = f, 0f, 60f),
            Opt.slider("w-fords", () -> fords, f -> fords = f, 0f, 8f, 1f),
            Opt.block("w-deep", () -> deep, b -> deep = b, Opt.floorsOpt),
            Opt.block("w-shallow", () -> shallow, b -> shallow = b, Opt.floorsOpt),
            Opt.block("w-bank", () -> bankFloor, b -> bankFloor = b, Opt.floorsOpt),
            Opt.block("w-bed", () -> bed, b -> bed = b, Opt.floorsOpt),
            Opt.block("w-ford", () -> ford, b -> ford = b, Opt.floorsOpt)
        );
    }

    @Override
    protected boolean global(){
        return true;
    }

    Seq<Vec2> control(){
        Seq<Vec2> c = new Seq<>();
        float ax = x1 * (W - 1), ay = y1 * (H - 1), bx = x2 * (W - 1), by = y2 * (H - 1);
        c.add(new Vec2(ax, ay));
        // the "bend" slider pushes the middle of the river sideways
        Vec2 m = new Vec2((ax + bx) / 2f, (ay + by) / 2f);
        Vec2 n = new Vec2(by - ay, -(bx - ax)).nor();
        float push = (mid - 0.5f) * Math.min(W, H);
        c.add(m.add(n.scl(push)));
        c.add(new Vec2(bx, by));
        return c;
    }

    @Override
    protected void prepare(GenerateInput in){
        Src src = new Src(in);
        Seq<Vec2> line = Curve.meander(control(), meander, wavelength, wander, seed);
        float hw = width / 2f;
        float reach = hw * 1.3f + bank + 2;
        int[] near = new int[W * H];
        float[] d = Curve.distance(line, W, H, reach, near);

        // ford positions spread along the river
        int nf = (int)fords;
        float[] fordAt = new float[nf];
        for(int k = 0; k < nf; k++){
            fordAt[k] = (k + 1f) / (nf + 1f) + (Mathf.randomSeed(seed + k, -0.5f, 0.5f) / (nf + 1f)) * 0.6f;
        }
        float fordLen = Math.max(width * 0.8f, 3f) * 2f; // in samples (0.5 tiles each)

        for(int i = 0; i < W * H; i++){
            if(near[i] < 0) continue;
            if(src.block[i].synthetic()) continue;
            int x = i % W, y = i / W;
            float s = near[i] / (float)Math.max(line.size - 1, 1);
            float local = hw * (0.8f + 0.4f * snoise(21, near[i] * 0.5f, 3, 50f, 2, 0.5f));
            float dd = d[i] + (snoise(22, x, y, 6f, 2, 0.5f) - 0.5f) * 1.2f;
            boolean isFord = false;
            for(float f : fordAt) if(Math.abs(near[i] - f * line.size) < fordLen / 2f) isFord = true;

            if(dd < local){
                if(isFord && ford != Blocks.air){
                    setFloor(x, y, ford);
                    setBlock(x, y, Blocks.air);
                    if(((mindustry.world.blocks.environment.Floor)ford).isLiquid && bed != Blocks.air) setOverlay(x, y, bed);
                    else setOverlay(x, y, Blocks.air);
                }else if(dd < local - shallowEdge && deep != Blocks.air){
                    water(x, y, deep, bed);
                }else if(shallow != Blocks.air){
                    water(x, y, shallow, bed);
                }
            }else if(dd < local + bank && bankFloor != Blocks.air){
                if(!src.liquid(i)){
                    setFloor(x, y, bankFloor);
                    if(src.solid(i) && dd < local + bank * 0.5f) setBlock(x, y, Blocks.air);
                }
            }
        }
    }

    @Override
    public void draw(Image image){
        if(W == 0) return;
        Rect r = Tmp.r1;
        MirrorFilter.getDrawRect(image, r);
        Draw.color(Pal.accent);
        Lines.stroke(2f);
        float ax = r.x + x1 * r.width, ay = r.y + y1 * r.height, bx = r.x + x2 * r.width, by = r.y + y2 * r.height;
        Lines.circle(ax, ay, 8f);
        Lines.circle(bx, by, 8f);
        Draw.color(Color.white);
        Fill.circle(ax, ay, 3f);
        Draw.color(Pal.remove);
        Fill.circle(bx, by, 3f);
        Draw.reset();
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.liquid;
    }
}
