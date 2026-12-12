package wulfsclient.sprites;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.struct.*;
import arc.util.*;

/** Sprites are plain PNG files in <data folder>/sprite-editor/. */
public class SpriteLibrary{
    static final ObjectMap<String, Pixmap> cache = new ObjectMap<>();
    static final ObjectMap<String, Texture> thumbs = new ObjectMap<>();

    public static Fi dir(){
        Fi f = Core.settings.getDataDirectory().child("sprite-editor");
        f.mkdirs();
        return f;
    }

    public static Seq<String> list(){
        Seq<String> out = new Seq<>();
        for(Fi f : dir().list()){
            if(!f.isDirectory() && f.extEquals("png")) out.add(f.nameWithoutExtension());
        }
        out.sort();
        return out;
    }

    public static boolean exists(String name){
        return cache.containsKey(name) || dir().child(name + ".png").exists();
    }

    public static @Nullable Pixmap get(String name){
        if(name == null || name.isEmpty()) return null;
        Pixmap p = cache.get(name);
        if(p != null && !p.isDisposed()) return p;
        Fi f = dir().child(name + ".png");
        if(!f.exists()) return null;
        try{
            p = new Pixmap(f);
            cache.put(name, p);
            return p;
        }catch(Throwable e){
            Log.err("Could not read sprite " + f, e);
            return null;
        }
    }

    /** Sets the live pixmap for a sprite (does not write to disk) and refreshes everything showing it. */
    public static void update(String name, Pixmap pix){
        cache.put(name, pix);
        Texture t = thumbs.remove(name);
        if(t != null) t.dispose();
        Slots.spriteChanged(name);
    }

    public static void save(String name, Pixmap pix){
        update(name, pix);
        try{
            PixmapIO.writePng(dir().child(name + ".png"), pix);
        }catch(Throwable e){
            Log.err("Could not save sprite " + name, e);
        }
    }

    public static void delete(String name){
        cache.remove(name);
        Texture t = thumbs.remove(name);
        if(t != null) t.dispose();
        dir().child(name + ".png").delete();
        SpriteDoc.layerDir(name).deleteDirectory();
        Slots.spriteDeleted(name);
    }

    public static void rename(String from, String to){
        Pixmap p = get(from);
        if(p == null) return;
        dir().child(from + ".png").moveTo(dir().child(to + ".png"));
        if(SpriteDoc.layerDir(from).exists()) SpriteDoc.layerDir(from).moveTo(SpriteDoc.layerDir(to));
        cache.remove(from);
        cache.put(to, p);
        Texture t = thumbs.remove(from);
        if(t != null) t.dispose();
        Slots.spriteRenamed(from, to);
    }

    public static @Nullable Texture thumb(String name){
        Texture t = thumbs.get(name);
        if(t != null) return t;
        Pixmap p = get(name);
        if(p == null) return null;
        t = SpriteUtil.texture(p);
        thumbs.put(name, t);
        return t;
    }

    public static String sanitize(String name){
        String s = Strings.sanitizeFilename(name.trim()).replace(' ', '-');
        return s.isEmpty() ? "sprite" : s;
    }

    public static String unique(String base){
        base = sanitize(base);
        if(!exists(base)) return base;
        for(int i = 2; ; i++){
            if(!exists(base + "-" + i)) return base + "-" + i;
        }
    }
}
