package wulfsclient.mapping;

import arc.*;
import arc.graphics.*;
import arc.math.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import static mindustry.Vars.*;

/** Find & replace any floor, ore, wall or building, on the whole map or in the selection. */
public class ReplaceDialog{
    static Block from = Blocks.stone, to = Blocks.basalt;
    static float chance = 1f;
    static boolean inSelection = true;

    public static void show(){
        BaseDialog d = new BaseDialog("@wme.replace");
        d.addCloseButton();
        d.cont.table(t -> {
            t.defaults().pad(6);
            t.add("@wme.replace.from").right();
            picker(t, () -> from, b -> from = b, false);
            t.row();
            t.add("@wme.replace.to").right();
            picker(t, () -> to, b -> to = b, true);
            t.row();
            t.button(Icon.refresh, Styles.cleari, () -> {
                Block f = from;
                from = to == Blocks.air ? from : to;
                to = f;
            }).size(46f).colspan(2).tooltip("@wme.replace.swap").row();
            Slider s = new Slider(0.01f, 1f, 0.01f, false);
            s.setValue(chance);
            s.moved(v -> chance = v);
            t.add("@wme.chance").right();
            t.table(r -> {
                r.add(s).width(200f);
                r.label(() -> (int)(chance * 100) + "%").padLeft(8).width(50f);
            });
            t.row();
            t.check("@wme.replace.selection", inSelection, b -> inSelection = b).colspan(2).disabled(b -> !Sel.any()).row();
            t.label(() -> Core.bundle.format("wme.replace.count", count())).color(Color.lightGray).colspan(2).row();
        });
        d.buttons.button("@wme.replace.go", Icon.ok, () -> {
            int n = run();
            ui.showInfoFade(Core.bundle.format("wme.replace.done", n));
            d.hide();
        }).size(210f, 64f);
        d.show();
    }

    static void picker(Table t, arc.func.Prov<Block> get, arc.func.Cons<Block> set, boolean allowNone){
        t.button(b -> {
            b.left();
            b.image().size(40f).update(i -> i.setDrawable(get.get() == Blocks.air ? Icon.none : new arc.scene.style.TextureRegionDrawable(get.get().uiIcon)));
            b.label(() -> get.get() == Blocks.air ? Core.bundle.get("wme.replace.nothing") : get.get().localizedName).padLeft(8).width(200f).wrap();
        }, Styles.flatBordert, () -> {
            BaseDialog pick = new BaseDialog("@wme.replace.pick");
            pick.addCloseButton();
            pick.cont.pane(p -> {
                int i = 0;
                if(allowNone){
                    p.button(Icon.none, Styles.cleari, () -> { set.get(Blocks.air); pick.hide(); }).size(54f).tooltip("@wme.replace.nothing");
                    i++;
                }
                for(Block b : content.blocks()){
                    if(b == Blocks.air || !b.inEditor || !Core.atlas.isFound(b.uiIcon) || b.isHidden() && !b.isFloor() && !b.isStatic()) continue;
                    if(b instanceof mindustry.world.blocks.ConstructBlock) continue;
                    p.button(new arc.scene.style.TextureRegionDrawable(b.uiIcon), Styles.cleari, 40f, () -> { set.get(b); pick.hide(); }).size(54f).tooltip(b.localizedName);
                    if(++i % 12 == 0) p.row();
                }
            }).grow();
            pick.show();
        }).width(270f).height(56f);
    }

    static boolean matches(Tile t){
        if(from.isOverlay()) return t.overlay() == from;
        if(from.isFloor()) return t.floor() == from;
        return t.block() == from && (t.build == null || t.build.tile == t);
    }

    static boolean inScope(int x, int y){
        return !(inSelection && Sel.any()) || Sel.has(x, y);
    }

    static int count(){
        int n = 0;
        if(editor.width() == 0) return 0;
        for(Tile t : world.tiles) if(inScope(t.x, t.y) && matches(t)) n++;
        return n;
    }

    static int run(){
        int n = 0;
        for(Tile t : world.tiles){
            if(!inScope(t.x, t.y) || !matches(t) || !Mathf.chance(chance)) continue;
            n++;
            if(to == Blocks.air){
                if(from.isOverlay()) t.setOverlay(Blocks.air);
                else if(!from.isFloor()) Paint.setBlock(t, Blocks.air, t.team(), 0);
            }else if(to.isOverlay()){
                if(from.isOverlay()) t.setOverlay(to);
                else t.setOverlay(to);
            }else if(to.isFloor()){
                t.setFloor((Floor)to);
                if(from.isOverlay()) t.setOverlay(Blocks.air);
                else if(!from.isFloor()) Paint.setBlock(t, Blocks.air, t.team(), 0);
            }else{
                if(from.isOverlay()) t.setOverlay(Blocks.air);
                if(to.isMultiblock()) Paint.placeMulti(t.x, t.y, to, t.team() == mindustry.game.Team.derelict ? editor.drawTeam : t.team(), 0);
                else Paint.setBlock(t, to, t.build != null ? t.team() : editor.drawTeam, t.build != null ? t.build.rotation : 0);
            }
        }
        Paint.commit(Core.bundle.get("wme.replace") + ": " + from.localizedName + " → " + (to == Blocks.air ? Core.bundle.get("wme.replace.nothing") : to.localizedName) + (inSelection && Sel.any() ? " (" + Core.bundle.get("wme.selection") + ")" : ""));
        return n;
    }
}
