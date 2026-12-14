package wulfsclient.player;

import arc.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.core.*;
import mindustry.ctype.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.WulfsClient.*;

/** Commands typed in chat starting with "!". They run on your side only and are never sent to the server. */
public class ChatCommands extends WcModule{
    public ChatCommands(){ super("commands"); }

    @Override
    public void load(){
        command("help", "", bundle("cmd.help"), a -> {
            StringBuilder sb = new StringBuilder("[wcaccent]" + bundle("cmd.list") + "[]");
            for(WcCommand c : commands.values()) sb.append("\n[white]!").append(c.name).append(c.args.isEmpty() ? "" : " [lightgray]" + c.args).append(" [gray]- ").append(c.help);
            say(sb.toString());
        });
        command("count", "<unit>", bundle("cmd.count"), a -> {
            if(a.length == 0){ say("!count <unit>"); return; }
            UnitType type = find(Vars.content.units(), a[0]);
            if(type == null){ say("[scarlet]" + bundle("cmd.nounit") + " " + a[0]); return; }
            ObjectIntMap<mindustry.game.Team> per = new ObjectIntMap<>();
            Groups.unit.each(u -> u.type == type, u -> per.increment(u.team));
            StringBuilder sb = new StringBuilder(type.localizedName + ":");
            if(per.size == 0) sb.append(" 0");
            for(var e : per) sb.append(" [#").append(e.key.color).append("]").append(e.key.localized()).append("[white] ").append(e.value);
            say(sb.toString());
        });
        command("find", "<block>", bundle("cmd.find"), a -> {
            if(a.length == 0){ say("!find <block>"); return; }
            Block block = find(Vars.content.blocks(), a[0]);
            if(block == null){ say("[scarlet]" + bundle("cmd.noblock") + " " + a[0]); return; }
            Building closest = null;
            int count = 0;
            for(Building b : player.team().data().buildings){
                if(b.block != block) continue;
                count++;
                if(closest == null || b.dst2(player) < closest.dst2(player)) closest = b;
            }
            say(block.localizedName + ": " + count + (closest == null ? "" : ", " + bundle("cmd.nearest") + " (" + closest.tileX() + ", " + closest.tileY() + ")"));
        });
        command("history", "<x> <y>", bundle("cmd.history"), a -> {
            int x, y;
            if(a.length >= 2){ x = Strings.parseInt(a[0], -1); y = Strings.parseInt(a[1], -1); }
            else{ Tile t = world.tileWorld(wulfsclient.core.WcCursor.x(), wulfsclient.core.WcCursor.y()); if(t == null) return; x = t.x; y = t.y; }
            var list = TileHistory.at(x, y);
            if(list == null || list.isEmpty()){ say("(" + x + ", " + y + ") " + bundle("history.none")); return; }
            StringBuilder sb = new StringBuilder("(" + x + ", " + y + ")");
            for(int i = list.size - 1; i >= 0; i--) sb.append("\n").append(list.get(i).text());
            say(sb.toString());
        });
        command("ranges", "", bundle("cmd.ranges"), a -> RangeOverlay.toggle());
        command("timers", "", bundle("cmd.timers"), a -> BlockTimers.toggle());
        command("pos", "", bundle("cmd.pos"), a -> say("(" + player.tileX() + ", " + player.tileY() + ")"));
        command("clear", "", bundle("cmd.clear"), a -> {
            try{
                Seq<?> messages = Reflect.get(ui.chatfrag, "messages");
                messages.clear();
            }catch(Throwable ignored){}
        });
        command("go", "<x> <y> | <player>", bundle("cmd.go"), a -> {
            if(a.length == 0){
                var m = Markers.newest();
                if(m == null){ say("!go <x> <y> | <player>"); return; }
                Navigation.go(new arc.math.geom.Vec2(m.x * tilesize, m.y * tilesize), 1.5f, "(" + (int)m.x + ", " + (int)m.y + ")");
                say(bundle("nav.going") + " (" + (int)m.x + ", " + (int)m.y + ")");
                return;
            }
            if(a.length >= 2 && Strings.canParseInt(a[0]) && Strings.canParseInt(a[1])){
                int x = Integer.parseInt(a[0]), y = Integer.parseInt(a[1]);
                Navigation.go(new arc.math.geom.Vec2(x * tilesize, y * tilesize), 1.5f, "(" + x + ", " + y + ")");
                say(bundle("nav.going") + " (" + x + ", " + y + ")");
                return;
            }
            Player p = Navigation.findPlayer(String.join(" ", a));
            if(p == null){ say("[scarlet]" + bundle("cmd.noplayer")); return; }
            Navigation.go(p, 3f, p.coloredName());
            say(bundle("nav.going") + " " + p.coloredName());
        });
        command("follow", "<player>", bundle("cmd.follow"), a -> {
            if(a.length == 0){ say("!follow <player>"); return; }
            Player p = Navigation.findPlayer(String.join(" ", a));
            if(p == null || p == player){ say("[scarlet]" + bundle("cmd.noplayer")); return; }
            Navigation.follow(p);
            say(bundle("nav.following") + " " + p.coloredName());
        });
        command("stop", "", bundle("cmd.stop"), a -> {
            Navigation.stop();
            if(Automation.mining) Automation.setMining(false);
            if(Automation.building) Automation.setBuilding(false);
        });
        command("mine", "[items]", bundle("cmd.mine"), a -> {
            if(a.length > 0){
                Core.settings.put("wc-mine-items", String.join(",", a).toLowerCase(java.util.Locale.ROOT).replace(",,", ","));
                say(bundle("mine.items") + " " + Core.settings.getString("wc-mine-items"));
                if(!Automation.mining) Automation.setMining(true);
            }else Automation.setMining(!Automation.mining);
        });
        command("build", "", bundle("cmd.build"), a -> Automation.setBuilding(!Automation.building));
        command("fixpower", "", bundle("cmd.fixpower"), a -> Automation.fixPower());
        command("version", "", bundle("cmd.version"), a -> say("Wülfs Client " + version + " / Mindustry " + Version.buildString()));
    }

    static <T extends UnlockableContent> T find(Seq<T> all, String query){
        String q = query.toLowerCase(java.util.Locale.ROOT).replace("_", "-");
        for(T t : all) if(t.name.equals(q)) return t;
        for(T t : all) if(t.localizedName.toLowerCase(java.util.Locale.ROOT).replace(" ", "-").equals(q)) return t;
        for(T t : all) if(t.name.contains(q) || t.localizedName.toLowerCase(java.util.Locale.ROOT).contains(q.replace("-", " "))) return t;
        return null;
    }
}
