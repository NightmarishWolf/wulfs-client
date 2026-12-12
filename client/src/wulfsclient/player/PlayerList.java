package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/**
 * A fuller player list: team, unit, position, whether they sign their chat with Wülfs Client, and buttons to
 * follow, watch, mark, mute, or copy their name and id.
 */
public class PlayerList extends WcModule{
    public static final ObjectSet<String> muted = new ObjectSet<>();
    public static @Nullable Player watching;
    static boolean detachedBefore;
    BaseDialog dialog;
    Table list;
    float refresh;

    public PlayerList(){ super("players"); }

    @Override
    public void load(){
        dialog = new BaseDialog(WulfsClient.bundle("players.title"));
        dialog.addCloseButton();
        list = new Table();
        dialog.cont.pane(list).grow();
        dialog.cont.update(() -> {
            if((refresh -= Time.delta) <= 0f){
                refresh = 30f;
                rebuild();
            }
        });
        dialog.shown(this::rebuild);

        WulfsClient.action("players", Icon.players, WcKeys.players, () -> {
            if(state.isGame()) dialog.show();
        });

        //hide chat from muted players
        WulfsClient.incomingFilters.add(msg -> {
            if(muted.isEmpty()) return msg;
            String plain = Strings.stripColors(msg);
            int colon = plain.indexOf(':');
            if(colon <= 0 || colon > 48) return msg;
            String name = plain.substring(0, colon).replace("[", "").replace("]", "").trim();
            return muted.contains(name) ? null : msg;
        });

        WulfsClient.lateUpdate.add(() -> {
            if(watching == null) return;
            if(!state.isGame() || !Groups.player.contains(p -> p == watching) || Core.input.keyTap(arc.input.KeyCode.escape)){
                stopWatching();
                return;
            }
            Core.camera.position.set(watching.x, watching.y);
        });
        Events.on(ResetEvent.class, e -> stopWatching());
    }

    public static void watch(Player p){
        if(watching == null) detachedBefore = Core.settings.getBool("detach-camera", false);
        watching = p;
        Core.settings.put("detach-camera", true);
        WulfsClient.say(WulfsClient.bundle("players.watching") + " " + p.coloredName() + "[] " + WulfsClient.bundle("players.watchstop"));
    }

    public static void stopWatching(){
        if(watching == null) return;
        watching = null;
        Core.settings.put("detach-camera", detachedBefore);
    }

    void rebuild(){
        list.clear();
        list.defaults().pad(3f).left();
        Seq<Player> players = Groups.player.copy(new Seq<>());
        players.sort(Structs.comps(Structs.comparing(p -> p.team().id), Structs.comparing(p -> Strings.stripColors(p.name))));
        boolean ids = Core.settings.getBool("wc-players-ids", true);
        for(Player p : players){
            String name = Strings.stripColors(p.name).trim();
            list.table(panel, row -> {
                row.margin(6f);
                row.left().defaults().padRight(8f);
                row.image(Tex.whiteui).color(p.team().color).size(6f, 36f);
                Unit u = p.unit();
                if(u != null && !p.dead()) row.image(u.type.uiIcon).size(32f);
                else row.add("-").width(32f);
                row.table(info -> {
                    info.left();
                    String signed = SignedChat.byName.containsKey(name) ? "[wcaccent]" + Iconc.ok + " " : "";
                    info.add(signed + p.coloredName() + (p.admin ? " [lightgray](" + WulfsClient.bundle("players.admin") + ")" : "") + (p == player ? " [lightgray](" + WulfsClient.bundle("players.you") + ")" : "")).left().row();
                    info.add("[lightgray]" + p.team().localized() + "  (" + p.tileX() + ", " + p.tileY() + ")" + (ids ? "  id " + p.id : "") + (muted.contains(name) ? "  [wcwarn]" + WulfsClient.bundle("players.muted") : "")).left();
                }).width(360f);

                if(p != player){
                    button(row, Icon.right, "players.follow", () -> { Navigation.follow(p); dialog.hide(); });
                    button(row, Icon.eyeSmall, "players.watch", () -> { watch(p); dialog.hide(); });
                    button(row, Icon.mapSmall, "players.mark", () -> Markers.add(p.x / tilesize, p.y / tilesize, name, p.color, true));
                    button(row, muted.contains(name) ? Icon.chat : Icon.cancel, muted.contains(name) ? "players.unmute" : "players.mute", () -> {
                        if(!muted.add(name)) muted.remove(name);
                        rebuild();
                    });
                }
                button(row, Icon.copy, "players.copy", () -> {
                    Core.app.setClipboardText(ids ? name + " (id " + p.id + ")" : name);
                    ui.showInfoFade("@copied");
                });
            }).growX().row();
        }
        if(players.isEmpty()) list.add(WulfsClient.bundle("players.none")).color(Color.lightGray);
    }

    static void button(Table row, arc.scene.style.Drawable icon, String tip, Runnable run){
        ImageButton b = row.button(icon, Styles.cleari, run).size(40f).get();
        b.addListener(new Tooltip(t -> t.background(Styles.black8).margin(4f).add(WulfsClient.bundle(tip))));
    }
}
