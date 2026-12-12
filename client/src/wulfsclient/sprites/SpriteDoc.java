package wulfsclient.sprites;

import arc.files.*;
import arc.graphics.*;
import arc.struct.*;
import arc.util.*;

/** An editable sprite: layers, a selection mask and an optional floating (lifted) selection. */
public class SpriteDoc{
    public static class Layer{
        public String name;
        public Pixmap pix;
        public boolean visible = true;
        public float opacity = 1f;

        public Layer(String name, Pixmap pix){
            this.name = name;
            this.pix = pix;
        }

        Layer copy(){
            Layer l = new Layer(name, SpriteUtil.copy(pix));
            l.visible = visible;
            l.opacity = opacity;
            return l;
        }
    }

    /** Snapshot for undo. */
    public static class State{
        int w, h, active;
        Seq<Layer> layers = new Seq<>();
        boolean[] sel;
        Pixmap floating;
        boolean[] floatMask;
        int floatX, floatY, floatW, floatH;

        void dispose(){
            layers.each(l -> l.pix.dispose());
            if(floating != null) floating.dispose();
        }
    }

    public int w, h;
    public final Seq<Layer> layers = new Seq<>();
    public int active;
    /** Selection mask (w*h), null = nothing selected. */
    public @Nullable boolean[] sel;
    /** Lifted pixels being moved; drawn above the active layer. */
    public @Nullable Pixmap floating;
    public @Nullable boolean[] floatMask;
    public int floatX, floatY;

    Pixmap composite;

    public SpriteDoc(Pixmap base){
        w = base.width;
        h = base.height;
        layers.add(new Layer("Layer 1", base));
    }

    public Layer layer(){
        return layers.get(Math.min(active, layers.size - 1));
    }

    public boolean selected(int x, int y){
        return sel == null || (x >= 0 && y >= 0 && x < w && y < h && sel[x + y * w]);
    }

    public boolean hasSelection(){
        return sel != null;
    }

    /** Flattens visible layers (plus the floating selection) into one image. The returned pixmap is reused. */
    public Pixmap flatten(){
        if(composite == null || composite.width != w || composite.height != h){
            if(composite != null) composite.dispose();
            composite = new Pixmap(w, h);
        }
        composite.fill(0);
        Color src = new Color(), dst = new Color();
        for(int li = 0; li < layers.size; li++){
            Layer l = layers.get(li);
            if(!l.visible) continue;
            for(int y = 0; y < h; y++){
                for(int x = 0; x < w; x++){
                    int v = l.pix.get(x, y);
                    if(li == active && floating != null){
                        int fx = x - floatX, fy = y - floatY;
                        if(fx >= 0 && fy >= 0 && fx < floating.width && fy < floating.height && floatMask[fx + fy * floating.width]){
                            int fv = floating.get(fx, fy);
                            if((fv & 0xff) != 0) v = Pixmap.blend(fv, v);
                        }
                    }
                    if((v & 0xff) == 0) continue;
                    if(l.opacity < 0.999f){
                        src.set(v);
                        src.a *= l.opacity;
                        v = src.rgba8888();
                    }
                    int d = composite.get(x, y);
                    composite.set(x, y, (d & 0xff) == 0 ? v : Pixmap.blend(v, d));
                }
            }
        }
        dst.set(0);
        return composite;
    }

    public State snapshot(){
        State s = new State();
        s.w = w; s.h = h; s.active = active;
        layers.each(l -> s.layers.add(l.copy()));
        s.sel = sel == null ? null : sel.clone();
        if(floating != null){
            s.floating = SpriteUtil.copy(floating);
            s.floatMask = floatMask.clone();
            s.floatX = floatX; s.floatY = floatY;
        }
        return s;
    }

    /** Restores a snapshot; the snapshot's pixmaps are taken over (not copied). */
    public void restore(State s){
        layers.each(l -> l.pix.dispose());
        layers.clear();
        layers.addAll(s.layers);
        w = s.w; h = s.h; active = s.active;
        sel = s.sel;
        if(floating != null) floating.dispose();
        floating = s.floating;
        floatMask = s.floatMask;
        floatX = s.floatX; floatY = s.floatY;
        s.layers = new Seq<>();
        s.floating = null;
    }

    // ------------------------------------------------------------ floating selection

