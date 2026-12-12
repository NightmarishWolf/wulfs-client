package wulfsclient.editors;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.io.*;
import mindustry.content.TechTree.*;
import mindustry.ctype.*;
import mindustry.gen.*;
import mindustry.mod.Mods.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;

import java.io.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** Checks a content mod's bundles (names, descriptions, translations) and its tech tree (missing, duplicated, unreachable). */
public class ModChecker extends BaseDialog{
    Seq<LoadedMod> choices = new Seq<>();
    int index;
    Table results = new Table();

    public ModChecker(){
        super(WulfsClient.bundle("modcheck.title"));
        addCloseButton();
        shown(this::setup);
    }

    void setup(){
        choices = mods.list().select(m -> m.enabled() && !m.meta.hidden && m.root != null);
        index = Math.max(0, choices.indexOf(m -> m.name.equals("olupis")));
        cont.clear();
        if(choices.isEmpty()){
            cont.add(WulfsClient.bundle("rules.nomods")).color(Color.lightGray);
            return;
        }
        cont.table(top -> {
            top.add(WulfsClient.bundle("rules.mod")).padRight(10f);
            top.button(b -> b.label(() -> choices.get(index).meta.displayName), Styles.flatBordert, () -> {
                index = (index + 1) % choices.size;
                run();
            }).minWidth(260f).height(44f);
            top.button("@wc.modcheck.run", Icon.play, Styles.flatt, this::run).height(44f).padLeft(10f);
        }).left().row();
        cont.pane(results).grow().padTop(8f).row();
        run();
    }

    void run(){
        results.clear();
        results.top().left().defaults().left();
        LoadedMod mod = choices.get(index);
        String prefix = mod.name + "-";
        Seq<UnlockableContent> all = new Seq<>();
        for(var type : content.getContentMap()){
            for(Object o : type){
                if(o instanceof UnlockableContent u && u.name.startsWith(prefix)) all.add(u);
            }
        }

        //bundle checks
        Seq<String> noName = new Seq<>(), noDesc = new Seq<>();
        for(UnlockableContent u : all){
            if(u.isHidden()) continue;
            if(u.localizedName == null || u.localizedName.equals(u.name)) noName.add(u.name);
            else if(!(u instanceof Item) && !(u instanceof Liquid) && !(u instanceof StatusEffect) && !(u instanceof Weather) && (u.description == null || u.description.isEmpty())) noDesc.add(u.name);
        }

        //translations: keys in English missing from each other language, and keys left over that English doesn't have
        Seq<String> translation = new Seq<>(), dupes = new Seq<>();
        Fi bundles = mod.root.child("bundles");
        ObjectMap<String, String> english = new ObjectMap<>();
        if(bundles.exists()){
            Fi en = bundles.child("bundle.properties");
            if(en.exists()){
                english = read(en, dupes);
                for(Fi f : bundles.list()){
                    if(f.name().equals("bundle.properties") || !f.extEquals("properties")) continue;
                    ObjectMap<String, String> other = read(f, null);
                    int missing = 0, extra = 0;
                    for(String k : english.keys()) if(!other.containsKey(k)) missing++;
                    for(String k : other.keys()) if(!english.containsKey(k)) extra++;
                    if(missing > 0 || extra > 0) translation.add(f.nameWithoutExtension().replace("bundle_", "") + ": " + Core.bundle.format("wc.modcheck.lang", missing, extra));
                }
            }
        }

        //tech tree checks
        Seq<String> notInTree = new Seq<>(), twice = new Seq<>(), unreachable = new Seq<>();
        for(UnlockableContent u : all){
            if(u.isHidden() || u instanceof Planet) continue;
            if(u.techNode == null && (u instanceof mindustry.world.Block || u instanceof UnitType || u instanceof Item || u instanceof Liquid || u instanceof SectorPreset)){
                notInTree.add(u.name);
            }
            if(u.techNodes != null && u.techNodes.size > 1) twice.add(u.name + " (" + u.techNodes.size + ")");
            if(u.techNode != null && u.techNode.requirements != null){
                for(ItemStack s : u.techNode.requirements){
                    if(s.item.techNode == null && !s.item.alwaysUnlocked){
                        unreachable.add(Core.bundle.format("wc.modcheck.needs", u.name, s.item.name));
                    }
                }
            }
        }

        results.add(Core.bundle.format("wc.modcheck.summary", all.size, mod.meta.displayName)).color(stoneText).padBottom(6f).row();
        section("modcheck.noname", noName);
        section("modcheck.nodesc", noDesc);
        section("modcheck.dupes", dupes);
        section("modcheck.translations", translation);
        section("modcheck.notintree", notInTree);
        section("modcheck.twice", twice);
        section("modcheck.unreachable", unreachable);
    }

    void section(String key, Seq<String> items){
        results.table(panel, t -> {
            t.margin(8f).left().defaults().left();
            t.add((items.isEmpty() ? "[wcaccent]" + Iconc.ok : "[wcwarn]" + items.size) + "[]  " + WulfsClient.bundle(key)).row();
            if(items.isEmpty()) return;
            Table inner = new Table();
            inner.left().defaults().left();
            int n = 0;
            for(String s : items){
                if(n++ >= 60){ inner.add("[lightgray]... " + (items.size - 60)).row(); break; }
                inner.add("[lightgray]" + s).row();
            }
            t.add(inner).padLeft(14f).row();
            t.button("@wc.modcheck.copy", Icon.copy, Styles.flatt, () -> {
                Core.app.setClipboardText(items.toString("\n"));
                ui.showInfoFade("@copied");
            }).height(36f).padTop(4f);
        }).growX().padBottom(6f).row();
    }

    static ObjectMap<String, String> read(Fi file, @Nullable Seq<String> dupes){
        ObjectMap<String, String> map = new ObjectMap<>();
        try(Reader r = new InputStreamReader(file.read(), "UTF-8")){
            BufferedReader br = new BufferedReader(r);
            String line;
            while((line = br.readLine()) != null){
                line = line.trim();
                if(line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue;
                int eq = line.indexOf('=');
                if(eq <= 0) continue;
                String key = line.substring(0, eq).trim();
                if(dupes != null && map.containsKey(key)) dupes.add(key);
                map.put(key, line.substring(eq + 1).trim());
            }
        }catch(Throwable t){
            Log.err(t);
        }
        return map;
    }
}
