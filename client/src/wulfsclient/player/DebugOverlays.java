package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.ai.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.power.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** Modder overlays: hitboxes, enemy ground paths, power graphs, and a tile info card. */
public class DebugOverlays extends WcModule{
    public static boolean panelShown, hitboxes, paths, power, tileInfo;

    static final Seq<IntSeq> pathCache = new Seq<>();
    static float pathTimer;
    static final IntIntMap graphColors = new IntIntMap();

    public DebugOverlays(){ super("debug"); }

    @Override
    public void load(){
        hitboxes = Core.settings.getBool("wc-debug-hitboxes", false);
        paths = Core.settings.getBool("wc-debug-paths", false);
        power = Core.settings.getBool("wc-debug-power", false);
        tileInfo = Core.settings.getBool("wc-debug-tile", false);

        WulfsClient.action("debug", Icon.eye, null, () -> panelShown = !panelShown);
        Events.on(WorldLoadEvent.class, e -> { pathCache.clear(); pathTimer = 0f; });

        Events.run(Trigger.draw, () -> {
            if(!enabled() || !state.isGame()) return;
            Draw.z(Layer.overlayUI - 2f);
            if(hitboxes) drawHitboxes();
            if(paths) drawPaths();
            if(power) drawPower();
            if(tileInfo) drawTileOutline();
            Draw.reset();
        });

        //panel of switches, right side of the screen
        WulfsClient.rightPanel(() -> enabled() && panelShown, t -> {
            t.table(panelSolid, p -> {
                p.defaults().left().pad(2f);
                p.add("[wcaccent]" + WulfsClient.bundle("debug.title")).padBottom(4f).row();
                p.check(WulfsClient.bundle("debug.hitboxes"), hitboxes, v -> { hitboxes = v; Core.settings.put("wc-debug-hitboxes", v); }).update(c -> c.setChecked(hitboxes)).row();
                p.check(WulfsClient.bundle("debug.paths"), paths, v -> { paths = v; pathCache.clear(); pathTimer = 0f; Core.settings.put("wc-debug-paths", v); }).update(c -> c.setChecked(paths)).row();
                p.check(WulfsClient.bundle("debug.power"), power, v -> { power = v; Core.settings.put("wc-debug-power", v); }).update(c -> c.setChecked(power)).row();
                p.check(WulfsClient.bundle("debug.tile"), tileInfo, v -> { tileInfo = v; Core.settings.put("wc-debug-tile", v); }).update(c -> c.setChecked(tileInfo)).row();
                p.label(() -> net.client() && paths ? "[lightgray]" + WulfsClient.bundle("debug.paths.client") : "").row();
                p.button(WulfsClient.bundle("close"), flatText, () -> panelShown = false).growX().height(36f).padTop(4f);
            }).margin(8f).width(330f);
        });

        //tile info card follows the cursor
        ui.hudGroup.fill(t -> {
            t.name = "wc-tile-card";
            t.setFillParent(false);
            t.touchable = arc.scene.event.Touchable.disabled;
            t.visible(() -> enabled() && tileInfo && state.isGame() && !Core.scene.hasMouse() && hoverTile() != null);
            t.update(() -> {
                float x = Core.input.mouseX() + Scl.scl(18f), y = Core.input.mouseY() - Scl.scl(10f);
                t.pack();
                float w = t.getWidth(), h = t.getHeight();
                if(x + w > Core.graphics.getWidth()) x = Core.input.mouseX() - Scl.scl(18f) - w;
                if(y - h < 0) y = h;
                t.setPosition(x, y - h);
            });
            t.table(panelSolid, p -> {
                p.left();
                p.label(DebugOverlays::tileText).left();
            }).margin(6f);
        });
    }

    static @Nullable Tile hoverTile(){
        return world.tileWorld(wulfsclient.core.WcCursor.x(), wulfsclient.core.WcCursor.y());
    }

    static String tileText(){
        Tile tile = hoverTile();
        if(tile == null) return "";
        StringBuilder b = new StringBuilder();
        b.append("[wcaccent]").append(tile.x).append(", ").append(tile.y).append("[lightgray]  (").append(tile.pos()).append(")\n");
        b.append("[lightgray]floor [white]").append(tile.floor().name);
        if(tile.overlay() != null && tile.overlay() != mindustry.content.Blocks.air) b.append("  [lightgray]overlay [white]").append(tile.overlay().name);
        b.append("\n[lightgray]block [white]").append(tile.block().name);
        if(tile.block() != mindustry.content.Blocks.air) b.append("  [lightgray]team [white]").append(tile.team().name);
        if(tile.data != 0) b.append("  [lightgray]data [white]").append(tile.data);
        b.append("\n[lightgray]solid [white]").append(tile.solid()).append("  [lightgray]deep [white]").append(tile.floor().isDeep());
        if(tile.floor().damageTaken > 0) b.append("  [scarlet]damage ").append(Strings.autoFixed(tile.floor().damageTaken, 2));

        Building build = tile.build;
        if(build != null){
            b.append("\n[lightgray]health [white]").append((int)build.health).append(" / ").append((int)build.maxHealth);
            if(build.block.rotate) b.append("  [lightgray]rot [white]").append(build.rotation);
            b.append("  [lightgray]eff [white]").append(Strings.autoFixed(build.efficiency * 100f, 1)).append("%");
            if(build.items != null && build.items.total() > 0){
                b.append("\n[lightgray]items[white]");
                int[] n = {0};
                build.items.each((item, amount) -> { if(n[0]++ < 6) b.append(" ").append(item.name).append(" ").append(amount); });
            }
            if(build.liquids != null && build.liquids.currentAmount() > 0.01f){
                b.append("\n[lightgray]liquid [white]").append(build.liquids.current().name).append(" ").append(Strings.autoFixed(build.liquids.currentAmount(), 1));
            }
            if(build.power != null){
                PowerGraph g = build.power.graph;
                b.append("\n[lightgray]power graph [white]#").append(g.getID())
                    .append("  [lightgray]balance [white]").append(Strings.autoFixed(g.getPowerBalance() * 60f, 1)).append("/s")
                    .append("  [lightgray]satisfied [white]").append((int)(g.getSatisfaction() * 100f)).append("%");
            }
            b.append("\n[gray]").append(build.getClass().getSimpleName());
        }
        return b.toString();
    }

