package wulfsclient.player;

import arc.*;
import arc.input.*;
import arc.math.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** Test tools for single player: spawn units, waves, fill core, instant build, god mode, time speed, a flat test arena. */
public class Sandbox extends WcModule{
    public static boolean panelShown, spawnMode, invincible, instantBuild;
    public static float speed = 1f;
    static UnitType unitType;
    static Team team = Team.crux;
    static int count = 1;
    static float oldBuildSpeed = 1f, oldUnitBuildSpeed = 1f;
    static float godTimer;

    public Sandbox(){ super("sandbox"); }

    public static boolean allowed(){
        return !net.active() && state.isGame();
    }

    @Override
    public void load(){
        unitType = UnitTypes.dagger;
        WulfsClient.action("sandbox", Icon.wrench, WcKeys.sandbox, () -> {
            if(!allowed()){
                WulfsClient.say("[scarlet]" + WulfsClient.bundle("sandbox.single"));
                return;
            }
            panelShown = !panelShown;
        });

        //time speed: the game's own delta, scaled
        Time.setDeltaProvider(() -> {
            float d = Core.graphics.getDeltaTime() * 60f;
            d = (Float.isNaN(d) || Float.isInfinite(d)) ? 1f : Mathf.clamp(d, 0.0001f, maxDeltaClient);
            return speed != 1f && allowed() ? d * speed : d;
        });

        Events.on(WorldLoadEvent.class, e -> { spawnMode = false; invincible = false; instantBuild = false; speed = 1f; });
        Events.run(Trigger.update, this::update);

        WulfsClient.command("spawn", "<unit> [count] [team]", WulfsClient.bundle("cmd.spawn"), args -> {
            if(!allowed()){ WulfsClient.say("[scarlet]" + WulfsClient.bundle("sandbox.single")); return; }
            if(args.length == 0){ WulfsClient.say("!spawn <unit> [count] [team]"); return; }
            UnitType t = content.units().find(u -> u.name.equals(args[0]) || u.name.endsWith("-" + args[0]) || u.localizedName.equalsIgnoreCase(args[0]));
            if(t == null){ WulfsClient.say("[scarlet]?" + args[0]); return; }
            int n = args.length > 1 ? Strings.parseInt(args[1], 1) : 1;
            Team tm = args.length > 2 ? Structs.find(Team.all, x -> x.name.equalsIgnoreCase(args[2])) : team;
            spawn(t, tm == null ? team : tm, Math.min(n, 100), wulfsclient.core.WcCursor.x(), wulfsclient.core.WcCursor.y());
        });
        WulfsClient.command("wave", "[number]", WulfsClient.bundle("cmd.wave"), args -> {
            if(!allowed()){ WulfsClient.say("[scarlet]" + WulfsClient.bundle("sandbox.single")); return; }
            if(args.length > 0) state.wave = Math.max(1, Strings.parseInt(args[0], state.wave));
            else logic.runWave();
        });
        WulfsClient.command("speed", "<x>", WulfsClient.bundle("cmd.speed"), args -> {
            if(!allowed()){ WulfsClient.say("[scarlet]" + WulfsClient.bundle("sandbox.single")); return; }
            speed = args.length == 0 ? 1f : Mathf.clamp(Strings.parseFloat(args[0], 1f), 0.1f, 10f);
            WulfsClient.say(WulfsClient.bundle("sandbox.speed") + ": " + Strings.autoFixed(speed, 2) + "x");
        });

        WulfsClient.rightPanel(() -> enabled() && panelShown && allowed(), t -> t.table(panelSolid, this::buildPanel).margin(8f).width(330f));
    }

