package wulfsclient;

import arc.*;
import arc.func.*;
import arc.input.*;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import wulfsclient.core.*;
import wulfsclient.player.*;
import wulfsclient.ui.*;

import java.io.*;
import arc.util.io.*;
import java.util.*;

import static mindustry.Vars.*;

/** Wülfs Client entry point. Added to the game's modules by the patched ClientLauncher. */
public class WulfsClient implements ApplicationListener{
    public static final String version = "0.7.1";
    public static WulfsClient instance;
    /** True when the client runs from the mod (Android, or an unswapped PC game) instead of from the modified game files. */
    public static boolean modMode;

    public static final Seq<WcModule> modules = new Seq<>();
    public static final Seq<WcAction> actions = new Seq<>();
    public static final OrderedMap<String, WcCommand> commands = new OrderedMap<>();
    /** Runs every frame after the game's input, so it can steer your unit. */
    public static final Seq<Runnable> lateUpdate = new Seq<>();

    /** View toggles read by the patched Renderer. */
    public static boolean hideUnits, hideBlocks;

    public static WcDock dock;
    public static WcPaletteDialog paletteDialog;
    public static WcLogConsole console;

    static boolean loaded;
    static arc.scene.ui.layout.Table rightColumn;

    /** Adds a tool panel to the column on the right edge of the HUD; panels stack and fold away when hidden. */
    public static void rightPanel(arc.func.Boolp shown, Cons<arc.scene.ui.layout.Table> builder){
        if(rightColumn == null){
            ui.hudGroup.fill(t -> {
                t.name = "wc-right";
                t.right().marginRight(4f);
                t.visible(() -> ui.hudfrag.shown && state.isGame());
                rightColumn = t.table().get();
            });
        }
        rightColumn.collapser(builder, shown).right().padBottom(6f).row();
    }

    public WulfsClient(){
        //start capturing the log as early as possible
        WcLogConsole.capture();
        Log.info("[Wülfs Client] @ starting", version);
        wulfsclient.editors.Editors.early();
        Events.on(ClientLoadEvent.class, e -> load());
    }

    void load(){
        if(loaded || headless) return;
        loaded = true;
        try{
            loadBundle();
            if(modMode) wulfsclient.core.ModHooks.install();
            wulfsclient.core.WcCursor.init();
            WcPalette.load();
            WcThemes.fill(WcThemes.theme());
            WcStyle.load();

            console = new WcLogConsole();
            paletteDialog = new WcPaletteDialog();

            modules.addAll(
                new Navigation(),
                new Automation(),
                new RangeOverlay(),
                new InfoCorner(),
                new BlockTimers(),
                new ViewToggles(),
                new TileHistory(),
                new Warnings(),
                new Tweaks(),
                new Markers(),
                new SignedChat(),
                new PlayerList(),
                new Profiler(),
                new Capture(),
                new ChatCommands(),
                new Inspector(),
                new DebugOverlays(),
                new Sandbox(),
                new wulfsclient.editors.Editors()
            );
            for(WcModule m : modules) m.load();

            action("palette", Icon.zoom, WcKeys.palette, () -> paletteDialog.show());
            action("console", Icon.terminal, WcKeys.console, () -> console.show());
            action("settings", Icon.settings, null, WulfsClient::openSettings);

            WcSettings.load();
            dock = new WcDock();
            dock.build(ui.hudGroup);

            //version tag on the main menu
            ui.menuGroup.fill(t -> {
                t.bottom().left();
                t.visible(() -> state.isMenu());
                t.add("[wcaccent]Wülfs Client[lightgray] " + version).style(mindustry.ui.Styles.outlineLabel).pad(10f);
            });

            Events.run(Trigger.update, this::updateKeys);
            Log.info("[Wülfs Client] loaded @ modules, @ commands", modules.size, commands.size);
        }catch(Throwable t){
            Log.err("[Wülfs Client] failed to load", t);
        }
    }

    void updateKeys(){
        if(Core.scene.hasField() || Core.scene.hasDialog() && !paletteDialog.isShown()) return;
        for(WcAction a : actions){
            if(a.key != null && Core.input.keyTap(a.key)) a.run.run();
        }
    }

