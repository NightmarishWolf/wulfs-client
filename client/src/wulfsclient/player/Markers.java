package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import wulfsclient.*;
import wulfsclient.core.*;

import java.util.regex.*;

import static mindustry.Vars.*;

/**
 * Map markers. Press the marker key to drop one at the cursor, or type !mark [text] to drop one and share it in chat.
 * Any "(x, y)" coordinates someone posts in chat also become a marker, so other players don't need the client
 * for you to see where they mean. Markers off screen get an arrow at the screen edge; they fade after a while
 * unless pinned. !go with no arguments goes to the newest marker.
 */
public class Markers extends WcModule{
    public static final Seq<Marker> markers = new Seq<>();
    static final Pattern coords = Pattern.compile("\\((\\d{1,4}),\\s?(\\d{1,4})\\)");
    static final float life = 60f * 90f;

    public Markers(){ super("markers"); }

    @Override
    public void load(){
        WulfsClient.action("marker", Icon.mapSmall, WcKeys.marker, () -> {
            if(!state.isGame()) return;
            add(wulfsclient.core.WcCursor.x() / tilesize, wulfsclient.core.WcCursor.y() / tilesize, "", player.color, true);
        });
        WulfsClient.command("mark", "[text]", WulfsClient.bundle("cmd.mark"), a -> {
            int x = Math.round(wulfsclient.core.WcCursor.x() / tilesize), y = Math.round(wulfsclient.core.WcCursor.y() / tilesize);
            String text = String.join(" ", a);
            add(x, y, text, player.color, true);
            if(net.active()) Call.sendChatMessage("(" + x + ", " + y + ")" + (text.isEmpty() ? "" : " " + text));
        });
        WulfsClient.command("marks", "[clear]", WulfsClient.bundle("cmd.marks"), a -> {
            if(a.length > 0 && a[0].equalsIgnoreCase("clear")){
                markers.clear();
                WulfsClient.say(WulfsClient.bundle("marks.cleared"));
                return;
            }
            if(markers.isEmpty()){ WulfsClient.say(WulfsClient.bundle("marks.none")); return; }
            StringBuilder sb = new StringBuilder();
            for(Marker m : markers) sb.append("\n(").append((int)m.x).append(", ").append((int)m.y).append(") ").append(m.text);
            WulfsClient.say(WulfsClient.bundle("marks.list") + sb);
        });

        //coordinates in incoming chat become markers
        WulfsClient.incomingFilters.add(msg -> {
            if(!enabled() || !Core.settings.getBool("wc-chat-markers", true) || !state.isGame() || msg.startsWith("[wcaccent][Wülfs]")) return msg;
            Matcher m = coords.matcher(Strings.stripColors(msg));
            while(m.find()){
                int x = Integer.parseInt(m.group(1)), y = Integer.parseInt(m.group(2));
                if(x >= world.width() || y >= world.height()) continue;
                String text = Strings.stripColors(msg);
                int colon = text.indexOf(':');
                String who = colon > 0 && colon < 40 ? text.substring(0, colon).replace("[", "").replace("]", "").trim() : "";
                add(x, y, who, Color.white, false);
            }
            return msg;
        });

        Events.on(ResetEvent.class, e -> markers.clear());
        Events.run(Trigger.draw, () -> {
            if(enabled() && state.isGame()) draw();
        });
        Events.run(Trigger.update, () -> {
            if(state.isPaused()) return;
            markers.removeAll(m -> !m.pinned && (m.age += Time.delta) > life);
        });
    }

    public static void add(float x, float y, String text, Color color, boolean own){
        //a marker on the same spot replaces the old one
        markers.removeAll(m -> Mathf.dst(m.x, m.y, x, y) < 1.5f);
        Marker m = new Marker();
        m.x = x;
        m.y = y;
        m.text = text;
        m.color = color.cpy();
        m.own = own;
        markers.add(m);
        if(markers.size > 30) markers.remove(0);
    }

    public static @Nullable Marker newest(){
        return markers.isEmpty() ? null : markers.peek();
    }

    void draw(){
        Draw.z(Layer.overlayUI + 1f);
        Rect view = Core.camera.bounds(Tmp.r1);
        for(Marker m : markers){
            float wx = m.x * tilesize, wy = m.y * tilesize;
            float fade = m.pinned ? 1f : Mathf.clamp((life - m.age) / 120f);
            float pulse = Mathf.absin(Time.time, 6f, 1.5f);
            Draw.color(Pal.gray, fade);
            Lines.stroke(3f);
            Lines.poly(wx, wy, 4, 6f + pulse, 0f);
            Draw.color(m.color, fade);
            Lines.stroke(1.5f);
            Lines.poly(wx, wy, 4, 6f + pulse, 0f);
            Fill.square(wx, wy, 1.5f, 45f);
            Lines.line(wx, wy + 8f + pulse, wx, wy + 16f);

            if(!m.text.isEmpty()) text(m.text, wx, wy + 22f, fade);

            //off screen: an arrow at the edge pointing to it
            if(!view.contains(wx, wy)){
                float cx = Core.camera.position.x, cy = Core.camera.position.y;
                float ang = Angles.angle(cx, cy, wx, wy);
                float hw = view.width / 2f - 14f, hh = view.height / 2f - 14f;
                float dx = Mathf.cosDeg(ang), dy = Mathf.sinDeg(ang);
                float scale = Math.min(Math.abs(hw / (dx == 0 ? 0.0001f : dx)), Math.abs(hh / (dy == 0 ? 0.0001f : dy)));
                float ax = cx + dx * scale, ay = cy + dy * scale;
                Draw.color(Pal.gray, fade);
                Fill.poly(ax, ay, 3, 7f, ang);
                Draw.color(m.color, fade);
                Fill.poly(ax, ay, 3, 5f, ang);
                text((int)(Mathf.dst(cx, cy, wx, wy) / tilesize) + "", ax - dx * 12f, ay - dy * 12f, fade);
            }
        }
        Draw.reset();
    }

    static void text(String text, float x, float y, float alpha){
        Font font = Fonts.outline;
        boolean ints = font.usesIntegerPositions();
        font.setUseIntegerPositions(false);
        font.getData().setScale(0.25f / Scl.scl(1f));
        font.setColor(1f, 1f, 1f, alpha);
        font.draw(text, x, y, 0, Align.center, false);
        font.setColor(Color.white);
        font.getData().setScale(1f);
        font.setUseIntegerPositions(ints);
    }

    public static class Marker{
        public float x, y, age;
        public String text = "";
        public Color color = Color.white;
        public boolean own, pinned;
    }
}
