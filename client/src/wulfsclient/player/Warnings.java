package wulfsclient.player;

import arc.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.world.blocks.logic.*;
import mindustry.world.blocks.logic.LogicBlock.*;
import mindustry.content.*;
import mindustry.world.*;
import mindustry.world.blocks.liquid.*;
import mindustry.world.blocks.power.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.sandbox.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.blocks.storage.CoreBlock.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;

/** Warns you about griefing and danger: core under attack, reactors, incinerators or slag near the core, processors edited,
 * power links cut and important blocks removed by other players. */
public class Warnings extends WcModule{
    long lastCoreWarn, lastBroadcast;
    float slagTimer;
    final arc.struct.IntSet slagWarned = new arc.struct.IntSet();

    public Warnings(){ super("warnings"); }

    @Override
    public void load(){
        Events.on(ResetEvent.class, e -> slagWarned.clear());
        WulfsClient.lateUpdate.add(() -> {
            if((slagTimer -= Time.delta) <= 0f){
                slagTimer = 120f;
                scanSlag();
            }
        });
        Events.on(BuildDamageEvent.class, e -> {
            if(!enabled() || !(e.build instanceof CoreBuild) || e.build.team != player.team()) return;
            if(Time.timeSinceMillis(lastCoreWarn) < 15000) return;
            lastCoreWarn = Time.millis();
            warn(Core.bundle.format("wc.warn.core", e.build.tileX(), e.build.tileY()));
            if(net.client() && Core.settings.getBool("wc-warn-broadcast-core", false) && Time.timeSinceMillis(lastBroadcast) > 60000){
                lastBroadcast = Time.millis();
                Call.sendChatMessage(Strings.stripColors(Core.bundle.format("wc.warn.core", e.build.tileX(), e.build.tileY())));
            }
        });

        Events.on(BlockBuildEndEvent.class, e -> {
            if(!enabled() || e.breaking || e.tile == null || e.tile.build == null || e.team != player.team()) return;
            if(!(e.tile.block() instanceof NuclearReactor || e.tile.block() instanceof ImpactReactor)) return;
            CoreBuild core = player.team().core() == null ? null : (CoreBuild)Geometry.findClosest(e.tile.worldx(), e.tile.worldy(), player.team().cores());
            float dist = Core.settings.getInt("wc-warn-reactor-dist", 20) * tilesize;
            if(core != null && core.within(e.tile.build, dist)){
                warn(Core.bundle.format("wc.warn.reactor", who(e.unit), e.tile.block().localizedName, e.tile.x, e.tile.y));
                if(Core.settings.getBool("wc-warn-reactor-sound", true)) Sounds.uiNotify.play();
                //optionally queue the reactor for removal, if someone else built it
                if(Core.settings.getBool("wc-remove-core-reactors", false) && e.unit != null && e.unit != player.unit() && player.unit() != null && player.unit().canBuild()){
                    player.unit().addBuild(new mindustry.entities.units.BuildPlan(e.tile.x, e.tile.y));
                }
            }
        });

        //incinerators near the core burn everything that reaches them
        Events.on(BlockBuildEndEvent.class, e -> {
            if(!enabled() || e.breaking || e.tile == null || e.team != player.team() || !(e.tile.block() instanceof Incinerator)) return;
            if(nearCore(e.tile, Core.settings.getInt("wc-warn-incinerator-dist", 10))){
                warn(Core.bundle.format("wc.warn.incinerator", who(e.unit), e.tile.x, e.tile.y));
                if(Core.settings.getBool("wc-warn-incinerator-sound", true)) Sounds.uiNotify.play();
            }
        });

        //important blocks removed by someone else
        Events.on(BlockBuildBeginEvent.class, e -> {
            if(!enabled() || !e.breaking || e.tile == null || e.team != player.team() || !Core.settings.getBool("wc-warn-break", true)) return;
            if(e.unit == null || e.unit == player.unit() || e.unit.getPlayer() == null) return;
            Block b = e.tile.build instanceof mindustry.world.blocks.ConstructBlock.ConstructBuild c ? c.current : e.tile.block();
            if(important(b)){
                warn(Core.bundle.format("wc.warn.break", who(e.unit), b.localizedName, e.tile.x, e.tile.y));
            }
        });

        //power links cut by someone else
        Events.on(ConfigEvent.class, e -> {
            if(!enabled() || !Core.settings.getBool("wc-warn-power", true) || e.player == null || e.player == player || e.tile == null || e.tile.team != player.team()) return;
            if(e.tile instanceof PowerNode.PowerNodeBuild && e.value instanceof Integer pos){
                Building other = world.build(pos);
                //after the config runs the link is gone when it was a removal
                Time.run(1f, () -> {
                    if(other != null && !e.tile.power.links.contains(pos)){
                        warn(Core.bundle.format("wc.warn.power", e.player.coloredName(), e.tile.tileX(), e.tile.tileY()));
                    }
                });
            }
        });

        Events.on(ConfigEvent.class, e -> {
            if(!enabled() || !(e.tile instanceof LogicBuild l) || e.player == null || e.player == player || e.tile.team != player.team()) return;
            if(!(e.value instanceof byte[])) return;
            CoreBuild core = player.team().core() == null ? null : (CoreBuild)Geometry.findClosest(e.tile.x, e.tile.y, player.team().cores());
            boolean nearCore = core != null && core.within(e.tile, 30f * tilesize);
            boolean risky = l.code.contains("ucontrol") || l.code.contains("control ") || l.code.contains("setblock")
                || (Core.settings.getBool("wc-warn-virus", true) && (l.code.contains("ucontrol build") || l.code.contains("setrule") || l.code.contains("explosion")));
            if(nearCore || risky){
                warn(Core.bundle.format("wc.warn.logic", e.player.coloredName(), e.tile.tileX(), e.tile.tileY()) + (risky ? " [wcwarn](" + WulfsClient.bundle("warn.logic.risky") + ")" : ""));
            }
        });
    }