    static void drawTileOutline(){
        Tile tile = hoverTile();
        if(tile == null || Core.scene.hasMouse()) return;
        Lines.stroke(1f, mossLight);
        if(tile.build != null){
            Building b = tile.build;
            Lines.rect(b.x - b.block.size * tilesize / 2f, b.y - b.block.size * tilesize / 2f, b.block.size * tilesize, b.block.size * tilesize);
        }else{
            Lines.rect(tile.worldx() - tilesize / 2f, tile.worldy() - tilesize / 2f, tilesize, tilesize);
        }
    }

    static void drawHitboxes(){
        Rect r = Tmp.r1, cam = Core.camera.bounds(Tmp.r2);
        Groups.unit.each(u -> {
            u.hitbox(r);
            if(!r.overlaps(cam)) return;
            Lines.stroke(1f, u.team.color);
            Lines.rect(r);
            //physics radius used for unit-on-unit pushing
            Draw.color(Color.white, 0.35f);
            Lines.circle(u.x, u.y, u.hitSize * unitCollisionRadiusScale);
            Draw.color(u.team.color);
            Lines.line(u.x, u.y, u.x + Angles.trnsx(u.rotation, u.hitSize / 2f + 3f), u.y + Angles.trnsy(u.rotation, u.hitSize / 2f + 3f));
        });
        Groups.bullet.each(b -> {
            if(!cam.contains(b.x, b.y)) return;
            b.hitbox(r);
            Lines.stroke(1f, Pal.remove);
            Lines.rect(r);
        });
        Draw.color(Color.white, 0.25f);
        Lines.stroke(1f);
        Groups.build.each(b -> {
            if(!cam.contains(b.x, b.y)) return;
            float half = b.block.size * tilesize / 2f;
            Lines.rect(b.x - half, b.y - half, half * 2f, half * 2f);
        });
    }

    static void drawPaths(){
        if(net.client()) return;
        if((pathTimer -= Time.delta) <= 0f){
            pathTimer = 60f;
            pathCache.clear();
            Pathfinder.Flowfield field = pathfinder.getField(state.rules.waveTeam, Pathfinder.costGround, Pathfinder.fieldCore);
            if(field == null) return;
            for(Tile spawn : spawner.getSpawns()){
                IntSeq line = new IntSeq();
                Tile cur = spawn;
                line.add(cur.pos());
                for(int i = 0; i < 2000; i++){
                    Tile next = pathfinder.getTargetTile(cur, field);
                    if(next == null || next == cur) break;
                    cur = next;
                    line.add(cur.pos());
                }
                pathCache.add(line);
            }
        }
        for(IntSeq line : pathCache){
            Lines.stroke(2f, Color.valueOf("e55454aa"));
            for(int i = 1; i < line.size; i++){
                Tile a = world.tile(line.get(i - 1)), b = world.tile(line.get(i));
                if(a == null || b == null) continue;
                Lines.line(a.worldx(), a.worldy(), b.worldx(), b.worldy());
            }
            if(line.size > 0){
                Tile s = world.tile(line.first());
                if(s != null){
                    Draw.color(Color.valueOf("e55454"));
                    Fill.square(s.worldx(), s.worldy(), 3f, 45f);
                }
            }
        }
    }

    static void drawPower(){
        Rect cam = Core.camera.bounds(Tmp.r2);
        Groups.build.each(b -> {
            if(b.power == null || !cam.overlaps(b.x - b.block.size * 4f, b.y - b.block.size * 4f, b.block.size * 8f, b.block.size * 8f)) return;
            int id = b.power.graph.getID();
            Color c = Tmp.c1.fromHsv((id * 137.508f) % 360f, 0.65f, 1f);
            float half = b.block.size * tilesize / 2f;
            Draw.color(c, 0.22f);
            Fill.rect(b.x, b.y, half * 2f, half * 2f);
            Draw.color(c, b.power.graph.getSatisfaction() < 0.99f && b.block.consumesPower ? Mathf.absin(8f, 1f) : 1f);
            Lines.stroke(1f);
            Lines.rect(b.x - half, b.y - half, half * 2f, half * 2f);
        });
    }
}
