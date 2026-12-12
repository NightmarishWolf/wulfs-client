package wulfsclient.mapping;

import arc.util.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import java.lang.reflect.*;

import static mindustry.Vars.*;

/** Tile edits that go through the vanilla editor's undo, the same way its own pencil does. */
public class Paint{
    static final byte opBlock = 1, opTeam = 3, opOverlay = 4, opData = 5, opDataExtra = 6;
    static Method updateStatic, recache;

    public static boolean inBounds(int x, int y){
        return x >= 0 && y >= 0 && x < editor.width() && y < editor.height();
    }

    /** Places a block like the vanilla pencil would: floors, ores, walls and buildings all work. */
    public static void place(int x, int y, Block b){
        if(!inBounds(x, y)) return;
        Tile tile = editor.tile(x, y);
        if(b.isMultiblock()){
            placeMulti(x, y, b, editor.drawTeam, editor.rotation);
            return;
        }
        if(b.isFloor() && b != Blocks.air){
            if(b instanceof OverlayFloor){
                tile.setFloor(b.asFloor());
            }else if(!(b.asFloor().wallOre && !tile.block().solid)){
                tile.setFloor(b.asFloor());
                if(!(tile.overlay() instanceof OverlayFloor) && !b.asFloor().supportsOverlay){
                    tile.setOverlay(Blocks.air);
                }
            }
        }else if(!(tile.block().isMultiblock() && !b.isMultiblock())){
            setBlock(tile, b, editor.drawTeam, editor.rotation);
        }
    }

    public static void setBlock(Tile tile, Block b, Team team, int rot){
        if(tile.block().isMultiblock() && tile.build != null && tile.build.tile != tile && !b.isMultiblock()){
            // a part of a bigger block: remove the whole thing
            tile.build.tile.setBlock(Blocks.air);
        }
        if(tile.block() == Blocks.cliff && b != Blocks.cliff) setData(tile, (byte)0);
        tile.setBlock(b, team, rot);
        if(b.synthetic()) editor.addTileOp(TileOp.get(tile.x, tile.y, opTeam, (byte)team.id));
    }

    public static boolean placeMulti(int x, int y, Block b, Team team, int rot){
        int off = -(b.size - 1) / 2;
        for(int dx = 0; dx < b.size; dx++){
            for(int dy = 0; dy < b.size; dy++){
                int wx = x + off + dx, wy = y + off + dy;
                if(!inBounds(wx, wy)) return false;
                Tile o = editor.tile(wx, wy);
                if(o.block().isMultiblock() || (o.block() != Blocks.air && o.block().synthetic())) return false;
            }
        }
        editor.tile(x, y).setBlock(b, team, rot);
        editor.addTileOp(TileOp.get(x, y, opTeam, (byte)team.id));
        return true;
    }

    public static void setData(Tile tile, byte data){
        if(tile.data == data) return;
        editor.addTileOp(TileOp.get(tile.x, tile.y, opData, TileOpData.get(tile.data, tile.floorData, tile.overlayData)));
        tile.data = data;
        updateStatic(tile.x, tile.y);
    }

    public static void setFloor(Tile tile, Floor f){
        if(f == null) return;
        tile.setFloor(f);
    }

    public static void updateStatic(int x, int y){
        try{
            if(updateStatic == null){
                updateStatic = editor.renderer.getClass().getDeclaredMethod("updateStatic", int.class, int.class);
                updateStatic.setAccessible(true);
            }
            updateStatic.invoke(editor.renderer, x, y);
        }catch(Throwable e){
            Log.err(e);
        }
    }

    public static void recache(){
        try{
            if(recache == null){
                recache = editor.renderer.getClass().getDeclaredMethod("recache");
                recache.setAccessible(true);
            }
            recache.invoke(editor.renderer);
        }catch(Throwable e){
            Log.err(e);
        }
    }

    /** Ends the current edit as one undo step with a name in the history. */
    public static void commit(String label){
        History.label(label);
        editor.flushOp();
        ui.editor.resetSaved();
    }

    public static boolean isOre(Block o){
        return o instanceof OreBlock || (o instanceof OverlayFloor of && (of.itemDrop != null || of.wallOre));
    }
}
