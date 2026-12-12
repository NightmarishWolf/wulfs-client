package wulfsclient.ui;

import arc.*;
import arc.input.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;
import wulfsclient.WulfsClient.*;

import java.util.*;

import static wulfsclient.ui.WcPalette.*;

/** Search every client tool and command by name. Type "!" to run a chat command directly. */
public class WcPaletteDialog extends BaseDialog{
    TextField field;
    Table results;
    String query = "";
    final Seq<Runnable> hits = new Seq<>();

    public WcPaletteDialog(){
        super("");
        titleTable.remove();
        cont.top();
        cont.table(panelSolid, t -> {
            t.image(Icon.zoom).padRight(8f);
            field = t.field("", s -> { query = s; rebuild(); }).growX().height(48f).get();
            field.setMessageText(WulfsClient.bundle("palette.hint"));
        }).width(560f).padTop(80f).row();
        results = new Table();
        cont.table(panelSolid, t -> t.pane(Styles.smallPane, results).maxHeight(420f).grow()).width(560f).row();

        field.keyDown(KeyCode.enter, this::runFirst);
        keyDown(KeyCode.escape, this::hide);
        closeOnBack();

        shown(() -> {
            field.setText("");
            query = "";
            rebuild();
            Core.scene.setKeyboardFocus(field);
        });
    }

    void runFirst(){
        if(query.startsWith("!")){
            hide();
            WulfsClient.runCommand(query.substring(1));
        }else if(hits.any()){
            Runnable r = hits.first();
            hide();
            r.run();
        }
    }

    void rebuild(){
        results.clearChildren();
        hits.clear();
        String q = query.toLowerCase(Locale.ROOT).trim();
        results.defaults().growX().height(54f).padBottom(2f);

        if(q.startsWith("!")){
            String name = q.substring(1).split("\\s+")[0];
            for(WcCommand c : WulfsClient.commands.values()){
                if(!c.name.startsWith(name)) continue;
                Runnable r = () -> WulfsClient.runCommand(query.substring(1));
                row(Icon.chat, "!" + c.name + " " + c.args, c.help, () -> {
                    if(c.args.isEmpty()) r.run();
                    else{ field.setText("!" + c.name + " "); field.setCursorPosition(field.getText().length()); query = field.getText(); show(); }
                });
            }
            return;
        }

        for(WcAction a : WulfsClient.actions){
            if(!q.isEmpty() && !a.name().toLowerCase(Locale.ROOT).contains(q) && !a.id.contains(q)) continue;
            String key = a.key == null ? "" : a.key.value.key.toString();
            row(a.icon, a.name() + (key.isEmpty() ? "" : "  [gray]" + key), a.description(), a.run);
        }
        for(WcCommand c : WulfsClient.commands.values()){
            if(q.isEmpty() || !c.name.contains(q)) continue;
            row(Icon.chat, "!" + c.name + " [lightgray]" + c.args, c.help, () -> {
                if(c.args.isEmpty()) WulfsClient.runCommand(c.name);
                else{ field.setText("!" + c.name + " "); field.setCursorPosition(field.getText().length()); query = field.getText(); show(); }
            });
        }
    }

    void row(arc.scene.style.Drawable icon, String name, String desc, Runnable run){
        hits.add(run);
        results.button(b -> {
            b.left();
            b.image(icon).size(26f).padRight(10f);
            b.table(t -> {
                t.left();
                t.add(name).left().row();
                if(!desc.isEmpty()) t.add("[gray]" + desc).fontScale(0.8f).left();
            }).growX();
        }, flatText, () -> { hide(); run.run(); }).row();
    }
}
