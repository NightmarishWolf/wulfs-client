package wulfsclient.player;

import arc.*;
import arc.graphics.g2d.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** Remembers who built, broke, rotated or configured each tile since you joined. */
public class TileHistory extends WcModule{
    public static final int perTile = 8;
    public static final IntMap<Seq<Entry>> log = new IntMap<>();
    static final IntMap<Block> breaking = new IntMap<>();
    /** each building's last known config, so re-sending the same value isn't logged as a change */
    static final IntMap<Object> configs = new IntMap<>();
    /** bumped on every new entry, so the hover card redraws while you look at it */
    static int changes;
    public static boolean hover;

    public TileHistory(){ super("history"); }

    @Override
    public void load(){
        hover = Core.settings.getBool("wc-history-hover", false);
        Events.on(WorldLoadEvent.class, e -> { log.clear(); breaking.clear(); configs.clear(); });

        Events.on(BlockBuildBeginEvent.class, e -> {
            if(e.breaking && e.tile != null) breaking.put(e.tile.pos(), e.tile.build instanceof mindustry.world.blocks.ConstructBlock.ConstructBuild cb ? cb.current : e.tile.block());
        });
        Events.on(BlockBuildEndEvent.class, e -> {
            if(!enabled() || e.tile == null) return;
            Tile t = e.tile.build != null ? e.tile.build.tile : e.tile;
            Block block = e.breaking ? (breaking.containsKey(e.tile.pos()) ? breaking.remove(e.tile.pos()) : e.tile.block()) : t.block();
            if(e.breaking) configs.remove(t.pos());
            else if(t.build != null) configs.put(t.pos(), t.build.config());
            add(t, e.breaking ? "broke" : "built", block, who(e.unit), e.team);
        });
        Events.on(BuildRotateEvent.class, e -> {
            if(enabled() && e.build != null) add(e.build.tile, "rotated", e.build.block, who(e.unit), e.build.team);
        });
        Events.on(ConfigEvent.class, e -> {
            if(!enabled() || e.tile == null || e.player == null) return;
            int pos = e.tile.tile.pos();
            boolean known = configs.containsKey(pos);
            Object before = configs.get(pos);
            //the game has already applied it here, so read what the block actually holds now
            Object after = e.tile.config();
            configs.put(pos, after);
            if(known && java.util.Objects.deepEquals(before, after)) return;
            add(e.tile.tile, "configured", e.tile.block, e.player.coloredName(), e.tile.team);
        });
        Events.on(BlockDestroyEvent.class, e -> {
            if(enabled() && e.tile != null && e.tile.build != null) add(e.tile.build.tile, "destroyed", e.tile.block(), "", e.tile.team());
        });

        WulfsClient.action("history", Icon.book, WcKeys.history, () -> {
            hover = !hover;
            Core.settings.put("wc-history-hover", hover);
            WulfsClient.say(WulfsClient.bundle("action.history") + ": " + (hover ? "[wcaccent]on" : "[lightgray]off"));
        });

        //hover card
        ui.hudGroup.fill(t -> {
            t.name = "wc-history-card";
            t.setFillParent(false);
            t.touchable = arc.scene.event.Touchable.disabled;
            t.visible(() -> enabled() && hover && !DebugOverlays.tileInfo && state.isGame() && !Core.scene.hasMouse() && hovered() != null);
            t.update(() -> {
                float x = Core.input.mouseX() + Scl.scl(18f), y = Core.input.mouseY() - Scl.scl(10f);
                t.pack();
                float w = t.getWidth(), h = t.getHeight();
                if(x + w > Core.graphics.getWidth()) x = Core.input.mouseX() - Scl.scl(18f) - w;
                if(y - h < 0) y = h;
                t.setPosition(x, y - h);
            });
            t.table(panelSolid, p -> {
                int[] seen = {-1};
                long[] second = {-1};
                p.update(() -> {
                    Tile tile = hovered();
                    long now = Time.millis() / 1000;
                    //redraw when you hover another tile, when something new is logged, and once a second for the "ago" times
                    if(tile == p.userObject && seen[0] == changes && second[0] == now) return;
                    p.userObject = tile;
                    seen[0] = changes;
                    second[0] = now;
                    p.clearChildren();
                    if(tile == null) return;
                    p.defaults().left();
                    p.add("[wcaccent]" + (tile.build != null ? tile.block().localizedName : tile.floor().localizedName) + " [lightgray](" + tile.x + ", " + tile.y + ")").row();
                    Seq<Entry> list = log.get(tile.pos());
                    if(list == null || list.isEmpty()) p.add("[lightgray]" + WulfsClient.bundle("history.none")).row();
                    else for(int i = list.size - 1; i >= 0; i--) p.add(list.get(i).text()).row();
                });
            }).margin(6f);
        });
    }

    static @Nullable Tile hovered(){
        Tile t = world.tileWorld(wulfsclient.core.WcCursor.x(), wulfsclient.core.WcCursor.y());
        if(t == null) return null;
        if(t.build != null) return t.build.tile;
        return log.containsKey(t.pos()) ? t : null;
    }

    static String who(@Nullable Unit unit){
        if(unit == null) return "";
        if(unit.getPlayer() != null) return unit.getPlayer().coloredName();
        return unit.type.localizedName;
    }

    static void add(Tile tile, String action, @Nullable Block block, String who, mindustry.game.Team team){
        Seq<Entry> list = log.get(tile.pos(), () -> new Seq<>(perTile));
        if(list.size >= perTile) list.remove(0);
        list.add(new Entry(action, block, who, team, Time.millis()));
        changes++;
    }

    public static @Nullable Seq<Entry> at(int x, int y){
        Tile t = world.tile(x, y);
        if(t == null) return null;
        if(t.build != null) t = t.build.tile;
        return log.get(t.pos());
    }

    public static class Entry{
        public final String action, who;
        public final @Nullable Block block;
        public final mindustry.game.Team team;
        public final long time;

        Entry(String action, @Nullable Block block, String who, mindustry.game.Team team, long time){
            this.action = action; this.block = block; this.who = who; this.team = team; this.time = time;
        }

        public String text(){
            long secs = Time.timeSinceMillis(time) / 1000;
            String ago = secs < 60 ? secs + "s" : secs < 3600 ? (secs / 60) + "m" : (secs / 3600) + "h";
            return "[lightgray]" + ago + "[] " + (who.isEmpty() ? "" : who + "[white] ") + WulfsClient.bundle("history." + action) + " " + (block == null ? "" : block.localizedName);
        }
    }
}
