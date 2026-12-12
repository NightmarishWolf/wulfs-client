package wulfsclient.mapping;

import arc.*;
import arc.struct.*;
import arc.util.*;
import mindustry.editor.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

import static mindustry.Vars.*;

/** Replaces the editor's 30-step undo with a longer, named history you can jump around in. */
public class History extends OperationStack{
    public static int maxSize = 200;
    public static History instance;
    /** While set, the editor can't wipe the history (Generate does that on apply). */
    public static boolean hold;
    static String nextLabel;

    final Seq<DrawOperation> ops = new Seq<>();
    final Seq<String> labels = new Seq<>();
    final LongSeq times = new LongSeq();
    /** Number of steps currently applied. */
    int pos = 0;

    public static void install(){
        instance = new History();
        Reflect.set(MapEditor.class, editor, "stack", instance);
    }

    public static void label(String l){
        nextLabel = l;
    }

    static String currentToolName(){
        if(Hooks.active != null) return Hooks.active.name();
        try{
            EditorTool t = Hooks.view().getTool();
            String key = "wme.vanilla." + t.name();
            return Core.bundle.has(key) ? Core.bundle.get(key) : Strings.capitalize(t.name());
        }catch(Throwable e){
            return "Edit";
        }
    }

    @Override
    public void clear(){
        if(hold) return;
        ops.clear();
        labels.clear();
        times.clear();
        pos = 0;
    }

    @Override
    public void add(DrawOperation op){
        ops.truncate(pos);
        labels.truncate(pos);
        times.size = Math.min(times.size, pos);
        ops.add(op);
        labels.add((nextLabel != null ? nextLabel : currentToolName()) + (Sym.on() && nextLabel == null ? " (" + Sym.label() + ")" : "") + "  ·  " + op.size() + " " + Core.bundle.get("wme.changes"));
        times.add(Time.millis());
        nextLabel = null;
        pos = ops.size;
        while(ops.size > maxSize){
            ops.remove(0);
            labels.remove(0);
            times.removeIndex(0);
            pos--;
        }
    }

    @Override
    public boolean canUndo(){
        return pos > 0;
    }

    @Override
    public boolean canRedo(){
        return pos < ops.size;
    }

    @Override
    public void undo(){
        if(!canUndo()) return;
        ops.get(pos - 1).undo();
        pos--;
    }

    @Override
    public void redo(){
        if(!canRedo()) return;
        ops.get(pos).redo();
        pos++;
    }

    /** Moves so that exactly n steps are applied. */
    public void jump(int n){
        editor.flushOp();
        while(pos > n && canUndo()) undo();
        while(pos < n && canRedo()) redo();
    }

    public static void show(){
        BaseDialog d = new BaseDialog("@wme.history");
        d.addCloseButton();
        Runnable[] rebuild = {null};
        rebuild[0] = () -> {
            d.cont.clear();
            History h = instance;
            d.cont.add(Core.bundle.format("wme.history.info", maxSize)).color(arc.graphics.Color.lightGray).wrap().width(500f).padBottom(8).row();
            d.cont.pane(p -> {
                p.defaults().growX().height(54f).pad(2);
                p.button(b -> {
                    b.left();
                    b.add("@wme.history.start").left().color(h.pos == 0 ? mindustry.graphics.Pal.accent : arc.graphics.Color.white);
                }, Styles.flatBordert, () -> {
                    h.jump(0);
                    rebuild[0].run();
                }).width(500f).row();
                for(int i = 0; i < h.ops.size; i++){
                    int n = i + 1;
                    boolean applied = n <= h.pos, current = n == h.pos;
                    String time = Strings.formatMillis(Time.timeSinceMillis(h.times.get(i)));
                    p.button(b -> {
                        b.left().margin(8);
                        b.add(n + ".  " + h.labels.get(n - 1)).left().growX().wrap()
                            .color(current ? mindustry.graphics.Pal.accent : applied ? arc.graphics.Color.white : arc.graphics.Color.gray);
                        b.add(time + " " + Core.bundle.get("wme.ago")).color(arc.graphics.Color.gray).right().padLeft(10);
                    }, Styles.flatBordert, () -> {
                        h.jump(n);
                        rebuild[0].run();
                    }).width(500f).row();
                }
            }).maxHeight(Core.graphics.getHeight() * 0.7f / Scl.scl(1f)).with(pane -> Core.app.post(() -> pane.setScrollPercentY(1f)));
        };
        d.shown(rebuild[0]);
        d.show();
    }

    static class Scl{
        static float scl(float f){
            return arc.scene.ui.layout.Scl.scl(f);
        }
    }
}
