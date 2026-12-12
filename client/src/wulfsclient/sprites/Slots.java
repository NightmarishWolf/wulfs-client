package wulfsclient.sprites;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

/**
 * A "slot" is one placeable test block / floor / wall / overlay / prop that ships with a placeholder sprite.
 * The placeholder's pixels live in the game's real texture atlas, so writing new pixels over them makes every
 * copy of that block (in game, in the map editor, in the build menu) show the user's sprite instantly,
 * including floor edges, shadows and the static floor cache.
 */
public class Slots{
    public enum Kind{
        block("Blocks"), floor("Floors"), wall("Walls"), overlay("Overlays"), prop("Props");

        public final String title;
        Kind(String title){ this.title = title; }
    }

    public static class Slot{
        public final Block block;
        public final Kind kind;
        public final String id, label;
        /** Size of one variant in sprite pixels. */
        public int w, h;
        public TextureRegion[] regions;
        public @Nullable TextureRegion edge;
        Pixmap[] original;
        Pixmap originalEdge;

        Slot(Block block, Kind kind, String id, String label){
            this.block = block;
            this.kind = kind;
            this.id = id;
            this.label = label;
        }

        public int variants(){
            return regions == null ? 1 : regions.length;
        }

        public String assigned(){
            return Core.settings.getString("wse-slot-" + id, "");
        }

        public boolean isEnvironment(){
            return kind != Kind.block;
        }
    }

    public static final Seq<Slot> all = new Seq<>();
    static boolean ready;
    static @Nullable Pixmap stencil;

    public static Slot register(Block block, Kind kind, String id, String label){
        Slot s = new Slot(block, kind, id, label);
        all.add(s);
        return s;
    }

    /** Content name prefix of the Wülfs Proving Grounds mod, which holds the test blocks and tiles. */
    public static final String provingPrefix = "wulfs-proving-grounds-";

    /** Finds the test content from the Wülfs Proving Grounds mod, if it's enabled. */
    public static void scan(){
        all.clear();
        for(Block b : Vars.content.blocks()){
            if(!b.name.startsWith(provingPrefix + "test-")) continue;
            String id = b.name.substring((provingPrefix + "test-").length());
            Kind kind = b instanceof OverlayFloor ? Kind.overlay : b instanceof Floor ? Kind.floor : b instanceof StaticWall ? Kind.wall : b instanceof Prop ? Kind.prop : Kind.block;
            register(b, kind, id, b.localizedName);
        }
    }

    public static boolean available(){
        return !all.isEmpty();
    }

    public static @Nullable Slot of(Block block){
        return all.find(s -> s.block == block);
    }

    public static Seq<Slot> ofKind(Kind kind){
        return all.select(s -> s.kind == kind);
    }

    /** Called once the atlas is final (ClientLoadEvent). Reads back the placeholders so they can be restored. */
    public static void init(){
        scan();
        for(Slot s : all){
            Block b = s.block;
            if(b.variants > 0 && b.variantRegions != null && b.variantRegions.length > 0 && b.variantRegions[0].found()){
                s.regions = b.variantRegions;
            }else{
                s.regions = new TextureRegion[]{b.region};
            }
            s.w = s.regions[0].width;
            s.h = s.regions[0].height;
            s.original = new Pixmap[s.regions.length];
            for(int i = 0; i < s.regions.length; i++){
                s.original[i] = SpriteUtil.readRegion(s.regions[i]);
            }
            if(s.kind == Kind.floor && Core.atlas.has(b.name + "-edge")){
                s.edge = Core.atlas.find(b.name + "-edge");
                s.originalEdge = SpriteUtil.readRegion(s.edge);
            }
            //icons point at the live region so the build menu / editor palette update too
            b.fullIcon = s.regions[0];
            b.uiIcon = s.regions[0];
        }

        if(Core.atlas.has("edge-stencil")){
            stencil = SpriteUtil.readRegion(Core.atlas.find("edge-stencil"));
        }

        ready = true;
        for(Slot s : all){
            if(!s.assigned().isEmpty()) push(s);
        }
    }

    public static void assign(Slot s, String sprite){
        Core.settings.put("wse-slot-" + s.id, sprite == null ? "" : sprite);
        Core.settings.forceSave();
        push(s);
    }

    /** A sprite's pixels changed: refresh every slot showing it. */
    public static void spriteChanged(String name){
        if(!ready) return;
        for(Slot s : all){
            if(s.assigned().equals(name)) push(s);
        }
    }

    public static void spriteRenamed(String from, String to){
        for(Slot s : all){
            if(s.assigned().equals(from)) Core.settings.put("wse-slot-" + s.id, to);
        }
    }

    public static void spriteDeleted(String name){
        for(Slot s : all){
            if(s.assigned().equals(name)) assign(s, "");
        }
    }

