package wulfsclient.player;

import arc.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.world.blocks.ConstructBlock.*;
import mindustry.world.blocks.defense.MendProjector;
import mindustry.world.blocks.defense.MendProjector.*;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.production.GenericCrafter.*;
import mindustry.world.blocks.units.*;
import mindustry.world.blocks.units.Reconstructor.*;
import mindustry.world.blocks.units.UnitFactory.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;

/** Countdowns over crafters, unit factories, reconstructors and menders, and progress over blocks being built. */
public class BlockTimers extends WcModule{
    public static boolean shown;
    static final Seq<Building> builds = new Seq<>();

    public BlockTimers(){ super("timers"); }

    @Override
    public void load(){
        shown = Core.settings.getBool("wc-timers-shown", false);
        WulfsClient.action("timers", Icon.refresh, WcKeys.timers, BlockTimers::toggle);
        Events.run(Trigger.draw, () -> {
            if(enabled() && shown && state.isGame()) draw();
        });
    }

    public static void toggle(){
        shown = !shown;
        Core.settings.put("wc-timers-shown", shown);
        WulfsClient.say(WulfsClient.bundle("timers") + ": " + (shown ? "[wcaccent]on" : "[lightgray]off"));
    }

    void draw(){
        if(renderer.getDisplayScale() < 1.5f) return; //too far out to read
        var data = player.team().data();
        if(data.buildingTree == null) return;
        builds.clear();
        Core.camera.bounds(Tmp.r1);
        data.buildingTree.intersect(Tmp.r1, builds);

        Draw.z(Layer.overlayUI);
        for(Building b : builds){
            String text = textFor(b);
            if(text != null) label(b, text);
        }
        Draw.reset();
    }

    static @Nullable String textFor(Building b){
        if(b instanceof ConstructBuild c){
            return (int)(c.progress * 100f) + "%";
        }
        if(b instanceof GenericCrafterBuild g && b.block instanceof GenericCrafter gc){
            if(g.efficiency <= 0f) return "[lightgray]" + WulfsClient.bundle("timers.idle");
            return seconds((1f - g.progress) * gc.craftTime / (g.efficiency * g.timeScale()));
        }
        if(b instanceof UnitFactoryBuild u && b.block instanceof UnitFactory uf){
            if(u.currentPlan < 0) return null;
            if(u.efficiency <= 0f) return "[lightgray]" + WulfsClient.bundle("timers.idle");
            return seconds((uf.plans.get(u.currentPlan).time - u.progress) / (u.efficiency * u.timeScale()));
        }
        if(b instanceof ReconstructorBuild r && b.block instanceof Reconstructor rc){
            if(r.payload == null || r.efficiency <= 0f) return null;
            return seconds((rc.constructTime - r.progress) / (r.efficiency * r.timeScale()));
        }
        if(b instanceof MendBuild m && b.block instanceof MendProjector mp){
            if(m.efficiency <= 0f) return null;
            return seconds((mp.reload - m.charge) / Math.max(m.heat, 0.01f));
        }
        return null;
    }

    static String seconds(float ticks){
        float s = Math.max(ticks, 0f) / 60f;
        return s >= 60f ? (int)(s / 60f) + "m" + (int)(s % 60f) + "s" : Strings.fixed(s, 1) + "s";
    }

    static void label(Building b, String text){
        Font font = Fonts.outline;
        boolean ints = font.usesIntegerPositions();
        font.setUseIntegerPositions(false);
        font.getData().setScale(0.25f / Scl.scl(1f));
        font.draw(text, b.x, b.y + b.block.size * tilesize / 2f + 1f, 0, Align.center, false);
        font.getData().setScale(1f);
        font.setUseIntegerPositions(ints);
    }
}
