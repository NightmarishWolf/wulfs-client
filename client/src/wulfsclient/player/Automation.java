package wulfsclient.player;

import arc.*;
import arc.struct.*;
import arc.util.*;
import mindustry.entities.units.*;
import mindustry.game.EventType.*;
import mindustry.game.Teams.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.ConstructBlock.*;
import mindustry.world.blocks.power.*;
import mindustry.world.blocks.storage.CoreBlock.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;

/** Auto-mine, auto-build, keeping build plans through respawns, and the power fixer. */
public class Automation extends WcModule{
    public static boolean mining, building;
    static boolean delivering;
    static float searchTimer, snapTimer;
    static final Seq<BuildPlan> saved = new Seq<>();
    static @Nullable Unit lastUnit;

    public Automation(){ super("automation"); }

    public static boolean busy(){
        return false;
    }

    @Override
    public void load(){
        WulfsClient.action("automine", Icon.production, WcKeys.autoMine, () -> setMining(!mining));
        WulfsClient.action("autobuild", Icon.hammer, WcKeys.autoBuild, () -> setBuilding(!building));
        WulfsClient.action("fixpower", Icon.power, null, Automation::fixPower);
        WulfsClient.lateUpdate.add(this::update);
        Events.on(WorldLoadEvent.class, e -> { mining = building = false; saved.clear(); lastUnit = null; });

        //keep plans when you respawn or switch units
        Events.on(UnitChangeEvent.class, e -> {
            if(e.player != player || !enabled() || !Core.settings.getBool("wc-keep-plans", true)) return;
            Core.app.post(() -> restorePlans(e.unit));
        });
    }

    public static void setMining(boolean on){
        mining = on;
        delivering = false;
        if(!on && player.unit() != null) player.unit().mineTile = null;
        if(!on) Navigation.stop();
        WulfsClient.say(WulfsClient.bundle("action.automine") + ": " + (on ? "[wcaccent]on" : "[lightgray]off"));
    }

    public static void setBuilding(boolean on){
        building = on;
        if(!on) Navigation.stop();
        WulfsClient.say(WulfsClient.bundle("action.autobuild") + ": " + (on ? "[wcaccent]on" : "[lightgray]off"));
    }

    void update(){
        if(!state.isGame() || !enabled()) return;
        Unit unit = player.unit();
        if(unit == null || unit.dead()) return;

        //snapshot plans for keep-plans
        if((snapTimer -= Time.delta) <= 0f){
            snapTimer = 20f;
            if(unit.plans().size > 0){
                saved.clear();
                for(BuildPlan p : unit.plans()) saved.add(p.copy());
            }
        }

        if(building && unit.canBuild()){
            if(updateBuilding(unit)) return;
        }
        if(mining) updateMining(unit);
    }

    /** Returns true while there's building work, so mining waits. */
    boolean updateBuilding(Unit unit){
        if(unit.plans().size == 0 && (searchTimer -= Time.delta) <= 0f){
            searchTimer = 30f;
            findWork(unit);
        }
        if(unit.plans().size == 0) return false;

        BuildPlan plan = unit.buildPlan();
        if(plan == null) return false;
        unit.mineTile = null;
        float range = buildingRange - unit.type.hitSize - 2f * tilesize;
        if(!unit.within(plan.drawx(), plan.drawy(), range)){
            if(!Navigation.active() || Navigation.following == null) Navigation.go(new arc.math.geom.Vec2(plan.drawx(), plan.drawy()), range / tilesize * 0.8f, plan.block == null ? "" : plan.block.localizedName);
        }
        return true;
    }

    void findWork(Unit unit){
        float radius = Core.settings.getInt("wc-build-radius", 40) * tilesize;
        TeamData data = unit.team.data();
        int added = 0;

        //1. broken buildings
        if(Core.settings.getBool("wc-build-rebuild", true)){
            for(BlockPlan b : data.plans){
                if(added >= 6) break;
                if(!unit.within(b.x * tilesize, b.y * tilesize, radius)) continue;
                if(mindustry.world.Build.validPlace(b.block, unit.team, b.x, b.y, b.rotation)){
                    unit.addBuild(new BuildPlan(b.x, b.y, b.rotation, b.block, b.config));
                    added++;
                }
            }
        }
        //2. help teammates with their queues
        if(added == 0 && Core.settings.getBool("wc-build-assist", true)){
            for(Player other : Groups.player){
                if(other == player || other.team() != player.team() || other.unit() == null || !other.unit().canBuild()) continue;
                for(BuildPlan p : other.unit().plans()){
                    if(added >= 6) break;
                    if(unit.within(p.drawx(), p.drawy(), radius)){
                        unit.addBuild(p.copy());
                        added++;
                    }
                }
            }
        }
        //3. half-finished blocks
        if(added == 0 && Core.settings.getBool("wc-build-unfinished", true)){
            for(Building b : data.buildings){
                if(added >= 6) break;
                if(b instanceof ConstructBuild c && unit.within(b, radius) && c.current != null && !c.activeDeconstruct){
                    unit.addBuild(new BuildPlan(b.tileX(), b.tileY(), b.rotation, c.current, c.lastConfig));
                    added++;
                }
            }
        }
    }