    void buildPanel(Table p){
        p.defaults().growX().pad(2f);
        p.add("[wcaccent]" + WulfsClient.bundle("sandbox.title")).padBottom(4f).row();

        //spawning
        p.table(s -> {
            s.left();
            s.button(b -> {
                b.left();
                b.image(() -> unitType.uiIcon).size(30f).padRight(6f);
                b.label(() -> unitType.localizedName).growX().left().ellipsis(true);
            }, flatText, this::pickUnit).height(42f).growX();
            s.button(b -> b.label(() -> "[#" + team.color + "]" + team.name), flatText, () -> {
                Team[] pick = {Team.sharded, Team.crux, Team.malis, Team.derelict, Team.green, Team.blue};
                int i = Structs.indexOf(pick, team);
                team = pick[(i + 1) % pick.length];
            }).size(90f, 42f).padLeft(4f);
        }).row();
        p.table(s -> {
            s.add(WulfsClient.bundle("sandbox.count")).padRight(6f);
            s.slider(1, 30, 1, count, v -> count = (int)v).update(sl -> { if(!sl.isDragging()) sl.setValue(count); }).growX();
            s.label(() -> "" + count).width(30f).padLeft(4f);
        }).row();
        p.button(WulfsClient.bundle("sandbox.spawnhere"), flatText, () -> {
            Unit u = player.unit();
            float x = u == null ? Core.camera.position.x : u.x, y = u == null ? Core.camera.position.y : u.y;
            spawn(unitType, team, count, x + 40f, y);
        }).height(40f).row();
        p.button(WulfsClient.bundle("sandbox.spawnclick"), flatText, () -> spawnMode = !spawnMode).update(b -> b.setStyle(spawnMode ? flatTextOn : flatText)).height(40f).row();
        p.label(() -> spawnMode ? "[lightgray]" + WulfsClient.bundle("sandbox.spawnclick.hint") : "").wrap().row();

        p.image(Tex.whiteui).color(mossDark).height(2f).padTop(4f).padBottom(4f).row();

        //waves
        p.table(s -> {
            s.defaults().height(40f).pad(1f);
            s.button(WulfsClient.bundle("sandbox.nextwave"), flatText, () -> logic.runWave()).growX();
            s.label(() -> WulfsClient.bundle("sandbox.wave") + " " + state.wave).padLeft(6f).padRight(4f);
            s.button("-", flatText, () -> state.wave = Math.max(1, state.wave - 1)).width(40f);
            s.button("+", flatText, () -> state.wave++).width(40f);
        }).row();

        p.table(s -> {
            s.defaults().height(40f).growX().pad(1f);
            s.button(WulfsClient.bundle("sandbox.fillcore"), flatText, Sandbox::fillCore);
            s.button(WulfsClient.bundle("sandbox.clear"), flatText, Sandbox::clearEnemies);
        }).row();

        p.table(c -> {
            c.left().defaults().left().pad(2f);
            c.check(WulfsClient.bundle("sandbox.instant"), instantBuild, Sandbox::setInstantBuild).update(x -> x.setChecked(instantBuild)).row();
            c.check(WulfsClient.bundle("sandbox.god"), invincible, v -> invincible = v).update(x -> x.setChecked(invincible)).row();
            c.check(WulfsClient.bundle("sandbox.infinite"), state.rules.infiniteResources, v -> state.rules.infiniteResources = v).update(x -> x.setChecked(state.rules.infiniteResources)).row();
        }).row();

        p.table(s -> {
            s.label(() -> WulfsClient.bundle("sandbox.speed") + " " + Strings.autoFixed(speed, 2) + "x").width(110f).left();
            float[] steps = {0.1f, 0.25f, 0.5f, 1f, 2f, 3f, 5f, 8f};
            s.slider(0, steps.length - 1, 1, 3, v -> speed = steps[(int)v]).update(sl -> {
                int i = 0;
                for(int k = 0; k < steps.length; k++) if(Math.abs(steps[k] - speed) < 0.01f) i = k;
                if(!sl.isDragging()) sl.setValue(i);
            }).growX();
        }).row();

        p.image(Tex.whiteui).color(mossDark).height(2f).padTop(4f).padBottom(4f).row();
        p.table(s -> {
            s.defaults().height(40f).growX().pad(1f);
            s.button(WulfsClient.bundle("sandbox.arena"), flatText, Sandbox::testArena);
            s.button(WulfsClient.bundle("close"), flatText, () -> panelShown = false);
        }).row();
    }