    public static void openSettings(){
        ui.settings.show();
        Core.app.post(() -> WcSettings.openCategory());
    }

    public static WcAction action(String id, arc.scene.style.Drawable icon, @Nullable KeyBind key, Runnable run){
        WcAction a = new WcAction(id, icon, key, run);
        actions.add(a);
        return a;
    }

    public static void command(String name, String args, String help, Cons<String[]> run){
        commands.put(name, new WcCommand(name, args, help, run));
    }

    /** Called by the patched ChatFragment before a message is sent. Returns true when it was a client command. */
    public static boolean onChat(String message){
        if(!loaded || !message.startsWith("!") || message.length() < 2) return false;
        runCommand(message.substring(1));
        return true;
    }

    public static void runCommand(String line){
        String[] parts = line.trim().split("\\s+");
        WcCommand c = commands.get(parts[0].toLowerCase(Locale.ROOT));
        if(c == null){
            say("[scarlet]Unknown command [white]!" + parts[0] + "[scarlet]. Try [white]!help");
            return;
        }
        try{
            c.run.get(Arrays.copyOfRange(parts, 1, parts.length));
        }catch(Throwable t){
            say("[scarlet]!" + c.name + " failed: " + t.getMessage());
            Log.err(t);
        }
    }

    /** Filters for chat: each gets the message and returns it changed, or null to hide it (incoming only). */
    public static final Seq<arc.func.Func<String, String>> outgoingFilters = new Seq<>(), incomingFilters = new Seq<>();

    /** Called by the patched ChatFragment just before a message is sent to the server. */
    public static String outgoing(String message){
        if(!loaded) return message;
        for(var f : outgoingFilters){
            try{
                String next = f.get(message);
                if(next != null) message = next;
            }catch(Throwable t){ Log.err(t); }
        }
        return message;
    }

    /** Called by the patched ChatFragment for every message added to the chat box. */
    public static String incoming(String message){
        if(!loaded || message == null) return message;
        for(var f : incomingFilters){
            try{
                message = f.get(message);
                if(message == null) return null;
            }catch(Throwable t){ Log.err(t); }
        }
        return message;
    }

    /** A local message only you see. */
    public static void say(String text){
        String msg = "[wcaccent][Wülfs][] " + text;
        if(ui.chatfrag != null) ui.chatfrag.addMessage(msg);
        if(!net.active()) ui.hudfrag.showToast(Icon.chat, text);
        Log.info("[Wülfs] @", Strings.stripColors(text));
    }

    public static String bundle(String key){
        return Core.bundle.get("wc." + key, key);
    }

    /** Hook for the patched Renderer. */
    public static boolean skipDraw(Drawc d){
        if(hideUnits && d instanceof Unit) return true;
        return d instanceof EffectState e && (Tweaks.effectPct < 100 || Tweaks.firePct < 100) && Tweaks.skipEffect(e);
    }

    static void loadBundle(){
        try(InputStream in = WulfsClient.class.getResourceAsStream("/wulfsclient/bundle.properties")){
            if(in == null) return;
            PropertiesUtils.load(Core.bundle.getProperties(), new InputStreamReader(in, "UTF-8"));
        }catch(Exception e){
            Log.err("[Wülfs Client] bundle", e);
        }
    }

    @Override
    public void update(){
        if(!loaded) return;
        for(Runnable r : lateUpdate){
            try{ r.run(); }catch(Throwable t){ Log.err("[Wülfs Client] update", t); }
        }
    }

    public static class WcAction{
        public final String id;
        public final arc.scene.style.Drawable icon;
        public final @Nullable KeyBind key;
        public final Runnable run;

        WcAction(String id, arc.scene.style.Drawable icon, @Nullable KeyBind key, Runnable run){
            this.id = id; this.icon = icon; this.key = key; this.run = run;
        }

        public String name(){ return bundle("action." + id); }
        public String description(){ return Core.bundle.get("wc.action." + id + ".description", ""); }
    }

    public static class WcCommand{
        public final String name, args, help;
        public final Cons<String[]> run;

        WcCommand(String name, String args, String help, Cons<String[]> run){
            this.name = name; this.args = args; this.help = help; this.run = run;
        }
    }
}
