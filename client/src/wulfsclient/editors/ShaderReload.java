package wulfsclient.editors;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.struct.*;
import arc.util.*;
import mindustry.graphics.*;
import mindustry.mod.Mods.*;
import wulfsclient.*;

import java.lang.reflect.*;
import java.nio.*;
import java.util.zip.*;

import static mindustry.Vars.*;

/**
 * Shader hot reload for modders. When a watched .frag file changes, finds the loaded shader that was built
 * from that file's previous text, compiles the new text and relinks it with the shader's existing vertex
 * stage, so the change shows without a restart. If the new code doesn't compile, the old shader keeps running
 * and the error goes to chat.
 */
public class ShaderReload{
    /** File path -> last good text of the file, used to recognise which shader came from it. */
    static final ObjectMap<String, String> snapshots = new ObjectMap<>();

    public static void remember(Fi file){
        try{ snapshots.put(file.absolutePath(), file.readString()); }catch(Throwable ignored){}
    }

    public static void reload(Fi file){
        String key = file.absolutePath();
        String old = snapshots.get(key);
        String now;
        try{ now = file.readString(); }catch(Throwable t){ return; }
        if(old == null || old.equals(now)){
            snapshots.put(key, now);
            return;
        }
        Seq<Shader> found = new Seq<>();
        for(Shader s : allShaders()){
            try{
                String pre = Reflect.invoke(Shader.class, s, "preprocess", new Object[]{old, true}, String.class, boolean.class);
                String src = Reflect.get(Shader.class, s, "fragmentShaderSource");
                if(pre.equals(src)) found.add(s);
            }catch(Throwable ignored){}
        }
        if(found.isEmpty()){
            WulfsClient.say("[lightgray]" + file.name() + ": " + WulfsClient.bundle("shaderreload.notfound"));
            snapshots.put(key, now);
            return;
        }
        int ok = 0;
        for(Shader s : found){
            String err = swap(s, now);
            if(err == null) ok++;
            else{
                WulfsClient.say("[scarlet]" + file.name() + "[]: " + err.trim().split("\n")[0]);
                Log.err("[Wülfs Client] shader reload @\n@", file.name(), err);
                //keep the old text so the next save is matched against the shader that's still running
                return;
            }
        }
        snapshots.put(key, now);
        WulfsClient.say(WulfsClient.bundle("shaderreload.done") + " [wcaccent]" + file.name() + "[] (" + ok + ")");
    }

    /** Compiles new fragment code into the shader in place. Returns an error message, or null when it worked. */
    static String swap(Shader s, String rawFrag){
        String frag;
        try{
            frag = Reflect.invoke(Shader.class, s, "preprocess", new Object[]{rawFrag, true}, String.class, boolean.class);
        }catch(Throwable t){
            return t.getMessage();
        }
        int handle = Gl.createShader(Gl.fragmentShader);
        Gl.shaderSource(handle, frag);
        Gl.compileShader(handle);
        IntBuffer buf = Buffers.newIntBuffer(1);
        Gl.getShaderiv(handle, Gl.compileStatus, buf);
        if(buf.get(0) == 0){
            String log = Gl.getShaderInfoLog(handle);
            Gl.deleteShader(handle);
            return log.isEmpty() ? "compile failed" : log;
        }
        int vert = Reflect.get(Shader.class, s, "vertexShaderHandle");
        int program = Gl.createProgram();
        Gl.attachShader(program, vert);
        Gl.attachShader(program, handle);
        Gl.linkProgram(program);
        buf.clear();
        Gl.getProgramiv(program, Gl.linkStatus, buf);
        if(buf.get(0) == 0){
            String log = Gl.getProgramInfoLog(program);
            Gl.deleteProgram(program);
            Gl.deleteShader(handle);
            return log.isEmpty() ? "link failed" : log;
        }
        int oldProgram = Reflect.get(Shader.class, s, "program"), oldFrag = Reflect.get(Shader.class, s, "fragmentShaderHandle");
        try{
            Reflect.set(Shader.class, s, "program", program);
            Reflect.set(Shader.class, s, "fragmentShaderHandle", handle);
            Field src = Shader.class.getDeclaredField("fragmentShaderSource");
            src.setAccessible(true);
            src.set(s, frag);
            for(String m : new String[]{"uniforms", "uniformTypes", "uniformSizes", "attributes", "attributeTypes", "attributeSizes"}){
                ((ObjectIntMap<?>)Reflect.get(Shader.class, s, m)).clear();
            }
            Reflect.invoke(Shader.class, s, "fetchAttributes", new Object[0]);
            Reflect.invoke(Shader.class, s, "fetchUniforms", new Object[0]);
        }catch(Throwable t){
            return t.toString();
        }
        Gl.detachShader(oldProgram, vert);
        Gl.deleteProgram(oldProgram);
        Gl.deleteShader(oldFrag);
        return null;
    }

    /** Every shader we can reach: the game's, every cache layer's, and static fields of mod classes with "Shader" in the name. */
    static ObjectSet<Shader> allShaders(){
        ObjectSet<Shader> out = new ObjectSet<>();
        collect(Shaders.class, out);
        for(CacheLayer l : CacheLayer.all){
            if(l instanceof CacheLayer.ShaderLayer sl && sl.shader != null) out.add(sl.shader);
        }
        if(renderer != null && renderer.effectBuffer != null){
            //nothing to collect there; buffers aren't shaders
        }
        for(LoadedMod m : mods.list()){
            if(!m.enabled() || m.loader == null || m.file == null) continue;
            for(String name : shaderClasses(m)){
                try{ collect(Class.forName(name, true, m.loader), out); }catch(Throwable ignored){}
            }
        }
        try{ collect(wulfsclient.shaders.ScreenShader.class, out); }catch(Throwable ignored){}
        return out;
    }

    static final ObjectMap<String, Seq<String>> classCache = new ObjectMap<>();

    static Seq<String> shaderClasses(LoadedMod m){
        return classCache.get(m.name, () -> {
            Seq<String> names = new Seq<>();
            try{
                if(m.file.isDirectory()) return names;
                try(ZipFile zip = new ZipFile(m.file.file())){
                    var e = zip.entries();
                    while(e.hasMoreElements()){
                        String n = e.nextElement().getName();
                        if(!n.endsWith(".class")) continue;
                        String simple = n.substring(n.lastIndexOf('/') + 1);
                        if(simple.toLowerCase().contains("shader")) names.add(n.substring(0, n.length() - 6).replace('/', '.'));
                    }
                }
            }catch(Throwable ignored){}
            return names;
        });
    }

    static void collect(Class<?> type, ObjectSet<Shader> out){
        for(Field f : type.getDeclaredFields()){
            if(!Modifier.isStatic(f.getModifiers())) continue;
            try{
                f.setAccessible(true);
                Object v = f.get(null);
                if(v instanceof Shader s) out.add(s);
            }catch(Throwable ignored){}
        }
    }
}