    void scanSlag(){
        if(!enabled() || !Core.settings.getBool("wc-warn-slag", true) || !state.isGame()) return;
        int dist = Core.settings.getInt("wc-warn-slag-dist", 10);
        for(var core : player.team().cores()){
            indexer.eachBlock(player.team(), core.x, core.y, (dist + core.block.size / 2f) * tilesize, b -> b.liquids != null && (b.block instanceof LiquidBlock || b.block instanceof Conduit) && b.liquids.get(Liquids.slag) > 0.5f, b -> {
                if(slagWarned.add(b.pos())){
                    warn(Core.bundle.format("wc.warn.slag", b.tileX(), b.tileY()));
                    if(Core.settings.getBool("wc-warn-slag-sound", true)) Sounds.uiNotify.play();
                }
            });
        }
    }

    static boolean nearCore(Tile t, int tiles){
        if(player.team().core() == null) return false;
        var core = Geometry.findClosest(t.worldx(), t.worldy(), player.team().cores());
        return core != null && core.within(t.worldx(), t.worldy(), (tiles + core.block.size / 2f) * tilesize);
    }

    /** Blocks that hurt to lose: sources, processors, power nodes with many links, launch pads, cores. */
    static boolean important(Block b){
        return b instanceof ItemSource || b instanceof LiquidSource || b instanceof PowerSource || b instanceof LogicBlock
            || b instanceof CoreBlock || b instanceof NuclearReactor || b instanceof ImpactReactor || b instanceof PowerDiode
            || b instanceof mindustry.world.blocks.campaign.LaunchPad || b instanceof mindustry.world.blocks.units.UnitFactory
            || b instanceof mindustry.world.blocks.units.Reconstructor;
    }

    static String who(Unit unit){
        if(unit == null) return "?";
        return unit.getPlayer() != null ? unit.getPlayer().coloredName() : unit.type.localizedName;
    }

    static void warn(String text){
        WulfsClient.say("[#e55454]⚠ [white]" + text);
        ui.hudfrag.showToast(Icon.warning, text);
    }
}
