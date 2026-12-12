package wulfsclient.mapping;

import arc.files.*;
import arc.graphics.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.io.*;
import mindustry.world.*;

import java.io.*;

import static mindustry.Vars.*;

/** A copied piece of map: clipboard contents and stamps. */
public class Clip{
    public int w, h;
    public Block[] floor, overlay, block;
    public byte[] data, team, rot;
    public boolean[] has;

    public Clip(int w, int h){
        this.w = w;
        this.h = h;
        int n = w * h;
        floor = new Block[n];
        overlay = new Block[n];
        block = new Block[n];
        data = new byte[n];
        team = new byte[n];
        rot = new byte[n];
        has = new boolean[n];
    }

    public static Clip fromSelection(){
        if(!Sel.any()) return null;
        Clip c = new Clip(Sel.maxX - Sel.minX + 1, Sel.maxY - Sel.minY + 1);
        Sel.each((x, y) -> {
            Tile t = editor.tile(x, y);
            int i = (x - Sel.minX) + (y - Sel.minY) * c.w;
            c.has[i] = true;
            c.floor[i] = t.floor();
            c.overlay[i] = t.overlay();
            if(t.build != null && t.build.tile != t){
                c.block[i] = null; // part of a bigger block, stored at its centre
            }else{
                c.block[i] = t.block();
                c.data[i] = t.data;
                c.team[i] = (byte)t.getTeamID();
                c.rot[i] = (byte)(t.build == null ? 0 : t.build.rotation);
            }
        });
        // multiblocks whose centre is outside the selection are dropped
        return c;
    }

    int even(int i){
        return block[i] != null && block[i].isMultiblock() && block[i].size % 2 == 0 ? 1 : 0;
    }

