package wulfsclient.mapping;

import arc.*;
import arc.files.*;
import arc.func.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.editor.*;
import mindustry.gen.*;
import mindustry.io.*;
import mindustry.maps.filters.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.mapping.filters.*;

import static mindustry.Vars.*;

/** Saved lists of Generate filters. A few come built in. */
public class Presets{

    static Fi dir(){
        Fi d = dataDirectory.child("wulfs-mapping").child("presets");
        d.mkdirs();
        return d;
    }

    static OrderedMap<String, Prov<Seq<GenerateFilter>>> builtIn(){
        OrderedMap<String, Prov<Seq<GenerateFilter>>> m = new OrderedMap<>();
        m.put(Core.bundle.get("wme.preset.wetland"), () -> {
            var outline = new WOutlineFilter();
            outline.wall = Blocks.dirtWall;
            outline.land = 0.65f;
            var cells = new WCellsFilter();
            cells.size = 30;
            cells.edge = 0;
            cells.cellFloor = Blocks.grass;
            cells.cellFloor2 = Blocks.mud;
            cells.cellChance = 0.6f;
            var lakes = new WLakesFilter();
            lakes.count = 14;
            lakes.minR = 4;
            lakes.maxR = 14;
            lakes.shoreFloor = Blocks.mud;
            lakes.deep = Blocks.water;
            lakes.shallow = Blocks.darksandTaintedWater;
            lakes.bed = Blocks.mud;
            var river = new WRiverFilter();
            river.y1 = 0.3f;
            river.y2 = 0.7f;
            river.deep = Blocks.water;
            river.shallow = Blocks.darksandTaintedWater;
            river.bankFloor = Blocks.mud;
            river.bed = Blocks.mud;
            river.ford = Blocks.darksandTaintedWater;
            var smooth = new WSmoothFilter();
            smooth.passes = 2;
            return Seq.with(new WResetFilter(), cells, lakes, river, outline, smooth);
        });
        m.put(Core.bundle.get("wme.preset.ridges"), () -> {
            var base = new WCellsFilter();
            base.size = 40;
            base.edge = 0;
            base.cellFloor = Blocks.stone;
            base.cellFloor2 = Blocks.moss;
            var cliffs = new WCliffsFilter();
            cliffs.threshold = 0.6f;
            cliffs.top = Blocks.grass;
            cliffs.ramps = 6;
            var ridged = new WRidgedFilter();
            ridged.threshold = 0.82f;
            ridged.wall = Blocks.stoneWall;
            ridged.floor = Blocks.stone;
            var smooth = new WSmoothFilter();
            smooth.floors = false;
            smooth.passes = 2;
            var outline = new WOutlineFilter();
            outline.wall = Blocks.stoneWall;
            var paths = new WPathsFilter();
            paths.floor = Blocks.dirt;
            paths.width = 4;
            return Seq.with(new WResetFilter(), base, ridged, smooth, cliffs, outline, paths);
        });
        m.put(Core.bundle.get("wme.preset.karst"), () -> {
            var base = new WCellsFilter();
            base.size = 26;
            base.edge = 0;
            base.cellFloor = Blocks.moss;
            base.cellFloor2 = Blocks.stone;
            var holes = new WSinkholesFilter();
            holes.count = 24;
            holes.inside = Blocks.dirt;
            holes.waterChance = 0.3f;
            var river = new WRiverFilter();
            river.x1 = 0.55f; river.y1 = 1f; river.x2 = 0.45f; river.y2 = 0f;
            river.width = 7;
            river.fords = 2;
            river.ford = Blocks.darksand;
            river.bed = Blocks.darksand;
            var outline = new WOutlineFilter();
            outline.wall = Blocks.stoneWall;
            return Seq.with(new WResetFilter(), base, holes, river, outline);
        });
        m.put(Core.bundle.get("wme.preset.ores"), () -> {
            var clear = new WClearOresFilter();
            var copper = new WVeinsFilter();
            copper.ore = Blocks.oreCopper;
            copper.density = 5;
            var lead = new WVeinsFilter();
            lead.ore = Blocks.oreLead;
            lead.density = 4;
            var coal = new WVeinsFilter();
            coal.ore = Blocks.oreCoal;
            coal.density = 2;
            coal.clusters = 0.7f;
            var ti = new WVeinsFilter();
            ti.ore = Blocks.oreTitanium;
            ti.density = 2;
            ti.length = 18;
            return Seq.with(clear, copper, lead, coal, ti);
        });
        return m;
    }

