package wulfsclient.mapping;

import arc.*;
import arc.struct.*;
import arc.util.*;
import mindustry.editor.*;
import mindustry.gen.*;
import mindustry.io.*;
import mindustry.maps.filters.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import wulfsclient.mapping.filters.*;

import static mindustry.Vars.*;

/** Generate dialog extras: undo for Generate, presets, seed locks. */
public class GenHooks{
    static short[] sFloor, sBlock, sOverlay;
    static int[] sData, sExtra;
    static int sw, sh;

    public static void install(){
        MapGenerateDialog gen = ui.editor.getGenerateDialog();
        gen.shown(() -> {
            snapshot();
            History.hold = true;
            addBar(gen);
        });
        gen.hidden(() -> {
            History.hold = false;
            Core.app.post(GenHooks::diff);
        });
    }

    static void addBar(MapGenerateDialog gen){
        gen.cont.row();
        gen.cont.table(t -> {
            t.defaults().height(50f).pad(3);
            t.button("@wme.presets", Icon.book, Styles.flatBordert, () -> Presets.show(gen)).width(200f);
            t.button("@wme.lockall", Icon.lock, Styles.flatBordert, () -> setLocks(gen, true)).width(200f);
            t.button("@wme.unlockall", Icon.lockOpen, Styles.flatBordert, () -> setLocks(gen, false)).width(200f);
            t.add("@wme.genundo").color(arc.graphics.Color.lightGray).padLeft(10).wrap().width(260f);
        }).growX().left();
    }

    static void setLocks(MapGenerateDialog gen, boolean lock){
        Seq<GenerateFilter> filters = filters(gen);
        int n = 0;
        for(GenerateFilter f : filters){
            if(f instanceof WFilter w){
                w.lockSeed = lock;
                n++;
            }
        }
        ui.showInfoFade(Core.bundle.format(lock ? "wme.locked" : "wme.unlocked", n));
        Reflect.invoke(gen, "rebuildFilters");
    }

    @SuppressWarnings("unchecked")
    public static Seq<GenerateFilter> filters(MapGenerateDialog gen){
        return Reflect.get(MapGenerateDialog.class, gen, "filters");
    }

    static void snapshot(){
        sw = editor.width();
        sh = editor.height();
        int n = sw * sh;
        sFloor = new short[n];
        sBlock = new short[n];
        sOverlay = new short[n];
        sData = new int[n];
        sExtra = new int[n];
        for(int i = 0; i < n; i++){
            Tile t = world.tiles.geti(i);
            sFloor[i] = t.floorID();
            sBlock[i] = t.blockID();
            sOverlay[i] = t.overlayID();
            sData[i] = TileOpData.get(t.data, t.floorData, t.overlayData);
            sExtra[i] = t.extraData;
        }
    }

    /** Turns what Generate changed into one undo step. */
    static void diff(){
        if(sFloor == null || sw != editor.width() || sh != editor.height()) return;
        DrawOperation op = new DrawOperation();
        int n = sw * sh, changed = 0;
        for(int i = 0; i < n; i++){
            Tile t = world.tiles.geti(i);
            boolean c = false;
            if(t.floorID() != sFloor[i]){ op.addOperation(TileOp.get(t.x, t.y, 0, sFloor[i])); c = true; }
            if(t.overlayID() != sOverlay[i]){ op.addOperation(TileOp.get(t.x, t.y, 4, sOverlay[i])); c = true; }
            if(t.blockID() != sBlock[i]){ op.addOperation(TileOp.get(t.x, t.y, 1, sBlock[i])); c = true; }
            int d = TileOpData.get(t.data, t.floorData, t.overlayData);
            if(d != sData[i]){ op.addOperation(TileOp.get(t.x, t.y, 5, sData[i])); c = true; }
            if(t.extraData != sExtra[i]){ op.addOperation(TileOp.get(t.x, t.y, 6, sExtra[i])); c = true; }
            if(c) changed++;
        }
        sFloor = null;
        sBlock = null;
        sOverlay = null;
        if(op.isEmpty()) return;
        History.label(Core.bundle.get("wme.generate"));
        History.instance.add(op);
        Log.info("[Wülfs Mapping Editor] Generate changed @ tiles; added as one undo step.", changed);
    }
}
