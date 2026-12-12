package wulfsclient.mapping.tools;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import wulfsclient.mapping.*;

/** Drag to measure a distance in tiles. */
public class MeasureTool extends WTool{
    float sx = -1, sy, ex, ey;

    public MeasureTool(){
        super("measure", Icon.chartBar);
    }

    @Override
    public void down(float x, float y){
        sx = ex = tx(x) + 0.5f;
        sy = ey = tx(y) + 0.5f;
    }

    @Override
    public void drag(float x, float y){
        ex = tx(x) + 0.5f;
        ey = tx(y) + 0.5f;
    }

    @Override
    public void draw(Overlay o){
        if(sx < 0) return;
        Draw.color(Pal.accent);
        Lines.stroke(2.5f);
        Lines.line(o.sx(sx), o.sy(sy), o.sx(ex), o.sy(ey));
        Fill.circle(o.sx(sx), o.sy(sy), 4f);
        Fill.circle(o.sx(ex), o.sy(ey), 4f);
        Draw.color(Color.white, 0.4f);
        Lines.stroke(1f);
        Lines.line(o.sx(sx), o.sy(sy), o.sx(ex), o.sy(sy));
        Lines.line(o.sx(ex), o.sy(sy), o.sx(ex), o.sy(ey));
        Draw.reset();
        int dx = (int)Math.abs(ex - sx), dy = (int)Math.abs(ey - sy);
        o.label(Strings.autoFixed(Mathf.dst(sx, sy, ex, ey), 1) + " " + arc.Core.bundle.get("wme.tiles") + "  (" + dx + " × " + dy + ")", ex + 1, ey + 1);
    }

    @Override
    public void options(Table t){
        t.add("@wme.measure.help").wrap().color(Color.lightGray).growX().left().row();
    }
}
