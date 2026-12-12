package wulfsclient.editors;

import arc.*;
import arc.func.*;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.io.*;
import mindustry.maps.*;
import mindustry.maps.filters.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;
import wulfsclient.core.*;
import wulfsclient.mapping.filters.*;
import wulfsclient.shaders.*;
import wulfsclient.sprites.*;

import static mindustry.Vars.*;

/**
 * The three Wülfs editors, built in: Mapping Editor (tools + Generate filters in the vanilla map editor),
 * Shaders & Editor (per-map screen shaders) and the Sprite Editor. If the standalone mod of one of them
 * is enabled too, the built-in copy steps aside so they don't both hook the editor.
 */
public class Editors extends WcModule{
    public static final String mappingMod = "wulfs-mapping-editor", shadersMod = "wulfs-shaders-editor", spritesMod = "wulfs-sprite-editor";
    public static boolean mapping, shaders, sprites;

    @SuppressWarnings("unchecked")
    static final Prov<GenerateFilter>[] filters = new Prov[]{
        WResetFilter::new, WRidgedFilter::new, WCellsFilter::new, WSmoothFilter::new, WOutlineFilter::new, WRiverFilter::new,
        WLakesFilter::new, WCliffsFilter::new, WSinkholesFilter::new, WPathsFilter::new, WVeinsFilter::new,
        WClearOresFilter::new, WMaskStartFilter::new, WMaskEndFilter::new
    };

    public Editors(){ super("editors"); }

    /** Runs when the game starts, before mods and maps load: maps that use the extra filters need them registered. */
    @SuppressWarnings("unchecked")
    public static void early(){
        try{
            Prov<GenerateFilter>[] old = Maps.allFilterTypes;
            Prov<GenerateFilter>[] all = new Prov[old.length + filters.length];
            System.arraycopy(old, 0, all, 0, old.length);
            System.arraycopy(filters, 0, all, old.length, filters.length);
            Maps.allFilterTypes = all;
            for(Prov<GenerateFilter> p : filters){
                GenerateFilter f = p.get();
                JsonIO.classTag(Strings.camelize(f.getClass().getSimpleName().replace("Filter", "")), f.getClass());
            }
        }catch(Throwable t){
            Log.err("[Wülfs Client] map filters", t);
        }
        Events.run(Trigger.draw, () -> {
            if(shaders) ScreenShader.queue();
        });
    }

    static boolean standalone(String name){
        var m = mods.getMod(name);
        return m != null && m.enabled();
    }

    @Override
    public void load(){
        boolean on = enabled();
        mapping = on && !standalone(mappingMod);
        shaders = on && !standalone(shadersMod);
        sprites = on && !standalone(spritesMod);

        //the standalone mapping mod registers the same filters; drop ours so the Generate list has no doubles
        if(!mapping){
            Seq<Prov<GenerateFilter>> keep = new Seq<>();
            for(Prov<GenerateFilter> p : Maps.allFilterTypes) if(!p.get().getClass().getName().startsWith("wulfsclient.")) keep.add(p);
            //noinspection unchecked
            Maps.allFilterTypes = keep.toArray(Prov.class);
        }

        if(mapping){
            try{ wulfsclient.mapping.Hooks.init(); }catch(Throwable t){ Log.err("[Wülfs Client] mapping editor", t); }
        }
        if(shaders){
            try{
                ui.settings.graphics.checkPref(ScreenShader.setting, true);
                ShaderDialog.addToMapInfo(Reflect.<BaseDialog>get(ui.editor, "infoDialog"));
            }catch(Throwable t){ Log.err("[Wülfs Client] shaders editor", t); }
        }
        if(sprites){
            try{ Sprites.load(); }catch(Throwable t){ Log.err("[Wülfs Client] sprite editor", t); }
            WulfsClient.action("sprites", Icon.pencil, null, Sprites::open);
            WulfsClient.action("paint", Icon.terrain, null, Sprites::toggleBrush);
        }
        WulfsClient.action("modcheck", Icon.book, null, () -> new ModChecker().show());
        WulfsClient.action("atlas", Icon.image, null, () -> new AtlasViewer().show());
        WulfsClient.action("rules", Icon.ok, null, () -> new SpriteRules().show());
        LiveReload.load();

        Seq<String> both = new Seq<>();
        if(on && !mapping) both.add("Wülfs Mapping Editor");
        if(on && !shaders) both.add("Wülfs Shaders & Editor");
        if(on && !sprites) both.add("Wülfs Sprite Editor");
        if(both.any() && !Core.settings.getBool("wc-standalone-noted", false)){
            Core.app.post(() -> ui.showInfo(Core.bundle.format("wc.editors.standalone", both.toString(", "))));
            Core.settings.put("wc-standalone-noted", true);
        }
    }
}