    public static void push(Slot s){
        if(!ready || s.regions == null) return;
        String name = s.assigned();
        Pixmap src = name.isEmpty() ? null : SpriteLibrary.get(name);

        Pixmap first = null;
        for(int i = 0; i < s.regions.length; i++){
            Pixmap tile;
            if(src == null){
                tile = s.original[i];
            }else{
                tile = cut(src, s, i);
            }
            if(i == 0) first = tile;
            write(s.regions[i], tile);
            if(src != null && i != 0) tile.dispose();
        }

        if(s.edge != null){
            if(src == null){
                write(s.edge, s.originalEdge);
            }else if(stencil != null){
                Pixmap edge = new Pixmap(stencil.width, stencil.height);
                for(int x = 0; x < edge.width; x++){
                    for(int y = 0; y < edge.height; y++){
                        edge.set(x, y, Color.muli(stencil.get(x, y), first.get(x % first.width, y % first.height)));
                    }
                }
                //the edge region may be smaller/larger than the stencil if the game changes; clip to region
                Pixmap clipped = edge.width == s.edge.width && edge.height == s.edge.height ? edge : edge.crop(0, 0, s.edge.width, s.edge.height);
                write(s.edge, clipped);
                if(clipped != edge) clipped.dispose();
                edge.dispose();
            }
        }
        //minimap / map colour follows the sprite, like a real block
        if(s.isEnvironment()){
            Pixmap col = src == null ? s.original[0] : first;
            if(col != null && !col.isDisposed()) s.block.mapColor.set(average(col));
            if(Vars.state.isGame() && Vars.renderer != null && Vars.renderer.minimap != null) Vars.renderer.minimap.updateAll();
        }
        if(src != null && first != null) first.dispose();
    }

    static Color average(Pixmap p){
        float r = 0, g = 0, b = 0, n = 0;
        Color c = new Color();
        for(int x = 0; x < p.width; x++) for(int y = 0; y < p.height; y++){
            c.set(p.get(x, y));
            if(c.a < 0.5f) continue;
            r += c.r; g += c.g; b += c.b; n++;
        }
        return n == 0 ? new Color(0, 0, 0, 1) : new Color(r / n, g / n, b / n, 1f);
    }

    /**
     * Writes pixels into an atlas region <b>including</b> the 1px duplicated border the packer leaves around every
     * sprite. Without it, linear filtering blends the old placeholder's edge pixels in and every tile gets a seam.
     */
    public static void write(TextureRegion r, Pixmap tile){
        int w = tile.width, h = tile.height;
        Pixmap pad = new Pixmap(w + 2, h + 2);
        pad.draw(tile, 0, 0, w, h, 1, 1, w, h, false, false);
        for(int x = 0; x < w; x++){
            pad.set(x + 1, 0, tile.get(x, 0));
            pad.set(x + 1, h + 1, tile.get(x, h - 1));
        }
        for(int y = 0; y < h; y++){
            pad.set(0, y + 1, tile.get(0, y));
            pad.set(w + 1, y + 1, tile.get(w - 1, y));
        }
        pad.set(0, 0, tile.get(0, 0));
        pad.set(w + 1, 0, tile.get(w - 1, 0));
        pad.set(0, h + 1, tile.get(0, h - 1));
        pad.set(w + 1, h + 1, tile.get(w - 1, h - 1));

        int x0 = r.getX() - 1, y0 = r.getY() - 1;
        int cx = Math.max(0, -x0), cy = Math.max(0, -y0);
        int cw = Math.min(pad.width - cx, r.texture.width - (x0 + cx)), ch = Math.min(pad.height - cy, r.texture.height - (y0 + cy));
        if(cx == 0 && cy == 0 && cw == pad.width && ch == pad.height){
            r.texture.draw(pad, x0, y0);
        }else{
            Pixmap c = pad.crop(cx, cy, cw, ch);
            r.texture.draw(c, x0 + cx, y0 + cy);
            c.dispose();
        }
        pad.dispose();
    }

    /**
     * Cuts variant {@code index} out of a sprite. A sprite that is exactly N slot-widths wide (e.g. 96x32 for a
     * 32x32 floor) is a strip of N variants; otherwise the whole sprite is used for every variant, centred and
     * cropped/padded to the slot size.
     */
    static Pixmap cut(Pixmap src, Slot s, int index){
        Pixmap out = new Pixmap(s.w, s.h);
        int strips = src.height == s.h && src.width % s.w == 0 ? src.width / s.w : 1;
        if(strips > 1){
            int sx = (index % strips) * s.w;
            out.draw(src, sx, 0, s.w, s.h, 0, 0, s.w, s.h, false, false);
        }else{
            int dx = (s.w - src.width) / 2, dy = (s.h - src.height) / 2;
            out.draw(src, 0, 0, src.width, src.height, dx, dy, src.width, src.height, false, false);
        }
        return out;
    }
}
