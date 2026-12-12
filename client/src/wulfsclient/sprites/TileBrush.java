package wulfsclient.sprites;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import wulfsclient.sprites.Slots.*;

import static mindustry.Vars.*;

/** In-game brush for painting the test floors / walls / overlays / props onto the current map (singleplayer only). */
public class TileBrush{
    public boolean active, erase, panMode;
    public int size = 1;
    public @Nullable Slot selected;
    /** tile pos -> {floor, overlay, block} ids before the first paint, so painting can be undone. */
    final IntMap<int[]> originals = new IntMap<>();
    int lastX = -1, lastY = -1;
    boolean painting;

    public void build(){
        Element catcher = new Element(){
            @Override
            public void act(float delta){
                super.act(delta);
                if(parent != null) setBounds(0, 0, parent.getWidth(), parent.getHeight());
            }

            @Override
            public void draw(){
                if(selected == null) return;
                //brush outline under the cursor (desktop)
                if(mobile) return;
                Vec2 w = Core.input.mouseWorld();
                Tile t = world.tileWorld(w.x, w.y);
                if(t == null) return;
                Vec2 s = Core.camera.project(Tmp.v2.set(t.worldx(), t.worldy()));
                float tile = tilesize * renderer.getDisplayScale();
                int lo = -((size - 1) / 2);
                Draw.color(erase ? Pal.remove : Pal.accent, 0.8f);
                Lines.stroke(2f);
                Lines.rect(s.x + (lo - 0.5f) * tile, s.y + (lo - 0.5f) * tile, size * tile, size * tile);
                Draw.reset();
            }
        };
        catcher.touchable(() -> active && !panMode && state.isGame() && selected != null ? Touchable.enabled : Touchable.disabled);
        catcher.visible(() -> active && state.isGame());
        catcher.addListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(pointer != 0 || button == KeyCode.mouseRight || button == KeyCode.mouseMiddle) return false;
                painting = true;
                lastX = lastY = -1;
                paintAt(event.stageX, event.stageY);
                return true;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                if(pointer == 0 && painting) paintAt(event.stageX, event.stageY);
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(pointer == 0) painting = false;
            }
        });
        ui.hudGroup.addChildAt(0, catcher);

        ui.hudGroup.fill(full -> {
            full.bottom();
            full.visible(() -> active && state.isGame() && ui.hudfrag.shown);
            full.table(Styles.black8, t -> {
                t.margin(6f);
                t.defaults().pad(2f);
                t.table(top -> {
                    top.add("[accent]Paint test tiles").padRight(10f);
                    top.button(Icon.pencil, Styles.clearNoneTogglei, () -> erase = false).checked(b -> !erase).size(44f).tooltip("Paint");
                    top.button(Icon.eraser, Styles.clearNoneTogglei, () -> erase = true).checked(b -> erase).size(44f).tooltip("Erase (restores what was there)");
                    top.button(Icon.move, Styles.clearNoneTogglei, () -> panMode = !panMode).checked(b -> panMode).size(44f).tooltip("Pan the camera instead of painting");
                    top.button(b -> b.label(() -> size + "x" + size), Styles.cleart, () -> size = size >= 5 ? 1 : size == 1 ? 2 : size == 2 ? 3 : 5).size(54f, 44f).tooltip("Brush size");
                    top.button(Icon.undo, Styles.cleari, this::restoreAll).size(44f).tooltip("Restore every painted tile");
                    top.button(Icon.edit, Styles.cleari, () -> {
                        toggle(false);
                        if(selected != null && !selected.assigned().isEmpty()){
                            Sprites.editor.open(selected.assigned(), selected.w, selected.h);
                        }else{
                            Sprites.editor.show();
                        }
                    }).size(44f).tooltip("Open the sprite editor");
                    top.button(Icon.cancel, Styles.cleari, () -> toggle(false)).size(44f).tooltip("Close");
                }).row();
                t.pane(Styles.noBarPane, row -> {
                    row.left();
                    for(Slot s : Slots.all){
                        if(!s.isEnvironment()) continue;
                        row.button(b -> {
                            b.image(s.block.uiIcon).size(36f).scaling(Scaling.fit);
                        }, Styles.clearNoneTogglei, () -> { selected = s; erase = false; }).checked(b -> selected == s).size(48f).tooltip(tt -> tt.background(Styles.black8).margin(4f).label(() -> s.label + (s.assigned().isEmpty() ? " (placeholder)" : ": " + s.assigned())));
                    }
                }).maxWidth(Math.min(640f, Core.graphics.getWidth() / Scl.scl() - 20f)).height(56f).with(p -> p.setScrollingDisabled(false, true));
                t.row();
                t.label(() -> selected == null ? "[lightgray]Pick a tile above, then tap/drag on the map" :
                    "[lightgray]" + selected.label + (selected.assigned().isEmpty() ? " [gray](placeholder)" : "[]: [white]" + selected.assigned())).padTop(2f);
            }).padBottom(Core.graphics.isPortrait() ? 140f : 6f);
        });
    }

    public void toggle(boolean on){
        if(on && !Slots.available()){
            Sprites.provingNotice();
            return;
        }
        if(on && net.client()){
            ui.showInfo("Painting test tiles only works in singleplayer or when hosting.");
            return;
        }
        active = on;
        if(on && selected == null){
            selected = Slots.all.find(Slot::isEnvironment);
        }
    }

    public void reset(){
        originals.clear();
    }

    void paintAt(float sx, float sy){
        Vec2 w = Core.input.mouseWorld(sx, sy);
        int tx = mindustry.core.World.toTile(w.x), ty = mindustry.core.World.toTile(w.y);
        if(tx == lastX && ty == lastY) return;
        if(lastX != -1){
            //fill the gap when dragging fast
            int fx = lastX, fy = lastY;
            SpriteUtil.line(fx, fy, tx, ty, this::paintSquare);
        }else{
            paintSquare(tx, ty);
        }
        lastX = tx; lastY = ty;
    }

    void paintSquare(int cx, int cy){
        int lo = -((size - 1) / 2);
        for(int x = 0; x < size; x++){
            for(int y = 0; y < size; y++){
                Tile t = world.tile(cx + lo + x, cy + lo + y);
                if(t != null) paint(t);
            }
        }
    }

    void paint(Tile t){
        if(selected == null) return;
        int pos = t.pos();
        if(erase){
            int[] o = originals.remove(pos);
            if(o == null) return;
            restore(t, o);
            return;
        }
        if(!originals.containsKey(pos)){
            originals.put(pos, new int[]{t.floor().id, t.overlay().id, t.build == null ? t.block().id : -1});
        }
        Block b = selected.block;
        switch(selected.kind){
            case floor -> { if(t.floor() != b) t.setFloor(b.asFloor()); }
            case overlay -> { if(t.overlay() != b) t.setOverlay(b); }
            case wall, prop -> { if(t.build == null && t.block() != b) t.setBlock(b); }
            default -> {}
        }
    }

    void restore(Tile t, int[] o){
        Block floor = content.block(o[0]), overlay = content.block(o[1]);
        if(floor instanceof Floor f && t.floor() != f) t.setFloor(f);
        if(overlay != null && t.overlay() != overlay) t.setOverlay(overlay);
        if(o[2] >= 0 && t.build == null){
            Block b = content.block(o[2]);
            if(b != null && t.block() != b) t.setBlock(b);
        }
    }

    public void restoreAll(){
        for(var e : originals){
            Tile t = world.tile(e.key);
            if(t != null) restore(t, e.value);
        }
        originals.clear();
    }

}