    /** Terrain recipes: filter stacks that rebuild the look of the Nyfalis forest maps on any map size. */
    public static OrderedMap<String, Prov<Seq<GenerateFilter>>> recipes(){
        OrderedMap<String, Prov<Seq<GenerateFilter>>> m = new OrderedMap<>();
        m.put(Core.bundle.get("wc.recipe.serpent"), () -> {
            var base = cells(Blocks.grass, nyf("moss", Blocks.dirt), 28);
            var river = new WRiverFilter();
            river.x1 = 0f; river.y1 = 0.45f; river.x2 = 1f; river.y2 = 0.55f;
            river.width = 8; river.meander = 42; river.wavelength = 95; river.wander = 14; river.fords = 3;
            river.deep = Blocks.deepwater; river.shallow = Blocks.water; river.bankFloor = Blocks.mud; river.bed = Blocks.mud; river.ford = Blocks.darksandWater;
            var oxbows = new WLakesFilter();
            oxbows.count = 4; oxbows.minR = 5; oxbows.maxR = 9; oxbows.wobble = 0.55f; oxbows.deepChance = 0f;
            oxbows.shallow = Blocks.darksandTaintedWater; oxbows.shoreFloor = Blocks.mud; oxbows.bed = Blocks.mud;
            return Seq.with(new WResetFilter(), base, river, oxbows, outline(Blocks.dirtWall), smooth());
        });
        m.put(Core.bundle.get("wc.recipe.glacier"), () -> {
            var base = cells(Blocks.grass, nyf("moss", Blocks.dirt), 32);
            var kettles = new WLakesFilter();
            kettles.count = 38; kettles.minR = 3; kettles.maxR = 8; kettles.spacing = 5; kettles.wobble = 0.15f;
            kettles.deep = Blocks.deepwater; kettles.shallow = Blocks.water; kettles.shoreFloor = Blocks.mud; kettles.bed = Blocks.mud;
            var eskers = new WCliffsFilter();
            eskers.scl = 45; eskers.threshold = 0.74f; eskers.ramps = 5; eskers.top = nyf("moss", Blocks.dirt);
            var boulders = new WRidgedFilter();
            boulders.scl = 18; boulders.threshold = 0.9f; boulders.wall = Blocks.boulder; boulders.floor = nyf("mossy-stone", Blocks.stone);
            return Seq.with(new WResetFilter(), base, kettles, eskers, boulders, outline(nyf("mossy-stone-wall", Blocks.stoneWall)), smooth());
        });
        m.put(Core.bundle.get("wc.recipe.rustbridge"), () -> {
            var base = cells(nyf("moss", Blocks.dirt), nyf("mossy-stone", Blocks.stone), 26);
            var holes = new WSinkholesFilter();
            holes.count = 28; holes.waterChance = 0.3f; holes.inside = Blocks.dirt; holes.water = Blocks.deepwater;
            var r1 = new WRiverFilter();
            r1.x1 = 0.38f; r1.y1 = 1f; r1.x2 = 0.34f; r1.y2 = 0f;
            r1.width = 9; r1.fords = 2; r1.deep = Blocks.deepwater; r1.ford = Blocks.metalFloorDamaged; r1.bed = Blocks.darksand;
            var r2 = new WRiverFilter();
            r2.x1 = 0.7f; r2.y1 = 1f; r2.x2 = 0.74f; r2.y2 = 0f;
            r2.width = 9; r2.fords = 2; r2.deep = Blocks.deepwater; r2.ford = Blocks.metalFloorDamaged; r2.bed = Blocks.darksand;
            return Seq.with(new WResetFilter(), base, holes, r1, r2, outline(nyf("mossy-stone-wall", Blocks.stoneWall)));
        });
        m.put(Core.bundle.get("wc.recipe.mossback"), () -> {
            var base = cells(Blocks.grass, nyf("moss", Blocks.dirt), 36);
            var cliffs = new WCliffsFilter();
            cliffs.threshold = 0.58f; cliffs.ramps = 6; cliffs.top = nyf("moss", Blocks.dirt);
            var spines = new WRidgedFilter();
            spines.threshold = 0.84f; spines.wall = nyf("mossy-stone-wall", Blocks.stoneWall); spines.floor = nyf("mossy-stone", Blocks.stone);
            var paths = new WPathsFilter();
            paths.floor = Blocks.dirt; paths.betweenCores = true;
            return Seq.with(new WResetFilter(), base, cliffs, spines, paths, outline(nyf("mossy-stone-wall", Blocks.stoneWall)), smooth());
        });
        m.put(Core.bundle.get("wc.recipe.mossfall"), () -> {
            var base = cells(Blocks.grass, nyf("moss", Blocks.dirt), 30);
            var mountains = new WRidgedFilter();
            mountains.scl = 40; mountains.threshold = 0.72f; mountains.wall = nyf("mossy-stone-wall", Blocks.stoneWall); mountains.floor = nyf("mossy-stone", Blocks.stone);
            var river = new WRiverFilter();
            river.x1 = 0f; river.y1 = 0.5f; river.x2 = 0.72f; river.y2 = 0.5f;
            river.width = 6; river.meander = 20; river.wavelength = 45; river.wander = 30; river.fords = 3;
            river.bankFloor = Blocks.sand; river.bed = Blocks.mud; river.ford = Blocks.sandWater;
            var lake = new WLakesFilter();
            lake.count = 1; lake.minR = 28; lake.maxR = 38; lake.bed = Blocks.mud;
            return Seq.with(new WResetFilter(), base, mountains, river, lake, outline(nyf("mossy-stone-wall", Blocks.stoneWall)), smooth());
        });
        m.put(Core.bundle.get("wc.recipe.muddy"), () -> {
            var base = cells(Blocks.mud, Blocks.grass, 24);
            var lakes = new WLakesFilter();
            lakes.count = 10; lakes.minR = 8; lakes.maxR = 20; lakes.deepChance = 0.4f;
            lakes.shallow = Blocks.darksandTaintedWater; lakes.shoreFloor = Blocks.mud; lakes.bed = Blocks.mud;
            return Seq.with(new WResetFilter(), base, lakes, outline(Blocks.dirtWall), smooth());
        });
        return m;
    }

