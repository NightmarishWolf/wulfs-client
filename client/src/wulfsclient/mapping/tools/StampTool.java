package wulfsclient.mapping.tools;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import wulfsclient.mapping.*;

/** Pastes the clipboard or a saved stamp. Drag to position, let go to place. */
public class StampTool extends WTool{
    public static boolean floors = true, ores = true, blocks = true, randomRot = false, randomFlip = false;
    float hx = -1, hy = -1;
    boolean pressing;
    Texture ghost;
    Clip ghostOf;

    public StampTool(){
        super("stamp", Icon.paste);
    }

    @Override
    public void down(float x, float y){
        pressing = true;
        hx = x;
        hy = y;
    }

    @Override
    public void drag(float x, float y){
        hx = x;
        hy = y;
    }

    @Override
    public void hover(float x, float y){
        hx = x;
        hy = y;
    }

    @Override
    public void up(float x, float y){
        if(!pressing) return;
        pressing = false;
        Clip c = Actions.clipboard;
        if(c == null) return;
        int cx = tx(x), cy = tx(y);
        for(int k = 0; k < Sym.count(); k++){
            Sym.apply(k, cx, cy, arc.util.Tmp.p2);
            Clip use = c;
            // mirrored copies are mirrored too, so symmetric maps stay symmetric
            if(Sym.mode == 1 && k == 1) use = c.flipX();
            if(Sym.mode == 2 && k == 1) use = c.flipY();
            if(Sym.mode == 3){ if(k == 1) use = c.flipX(); else if(k == 2) use = c.flipY(); else if(k == 3) use = c.flipX().flipY(); }
            if(Sym.mode == 4 && k == 1) use = c.flipX().flipY();
            use.paste(arc.util.Tmp.p2.x, arc.util.Tmp.p2.y, floors, ores, blocks);
        }
        Paint.commit(name());
        if(randomRot){
            int r = Mathf.random(3);
            for(int i = 0; i < r; i++) Actions.clipboard = Actions.clipboard.rotate();
        }
        if(randomFlip && Mathf.chance(0.5)) Actions.clipboard = Actions.clipboard.flipX();
    }

    @Override
    public void deactivated(){
        if(ghost != null){
            ghost.dispose();
            ghost = null;
            ghostOf = null;
        }
    }

    @Override
    public void draw(Overlay o){
        Clip c = Actions.clipboard;
        if(c == null || hx < 0) return;
        if(ghostOf != c){
            if(ghost != null) ghost.dispose();
            Pixmap p = c.pixmap(0.7f);
            ghost = new Texture(p);
            p.dispose();
            ghostOf = c;
        }
        int ox = tx(hx) - c.w / 2, oy = tx(hy) - c.h / 2;
        Draw.color();
        Draw.rect(Draw.wrap(ghost), o.sx(ox + c.w / 2f), o.sy(oy + c.h / 2f), c.w * o.ts(), c.h * o.ts());
        Draw.color(Pal.accent);
        Lines.stroke(2f);
        o.tileRect(ox, oy, c.w, c.h);
        Draw.reset();
    }

    @Override
    public void options(Table t){
        t.label(() -> Actions.clipboard == null ? arc.Core.bundle.get("wme.stamp.empty") : arc.Core.bundle.format("wme.stamp.size", Actions.clipboard.w, Actions.clipboard.h))
            .color(Color.lightGray).left().wrap().growX().row();
        t.table(b -> {
            Overlay.action(b, "@wme.rotate", Icon.rotate, () -> { if(Actions.clipboard != null) Actions.clipboard = Actions.clipboard.rotate(); });
            Overlay.action(b, "@wme.flipx", Icon.flipX, () -> { if(Actions.clipboard != null) Actions.clipboard = Actions.clipboard.flipX(); });
            b.row();
            Overlay.action(b, "@wme.flipy", Icon.flipY, () -> { if(Actions.clipboard != null) Actions.clipboard = Actions.clipboard.flipY(); });
            Overlay.action(b, "@wme.stamps", Icon.box, Stamps::show);
        }).growX().row();
        t.check("@wme.stamp.floors", floors, v -> floors = v).left().pad(4).row();
        t.check("@wme.stamp.ores", ores, v -> ores = v).left().pad(4).row();
        t.check("@wme.stamp.blocks", blocks, v -> blocks = v).left().pad(4).row();
        t.check("@wme.stamp.randomrot", randomRot, v -> randomRot = v).left().pad(4).row();
        t.check("@wme.stamp.randomflip", randomFlip, v -> randomFlip = v).left().pad(4).row();
    }
}
