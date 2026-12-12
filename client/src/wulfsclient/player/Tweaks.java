package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** Small quality-of-life settings: particles, weather, lighting, unit handling, chat housekeeping and the core item rates panel. */
public class Tweaks extends WcModule{
    public static int effectPct = 100, firePct = 100;
    static boolean savedLighting, haveSavedLighting;

    //core item rates: amount per item, sampled every second for the last 30 seconds
    static final int window = 30;
    static ObjectMap<Item, IntSeq> samples = new ObjectMap<>();
    static float sampleTimer;

    public Tweaks(){ super("tweaks"); }

    @Override
    public void load(){
        readPrefs();

        Events.on(ResetEvent.class, e -> {
            samples.clear();
            haveSavedLighting = false;
            if(Core.settings.getBool("wc-chat-clear-new-game", false) && ui.chatfrag != null) ui.chatfrag.clearMessages();
        });
        Events.on(WorldLoadEvent.class, e -> {
            savedLighting = state.rules.lighting;
            haveSavedLighting = true;
        });

        WulfsClient.incomingFilters.add(msg -> {
            if(Core.settings.getBool("wc-chat-log", false) && !msg.startsWith("[wcaccent][Wülfs]")) Log.info("[chat] @", Strings.stripColors(msg));
            return msg;
        });

        WulfsClient.lateUpdate.add(this::update);

        WulfsClient.rightPanel(() -> enabled() && state.isGame() && Core.settings.getBool("wc-core-rates", false) && player.team().core() != null, t -> t.table(panel, p -> {
            p.margin(6f);
            p.add("[wcaccent]" + WulfsClient.bundle("rates.title")).left().width(210f).wrap().row();
            Table list = new Table();
            p.add(list).left();
            float[] refresh = {0f};
            list.update(() -> {
                if((refresh[0] -= Time.delta) > 0f) return;
                refresh[0] = 60f;
                list.clear();
                list.defaults().left().padRight(6f);
                var core = player.team().core();
                if(core == null) return;
                int shown = 0;
                for(Item item : content.items()){
                    IntSeq s = samples.get(item);
                    if(s == null || s.size < 2) continue;
                    float perMin = (s.peek() - s.first()) * 60f / (s.size - 1);
                    if(Math.abs(perMin) < 0.5f && core.items.get(item) == 0) continue;
                    list.image(item.uiIcon).size(18f);
                    list.add(UI.formatAmount(core.items.get(item))).color(stoneText);
                    list.add((perMin >= 0 ? "[wcaccent]+" : "[#e55454]") + UI.formatAmount((long)perMin) + "/min");
                    list.row();
                    if(++shown >= 14) break;
                }
                if(shown == 0) list.add(WulfsClient.bundle("rates.none")).color(Color.lightGray);
            });
        }).width(230f));
    }

    public static void readPrefs(){
        effectPct = Core.settings.getInt("wc-effects", 100);
        firePct = Core.settings.getInt("wc-fire-effects", 100);
    }

    /** Called from the patched draw loop: thins out particles when the particle settings are below 100%. */
    public static boolean skipEffect(EffectState e){
        int pct = effectPct;
        if(e.effect == Fx.fire || e.effect == Fx.fireSmoke || e.effect == Fx.burning || e.effect == Fx.fireballsmoke || e.effect == Fx.ballfire){
            pct = pct * firePct / 100;
        }
        if(pct >= 100) return false;
        return (e.id * 7919 & 0x7fffffff) % 100 >= pct;
    }

    void update(){
        if(!state.isGame()) return;

        //weather opacity
        int weather = Core.settings.getInt("wc-weather-opacity", 100);
        if(weather < 100){
            float max = weather / 100f;
            Groups.weather.each(w -> w.opacity = Math.min(w.opacity, max));
        }

        //full bright: turn ambient lighting off locally, put it back when the setting goes off
        if(haveSavedLighting){
            boolean full = Core.settings.getBool("wc-fullbright", false);
            state.rules.lighting = !full && savedLighting;
        }

        //core item samples, once a second
        if((sampleTimer -= Time.delta) <= 0f){
            sampleTimer = 60f;
            var core = player.team().core();
            if(core != null){
                for(Item item : content.items()){
                    IntSeq s = samples.get(item, IntSeq::new);
                    s.add(core.items.get(item));
                    if(s.size > window) s.removeIndex(0);
                }
            }
        }

        Unit u = player.unit();
        if(u == null || u.dead() || player.dead()) return;

        //auto boost: mechs that can hover lift off when the ground ahead is blocked, and land again when it's clear
        if(Core.settings.getBool("wc-autoboost", false) && u.type.canBoost && !Core.scene.hasField()){
            boolean held = Core.input.keyDown(mindustry.input.Binding.boost);
            boolean needed = blocked(u);
            player.boosting = held != needed;
        }

        //instant turn
        if(Core.settings.getBool("wc-instant-turn", false)){
            if(u.type.omniMovement || u.type.faceTarget){
                u.rotation = u.angleTo(Core.input.mouseWorldX(), Core.input.mouseWorldY());
            }else if(u.vel.len2() > 0.01f){
                u.rotation = u.vel.angle();
            }
        }
    }

    static boolean blocked(Unit u){
        Tile here = u.tileOn();
        if(here != null && (here.solid() || here.floor().isDeep() || here.legSolid())) return true;
        if(u.vel.len2() < 0.01f) return false;
        for(int i = 1; i <= 2; i++){
            Tile ahead = world.tileWorld(u.x + Mathf.cosDeg(u.vel.angle()) * tilesize * i, u.y + Mathf.sinDeg(u.vel.angle()) * tilesize * i);
            if(ahead != null && (ahead.solid() || ahead.floor().isDeep())) return true;
        }
        return false;
    }
}
