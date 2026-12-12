package wulfsclient.mapping.tools;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import wulfsclient.mapping.*;

public class SelectTool extends WTool{
    public static int shape = 0, combine = 0, match = 0;
    public static boolean contiguous = true;
    float sx, sy, ex, ey;
    boolean dragging;
    final Seq<Vec2> lasso = new Seq<>();

    public SelectTool(){
        super("select", Icon.resize);
    }

    @Override
    public void down(float x, float y){
        sx = ex = x;
        sy = ey = y;
        dragging = true;
        lasso.clear();
        lasso.add(new Vec2(x, y));
        if(shape == 2){
            Sel.wand(combine, tx(x), tx(y), match, contiguous);
            dragging = false;
        }
    }

    @Override
    public void drag(float x, float y){
        ex = x;
        ey = y;
        if(shape == 1 && lasso.peek().dst(x, y) > 0.7f) lasso.add(new Vec2(x, y));
    }

    @Override
    public void up(float x, float y){
        if(!dragging) return;
        dragging = false;
        ex = x;
        ey = y;
        if(shape == 0){
            if(tx(sx) == tx(ex) && tx(sy) == tx(ey) && combine == 0){
                // a tap without dragging clears the selection
                Sel.clear();
            }else{
                Sel.rect(combine, tx(sx), tx(sy), tx(ex), tx(ey));
            }
        }else if(shape == 1){
            Sel.lasso(combine, lasso);
        }
        lasso.clear();
    }

    @Override
    public void cancel(){
        dragging = false;
        lasso.clear();
    }

    @Override
    public void draw(Overlay o){
        if(!dragging) return;
        Draw.color(Pal.accent);
        Lines.stroke(2f);
        if(shape == 0){
            int x0 = Math.min(tx(sx), tx(ex)), y0 = Math.min(tx(sy), tx(ey)), x1 = Math.max(tx(sx), tx(ex)), y1 = Math.max(tx(sy), tx(ey));
            o.tileRect(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
            o.label((x1 - x0 + 1) + " × " + (y1 - y0 + 1), ex + 1, ey + 1);
        }else if(shape == 1){
            for(int i = 1; i < lasso.size; i++){
                Vec2 a = lasso.get(i - 1), b = lasso.get(i);
                Lines.line(o.sx(a.x), o.sy(a.y), o.sx(b.x), o.sy(b.y));
            }
            if(lasso.size > 1){
                Draw.color(Pal.accent, 0.5f);
                Lines.line(o.sx(lasso.peek().x), o.sy(lasso.peek().y), o.sx(lasso.first().x), o.sy(lasso.first().y));
            }
        }
        Draw.reset();
    }

    @Override
    public void options(Table t){
        Overlay.choice(t, "@wme.select.shape", () -> shape, i -> shape = i, "@wme.select.rect", "@wme.select.lasso", "@wme.select.wand");
        Overlay.choice(t, "@wme.select.combine", () -> combine, i -> combine = i, "@wme.select.replace", "@wme.select.add", "@wme.select.subtract");
        if(shape == 2){
            Overlay.choice(t, "@wme.select.match", () -> match, i -> match = i, "@wme.match.floor", "@wme.match.block", "@wme.match.ore", "@wme.match.all");
            t.check("@wme.select.contiguous", contiguous, b -> contiguous = b).left().pad(4).row();
        }

        t.add("@wme.selection").color(Pal.accent).left().padTop(6).row();
        t.label(() -> Sel.any() ? Core.bundle.format("wme.selection.size", Sel.maxX - Sel.minX + 1, Sel.maxY - Sel.minY + 1, Sel.count) : Core.bundle.get("wme.selection.none"))
            .color(Color.lightGray).left().wrap().growX().row();

        t.table(b -> {
            Overlay.action(b, "@wme.copy", Icon.copy, Actions::copy);
            Overlay.action(b, "@wme.cut", Icon.cancel, Actions::cut);
            b.row();
            Overlay.action(b, "@wme.paste", Icon.paste, Actions::pasteTool);
            Overlay.action(b, "@wme.delete", Icon.trash, Actions::delete);
            b.row();
            Overlay.action(b, "@wme.fillsel", Icon.fill, Actions::fillSelection);
            Overlay.action(b, "@wme.clearores", Icon.eraser, Actions::clearOres);
            b.row();
            Overlay.action(b, "@wme.flipx", Icon.flipX, () -> Actions.transform(0));
            Overlay.action(b, "@wme.flipy", Icon.flipY, () -> Actions.transform(1));
            b.row();
            Overlay.action(b, "@wme.rotate", Icon.rotate, () -> Actions.transform(2));
            Overlay.action(b, "@wme.move", Icon.move, Actions::move);
            b.row();
            Overlay.action(b, "@wme.savestamp", Icon.save, Actions::saveStamp);
            Overlay.action(b, "@wme.replace", Icon.refresh, ReplaceDialog::show);
            b.row();
            Overlay.action(b, "@wme.selectall", Icon.resize, Sel::all);
            Overlay.action(b, "@wme.invert", Icon.refresh, Sel::invert);
            b.row();
            Overlay.action(b, "@wme.deselect", Icon.none, Sel::clear);
        }).growX().row();
    }
}