    /** Lifts the selected pixels of the active layer (or the whole layer) into a floating image. */
    public void lift(){
        if(floating != null) return;
        Pixmap lp = layer().pix;
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){
            if(sel == null ? (lp.get(x, y) & 0xff) != 0 : sel[x + y * w]){
                x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y);
            }
        }
        if(x1 < 0) return;
        int fw = x1 - x0 + 1, fh = y1 - y0 + 1;
        floating = new Pixmap(fw, fh);
        floatMask = new boolean[fw * fh];
        for(int y = 0; y < fh; y++) for(int x = 0; x < fw; x++){
            int sx = x + x0, sy = y + y0;
            boolean in = sel == null ? (lp.get(sx, sy) & 0xff) != 0 : sel[sx + sy * w];
            if(in){
                floatMask[x + y * fw] = true;
                floating.set(x, y, lp.get(sx, sy));
                lp.set(sx, sy, 0);
            }
        }
        floatX = x0; floatY = y0;
    }

    /** Drops the floating image back onto the active layer; the selection follows it. */
    public void anchor(){
        if(floating == null) return;
        Pixmap lp = layer().pix;
        boolean[] ns = new boolean[w * h];
        for(int y = 0; y < floating.height; y++) for(int x = 0; x < floating.width; x++){
            if(!floatMask[x + y * floating.width]) continue;
            int tx = x + floatX, ty = y + floatY;
            if(tx < 0 || ty < 0 || tx >= w || ty >= h) continue;
            ns[tx + ty * w] = true;
            int v = floating.get(x, y);
            if((v & 0xff) != 0) lp.set(tx, ty, Pixmap.blend(v, lp.get(tx, ty)));
        }
        floating.dispose();
        floating = null;
        floatMask = null;
        sel = ns;
    }

    public void setFloating(Pixmap p, boolean[] mask, int x, int y){
        anchor();
        floating = p;
        floatMask = mask;
        floatX = x;
        floatY = y;
    }

    // ------------------------------------------------------------ persistence

    static Fi layerDir(String name){
        return SpriteLibrary.dir().child(".layers").child(name);
    }

    public static SpriteDoc load(String name, Pixmap flat){
        Fi dir = layerDir(name);
        Fi meta = dir.child("meta.txt");
        if(meta.exists()){
            try{
                String[] lines = meta.readString().split("\n");
                SpriteDoc doc = null;
                int active = 0;
                for(String line : lines){
                    if(line.startsWith("active=")){ active = Strings.parseInt(line.substring(7), 0); continue; }
                    String[] p = line.split("\\|");
                    if(p.length < 4) continue;
                    Fi f = dir.child(p[0] + ".png");
                    if(!f.exists()) continue;
                    Pixmap pix = new Pixmap(f);
                    if(pix.width != flat.width || pix.height != flat.height){ pix.dispose(); doc = null; break; }
                    Layer l = new Layer(p[1], pix);
                    l.visible = !p[2].equals("0");
                    l.opacity = Strings.parseFloat(p[3], 1f);
                    if(doc == null){
                        doc = new SpriteDoc(pix);
                        doc.layers.clear();
                    }
                    doc.layers.add(l);
                }
                if(doc != null && doc.layers.size > 0){
                    doc.active = Math.min(active, doc.layers.size - 1);
                    return doc;
                }
            }catch(Throwable e){
                Log.err("Could not read layers for " + name, e);
            }
        }
        return new SpriteDoc(SpriteUtil.copy(flat));
    }

    public void save(String name){
        Pixmap flat = SpriteUtil.copy(flatten());
        SpriteLibrary.save(name, flat);
        Fi dir = layerDir(name);
        if(layers.size <= 1){
            if(dir.exists()) dir.deleteDirectory();
            return;
        }
        dir.deleteDirectory();
        dir.mkdirs();
        StringBuilder meta = new StringBuilder("active=" + active + "\n");
        for(int i = 0; i < layers.size; i++){
            Layer l = layers.get(i);
            PixmapIO.writePng(dir.child("layer" + i + ".png"), l.pix);
            meta.append("layer").append(i).append("|").append(l.name.replace("|", " ").replace("\n", " ")).append("|").append(l.visible ? 1 : 0).append("|").append(l.opacity).append("\n");
        }
        dir.child("meta.txt").writeString(meta.toString());
    }

    public void dispose(){
        layers.each(l -> l.pix.dispose());
        if(floating != null) floating.dispose();
        if(composite != null) composite.dispose();
    }
}
