package wulfsclient.mapping;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.mapping.tools.*;

import static mindustry.Vars.*;

/** Saved stamps: pieces of map you can place again (from the selection's "Save as stamp"). */
public class Stamps{

    public static void show(){
        BaseDialog d = new BaseDialog("@wme.stamps");
        Seq<Texture> textures = new Seq<>();
        d.addCloseButton();
        d.hidden(() -> textures.each(Texture::dispose));
        Runnable[] rebuild = {null};
        rebuild[0] = () -> {
            textures.each(Texture::dispose);
            textures.clear();
            d.cont.clear();
            Fi[] files = Clip.dir().seq().select(f -> f.extEquals("wstamp")).toArray(Fi.class);
            if(files.length == 0){
                d.cont.add("@wme.stamps.none").wrap().width(400f).color(Color.lightGray);
                return;
            }
            d.cont.pane(p -> {
                int cols = Math.max(1, (int)(Core.graphics.getWidth() / arc.scene.ui.layout.Scl.scl(230f)) - 1);
                int i = 0;
                for(Fi f : files){
                    Clip c;
                    try{
                        c = Clip.read(f);
                    }catch(Throwable e){
                        Log.err(e);
                        continue;
                    }
                    Pixmap pm = c.pixmap(1f);
                    Texture tex = new Texture(pm);
                    pm.dispose();
                    textures.add(tex);
                    Clip fc = c;
                    p.table(Tex.pane, t -> {
                        float scale = 180f / Math.max(fc.w, fc.h);
                        t.image(new arc.graphics.g2d.TextureRegion(tex)).size(fc.w * scale, fc.h * scale).pad(4).row();
                        t.add(f.nameWithoutExtension()).wrap().width(190f).center().row();
                        t.add(fc.w + " × " + fc.h).color(Color.lightGray).row();
                        t.table(b -> {
                            b.defaults().size(46f).pad(2);
                            b.button(Icon.paste, Styles.cleari, () -> {
                                Actions.clipboard = fc;
                                Hooks.select(Hooks.tool(StampTool.class));
                                d.hide();
                            }).tooltip("@wme.stamps.use");
                            b.button(Icon.edit, Styles.cleari, () -> ui.showTextInput("@wme.stamps.rename", "@name", 40, f.nameWithoutExtension(), name -> {
                                f.moveTo(f.sibling(name.replaceAll("[^\\w\\- ]", "_") + ".wstamp"));
                                rebuild[0].run();
                            })).tooltip("@wme.stamps.rename");
                            b.button(Icon.trash, Styles.cleari, () -> ui.showConfirm("@confirm", Core.bundle.format("wme.stamps.delete", f.nameWithoutExtension()), () -> {
                                f.delete();
                                rebuild[0].run();
                            })).tooltip("@wme.stamps.deletebutton");
                        });
                    }).width(220f).pad(4).top();
                    if(++i % cols == 0) p.row();
                }
            }).grow();
        };
        d.shown(rebuild[0]);
        d.show();
    }
}