    /** A Nyfalis block when Nyfalis is enabled, otherwise the vanilla stand-in. */
    static mindustry.world.Block nyf(String name, mindustry.world.Block fallback){
        var b = content.block("olupis-" + name);
        return b != null ? b : fallback;
    }

    static WCellsFilter cells(mindustry.world.Block a, mindustry.world.Block b, float size){
        var c = new WCellsFilter();
        c.size = size; c.edge = 0; c.cellFloor = a; c.cellFloor2 = b; c.cellChance = 0.55f;
        return c;
    }

    static WOutlineFilter outline(mindustry.world.Block wall){
        var o = new WOutlineFilter();
        o.wall = wall;
        return o;
    }

    static WSmoothFilter smooth(){
        var s = new WSmoothFilter();
        s.passes = 2;
        return s;
    }

    public static void show(MapGenerateDialog gen){
        BaseDialog d = new BaseDialog("@wme.presets");
        d.addCloseButton();
        Runnable[] rebuild = {null};
        rebuild[0] = () -> {
            d.cont.clear();
            d.cont.pane(p -> {
                p.defaults().width(560f).pad(3);
                p.add("@wme.presets.builtin").color(mindustry.graphics.Pal.accent).left().row();
                for(var e : builtIn()){
                    //map entries are reused by the iterator, so copy the value before capturing it
                    var make = e.value;
                    row(p, e.key, null, make::get, gen, d, rebuild[0]);
                }
                p.add("@wc.recipes").color(mindustry.graphics.Pal.accent).left().padTop(10).row();
                p.add("@wc.recipes.note").color(arc.graphics.Color.lightGray).wrap().left().row();
                for(var e : recipes()){
                    //map entries are reused by the iterator, so copy the value before capturing it
                    var make = e.value;
                    row(p, e.key, null, make::get, gen, d, rebuild[0]);
                }
                p.add("@wme.presets.saved").color(mindustry.graphics.Pal.accent).left().padTop(10).row();
                Fi[] files = dir().seq().select(f -> f.extEquals("json")).toArray(Fi.class);
                if(files.length == 0) p.add("@wme.presets.none").color(arc.graphics.Color.lightGray).left().row();
                for(Fi f : files){
                    row(p, f.nameWithoutExtension(), f, () -> read(f.readString()), gen, d, rebuild[0]);
                }
            }).grow();
        };
        d.buttons.button("@wme.presets.save", Icon.save, () -> ui.showTextInput("@wme.presets.save", "@name", 40, "", name -> {
            if(name.trim().isEmpty()) return;
            dir().child(name.replaceAll("[^\\w\\- ]", "_") + ".json").writeString(JsonIO.write(GenHooks.filters(gen)));
            rebuild[0].run();
        })).size(210f, 64f);
        d.shown(rebuild[0]);
        d.show();
    }

    @SuppressWarnings("unchecked")
    static Seq<GenerateFilter> read(String json){
        return JsonIO.read(Seq.class, json);
    }

    static void row(arc.scene.ui.layout.Table p, String name, Fi file, Prov<Seq<GenerateFilter>> get, MapGenerateDialog gen, BaseDialog d, Runnable rebuild){
        p.table(mindustry.gen.Tex.pane, t -> {
            t.margin(6);
            t.add(name).left().growX().wrap();
            t.defaults().height(44f).pad(2);
            t.button("@wme.presets.replace", Styles.flatBordert, () -> {
                apply(gen, get, true);
                d.hide();
            }).width(110f);
            t.button("@wme.presets.append", Styles.flatBordert, () -> {
                apply(gen, get, false);
                d.hide();
            }).width(110f);
            if(file != null){
                t.button(Icon.trash, Styles.cleari, () -> ui.showConfirm("@confirm", Core.bundle.format("wme.presets.delete", name), () -> {
                    file.delete();
                    rebuild.run();
                })).size(44f);
            }
        }).row();
    }

    static void apply(MapGenerateDialog gen, Prov<Seq<GenerateFilter>> get, boolean replace){
        try{
            Seq<GenerateFilter> list = get.get();
            for(GenerateFilter f : list) if(!(f instanceof WFilter w && w.lockSeed)) f.randomize();
            Seq<GenerateFilter> filters = GenHooks.filters(gen);
            if(replace) filters.clear();
            filters.addAll(list);
            Reflect.invoke(gen, "rebuildFilters");
            Reflect.invoke(gen, "update");
        }catch(Throwable e){
            ui.showException(e);
        }
    }
}