    void updateMining(Unit unit){
        if(!unit.canMine()){
            setMining(false);
            WulfsClient.say("[scarlet]" + WulfsClient.bundle("mine.cant"));
            return;
        }
        CoreBuild core = unit.closestCore();
        if(core == null) return;

        Item item = pickItem(unit, core);
        if(unit.stack.amount >= unit.type.itemCapacity || (unit.stack.amount > 0 && item != null && unit.stack.item != item)) delivering = true;

        if(delivering){
            unit.mineTile = null;
            if(unit.stack.amount == 0){ delivering = false; return; }
            if(unit.within(core, itemTransferRange - tilesize * 2f)){
                Call.transferInventory(player, core);
                delivering = false;
                Navigation.stop();
            }else if(!Navigation.active()){
                Navigation.go(core, (itemTransferRange / tilesize) - 3f, core.block.localizedName);
            }
            return;
        }

        if(item == null){ unit.mineTile = null; return; }
        Tile ore = unit.mineTile;
        if(ore == null || !unit.validMine(ore, false) || unit.getMineResult(ore) != item){
            ore = indexer.findClosestOre(unit, item);
            if(ore == null){ unit.mineTile = null; return; }
        }
        if(unit.within(ore.worldx(), ore.worldy(), unit.type.mineRange - tilesize)){
            unit.mineTile = ore;
        }else{
            unit.mineTile = null;
            if(!Navigation.active()) Navigation.go(new arc.math.geom.Vec2(ore.worldx(), ore.worldy()), unit.type.mineRange / tilesize * 0.6f, item.localizedName);
        }
    }

    static @Nullable Item pickItem(Unit unit, CoreBuild core){
        String allowed = Core.settings.getString("wc-mine-items", "");
        Item best = null;
        for(Item i : unit.type.mineItems){
            if(!unit.canMine(i) || !indexer.hasOre(i)) continue;
            if(!allowed.isEmpty() && !("," + allowed + ",").contains("," + i.name + ",")) continue;
            if(core.acceptStack(i, 1, unit) == 0) continue;
            if(best == null || core.items.get(i) < core.items.get(best)) best = i;
        }
        return best;
    }

    static void restorePlans(Unit unit){
        if(unit == null || !unit.canBuild() || saved.isEmpty()) return;
        int n = 0;
        for(BuildPlan p : saved){
            boolean still = p.breaking ? world.tile(p.x, p.y) != null && !world.tile(p.x, p.y).block().isAir() : mindustry.world.Build.validPlace(p.block, unit.team, p.x, p.y, p.rotation);
            if(still){ unit.addBuild(p.copy()); n++; }
        }
        saved.clear();
        if(n > 0) WulfsClient.say(Core.bundle.format("wc.plans.kept", n));
    }

    /** Links unpowered buildings near you to the closest power node that can reach them and has power. */
    /** A graph counts as powered when it has a generator or a battery in it. */
    static boolean hasSource(PowerGraph g){
        return g.producers.size > 0 || g.batteries.size > 0;
    }

    public static void fixPower(){
        if(player.unit() == null) return;
        float radius = Core.settings.getInt("wc-build-radius", 40) * tilesize;
        int linked = 0;
        Seq<Building> nodes = player.team().data().buildings.select(b -> b.block instanceof PowerNode && b.power != null && hasSource(b.power.graph));
        for(Building b : player.team().data().buildings.copy()){
            if(linked >= 20) break;
            if(b.block instanceof PowerNode || !b.block.consumesPower || b.power == null || !b.within(player, radius)) continue;
            if(hasSource(b.power.graph)) continue;
            Building best = null;
            for(Building n : nodes){
                PowerNode pn = (PowerNode)n.block;
                if(n.power.graph == b.power.graph || !pn.linkValid(n, b, true)) continue;
                if(best == null || n.dst2(b) < best.dst2(b)) best = n;
            }
            if(best != null){
                best.configure(b.pos());
                linked++;
            }
        }
        if(nodes.isEmpty()) WulfsClient.say(WulfsClient.bundle("power.nonode"));
        else WulfsClient.say(Core.bundle.format("wc.power.fixed", linked));
    }
}
