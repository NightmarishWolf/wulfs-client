package wulfsclient.editors;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.mod.Mods.*;
import wulfsclient.*;
import wulfsclient.sprites.*;

import static mindustry.Vars.*;

/**
 * Live sprite reload for modders: watches sprite folders and writes changed PNGs straight into the loaded atlas,
 * so a sprite saved in your image editor shows up in game within a couple of seconds, no restart.
 * Watched: the sprites folder of every enabled mod that is a folder (not a jar), plus one extra folder from
 * settings (for example your mod repo's assets/sprites while you play the built jar).
 */
public class LiveReload{
    public static boolean on;
    static final ObjectMap<String, Long> stamps = new ObjectMap<>();
    static float timer;
    static boolean primed;

    public static void load(){
        on = Core.settings.getBool("wc-live-reload", false);
        WulfsClient.action("livereload", Icon.refresh, null, () -> {
            on = !on;
            Core.settings.put("wc-live-reload", on);
            primed = false;
            stamps.clear();
            WulfsClient.say(WulfsClient.bundle("action.livereload") + ": " + (on ? "[wcaccent]on[] [lightgray](" + roots().size + " " + WulfsClient.bundle("reload.folders") + ")" : "[lightgray]off"));
        });
        Events.run(mindustry.game.EventType.Trigger.update, LiveReload::update);
        //also tick in the menu, where Trigger.update doesn't run
        arc.util.Timer.schedule(() -> { if(!state.isGame()) Core.app.post(LiveReload::update); }, 1f, 1f);
    }

    public static Seq<Fi> roots(){
        Seq<Fi> out = new Seq<>();
        for(LoadedMod m : mods.list()){
            if(!m.enabled() || m.file == null || !m.file.isDirectory()) continue;
            if(m.root.child("sprites").exists()) out.add(m.root.child("sprites"));
            if(m.root.child("shaders").exists()) out.add(m.root.child("shaders"));
        }
        String extra = Core.settings.getString("wc-reload-folder", "").trim();
        if(!extra.isEmpty()){
            Fi f = Core.files.absolute(extra);
            if(f.isDirectory()) out.add(f);
        }
        return out;
    }

    static void update(){
        if(!on) return;
        if((timer -= Time.delta) > 0f && state.isGame()) return;
        timer = 90f;
        try{
            Seq<Fi> changed = new Seq<>();
            for(Fi root : roots()) walk(root, changed);
            if(!primed){
                //first pass only records times, so turning it on doesn't reload everything
                primed = true;
                return;
            }
            for(Fi f : changed){
                if(f.extEquals("frag")) ShaderReload.reload(f);
                else reload(f);
            }
        }catch(Throwable t){
            Log.err("[Wülfs Client] live reload", t);
        }
    }

    static void walk(Fi dir, Seq<Fi> changed){
        for(Fi f : dir.list()){
            if(f.isDirectory()){ walk(f, changed); continue; }
            boolean frag = f.extEquals("frag");
            if(!f.extEquals("png") && !frag) continue;
            long t = f.lastModified();
            String key = f.absolutePath();
            long old = stamps.get(key, -1L);
            if(old != t){
                stamps.put(key, t);
                //shaders are matched by their old text, so remember it the first time a file is seen
                if(frag && old == -1L) ShaderReload.remember(f);
                if(old != -1L || primed) changed.add(f);
            }
        }
    }

    /** The atlas name a sprite file ends up with: mods prefix their own name unless it's already there. */
    static @Nullable TextureRegion find(String base){
        if(Core.atlas.has(base)) return Core.atlas.find(base);
        for(LoadedMod m : mods.list()){
            if(m.enabled() && Core.atlas.has(m.name + "-" + base)) return Core.atlas.find(m.name + "-" + base);
        }
        return null;
    }

    static void reload(Fi file){
        String base = file.nameWithoutExtension();
        TextureRegion region = find(base);
        if(region == null){
            WulfsClient.say("[lightgray]" + base + ": " + WulfsClient.bundle("reload.new"));
            return;
        }
        Pixmap pix;
        try{
            pix = new Pixmap(file);
        }catch(Throwable t){
            //still being written by the image editor; try again next pass
            stamps.remove(file.absolutePath());
            return;
        }
        if(pix.width != region.width || pix.height != region.height){
            WulfsClient.say("[scarlet]" + base + "[]: " + Core.bundle.format("wc.reload.size", pix.width, pix.height, region.width, region.height));
            pix.dispose();
            return;
        }
        Slots.write(region, pix);
        pix.dispose();
        if(state.isGame() && renderer != null && renderer.blocks != null) renderer.blocks.floor.reload();
        WulfsClient.say(WulfsClient.bundle("reload.done") + " [wcaccent]" + base);
    }
}
