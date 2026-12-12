package wulfsclient.mapping;

import arc.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.world.*;
import wulfsclient.mapping.tools.*;

import static mindustry.Vars.*;

/** Selection actions (copy, cut, transform...). All are one undo step each. */
public class Actions{
    public static Clip clipboard;

    static boolean need(){
        if(!Sel.any()){
            ui.showInfoFade("@wme.selection.needed");
            return false;
        }
        return true;
    }

    public static void copy(){
        if(!need()) return;
        clipboard = Clip.fromSelection();
        ui.showInfoFade(Core.bundle.format("wme.copied", clipboard.w, clipboard.h));
    }

    public static void cut(){
        if(!need()) return;
        clipboard = Clip.fromSelection();
        clearBlocks();
        Paint.commit(Core.bundle.get("wme.cut"));
    }

    public static void pasteTool(){
        if(clipboard == null){
            ui.showInfoFade("@wme.stamp.empty");
            return;
        }
        Hooks.select(Hooks.tool(StampTool.class));
    }

    static void clearBlocks(){
        Sel.each((x, y) -> {
            Tile t = editor.tile(x, y);
            if(t.block() != Blocks.air) Paint.setBlock(t, Blocks.air, t.team(), 0);
            if(Paint.isOre(t.overlay())) t.setOverlay(Blocks.air);
        });
    }

    public static void delete(){
        if(!need()) return;
        clearBlocks();
        Paint.commit(Core.bundle.get("wme.delete"));
    }

    public static void clearOres(){
        if(!need()) return;
        Sel.each((x, y) -> {
            Tile t = editor.tile(x, y);
            if(Paint.isOre(t.overlay())) t.setOverlay(Blocks.air);
        });
        Paint.commit(Core.bundle.get("wme.clearores"));
    }

    public static void fillSelection(){
        if(!need()) return;
        Block b = editor.drawBlock;
        Sel.each((x, y) -> {
            if(b.isMultiblock()){
                if(x % b.size == 0 && y % b.size == 0) Paint.place(x, y, b);
            }else{
                Paint.place(x, y, b);
            }
        });
        Paint.commit(Core.bundle.get("wme.fillsel") + " (" + b.localizedName + ")");
    }

    /** 0 flip x, 1 flip y, 2 rotate 90 clockwise. Works in place on the selection. */
    public static void transform(int kind){
        if(!need()) return;
        Clip c = Clip.fromSelection();
        int cx = Sel.minX + c.w / 2, cy = Sel.minY + c.h / 2;
        Clip t = kind == 0 ? c.flipX() : kind == 1 ? c.flipY() : c.rotate();
        clearBlocks();
        t.paste(cx, cy, true, true, true);
        // the selection follows the new shape
        Sel.clear();
        int ox = cx - t.w / 2, oy = cy - t.h / 2;
        for(int y = 0; y < t.h; y++) for(int x = 0; x < t.w; x++){
            if(t.has[x + y * t.w] && Paint.inBounds(ox + x, oy + y)) Sel.mask[(ox + x) + (oy + y) * Sel.w] = true;
        }
        Sel.recount();
        Paint.commit(Core.bundle.get(kind == 0 ? "wme.flipx" : kind == 1 ? "wme.flipy" : "wme.rotate"));
    }

    public static void move(){
        if(!need()) return;
        cut();
        Sel.clear();
        pasteTool();
    }

    public static void saveStamp(){
        if(!need()) return;
        Clip c = Clip.fromSelection();
        ui.showTextInput("@wme.savestamp", "@name", 40, "stamp-" + (Clip.dir().list().length + 1), name -> {
            try{
                c.write(Clip.dir().child(name.replaceAll("[^\\w\\- ]", "_") + ".wstamp"));
                ui.showInfoFade(Core.bundle.format("wme.stamp.saved", name));
            }catch(Throwable e){
                ui.showException(e);
            }
        });
    }
}