    public Clip flipX(){
        Clip o = new Clip(w, h);
        for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){
            int i = x + y * w;
            int nx = w - 1 - x - even(i);
            copyTo(o, i, Math.max(nx, 0), y);
            int j = Math.max(nx, 0) + y * w;
            if(block[i] != null && block[i].rotate) o.rot[j] = (byte)(rot[i] == 0 ? 2 : rot[i] == 2 ? 0 : rot[i]);
            if(block[i] == Blocks.cliff) o.data[j] = mirrorMask(data[i], true);
        }
        return o;
    }

    public Clip flipY(){
        Clip o = new Clip(w, h);
        for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){
            int i = x + y * w;
            int ny = Math.max(h - 1 - y - even(i), 0);
            copyTo(o, i, x, ny);
            int j = x + ny * w;
            if(block[i] != null && block[i].rotate) o.rot[j] = (byte)(rot[i] == 1 ? 3 : rot[i] == 3 ? 1 : rot[i]);
            if(block[i] == Blocks.cliff) o.data[j] = mirrorMask(data[i], false);
        }
        return o;
    }

    /** Rotates 90 degrees clockwise. */
    public Clip rotate(){
        Clip o = new Clip(h, w);
        for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){
            int i = x + y * w;
            int nx = y, ny = Math.max(w - 1 - x - even(i), 0);
            copyTo(o, i, nx, ny);
            int j = nx + ny * o.w;
            if(block[i] != null && block[i].rotate) o.rot[j] = (byte)((rot[i] + 3) % 4);
            if(block[i] == Blocks.cliff) o.data[j] = rotateMask(data[i]);
        }
        return o;
    }

    void copyTo(Clip o, int i, int nx, int ny){
        int j = nx + ny * o.w;
        o.has[j] = has[i];
        o.floor[j] = floor[i];
        o.overlay[j] = overlay[i];
        if(block[i] != null || o.block[j] == null) o.block[j] = block[i];
        o.data[j] = data[i];
        o.team[j] = team[i];
        o.rot[j] = rot[i];
    }

    // Geometry.d8 order: (1,0) (1,1) (0,1) (-1,1) (-1,0) (-1,-1) (0,-1) (1,-1)
    static byte mirrorMask(byte m, boolean xAxis){
        int out = 0;
        for(int k = 0; k < 8; k++){
            if((m & (1 << k)) == 0) continue;
            int nk = xAxis ? (12 - k) % 8 : (8 - k) % 8;
            out |= 1 << nk;
        }
        return (byte)out;
    }

    static byte rotateMask(byte m){
        int out = 0;
        for(int k = 0; k < 8; k++){
            if((m & (1 << k)) != 0) out |= 1 << ((k + 6) % 8); // 90 degrees clockwise
        }
        return (byte)out;
    }

    /** Pastes with the clip's centre on (cx, cy). */
    public void paste(int cx, int cy, boolean floors, boolean ores, boolean blocks){
        int ox = cx - w / 2, oy = cy - h / 2;
        // floors and ores first, then blocks, so multiblocks find clear ground
        for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){
            int i = x + y * w;
            if(!has[i]) continue;
            int wx = ox + x, wy = oy + y;
            if(!Paint.inBounds(wx, wy)) continue;
            Tile t = editor.tile(wx, wy);
            if(floors && floor[i] != null && floor[i].isFloor()) t.setFloor(floor[i].asFloor());
            if(ores && overlay[i] != null) t.setOverlay(overlay[i]);
            if(blocks && block[i] != null && !block[i].isMultiblock()){
                if(t.block().isMultiblock() && t.build != null) t.build.tile.setBlock(Blocks.air);
                Paint.setBlock(t, block[i], Team.get(team[i]), rot[i]);
                if(block[i] == Blocks.cliff) Paint.setData(t, data[i]);
            }
        }
        if(blocks){
            for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){
                int i = x + y * w;
                if(!has[i] || block[i] == null || !block[i].isMultiblock()) continue;
                Paint.placeMulti(ox + x, oy + y, block[i], Team.get(team[i]), rot[i]);
            }
        }
    }

    public Pixmap pixmap(float alpha){
        Pixmap p = new Pixmap(w, h);
        for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){
            int i = x + y * w;
            if(!has[i]) continue;
            int c = MapIO.colorFor(block[i] == null ? Blocks.air : block[i], floor[i] == null ? Blocks.stone : floor[i], overlay[i] == null ? Blocks.air : overlay[i], Team.get(team[i]));
            Color col = new Color(c);
            col.a = alpha;
            p.set(x, h - 1 - y, col.rgba());
        }
        return p;
    }

    // ---- stamp files ----

    public static Fi dir(){
        Fi d = dataDirectory.child("wulfs-mapping").child("stamps");
        d.mkdirs();
        return d;
    }

    public void write(Fi file) throws IOException{
        ObjectIntMap<String> ids = new ObjectIntMap<>();
        Seq<String> names = new Seq<>();
        Block[][] layers = {floor, overlay, block};
        for(Block[] layer : layers) for(Block b : layer){
            String n = b == null ? "" : b.name;
            if(!ids.containsKey(n)){
                ids.put(n, names.size);
                names.add(n);
            }
        }
        try(DataOutputStream out = new DataOutputStream(new BufferedOutputStream(file.write(false)))){
            out.writeInt(1);
            out.writeShort(w);
            out.writeShort(h);
            out.writeInt(names.size);
            for(String n : names) out.writeUTF(n);
            for(int i = 0; i < w * h; i++){
                out.writeBoolean(has[i]);
                if(!has[i]) continue;
                out.writeShort(ids.get(floor[i] == null ? "" : floor[i].name));
                out.writeShort(ids.get(overlay[i] == null ? "" : overlay[i].name));
                out.writeShort(ids.get(block[i] == null ? "" : block[i].name));
                out.writeByte(data[i]);
                out.writeByte(team[i]);
                out.writeByte(rot[i]);
            }
        }
    }

    public static Clip read(Fi file) throws IOException{
        try(DataInputStream in = new DataInputStream(new BufferedInputStream(file.read()))){
            in.readInt();
            int w = in.readShort(), h = in.readShort();
            int count = in.readInt();
            Block[] names = new Block[count];
            for(int i = 0; i < count; i++){
                String n = in.readUTF();
                names[i] = n.isEmpty() ? null : content.block(n);
            }
            Clip c = new Clip(w, h);
            for(int i = 0; i < w * h; i++){
                c.has[i] = in.readBoolean();
                if(!c.has[i]) continue;
                c.floor[i] = names[in.readShort()];
                c.overlay[i] = names[in.readShort()];
                c.block[i] = names[in.readShort()];
                c.data[i] = in.readByte();
                c.team[i] = in.readByte();
                c.rot[i] = in.readByte();
            }
            return c;
        }
    }
}
