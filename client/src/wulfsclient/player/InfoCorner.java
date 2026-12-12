package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.core.*;
import mindustry.gen.*;
import mindustry.world.blocks.power.*;
import wulfsclient.*;
import wulfsclient.core.*;
import wulfsclient.ui.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** A small panel with the numbers you keep looking for: wave, build queue, power, enemies, boss health. */
public class InfoCorner extends WcModule{
    public static Table panel;
    final ObjectSet<PowerGraph> graphs = new ObjectSet<>();
    float powerBalance, powerStored, powerCap;
    int enemies;
    @Nullable Unit boss;
    float refresh;

    public InfoCorner(){ super("info"); }

    @Override
    public void load(){
        panel = new Table(WcPalette.panel);
        panel.visible(() -> enabled() && Core.settings.getBool("wc-info-shown", true));
        panel.update(() -> {
            if((refresh -= Time.delta) <= 0f){ refresh = 20f; recount(); }
        });
        Table p = panel;
        p.margin(6f);
        p.defaults().left().padRight(6f);
        p.label(() -> "[wcaccent]" + WulfsClient.bundle("info.wave") + "[] " + state.wave + (state.rules.waveTimer && state.rules.waves ? "  [lightgray]" + UI.formatTime(state.wavetime) : "")).row();
        p.label(() -> "[wcaccent]" + WulfsClient.bundle("info.queue") + "[] " + (player.unit() == null ? 0 : player.unit().plans().size)).row();
        p.label(() -> "[wcaccent]" + WulfsClient.bundle("info.power") + "[] " + (powerBalance >= 0 ? "[wcaccent]+" : "[scarlet]") + UI.formatAmount((long)(powerBalance * 60f)) + "/s[lightgray]  " + UI.formatAmount((long)powerStored) + "/" + UI.formatAmount((long)powerCap)).row();
        p.label(() -> "[wcaccent]" + WulfsClient.bundle("info.enemies") + "[] " + enemies).row();
        p.label(() -> boss == null ? "" : "[wcwarn]" + boss.type.localizedName + "[] " + (int)(boss.healthf() * 100f) + "%").visible(() -> boss != null);
    }

    void recount(){
        graphs.clear();
        powerBalance = powerStored = powerCap = 0f;
        var data = player.team().data();
        for(Building b : data.buildings){
            if(b.power != null && b.power.graph != null && graphs.add(b.power.graph)){
                powerBalance += b.power.graph.getPowerBalance();
                powerStored += b.power.graph.getLastPowerStored();
                powerCap += b.power.graph.getLastCapacity();
            }
        }
        enemies = 0;
        boss = null;
        Groups.unit.each(u -> {
            if(u.team != player.team() && !u.dead()){
                enemies++;
                if(u.isBoss() && (boss == null || u.maxHealth > boss.maxHealth)) boss = u;
            }
        });
    }
}
