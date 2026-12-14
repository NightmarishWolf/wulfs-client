package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.core.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.input.*;
import mindustry.world.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** Walks / flies / sails your unit to a spot or a player, around walls and away from enemy turrets that can hit you. */
public class Navigation extends WcModule{
    public static @Nullable Position target;
    public static float reach = 2f;
    public static @Nullable Player following;
    public static @Nullable String label;

    static final Seq<Vec2> path = new Seq<>();
    static int index;
    static float replan;
    static final Vec2 lastPlanTarget = new Vec2(), tmp = new Vec2();
    static boolean unreachable;

    public Navigation(){ super("navigation"); }

    @Override
    public void load(){
        WulfsClient.action("navigate", Icon.distribution, WcKeys.navigate, () -> {
            if(active()){ stop(); return; }
            Vec2 m = wulfsclient.core.WcCursor.world();
            go(new Vec2(m), 1.5f, WulfsClient.bundle("nav.cursor"));
        });
        WulfsClient.lateUpdate.add(Navigation::update);
        Events.on(WorldLoadEvent.class, e -> stop());
        Events.run(Trigger.draw, () -> {
            if(!active() || path.isEmpty() || !state.isGame()) return;
            Draw.z(Layer.overlayUI - 2f);
            Lines.stroke(1.5f, mossLight);
            Draw.alpha(0.7f);
            Unit u = player.unit();
            float px = u == null ? path.get(index).x : u.x, py = u == null ? path.get(index).y : u.y;
            for(int i = index; i < path.size; i++){
                Vec2 p = path.get(i);
                Lines.line(px, py, p.x, p.y);
                px = p.x; py = p.y;
            }
            Draw.color(unreachable ? rust : mossLight);
            Lines.poly(target.getX(), target.getY(), 4, 4f, Time.time * 2f);
            Draw.reset();
        });
    }

    public static boolean active(){
        return target != null;
    }

    public static void go(Position where, float reachTiles, String name){
        target = where;
        reach = reachTiles;
        following = null;
        label = name;
        replan = 0f;
        path.clear();
    }

    public static void follow(Player p){
        go(p, Core.settings.getInt("wc-follow-distance", 4), p.coloredName());
        following = p;
    }

    public static void stop(){
        target = null;
        following = null;
        path.clear();
    }

    static void update(){
        if(target == null || !state.isGame()) return;
        Unit unit = player.unit();
        if(unit == null || unit.dead() || player.dead()) return;
        if(following != null && (!Groups.player.contains(p -> p == following) || following.dead())){ stop(); return; }

        //you take over with the movement keys
        if(!Core.scene.hasField() && (Math.abs(Core.input.axis(Binding.moveX)) > 0 || Math.abs(Core.input.axis(Binding.moveY)) > 0)){
            stop();
            return;
        }

        float tx = target.getX(), ty = target.getY();
        if(unit.within(tx, ty, reach * tilesize)){
            if(!path.isEmpty() || following == null) unit.vel.scl(0.5f);
            path.clear();
            if(following == null && !Automation.busy()) stop();
            return;
        }

        if((replan -= Time.delta) <= 0f || (path.isEmpty() && replan < 40f) || lastPlanTarget.dst(tx, ty) > 4f * tilesize){
            plan(unit, tx, ty);
            replan = 90f;
        }
        if(path.isEmpty()) return;

        //skip to the furthest waypoint we can see, a little way ahead
        for(int i = Math.min(path.size - 1, index + 10); i > index; i--){
            Vec2 p = path.get(i);
            if(WcPath.clearLine(unit, unit.tileX(), unit.tileY(), World.toTile(p.x), World.toTile(p.y))){ index = i; break; }
        }
        Vec2 next = path.get(index);
        if(unit.within(next, Math.max(3f, unit.hitSize / 3f)) && index < path.size - 1) index++;

        //slow down on the way in so it doesn't overshoot
        float left = unit.dst(tx, ty);
        tmp.set(next).sub(unit).limit(Math.min(unit.speed(), Math.max(0.6f, left / 14f)));
        unit.movePref(tmp);
        unit.lookAt(tmp.angle());

        //mechs hop over what they can't walk through
        if(unit.type.canBoost){
            Tile on = unit.tileOn();
            player.boosting = on != null && (on.solid() || on.floor().isDeep());
        }
    }

    static void plan(Unit unit, float tx, float ty){
        lastPlanTarget.set(tx, ty);
        IntSeq tiles = WcPath.find(unit, unit.tileX(), unit.tileY(), World.toTile(tx), World.toTile(ty), reach);
        path.clear();
        index = 0;
        unreachable = tiles == null;
        if(tiles == null) return;
        int w = world.width();
        for(int i = 0; i < tiles.size; i++){
            int p = tiles.get(i);
            path.add(new Vec2((p % w) * tilesize, (p / w) * tilesize));
        }
        Tile end = world.tile(tiles.peek());
        unreachable = end == null || Mathf.dst(end.x, end.y, World.toTile(tx), World.toTile(ty)) > reach + 1f;
    }

    public static @Nullable Player findPlayer(String name){
        String q = Strings.stripColors(name).toLowerCase();
        Player exact = Groups.player.find(p -> Strings.stripColors(p.name).equalsIgnoreCase(q));
        if(exact != null) return exact;
        return Groups.player.find(p -> Strings.stripColors(p.name).toLowerCase().contains(q));
    }
}
