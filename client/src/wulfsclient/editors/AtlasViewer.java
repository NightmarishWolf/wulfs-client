package wulfsclient.editors;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g2d.TextureAtlas.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;

import java.util.*;

import static wulfsclient.ui.WcPalette.*;

/** Every sprite the game has loaded, searchable, with size, page and a copy-name button. Handy for "why is my sprite missing". */
public class AtlasViewer extends BaseDialog{
    static final int maxShown = 240;
    String search = "";
    String mod = "";
    Table grid, info;
    @Nullable AtlasRegion selected;

    public AtlasViewer(){
        super(WulfsClient.bundle("action.atlas"));
        addCloseButton();

        Seq<AtlasRegion> regions = Core.atlas.getRegions().copy();
        regions.sort(Structs.comparing(r -> r.name));
        ObjectSet<Texture> pages = new ObjectSet<>();
        for(AtlasRegion r : regions) pages.add(r.texture);
        int pageCount = pages.size;

        cont.table(top -> {
            top.left();
            top.image(Icon.zoom).padRight(6f);
            TextField f = top.field("", v -> { search = v.toLowerCase(Locale.ROOT); rebuild(regions); }).width(320f).get();
            f.setMessageText(WulfsClient.bundle("atlas.search"));
            top.button(b -> b.label(() -> mod.isEmpty() ? WulfsClient.bundle("inspect.allmods") : mod).growX(), flatText, () -> {
                OrderedSet<String> prefixes = new OrderedSet<>();
                prefixes.add("");
                mindustry.Vars.mods.eachEnabled(m -> prefixes.add(m.name));
                Seq<String> all = prefixes.toSeq();
                mod = all.get((all.indexOf(mod) + 1) % all.size);
                rebuild(regions);
            }).width(220f).height(42f).padLeft(8f);
            top.add("[lightgray]" + Core.bundle.format("wc.atlas.count", regions.size, pageCount)).padLeft(12f);
            Core.app.post(() -> Core.scene.setKeyboardFocus(f));
        }).growX().row();

        cont.table(main -> {
            main.pane(Styles.smallPane, g -> grid = g).grow();
            main.table(panelSolid, i -> info = i).width(320f).growY().padLeft(8f).margin(8f);
        }).grow();

        rebuild(regions);
        showInfo();
    }

    void rebuild(Seq<AtlasRegion> regions){
        grid.clear();
        grid.top().left();
        int shown = 0, matched = 0;
        float cell = 64f;
        int cols = Math.max(4, (int)((Core.graphics.getWidth() / Scl.scl() - 420f) / (cell + 4f)));
        for(AtlasRegion r : regions){
            if(!search.isEmpty() && !r.name.toLowerCase(Locale.ROOT).contains(search)) continue;
            if(!mod.isEmpty() && !r.name.startsWith(mod + "-")) continue;
            matched++;
            if(shown >= maxShown) continue;
            grid.button(new TextureRegionDrawable(r), Styles.clearNonei, () -> { selected = r; showInfo(); })
                .size(cell).pad(2f).with(b -> b.getImageCell().size(Math.min(cell - 8f, Math.max(r.width, r.height) * 1.5f)))
                .tooltip(r.name);
            if(++shown % cols == 0) grid.row();
        }
        grid.row();
        if(matched > shown) grid.add("[lightgray]" + Core.bundle.format("wc.atlas.more", matched - shown)).colspan(cols).padTop(8f);
        if(matched == 0) grid.add("[lightgray]" + WulfsClient.bundle("inspect.empty")).pad(10f);
    }

    void showInfo(){
        info.clear();
        info.top().left().defaults().left();
        if(selected == null){
            info.add("[lightgray]" + WulfsClient.bundle("atlas.pick")).wrap().width(300f);
            return;
        }
        AtlasRegion r = selected;
        float scale = Math.min(280f / Math.max(r.width, r.height), 8f);
        info.image(r).size(r.width * scale, r.height * scale).center().padBottom(10f).row();
        info.add("[wcaccent]" + r.name).wrap().width(300f).row();
        info.add("[lightgray]" + r.width + " x " + r.height + " px").row();
        info.add("[lightgray]" + Core.bundle.format("wc.atlas.at", r.getX(), r.getY(), r.texture.width, r.texture.height)).wrap().width(300f).row();
        if(r.splits != null) info.add("[lightgray]" + WulfsClient.bundle("atlas.ninepatch")).row();
        info.button(WulfsClient.bundle("atlas.copy"), Icon.copy, flatText, () -> {
            Core.app.setClipboardText(r.name);
            WulfsClient.say(WulfsClient.bundle("atlas.copied") + " " + r.name);
        }).growX().height(44f).padTop(10f);
    }
}