    void pickUnit(){
        BaseDialog d = new BaseDialog(WulfsClient.bundle("sandbox.pickunit"));
        d.addCloseButton();
        d.cont.pane(Styles.smallPane, t -> {
            int i = 0;
            for(UnitType u : content.units()){
                if(u.isHidden() && !u.name.contains("-")) continue;
                if(u.uiIcon == null || !u.uiIcon.found()) continue;
                t.button(new TextureRegionDrawable(u.uiIcon), Styles.clearNonei, 40f, () -> { unitType = u; d.hide(); })
                    .size(58f).pad(2f).tooltip(u.localizedName + " [gray](" + u.name + ")");
                if(++i % 10 == 0) t.row();
            }
        }).grow();
        d.show();
    }

    void update(){
        if(!allowed() || !enabled()){
            if(spawnMode && !state.isGame()) spawnMode = false;
            return;
        }
        if(spawnMode && Core.input.keyTap(KeyCode.mouseLeft) && !Core.scene.hasMouse()){
            spawn(unitType, team, count, wulfsclient.core.WcCursor.x(), wulfsclient.core.WcCursor.y());
        }
        if(spawnMode && Core.input.keyTap(KeyCode.mouseRight)) spawnMode = false;
        if(invincible && player.unit() != null && (godTimer -= Time.delta) <= 0f){
            godTimer = 30f;
            player.unit().apply(StatusEffects.invincible, 60f);
            player.unit().heal();
        }
    }

    static void spawn(UnitType type, Team team, int n, float x, float y){
        for(int i = 0; i < n; i++){
            float a = i * 137.5f, r = i == 0 ? 0f : Mathf.sqrt(i) * type.hitSize * 0.9f;
            type.spawn(team, x + Angles.trnsx(a, r), y + Angles.trnsy(a, r));
        }
    }

    static void fillCore(){
        var core = player.team().core();
        if(core == null) return;
        for(Item item : content.items()) core.items.set(item, core.storageCapacity);
        WulfsClient.say(WulfsClient.bundle("sandbox.fillcore"));
    }

    static void clearEnemies(){
        Seq<Unit> kill = new Seq<>();
        Groups.unit.each(u -> u.team != player.team(), kill::add);
        kill.each(Unit::kill);
        WulfsClient.say(WulfsClient.bundle("sandbox.clear") + ": " + kill.size);
    }

    static void setInstantBuild(boolean on){
        if(on == instantBuild) return;
        instantBuild = on;
        if(on){
            oldBuildSpeed = state.rules.buildSpeedMultiplier;
            oldUnitBuildSpeed = state.rules.unitBuildSpeedMultiplier;
            state.rules.buildSpeedMultiplier = 1000f;
            state.rules.unitBuildSpeedMultiplier = 1000f;
        }else{
            state.rules.buildSpeedMultiplier = oldBuildSpeed;
            state.rules.unitBuildSpeedMultiplier = oldUnitBuildSpeed;
        }
    }

    /** A flat, open map with a core and one enemy spawn, sandbox rules. */
    public static void testArena(){
        ui.loadAnd(() -> {
            logic.reset();
            Rules rules = new Rules();
            Gamemode.sandbox.apply(rules);
            rules.waveTimer = false;
            rules.waves = true;
            world.loadGenerator(160, 160, tiles -> {
                for(int x = 0; x < tiles.width; x++){
                    for(int y = 0; y < tiles.height; y++){
                        boolean edge = x < 2 || y < 2 || x >= tiles.width - 2 || y >= tiles.height - 2;
                        Block floor = (x / 10 + y / 10) % 2 == 0 ? Blocks.stone : Blocks.basalt;
                        tiles.set(x, y, new Tile(x, y, floor, Blocks.air, edge ? Blocks.stoneWall : Blocks.air));
                    }
                }
                tiles.getn(80, 30).setBlock(Blocks.coreShard, Team.sharded);
                tiles.getn(80, 135).setOverlay(Blocks.spawn);
            });
            state.rules = rules;
            state.rules.sector = null;
            Events.fire(new RulesLoadEvent(state.rules));
            logic.play();
            Events.fire(Trigger.newGame);
        });
    }
}
