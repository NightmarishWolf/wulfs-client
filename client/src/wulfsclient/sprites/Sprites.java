package wulfsclient.sprites;

import arc.*;
import arc.scene.ui.layout.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;

import static mindustry.Vars.*;

/** The sprite editor, built into the client. Test blocks and tiles come from the separate Wülfs Proving Grounds mod. */
public class Sprites{
    public static SpriteEditorDialog editor;
    public static TileBrush brush;
    /** Set after "Peek": shows a big "back to editor" button in the HUD. */
    public static boolean showReturnButton;

    public static void load(){
        Slots.init();
        editor = new SpriteEditorDialog();
        brush = new TileBrush();
        brush.build();

        ui.hudGroup.fill(t -> {
            t.top();
            t.visible(() -> showReturnButton && state.isGame() && ui.hudfrag.shown);
            t.button(WulfsClient.bundle("sprites.back"), Icon.pencil, Styles.flatt, () -> {
                showReturnButton = false;
                editor.show();
            }).size(280f, 56f).padTop(80f);
        });

        ui.menufrag.addButton(WulfsClient.bundle("action.sprites"), Icon.pencil, Sprites::open);
        Events.fire(new ResizeEvent());
        addMapEditorButton();

        Events.on(WorldLoadEvent.class, e -> brush.reset());
        Events.on(StateChangeEvent.class, e -> {
            if(e.to == mindustry.core.GameState.State.menu){
                showReturnButton = false;
                brush.toggle(false);
            }
        });
    }

    public static void open(){
        showReturnButton = false;
        if(editor.name == null) editor.openLast(); else editor.show();
    }

    public static void toggleBrush(){
        brush.toggle(!brush.active);
    }

    /** Called by the Proving Grounds mod (by reflection) when a test block is tapped. */
    public static void configure(mindustry.gen.Building build, Table table){
        Slots.Slot slot = Slots.of(build.block);
        if(slot == null) return;
        table.background(Styles.black6);
        table.button(Icon.pencil, Styles.cleari, 40f, () -> {
            String n = slot.assigned();
            if(n.isEmpty()){
                //start from the placeholder so the block doesn't vanish
                n = SpriteLibrary.unique("my-" + slot.id);
                SpriteLibrary.save(n, SpriteUtil.copy(slot.original[0]));
            }
            editor.open(n, slot.w, slot.h);
            Slots.assign(slot, n);
            build.deselect();
        }).size(50f).tooltip(WulfsClient.bundle("sprites.draw"));
        table.button(Icon.list, Styles.cleari, 40f, () -> {
            editor.pickSprite(WulfsClient.bundle("sprites.pick") + " " + slot.label + "?", new int[]{slot.w, slot.h}, false, n -> Slots.assign(slot, n));
            build.deselect();
        }).size(50f).tooltip(WulfsClient.bundle("sprites.library"));
        table.button(Icon.cancel, Styles.cleari, 40f, () -> {
            Slots.assign(slot, "");
            build.deselect();
        }).size(50f).tooltip(WulfsClient.bundle("sprites.placeholder"));
    }

    /** Explains that test blocks and tiles live in a separate mod, and why. */
    public static void provingNotice(){
        BaseDialog d = new BaseDialog(WulfsClient.bundle("proving.title"));
        d.cont.table(t -> {
            t.image(Icon.box).size(64f).padBottom(10f).row();
            t.add(WulfsClient.bundle("proving.need")).wrap().width(560f).padBottom(12f).row();
            t.add("[wcaccent]" + WulfsClient.bundle("proving.whytitle")).left().growX().row();
            t.add("[lightgray]" + WulfsClient.bundle("proving.why")).wrap().width(560f).padBottom(12f).row();
            t.add("[lightgray]" + WulfsClient.bundle("proving.how")).wrap().width(560f).row();
        });
        d.addCloseButton();
        d.buttons.button(WulfsClient.bundle("proving.mods"), Icon.book, () -> { d.hide(); ui.mods.show(); }).size(210f, 64f);
        d.show();
    }

    /** Adds "Sprite Editor" to the map editor's menu, so test floors can be redrawn while mapping. */
    static void addMapEditorButton(){
        try{
            BaseDialog menu = arc.util.Reflect.get(mindustry.editor.MapEditorDialog.class, ui.editor, "menu");
            menu.shown(() -> {
                if(menu.cont.find("wc-sprites-button") != null) return;
                menu.cont.row();
                menu.cont.button(WulfsClient.bundle("action.sprites"), Icon.pencil, () -> {
                    menu.hide();
                    open();
                }).name("wc-sprites-button").size(370f, 60f).padTop(4f);
            });
        }catch(Throwable t){
            arc.util.Log.err("[Wülfs Client] Could not add the sprite editor to the map editor menu", t);
        }
    }
}
