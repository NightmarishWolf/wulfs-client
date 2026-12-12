package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.struct.*;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.Turret.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** Enemy turret and unit ranges, marking the ones that can hit you; your own menders and overdrives. */
public class RangeOverlay extends WcModule{
    public static boolean shown;
    static final Seq<Building> builds = new Seq<>();
    static final Color danger = Color.valueOf("e55454"), safe = Color.valueOf("c0612a");

    public RangeOverlay(){ super("ranges"); }

    @Override
    public void load(){
        shown = Core.settings.getBool("wc-ranges-shown", false);
        WulfsClient.action("ranges", Icon.turret, WcKeys.ranges, RangeOverlay::toggle);
        Events.run(Trigger.draw, () -> {
            if(enabled() && shown && state.isGame()) draw();
        });
    }

    public static void toggle(){
        shown = !shown;
        Core.settings.put("wc-ranges-shown", shown);
        WulfsClient.say(WulfsClient.bundle("ranges") + ": " + (shown ? "[wcaccent]on" : "[lightgray]off"));
    }

    void draw(){
        Unit me = player.unit();
        boolean meAir = me != null && !me.dead() && me.isFlying();
        float cx = Core.camera.position.x, cy = Core.camera.position.y, w = Core.camera.width, h = Core.camera.height;
        float pad = 60f * tilesize;

        Draw.z(Layer.overlayUI - 1f);

        for(Teams.TeamData data : state.teams.present){
            boolean enemy = data.team != player.team();
            if(data.buildingTree == null) continue;
            builds.clear();
            data.buildingTree.intersect(cx - w / 2f - pad, cy - h / 2f - pad, w + pad * 2f, h + pad * 2f, builds);

            for(Building b : builds){
                if(enemy && b instanceof TurretBuild t && b.block instanceof Turret turret){
                    float r = t.range();
                    boolean canHit = me != null && !me.dead() && (meAir ? turret.targetAir : turret.targetGround);
                    boolean inRange = canHit && me.within(b, r + me.hitSize / 2f);
                    Color c = canHit ? danger : safe;
                    ring(b.x, b.y, r, c, inRange ? 0.16f : canHit ? 0.06f : 0.02f, inRange ? 2f : 1f);
                }else if(!enemy && Core.settings.getBool("wc-ranges-own", true)){
                    if(b.block instanceof MendProjector m) ring(b.x, b.y, m.range, mossLight, 0.03f, 1f);
                    else if(b.block instanceof OverdriveProjector o) ring(b.x, b.y, o.range, Pal.accent, 0.03f, 1f);
                }
            }
        }

        if(Core.settings.getBool("wc-ranges-units", true)){
            Groups.unit.intersect(cx - w / 2f - pad, cy - h / 2f - pad, w + pad * 2f, h + pad * 2f, u -> {
                if(u.team == player.team() || !u.hasWeapons()) return;
                boolean canHit = me != null && !me.dead() && (me.isFlying() ? u.type.targetAir : u.type.targetGround);
                if(!canHit && !Core.settings.getBool("wc-ranges-harmless", false)) return;
                Lines.stroke(1f, canHit ? danger : safe);
                Draw.alpha(me != null && me.within(u, u.range() + me.hitSize / 2f) ? 0.9f : 0.35f);
                Lines.circle(u.x, u.y, u.range());
                Draw.reset();
            });
        }
        Draw.reset();
    }

    static void ring(float x, float y, float r, Color c, float fillAlpha, float stroke){
        if(fillAlpha > 0f){
            Draw.color(c, fillAlpha);
            Fill.circle(x, y, r);
        }
        Lines.stroke(stroke, c);
        Draw.alpha(0.75f);
        Lines.dashCircle(x, y, r);
        Draw.reset();
    }
}
