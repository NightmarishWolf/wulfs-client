package wulfsclient.ui;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.Log.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;

import java.text.*;
import java.util.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/** The game log, live, inside the game: level filters, search, copy, and the last crash report. */
public class WcLogConsole extends BaseDialog{
    public static final int max = 2000;
    static final Seq<Line> lines = new Seq<>();
    static int version;
    static boolean captured;
    static final SimpleDateFormat stamp = new SimpleDateFormat("HH:mm:ss");

    final boolean[] show = {true, true, true, true}; //debug, info, warn, err
    String search = "";
    Table list;
    ScrollPane pane;
    int shownVersion = -1;
    boolean follow = true;

    public static void capture(){
        if(captured) return;
        captured = true;
        LogHandler prev = Log.logger;
        Log.logger = (level, text) -> {
            prev.log(level, text);
            synchronized(lines){
                lines.add(new Line(level, text, System.currentTimeMillis()));
                if(lines.size > max) lines.remove(0);
                version++;
            }
        };
    }

    public WcLogConsole(){
        super(WulfsClient.bundle("console"));
        addCloseButton();
        buttons.button(WulfsClient.bundle("console.copy"), Icon.copy, () -> {
            StringBuilder sb = new StringBuilder();
            synchronized(lines){ for(Line l : lines) if(visible(l)) sb.append(l.plain()).append('\n'); }
            Core.app.setClipboardText(sb.toString());
            ui.showInfoFade("@copied");
        }).size(210f, 64f);
        buttons.button(WulfsClient.bundle("console.crash"), Icon.warning, this::showCrash).size(210f, 64f);

        cont.table(panel, top -> {
            String[] names = {"debug", "info", "warn", "err"};
            for(int i = 0; i < 4; i++){
                int idx = i;
                top.button(names[i], flatText, () -> { show[idx] = !show[idx]; shownVersion = -1; })
                    .update(b -> b.setStyle(show[idx] ? flatTextOn : flatText)).size(90f, 40f).padRight(4f);
            }
            top.image(Icon.zoom).padLeft(10f).padRight(4f);
            top.field("", s -> { search = s.toLowerCase(Locale.ROOT); shownVersion = -1; }).growX().get().setMessageText(WulfsClient.bundle("console.search"));
            top.check(WulfsClient.bundle("console.follow"), true, b -> follow = b).padLeft(10f);
        }).growX().row();

        list = new Table();
        list.top().left();
        pane = new ScrollPane(list, Styles.smallPane);
        pane.setFadeScrollBars(false);
        cont.table(panel, p -> p.add(pane).grow()).grow().padTop(6f);

        update(this::refresh);
        shown(() -> shownVersion = -1);
    }

    void refresh(){
        if(shownVersion == version) return;
        shownVersion = version;
        list.clearChildren();
        synchronized(lines){
            int from = Math.max(0, lines.size - 600);
            for(int i = from; i < lines.size; i++){
                Line l = lines.get(i);
                if(!visible(l)) continue;
                Label label = new Label(l.colored(), Styles.outlineLabel);
                label.setWrap(true);
                label.setFontScale(0.85f);
                list.add(label).growX().left().padLeft(4f).row();
            }
        }
        if(follow) Core.app.post(() -> pane.setScrollYForce(pane.getMaxY()));
    }

    boolean visible(Line l){
        int idx = l.level == LogLevel.debug ? 0 : l.level == LogLevel.info ? 1 : l.level == LogLevel.warn ? 2 : l.level == LogLevel.err ? 3 : 1;
        return show[idx] && (search.isEmpty() || l.text.toLowerCase(Locale.ROOT).contains(search));
    }

    void showCrash(){
        Fi dir = dataDirectory.child("crashes");
        Fi[] files = dir.exists() ? dir.list() : new Fi[0];
        if(files.length == 0){
            ui.showInfo(WulfsClient.bundle("console.nocrash"));
            return;
        }
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        Fi f = files[0];
        BaseDialog d = new BaseDialog(f.name());
        d.addCloseButton();
        String text = f.readString();
        d.buttons.button("@copy", Icon.copy, () -> Core.app.setClipboardText(text)).size(210f, 64f);
        Label l = new Label(text, Styles.outlineLabel);
        l.setWrap(true);
        l.setFontScale(0.8f);
        d.cont.pane(Styles.smallPane, t -> t.add(l).growX().left().top()).grow();
        d.show();
    }

    static class Line{
        final LogLevel level;
        final String text;
        final long time;

        Line(LogLevel level, String text, long time){
            this.level = level; this.text = text; this.time = time;
        }

        String plain(){
            return "[" + stamp.format(new Date(time)) + "] [" + level.name().charAt(0) + "] " + Strings.stripColors(text);
        }

        String colored(){
            String c = level == LogLevel.err ? "[#e55454]" : level == LogLevel.warn ? "[wcwarn]" : level == LogLevel.debug ? "[gray]" : "[white]";
            return "[wcmoss]" + stamp.format(new Date(time)) + " " + c + text.replace("[", "[[");
        }
    }
}
