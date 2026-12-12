package wulfsclient.sprites;

import arc.*;
import arc.files.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.Dialog.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.ctype.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.FileChooser;
import mindustry.ui.dialogs.*;
import wulfsclient.sprites.PixelCanvas.*;
import wulfsclient.sprites.Slots.*;
import wulfsclient.sprites.SpriteDoc.*;
import wulfsclient.sprites.SpriteDoc.Layer;

import static mindustry.Vars.*;

public class SpriteEditorDialog extends BaseDialog{
    static final int[] defaultPalette = {
        0x000000ff, 0x2a2a32ff, 0x4a4b53ff, 0x6e7080ff, 0x989aa4ff, 0xc0c7cbff, 0xffffffff,
        0xffd37fff, 0xeab678ff, 0xd4816bff, 0x84f491ff, 0x8ca9e8ff, 0xf25555ff, 0x404049ff,
        0x3d2b1fff, 0x5e4330ff, 0x7d5a3cff, 0xa07650ff, 0x2e4a2aff, 0x4b6e3cff, 0x6f9a4eff,
        0x9ac46aff, 0x2a3a5cff, 0x3f5f8fff, 0x5f8fc0ff, 0x9fc4e8ff, 0x5c1f1fff, 0x8f2f2fff,
        0xc04a3aff, 0xe87a5aff, 0x7a5c1fff, 0xb08a2eff, 0xe0b84aff, 0xffe07aff, 0x3d2a5cff,
        0x5f3f8fff, 0x8f5fc0ff, 0xc49fe8ff,
    };
    /** Mindustry's block outline colour. */
    static final Color mindustryOutline = Color.valueOf("404049");

    //clipboard (shared between sprites)
    static @Nullable Pixmap clip;
    static @Nullable boolean[] clipMask;
    static int clipX, clipY;

    public String name;
    public PixelCanvas canvas;
    public boolean docked;
    boolean checkTones = true, tiledPreview;
    Label toneLabel;
    Table usedTable, customTable, rampTable, layersTable, optionsTable;
    TextField hexField;
    final Seq<Color> custom = new Seq<>();
    final Seq<Color> defaults = new Seq<>();
    DialogStyle fullStyle, dockStyle;

    public SpriteEditorDialog(){
        super("Sprite Editor");
        shouldPause = false;
        for(int v : defaultPalette) defaults.add(new Color(v));
        loadCustomPalette();

        shown(this::rebuild);
        resized(() -> { if(isShown()) rebuild(); });
        hidden(this::flush);

        keyDown(this::handleKey);
    }

    SpriteDoc doc(){
        return canvas.doc;
    }

    /** The open sprite was deleted: switch the editor to another sprite (or a fresh one) right away, so nothing points at the deleted file. */
    void switchAfterDelete(){
        Seq<String> all = SpriteLibrary.list();
        String next = all.isEmpty() ? SpriteLibrary.unique("my-sprite") : all.first();
        if(SpriteLibrary.get(next) == null) SpriteLibrary.save(next, new Pixmap(32, 32));
        name = next;
        Core.settings.put("wse-last", next);
        pendingDoc = null;
        SpriteDoc d = SpriteDoc.load(next, SpriteLibrary.get(next));
        if(canvas == null) canvas = new PixelCanvas(d);
        else canvas.setDoc(d, true);
        if(isShown()) rebuild();
        Core.app.post(() -> Core.app.post(canvas::fit));
    }

    // ---------------------------------------------------------------- keys

    void handleKey(KeyCode key){
        if(key == KeyCode.back){
            hide();
            return;
        }
        if(canvas == null || Core.scene.getKeyboardFocus() instanceof TextField) return;
        boolean ctrl = Core.input.keyDown(KeyCode.controlLeft) || Core.input.keyDown(KeyCode.controlRight);
        boolean shift = Core.input.keyDown(KeyCode.shiftLeft) || Core.input.keyDown(KeyCode.shiftRight);
        if(key == KeyCode.escape){
            if(doc().floating != null || doc().sel != null) deselect(); else hide();
            return;
        }
        if(ctrl){
            switch(key){
                case z -> { if(shift) canvas.redo(); else canvas.undo(); refreshAfterStroke(); }
                case y -> { canvas.redo(); refreshAfterStroke(); }
                case c -> copy();
                case x -> cut();
                case v -> paste();
                case a -> selectAll();
                case d -> deselect();
                case i -> { if(shift) invertSelection(); }
                case s -> { flush(); ui.showInfoFade("Saved " + name); }
                default -> {}
            }
            return;
        }
        switch(key){
            case b -> setTool(Tool.pencil);
            case e -> setTool(Tool.eraser);
            case g -> setTool(Tool.fill);
            case i -> setTool(Tool.picker);
            case l -> setTool(Tool.line);
            case u -> setTool(Tool.rect);
            case o -> setTool(Tool.ellipse);
            case n -> setTool(Tool.shade);
            case m -> setTool(Tool.select);
            case q -> setTool(Tool.lasso);
            case w -> setTool(Tool.wand);
            case v -> setTool(Tool.move);
            case h -> setTool(Tool.pan);
            case f -> canvas.fit();
            case x -> swapColors();
            case leftBracket -> { canvas.brush = Math.max(1, canvas.brush - 1); rebuildOptions(); }
            case rightBracket -> { canvas.brush = Math.min(16, canvas.brush + 1); rebuildOptions(); }
            case del, forwardDel, backspace -> deleteSelection();
            case enter -> anchor();
            case left -> nudge(shift ? -8 : -1, 0);
            case right -> nudge(shift ? 8 : 1, 0);
            case up -> nudge(0, shift ? -8 : -1);
            case down -> nudge(0, shift ? 8 : 1);
            default -> {}
        }
    }

    // ---------------------------------------------------------------- opening

    public void open(String sprite, int w, int h){
        flush();
        Pixmap p = SpriteLibrary.get(sprite);
        if(p == null){
            p = new Pixmap(w, h);
            SpriteLibrary.save(sprite, p);
        }
        name = sprite;
        Core.settings.put("wse-last", sprite);
        SpriteDoc d = SpriteDoc.load(sprite, p);
        if(canvas != null){
            canvas.setDoc(d, true);
            SpriteLibrary.update(name, d.flatten());
        }else{
            pendingDoc = d;
        }
        if(!isShown()) show(); else rebuild();
        Core.app.post(() -> { if(canvas != null) canvas.fit(); });
    }

    @Nullable SpriteDoc pendingDoc;

    public void openLast(){
        String last = Core.settings.getString("wse-last", "");
        if(!last.isEmpty() && SpriteLibrary.exists(last)){
            open(last, 32, 32);
        }else{
            Seq<String> all = SpriteLibrary.list();
            open(all.isEmpty() ? "my-sprite" : all.first(), 32, 32);
        }
    }

    void flush(){
        if(canvas != null && name != null){
            doc().save(name);
            //keep the live image pointing at the editable composite
            SpriteLibrary.update(name, doc().flatten());
        }
    }

    // ---------------------------------------------------------------- layout

    void rebuild(){
        if(name == null){
            String last = Core.settings.getString("wse-last", "");
            Seq<String> all = SpriteLibrary.list();
            name = !last.isEmpty() && SpriteLibrary.exists(last) ? last : all.isEmpty() ? "my-sprite" : all.first();
            if(SpriteLibrary.get(name) == null) SpriteLibrary.save(name, new Pixmap(32, 32));
        }

        if(canvas == null || pendingDoc != null){
            SpriteDoc d = pendingDoc != null ? pendingDoc : SpriteDoc.load(name, SpriteLibrary.get(name));
            pendingDoc = null;
            if(canvas == null){
                canvas = new PixelCanvas(d);
            }else{
                canvas.setDoc(d, true);
            }
            SpriteLibrary.update(name, d.flatten());
            Core.app.post(canvas::fit);
        }
        canvas.onLiveChange = () -> SpriteLibrary.update(name, doc().flatten());
        canvas.onStrokeEnd = () -> {
            doc().save(name);
            SpriteLibrary.update(name, doc().flatten());
            refreshAfterStroke();
        };
        canvas.onPick = c -> { refreshColor(); setTool(Tool.pencil); };
        canvas.shadePalette = this::shadeColors;

        boolean portrait = Core.graphics.isPortrait();

        title.setText("");
        titleTable.clear();
        titleTable.add(new Label(() -> "[accent]" + name + "[lightgray]  " + doc().w + "x" + doc().h + "  [gray]" + doc().layer().name + "   " + canvas.hoverText()
            + (doc().floating != null ? "  [sky](moving selection: Enter or another tool to drop it)" : ""))).left().growX().padLeft(6f);

        cont.clear();
        buttons.clear();
        if(fullStyle == null){
            fullStyle = getStyle();
            dockStyle = new DialogStyle();
            dockStyle.titleFont = fullStyle.titleFont;
            dockStyle.titleFontColor = fullStyle.titleFontColor;
        }
        setStyle(docked ? dockStyle : fullStyle);
        setModal(!docked);
        touchable = docked ? Touchable.childrenOnly : Touchable.enabled;

        Table main = new Table();
        main.background(docked ? Styles.black9 : Styles.black8);
        main.touchable = Touchable.enabled;
        if(docked){
            main.addListener(new InputListener(){
                @Override
                public void exit(InputEvent event, float x, float y, int pointer, Element toActor){
                    if(pointer == -1 && (toActor == null || !toActor.isDescendantOf(main))){
                        if(Core.scene.getKeyboardFocus() != null && Core.scene.getKeyboardFocus().isDescendantOf(SpriteEditorDialog.this)) Core.scene.setKeyboardFocus(null);
                        if(Core.scene.getScrollFocus() != null && Core.scene.getScrollFocus().isDescendantOf(SpriteEditorDialog.this)) Core.scene.setScrollFocus(null);
                    }
                }
            });
        }

        //menu bar
        Table bar = new Table();
        bar.defaults().height(44f).pad(1f);
        menuButton(bar, "File", this::fileMenu);
        menuButton(bar, "Edit", this::editMenu);
        menuButton(bar, "Select", this::selectMenu);
        menuButton(bar, "Image", this::imageMenu);
        menuButton(bar, "Layer", this::layerMenu);
        menuButton(bar, "View", this::viewMenu);
        Table menus = bar;
        if(portrait){
            Table outer = new Table();
            outer.add(bar).left().row();
            bar = new Table();
            bar.defaults().height(44f).pad(1f);
            outer.add(bar).left();
            menus = outer;
        }
        bar.button(portrait ? "In game" : "Show in game", Icon.eye, Styles.cleart, this::showSlots).margin(4f).padLeft(8f);
        if(state.isGame()) bar.button(portrait ? "" : "Peek", Icon.play, Styles.cleart, this::peek).margin(4f).tooltip("Hide the editor and play; a button brings you back");
        bar.button(docked ? "Full" : "Dock", Icon.layers, Styles.cleart, () -> {
            docked = !docked;
            rebuild();
            Core.app.post(() -> Core.app.post(canvas::fit));
        }).margin(4f).tooltip("Dock: editor on one side, live game on the other");
        bar.button(Icon.cancel, Styles.cleari, this::hide).size(44f).tooltip("Close (Esc)");
        ScrollPane barPane = new ScrollPane(menus, Styles.noBarPane);
        barPane.setScrollingDisabled(false, true);
        barPane.setOverscroll(false, false);
        main.add(barPane).growX().colspan(3).left().row();

        //tool options
        optionsTable = new Table();
        ScrollPane optPane = new ScrollPane(optionsTable, Styles.noBarPane);
        optPane.setScrollingDisabled(false, true);
        optPane.setOverscroll(false, false);
        main.add(optPane).growX().colspan(3).left().height(46f).row();
        rebuildOptions();

        Table tools = buildTools(portrait);
        Table side = buildSide();

        if(portrait){
            main.add(tools).growX().colspan(3).row();
            main.add(canvas).grow().colspan(3).minHeight(200f).row();
            ScrollPane sp = new ScrollPane(side);
            sp.setScrollingDisabled(true, false);
            main.add(sp).growX().colspan(3).height(Core.graphics.getHeight() / Scl.scl() * 0.34f);
        }else{
            main.add(tools).growY().top();
            main.add(canvas).grow();
            ScrollPane sp = new ScrollPane(side);
            sp.setScrollingDisabled(true, false);
            main.add(sp).width(300f).growY().top();
        }

        if(docked && !portrait){
            cont.add().grow();
            float uiW = Core.graphics.getWidth() / Scl.scl();
            //at least room for tools + canvas + panel, but always leave some of the game visible
            cont.add(main).growY().width(Math.min(uiW - 160f, Math.max(uiW * 0.6f, 720f)));
        }else if(docked){
            cont.add().growX().height(Core.graphics.getHeight() / Scl.scl() * 0.3f).row();
            cont.add(main).grow();
        }else{
            cont.add(main).grow();
        }
        refreshAfterStroke();
    }

    // ---------------------------------------------------------------- menus

    void menuButton(Table bar, String text, Cons<Table> build){
        bar.button(text, Styles.cleart, () -> {}).minWidth(70f).with(b -> b.clicked(() -> popup(b, build)));
    }

    /** Small drop-down below an element; tap outside to close. */
    @Nullable Table openPopup;

    void closePopup(){
        if(openPopup != null) openPopup.remove();
        openPopup = null;
    }

    void popup(Element anchor, Cons<Table> build){
        closePopup();
        Table shield = new Table();
        openPopup = shield;
        shield.setFillParent(true);
        shield.touchable = Touchable.enabled;
        Table menu = new Table(Styles.black9);
        menu.margin(4f);
        menu.defaults().growX().height(40f);
        build.get(menu);
        menu.pack();
        shield.addChild(menu);
        Vec2 v = anchor.localToStageCoordinates(new Vec2(0, 0));
        float mx = Mathf.clamp(v.x, 0, Core.scene.getWidth() - menu.getWidth());
        float my = Mathf.clamp(v.y - menu.getHeight(), 0, Core.scene.getHeight() - menu.getHeight());
        menu.setPosition(mx, my);
        shield.addListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(event.targetActor == shield) shield.remove();
                return false;
            }
        });
        menu.addListener(new ClickListener(){
            @Override
            public void clicked(InputEvent event, float x, float y){
                //any item closes the menu (items run first)
                Core.app.post(shield::remove);
            }
        });
        Core.scene.add(shield);
    }

    void item(Table m, Drawable icon, String text, String keys, Runnable r){
        m.button(b -> {
            b.left();
            b.image(icon).size(22f).padRight(8f);
            b.add(text).left().growX();
            if(!keys.isEmpty() && !mobile) b.add("[gray]" + keys).padLeft(16f);
        }, Styles.cleart, () -> { closePopup(); r.run(); }).minWidth(270f).row();
    }

    void sep(Table m){
        m.image().color(Pal.gray).height(2f).growX().pad(2f).row();
    }

    void fileMenu(Table m){
        item(m, Icon.add, "New sprite...", "", this::showNew);
        item(m, Icon.folder, "Open...", "", this::showOpen);
        item(m, Icon.copy, "Duplicate", "", this::duplicate);
        item(m, Icon.edit, "Rename...", "", this::showRename);
        sep(m);
        item(m, Icon.download, "Import PNG...", "", this::importPng);
        item(m, Icon.grid, "Import sprite sheet (slice)...", "", this::importSheet);
        item(m, Icon.paste, "Start from a game sprite...", "", this::showCopyFromGame);
        sep(m);
        item(m, Icon.upload, "Export PNG...", "", this::exportPng);
        item(m, Icon.save, "Save now", "Ctrl+S", () -> { flush(); ui.showInfoFade("Saved " + name); });
        if(!mobile) item(m, Icon.folderOpen, "Open sprite folder", "", () -> Core.app.openFolder(SpriteLibrary.dir().absolutePath()));
    }

    void editMenu(Table m){
        item(m, Icon.undo, "Undo", "Ctrl+Z", () -> { canvas.undo(); refreshAfterStroke(); });
        item(m, Icon.redo, "Redo", "Ctrl+Y", () -> { canvas.redo(); refreshAfterStroke(); });
        sep(m);
        item(m, Icon.copy, "Cut", "Ctrl+X", this::cut);
        item(m, Icon.copy, "Copy", "Ctrl+C", this::copy);
        item(m, Icon.paste, "Paste", "Ctrl+V", this::paste);
        item(m, Icon.paste, "Paste as new sprite", "", this::pasteAsNew);
        item(m, Icon.trash, "Delete", "Del", this::deleteSelection);
        sep(m);
        item(m, Icon.fill, "Fill selection with colour", "", () -> canvas.edit(() -> fillSelection(canvas.color.rgba8888())));
        item(m, Icon.refresh, "Replace secondary colour with primary", "", this::replaceColor);
    }

    void selectMenu(Table m){
        item(m, Icon.resize, "Select all", "Ctrl+A", this::selectAll);
        item(m, Icon.cancel, "Deselect", "Ctrl+D", this::deselect);
        item(m, Icon.refresh, "Invert selection", "Ctrl+Shift+I", this::invertSelection);
        item(m, Icon.pick, "Select primary colour (whole layer)", "", this::selectColor);
        item(m, Icon.ok, "Drop moving selection", "Enter", this::anchor);
        sep(m);
        item(m, Icon.resize, "Crop canvas to selection", "", this::cropToSelection);
    }

    void imageMenu(Table m){
        m.add("[gray]Acts on the selection, or the whole sprite").left().row();
        item(m, Icon.flipX, "Flip horizontal", "", () -> transform(0));
        item(m, Icon.flipY, "Flip vertical", "", () -> transform(1));
        item(m, Icon.rotate, "Rotate 90° clockwise", "", () -> transform(2));
        item(m, Icon.rotate, "Rotate 90° counter-clockwise", "", () -> transform(3));
        item(m, Icon.rotate, "Rotate 180°", "", () -> transform(4));
        item(m, Icon.resize, "Scale 200%", "", () -> transform(5));
        item(m, Icon.resize, "Scale 50%", "", () -> transform(6));
        sep(m);
        item(m, Icon.resize, "Canvas size...", "", this::showResize);
        item(m, Icon.box, "Outline...", "", this::showOutline);
        item(m, Icon.effect, "Adjust hue / saturation / brightness...", "", this::showAdjust);
    }

    void layerMenu(Table m){
        item(m, Icon.add, "New layer", "", this::addLayer);
        item(m, Icon.copy, "Duplicate layer", "", this::duplicateLayer);
        item(m, Icon.trash, "Delete layer", "", this::deleteLayer);
        sep(m);
        item(m, Icon.upOpen, "Move layer up", "", () -> moveLayer(1));
        item(m, Icon.downOpen, "Move layer down", "", () -> moveLayer(-1));
        item(m, Icon.downOpen, "Merge down", "", this::mergeDown);
        item(m, Icon.layers, "Flatten", "", this::flattenLayers);
    }

    void viewMenu(Table m){
        item(m, Icon.grid, (canvas.tiled ? "[accent]" : "") + "Tiled mode (draw across the edges)", "", () -> { canvas.tiled = !canvas.tiled; canvas.fit(); });
        item(m, Icon.grid, (canvas.grid ? "[accent]" : "") + "Pixel grid", "", () -> canvas.grid = !canvas.grid);
        int bg = Core.settings.getInt("wse-bg", 0);
        item(m, Icon.image, "Background: " + PixelCanvas.bgNames[bg] + " (tap to change)", "", () -> Core.settings.put("wse-bg", (bg + 1) % PixelCanvas.bgNames.length));
        item(m, Icon.zoom, "Zoom in", "Wheel", () -> canvas.zoomAt(canvas.getWidth() / 2f, canvas.getHeight() / 2f, 1.5f));
        item(m, Icon.zoom, "Zoom out", "Wheel", () -> canvas.zoomAt(canvas.getWidth() / 2f, canvas.getHeight() / 2f, 1f / 1.5f));
        item(m, Icon.resize, "Fit", "F", canvas::fit);
    }

    // ---------------------------------------------------------------- tools

    static final Tool[] toolOrder = {Tool.pencil, Tool.eraser, Tool.fill, Tool.picker, Tool.line, Tool.rect, Tool.ellipse, Tool.shade, Tool.select, Tool.lasso, Tool.wand, Tool.move, Tool.pan};

    Drawable toolIcon(Tool t){
        return switch(t){
            case pencil -> Icon.pencil;
            case eraser -> Icon.eraser;
            case fill -> Icon.fill;
            case picker -> Icon.pick;
            case line -> Icon.line;
            case rect -> shapeIcon(false);
            case ellipse -> shapeIcon(true);
            case shade -> Icon.effect;
            case select -> selIcon(0);
            case lasso -> selIcon(1);
            case wand -> Icon.spray;
            case move -> Icon.move;
            case pan -> Icon.grid;
        };
    }

    static String toolTip(Tool t){
        return switch(t){
            case pencil -> "Pencil (B). Right-click paints the secondary colour";
            case eraser -> "Eraser (E)";
            case fill -> "Paint bucket (G). Turn off 'Contiguous' to replace a colour everywhere";
            case picker -> "Colour picker (I). Right-click picks the secondary colour";
            case line -> "Line (L), snaps to 0/45/90°";
            case rect -> "Rectangle (U), Shift = square";
            case ellipse -> "Ellipse (O), Shift = circle";
            case shade -> "Shading ink (N): steps colours lighter/darker along your palette";
            case select -> "Rectangle select (M). Shift adds, Alt subtracts";
            case lasso -> "Lasso select (Q)";
            case wand -> "Magic wand (W): select by colour";
            case move -> "Move (V): drag the selection or the whole layer";
            case pan -> "Hand (H) / Space+drag / middle mouse";
        };
    }

    /** Simple drawn icons for tools Mindustry has no icon for. */
    Drawable shapeIcon(boolean round){
        return sized(new BaseDrawable(){
            @Override
            public void draw(float x, float y, float width, float height){
                Lines.stroke(Scl.scl(3f), Tmp.c1.set(Draw.getColor()));
                float s = Math.min(width, height) * 0.8f;
                if(round) Lines.circle(x + width / 2f, y + height / 2f, s / 2f);
                else Lines.rect(x + width / 2f - s / 2f, y + height / 2f - s / 2f, s, s);
            }
        });
    }

    static Drawable sized(BaseDrawable d){
        d.setMinWidth(Icon.pencil.getMinWidth());
        d.setMinHeight(Icon.pencil.getMinHeight());
        return d;
    }

    /** Dashed line from (x1,y1) to (x2,y2). */
    static void dash(float x1, float y1, float x2, float y2){
        float len = Mathf.dst(x1, y1, x2, y2), seg = Scl.scl(4f);
        int n = Math.max(1, (int)(len / seg));
        for(int i = 0; i < n; i += 2){
            float a = i / (float)n, b = Math.min(1f, (i + 1) / (float)n);
            Lines.line(Mathf.lerp(x1, x2, a), Mathf.lerp(y1, y2, a), Mathf.lerp(x1, x2, b), Mathf.lerp(y1, y2, b));
        }
    }

    Drawable selIcon(int type){
        return sized(new BaseDrawable(){
            @Override
            public void draw(float x, float y, float width, float height){
                Lines.stroke(Scl.scl(2f), Tmp.c1.set(Draw.getColor()));
                float s = Math.min(width, height) * 0.8f, cx = x + width / 2f, cy = y + height / 2f;
                float l = cx - s / 2f, r = cx + s / 2f, b = cy - s / 2f, tp = cy + s / 2f;
                if(type == 0){
                    dash(l, b, r, b); dash(r, b, r, tp); dash(r, tp, l, tp); dash(l, tp, l, b);
                }else{
                    //lasso: irregular loop
                    float[] px = {0f, 0.5f, 0.9f, 0.7f, 0.95f, 0.3f, 0.05f}, py = {0.3f, 0.05f, 0.25f, 0.55f, 0.9f, 0.95f, 0.6f};
                    for(int i = 0; i < px.length; i++){
                        int j = (i + 1) % px.length;
                        dash(l + px[i] * s, b + py[i] * s, l + px[j] * s, b + py[j] * s);
                    }
                }
            }
        });
    }

    Table buildTools(boolean portrait){
        Table t = new Table();
        t.top();
        t.defaults().size(44f).pad(1f);
        int perRow = portrait ? 13 : 2, i = 0;
        for(Tool tool : toolOrder){
            t.button(toolIcon(tool), Styles.clearNoneTogglei, () -> setTool(tool)).checked(b -> canvas.tool == tool).tooltip(toolTip(tool));
            if(++i % perRow == 0) t.row();
        }
        if(i % perRow != 0) t.row();
        if(!portrait) t.image().color(Pal.gray).height(3f).width(80f).colspan(2).row();
        t.button(Icon.undo, Styles.cleari, () -> { canvas.undo(); refreshAfterStroke(); }).tooltip("Undo (Ctrl+Z)");
        t.button(Icon.redo, Styles.cleari, () -> { canvas.redo(); refreshAfterStroke(); }).tooltip("Redo (Ctrl+Y)");
        if(!portrait) t.row();
        t.button(Icon.flipX, Styles.clearNoneTogglei, () -> canvas.mirrorX = !canvas.mirrorX).checked(b -> canvas.mirrorX).tooltip("Symmetry left/right");
        t.button(Icon.flipY, Styles.clearNoneTogglei, () -> canvas.mirrorY = !canvas.mirrorY).checked(b -> canvas.mirrorY).tooltip("Symmetry top/bottom");
        return t;
    }

    void setTool(Tool tool){
        if(tool != Tool.move && tool != canvas.tool && doc().floating != null && !(tool == Tool.select || tool == Tool.lasso || tool == Tool.wand)){
            anchor();
        }
        canvas.tool = tool;
        rebuildOptions();
    }

    void rebuildOptions(){
        if(optionsTable == null || canvas == null) return;
        Table o = optionsTable;
        o.clear();
        o.left();
        o.defaults().height(40f).padRight(4f);
        Tool t = canvas.tool;
        o.add("[accent]" + toolTip(t).split("[.(:]")[0].trim()).padLeft(6f).padRight(12f);

        boolean brushTool = t == Tool.pencil || t == Tool.eraser || t == Tool.line || t == Tool.rect || t == Tool.ellipse || t == Tool.shade;
        if(brushTool && !(t == Tool.rect && canvas.filled) && !(t == Tool.ellipse && canvas.filled)){
            o.add("Size");
            o.button("-", Styles.cleart, () -> { canvas.brush = Math.max(1, canvas.brush - 1); rebuildOptions(); }).width(36f);
            o.label(() -> canvas.brush + "px").width(40f);
            o.button("+", Styles.cleart, () -> { canvas.brush = Math.min(16, canvas.brush + 1); rebuildOptions(); }).width(36f);
            toggle(o, "Round", () -> canvas.roundBrush, v -> canvas.roundBrush = v);
        }
        if(t == Tool.pencil || t == Tool.eraser){
            toggle(o, "Pixel-perfect", () -> canvas.pixelPerfect, v -> canvas.pixelPerfect = v);
        }
        if(t == Tool.line) toggle(o, "Snap 45°", () -> canvas.snap45, v -> canvas.snap45 = v);
        if(t == Tool.rect || t == Tool.ellipse) toggle(o, "Filled", () -> canvas.filled, v -> { canvas.filled = v; rebuildOptions(); });
        if(t == Tool.fill || t == Tool.wand) toggle(o, "Contiguous", () -> canvas.contiguous, v -> canvas.contiguous = v);
        if(t == Tool.pencil || t == Tool.line || t == Tool.rect || t == Tool.ellipse || t == Tool.fill){
            o.add("Dither").padLeft(8f);
            String[] names = {"Solid", "50%", "25%"};
            for(int i = 0; i < 3; i++){
                int fi = i;
                o.button(names[i], Styles.flatTogglet, () -> canvas.dither = fi).checked(b -> canvas.dither == fi).width(62f);
            }
        }
        if(t == Tool.shade){
            o.button("Lighten", Styles.flatTogglet, () -> canvas.shadeDarker = false).checked(b -> !canvas.shadeDarker).width(90f);
            o.button("Darken", Styles.flatTogglet, () -> canvas.shadeDarker = true).checked(b -> canvas.shadeDarker).width(90f);
            o.add("[gray]steps through the colours in your palettes and sprite").padLeft(8f);
        }
        if(t == Tool.select || t == Tool.lasso || t == Tool.wand){
            for(SelMode mode : SelMode.values()){
                o.button(Strings.capitalize(mode.name()), Styles.flatTogglet, () -> canvas.selMode = mode).checked(b -> canvas.selMode == mode).width(96f);
            }
            o.button("All", Styles.cleart, this::selectAll).width(56f);
            o.button("None", Styles.cleart, this::deselect).width(64f);
        }
        if(t == Tool.move){
            o.button(Icon.flipX, Styles.cleari, () -> transform(0)).size(40f).tooltip("Flip horizontal");
            o.button(Icon.flipY, Styles.cleari, () -> transform(1)).size(40f).tooltip("Flip vertical");
            o.button(Icon.rotate, Styles.cleari, () -> transform(2)).size(40f).tooltip("Rotate 90°");
            o.button("Drop", Icon.ok, Styles.cleart, this::anchor).width(96f);
            o.add("[gray]arrow keys nudge (Shift = 8px)").padLeft(8f);
        }
        if(t == Tool.picker){
            o.add("[gray]Picks from the merged image");
        }
    }

    void toggle(Table o, String text, Boolp get, Boolc set){
        o.button(text, Styles.flatTogglet, () -> set.get(!get.get())).checked(b -> get.get()).minWidth(90f).padLeft(4f);
    }

    // ---------------------------------------------------------------- side panel

    Table buildSide(){
        Table s = new Table();
        s.top().left().margin(6f);
        s.defaults().left().growX();

        s.add("[accent]Colour").row();
        s.table(c -> {
            c.left();
            colorSwatch(c, () -> canvas.color, col -> { canvas.color.set(col); refreshColor(); }, "Primary (left click)");
            colorSwatch(c, () -> canvas.secondary, col -> { canvas.secondary.set(col); refreshColor(); }, "Secondary (right click); default transparent");
            c.button(Icon.refresh, Styles.cleari, this::swapColors).size(36f).tooltip("Swap (X)");
            hexField = c.field(canvas.color.toString(), txt -> {
                try{
                    String t = txt.startsWith("#") ? txt.substring(1) : txt;
                    if(t.length() == 6 || t.length() == 8){
                        canvas.color.set(Color.valueOf(t));
                        refreshRamp();
                    }
                }catch(Throwable ignored){}
            }).width(110f).padLeft(4f).get();
            hexField.setMaxLength(9);
        }).row();

        s.add("[lightgray]3-tone ramp").padTop(6f).row();
        s.table(t -> rampTable = t).left().row();
        refreshRamp();

        s.add("[lightgray]Starter palette").padTop(6f).row();
        s.table(t -> {
            t.left();
            int i = 0;
            for(Color col : defaults){
                swatch(t, col, null);
                if(++i % 7 == 0) t.row();
            }
        }).row();

        s.table(t -> {
            t.left();
            t.add("[lightgray]My palette").left().colspan(6).row();
            t.defaults().size(36f).left();
            t.button(Icon.add, Styles.cleari, () -> {
                if(!custom.contains(c -> c.equals(canvas.color))){
                    custom.add(canvas.color.cpy());
                    saveCustomPalette();
                    refreshCustom();
                }
            }).tooltip("Add the primary colour");
            t.button(Icon.download, Styles.cleari, this::loadPalette).tooltip("Load palette (.hex, .gpl, .txt, .png)");
            t.button(Icon.upload, Styles.cleari, this::savePalette).tooltip("Save palette (.hex or .png)");
            t.button(Icon.pick, Styles.cleari, () -> {
                for(Color c : SpriteUtil.usedColors(doc().flatten(), 256)) if(!custom.contains(c::equals)) custom.add(c);
                saveCustomPalette(); refreshCustom();
            }).tooltip("Add every colour used in this sprite");
            t.button(Icon.list, Styles.cleari, () -> { SpriteUtil.sortByHue(custom); saveCustomPalette(); refreshCustom(); }).tooltip("Sort by hue");
            t.button(Icon.trash, Styles.cleari, () -> ui.showConfirm("Clear your palette?", () -> { custom.clear(); saveCustomPalette(); refreshCustom(); })).tooltip("Clear");
        }).padTop(6f).row();
        s.table(t -> customTable = t).left().row();
        refreshCustom();

        s.add("[lightgray]Colours in this sprite").padTop(6f).row();
        s.table(t -> usedTable = t).left().row();

        s.table(t -> {
            t.left();
            t.check("Check 3-tone rule", checkTones, b -> { checkTones = b; refreshAfterStroke(); }).left();
        }).padTop(6f).row();
        s.add(toneLabel = new Label("")).wrap().width(260f).row();

        s.add("[accent]Layers").padTop(8f).row();
        s.table(t -> layersTable = t).left().row();

        s.add("[accent]Preview").padTop(8f).row();
        s.table(t -> {
            t.left();
            t.check("Tile 3x3", tiledPreview, b -> tiledPreview = b).left();
        }).row();
        s.add(new Element(){
            @Override
            public void draw(){
                Draw.color(0.2f, 0.2f, 0.24f, parentAlpha);
                Fill.crect(x, y, width, height);
                Draw.color();
                canvas.syncTexture();
                TextureRegion r = canvas.texRegion;
                float n = tiledPreview ? 3f : 1f;
                float fit = Math.min(width / n / r.width, height / n / r.height);
                //whole-pixel zoom when it fits, otherwise shrink so big sprites never spill out of the box
                float scale = fit >= 1f ? Mathf.floor(fit) : fit;
                float w = r.width * scale, h = r.height * scale;
                if(tiledPreview){
                    for(int i = -1; i <= 1; i++) for(int j = -1; j <= 1; j++) Draw.rect(r, x + width / 2f + i * w, y + height / 2f + j * h, w, h);
                }else{
                    Draw.rect(r, x + width / 2f, y + height / 2f, w, h);
                }
                Draw.reset();
            }
        }).size(260f, 170f).row();

        s.add("[accent]Used by").padTop(8f).row();
        s.label(() -> {
            StringBuilder b = new StringBuilder();
            for(Slot slot : Slots.all){
                if(slot.assigned().equals(name)){
                    if(b.length() > 0) b.append(", ");
                    b.append(slot.label);
                }
            }
            return b.length() == 0 ? "[gray]Nothing yet. Tap \"Show in game\" to put it on a test block or tile." : b.toString();
        }).wrap().width(260f).row();
        return s;
    }

    void colorSwatch(Table t, Prov<Color> col, Cons<Color> set, String tip){
        t.button(b -> b.add(new Element(){
            @Override
            public void draw(){
                Draw.color(Pal.darkerGray, parentAlpha);
                Fill.crect(x - 2f, y - 2f, width + 4f, height + 4f);
                Tmp.tr1.set(PixelCanvas.checker);
                Tmp.tr1.set(0, 0, 2, 2);
                Draw.color(1f, 1f, 1f, parentAlpha);
                Draw.rect(Tmp.tr1, x + width / 2f, y + height / 2f, width, height);
                Draw.color(col.get());
                Fill.crect(x, y, width, height);
                Draw.reset();
            }
        }).size(36f), Styles.cleart, () -> ui.picker.show(col.get().cpy(), true, set)).size(46f).tooltip(tip);
    }

    void swatch(Table t, Color col, @Nullable Runnable onRemove){
        t.button(b -> b.add(new Element(){
            @Override
            public void draw(){
                Draw.color(Pal.darkerGray, parentAlpha);
                Fill.crect(x - 1f, y - 1f, width + 2f, height + 2f);
                Draw.color(col, parentAlpha);
                Fill.crect(x, y, width, height);
                if(col.equals(canvas.color)){
                    Draw.color(Color.white);
                    Lines.stroke(2f);
                    Lines.rect(x, y, width, height);
                }
                Draw.reset();
            }
        }).size(30f), Styles.cleart, () -> {
            canvas.color.set(col);
            refreshColor();
        }).size(36f).tooltip("#" + col + (onRemove == null ? "" : "  (right-click / long-press removes)")).with(b -> {
            if(onRemove != null){
                b.addListener(new ClickListener(KeyCode.mouseRight){
                    @Override
                    public void clicked(InputEvent event, float x, float y){ onRemove.run(); }
                });
                b.addListener(new ElementGestureListener(){
                    @Override
                    public boolean longPress(Element actor, float x, float y){ onRemove.run(); return true; }
                });
            }
        });
    }

    void refreshColor(){
        if(hexField != null) hexField.setText(canvas.color.toString());
        refreshRamp();
    }

    void swapColors(){
        Color tmp = canvas.color.cpy();
        canvas.color.set(canvas.secondary);
        canvas.secondary.set(tmp);
        refreshColor();
    }

    void refreshRamp(){
        if(rampTable == null) return;
        rampTable.clear();
        rampTable.left();
        float[] hsv = canvas.color.toHsv(new float[3]);
        Color dark = new Color().fromHsv((hsv[0] + 345f) % 360f, Math.min(1f, hsv[1] * 1.12f), hsv[2] * 0.68f);
        Color light = new Color().fromHsv((hsv[0] + 12f) % 360f, hsv[1] * 0.82f, Math.min(1f, hsv[2] * 1.28f + 0.05f));
        dark.a = light.a = 1f;
        swatch(rampTable, dark, null);
        swatch(rampTable, canvas.color.cpy(), null);
        swatch(rampTable, light, null);
    }

    void refreshCustom(){
        if(customTable == null) return;
        customTable.clear();
        customTable.left();
        int i = 0;
        for(Color c : custom){
            swatch(customTable, c, () -> { custom.remove(c); saveCustomPalette(); refreshCustom(); });
            if(++i % 7 == 0) customTable.row();
        }
        if(custom.isEmpty()) customTable.add("[gray]Tap + to add the primary colour, or load a palette").left().wrap().width(270f);
    }

    Seq<Color> shadeColors(){
        Seq<Color> all = new Seq<>();
        all.addAll(defaults);
        all.addAll(custom);
        all.addAll(SpriteUtil.usedColors(doc().layer().pix, 256));
        return all;
    }

    void refreshAfterStroke(){
        if(canvas == null) return;
        Pixmap img = doc().flatten();
        if(usedTable != null){
            usedTable.clear();
            usedTable.left();
            Seq<Color> used = SpriteUtil.usedColors(img, 49);
            int i = 0;
            for(Color c : used){
                swatch(usedTable, c, null);
                if(++i % 7 == 0) usedTable.row();
            }
            if(used.isEmpty()) usedTable.add("[gray]None yet").left();
        }
        if(toneLabel != null){
            toneLabel.setText(checkTones ? SpriteUtil.toneReport(img, 3) : "");
        }
        rebuildLayers();
    }

    void rebuildLayers(){
        if(layersTable == null) return;
        Table t = layersTable;
        t.clear();
        t.left().top();
        SpriteDoc d = doc();
        for(int i = d.layers.size - 1; i >= 0; i--){
            int index = i;
            Layer l = d.layers.get(i);
            t.table(row -> {
                row.left();
                row.button(l.visible ? Icon.eye : Icon.eyeOff, Styles.cleari, () -> canvas.edit(() -> l.visible = !l.visible)).size(36f).tooltip("Show / hide");
                row.button(l.name + (l.opacity < 0.999f ? " [gray]" + (int)(l.opacity * 100) + "%" : ""), Styles.flatTogglet, () -> {
                    d.anchor();
                    d.active = index;
                    rebuildLayers();
                }).checked(b -> d.active == index).width(180f).height(36f).with(b -> b.getLabel().setAlignment(Align.left));
                if(d.active == index){
                    row.button(Icon.edit, Styles.cleari, () -> ui.showTextInput("Rename layer", "Name", 32, l.name, s -> canvas.edit(() -> l.name = s))).size(36f);
                }
            }).left().row();
        }
        Layer act = d.layer();
        t.table(row -> {
            row.left();
            row.add("Opacity ");
            Slider sl = new Slider(0f, 100f, 5f, false);
            sl.setValue(act.opacity * 100f);
            boolean[] started = {false};
            sl.moved(v -> {
                if(!started[0]){ canvas.snapshot(); started[0] = true; }
                act.opacity = v / 100f;
                canvas.changed();
            });
            sl.released(() -> { started[0] = false; canvas.onStrokeEnd.run(); });
            row.add(sl).width(110f);
            row.label(() -> (int)(act.opacity * 100) + "%").width(56f);
        }).left().row();
        t.table(row -> {
            row.left();
            row.defaults().size(36f);
            row.button(Icon.add, Styles.cleari, this::addLayer).tooltip("New layer");
            row.button(Icon.copy, Styles.cleari, this::duplicateLayer).tooltip("Duplicate layer");
            row.button(Icon.upOpen, Styles.cleari, () -> moveLayer(1)).tooltip("Move up");
            row.button(Icon.downOpen, Styles.cleari, () -> moveLayer(-1)).tooltip("Move down");
            row.button(Icon.download, Styles.cleari, this::mergeDown).tooltip("Merge down");
            row.button(Icon.trash, Styles.cleari, this::deleteLayer).tooltip("Delete layer");
        }).left().row();
    }

    void loadCustomPalette(){
        custom.clear();
        for(String s : Core.settings.getString("wse-palette", "").split(",")){
            if(s.length() >= 6){
                try{ custom.add(Color.valueOf(s)); }catch(Throwable ignored){}
            }
        }
    }

    void saveCustomPalette(){
        Core.settings.put("wse-palette", custom.toString(",", Color::toString));
    }

    void loadPalette(){
        FileChooser.open("hex", "gpl", "txt", "png").submit(fi -> Core.app.post(() -> loadPaletteFile(fi)));
    }

    void loadPaletteFile(Fi fi){
            try{
                Seq<Color> pal = SpriteUtil.readPalette(fi);
                if(pal.isEmpty()){ ui.showInfo("No colours found in " + fi.name()); return; }
                custom.clear();
                custom.addAll(pal);
                saveCustomPalette();
                refreshCustom();
                ui.showInfoFade("Loaded " + pal.size + " colours");
            }catch(Throwable e){
                ui.showException("Could not read that palette", e);
            }
    }

    void savePalette(){
        FileChooser.save("hex", "png").name(name + "-palette.hex").submit(fi -> {
            try{
                SpriteUtil.writePalette(fi, custom.isEmpty() ? SpriteUtil.usedColors(doc().flatten(), 256) : custom);
                ui.showInfoFade("Saved palette " + fi.name());
            }catch(Throwable e){
                ui.showException("Could not save the palette", e);
            }
        });
    }

    // ---------------------------------------------------------------- layer actions

    void addLayer(){
        canvas.edit(() -> {
            SpriteDoc d = doc();
            d.anchor();
            d.layers.insert(d.active + 1, new Layer("Layer " + (d.layers.size + 1), new Pixmap(d.w, d.h)));
            d.active++;
        });
    }

    void duplicateLayer(){
        canvas.edit(() -> {
            SpriteDoc d = doc();
            d.anchor();
            Layer c = d.layer().copy();
            c.name = d.layer().name + " copy";
            d.layers.insert(d.active + 1, c);
            d.active++;
        });
    }

    void deleteLayer(){
        if(doc().layers.size <= 1){
            canvas.edit(() -> { doc().anchor(); doc().layer().pix.fill(0); });
            return;
        }
        canvas.edit(() -> {
            SpriteDoc d = doc();
            d.anchor();
            d.layers.remove(d.active).pix.dispose();
            d.active = Math.max(0, d.active - 1);
        });
    }

    void moveLayer(int dir){
        SpriteDoc d = doc();
        int to = d.active + dir;
        if(to < 0 || to >= d.layers.size) return;
        canvas.edit(() -> {
            d.anchor();
            d.layers.swap(d.active, to);
            d.active = to;
        });
    }

    void mergeDown(){
        SpriteDoc d = doc();
        if(d.active == 0) return;
        canvas.edit(() -> {
            d.anchor();
            Layer top = d.layer(), below = d.layers.get(d.active - 1);
            Color c = new Color();
            for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++){
                int v = top.pix.get(x, y);
                if((v & 0xff) == 0 || !top.visible) continue;
                if(top.opacity < 0.999f){ c.set(v); c.a *= top.opacity; v = c.rgba8888(); }
                below.pix.set(x, y, Pixmap.blend(v, below.pix.get(x, y)));
            }
            d.layers.remove(d.active).pix.dispose();
            d.active--;
        });
    }

    void flattenLayers(){
        canvas.edit(() -> {
            SpriteDoc d = doc();
            d.anchor();
            Pixmap flat = SpriteUtil.copy(d.flatten());
            d.layers.each(l -> l.pix.dispose());
            d.layers.clear();
            d.layers.add(new Layer("Layer 1", flat));
            d.active = 0;
        });
    }

    // ---------------------------------------------------------------- selection actions

    void selectAll(){
        canvas.edit(() -> {
            doc().anchor();
            boolean[] m = new boolean[doc().w * doc().h];
            java.util.Arrays.fill(m, true);
            doc().sel = m;
        });
    }

    void deselect(){
        if(doc().sel == null && doc().floating == null) return;
        canvas.edit(() -> {
            doc().anchor();
            doc().sel = null;
        });
    }

    void invertSelection(){
        canvas.edit(() -> {
            SpriteDoc d = doc();
            d.anchor();
            boolean[] m = new boolean[d.w * d.h];
            for(int i = 0; i < m.length; i++) m[i] = d.sel == null || !d.sel[i];
            d.sel = PixelCanvas.any(m) ? m : null;
        });
    }

    void selectColor(){
        canvas.edit(() -> {
            SpriteDoc d = doc();
            d.anchor();
            int c = canvas.color.rgba8888();
            boolean[] m = new boolean[d.w * d.h];
            for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++) m[x + y * d.w] = d.layer().pix.get(x, y) == c;
            d.sel = PixelCanvas.any(m) ? m : null;
        });
    }

    void anchor(){
        if(doc().floating == null) return;
        canvas.edit(() -> doc().anchor());
    }

    void nudge(int dx, int dy){
        canvas.edit(() -> {
            SpriteDoc d = doc();
            d.lift();
            if(d.floating == null) return;
            d.floatX += dx;
            d.floatY += dy;
        });
        if(canvas.tool != Tool.move){ canvas.tool = Tool.move; rebuildOptions(); }
    }

    void copy(){
        SpriteDoc d = doc();
        if(clip != null) clip.dispose();
        if(d.floating != null){
            clip = SpriteUtil.copy(d.floating);
            clipMask = d.floatMask.clone();
            clipX = d.floatX; clipY = d.floatY;
            return;
        }
        Pixmap lp = d.layer().pix;
        int x0 = 0, y0 = 0, x1 = d.w - 1, y1 = d.h - 1;
        if(d.sel != null){
            x0 = d.w; y0 = d.h; x1 = -1; y1 = -1;
            for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++) if(d.sel[x + y * d.w]){
                x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y);
            }
            if(x1 < 0){ clip = null; return; }
        }
        int cw = x1 - x0 + 1, ch = y1 - y0 + 1;
        clip = new Pixmap(cw, ch);
        clipMask = new boolean[cw * ch];
        for(int y = 0; y < ch; y++) for(int x = 0; x < cw; x++){
            if(d.selected(x + x0, y + y0)){
                clipMask[x + y * cw] = true;
                clip.set(x, y, lp.get(x + x0, y + y0));
            }
        }
        clipX = x0; clipY = y0;
        ui.showInfoFade("Copied " + cw + "x" + ch);
    }

    void cut(){
        copy();
        deleteSelection();
    }

    void paste(){
        if(clip == null) return;
        canvas.edit(() -> {
            SpriteDoc d = doc();
            int x = clipX, y = clipY;
            if(x + clip.width > d.w || y + clip.height > d.h){
                x = (d.w - clip.width) / 2;
                y = (d.h - clip.height) / 2;
            }
            d.setFloating(SpriteUtil.copy(clip), clipMask.clone(), x, y);
        });
        canvas.tool = Tool.move;
        rebuildOptions();
    }

    void pasteAsNew(){
        if(clip == null) return;
        flush();
        String nn = SpriteLibrary.unique(name + "-paste");
        SpriteLibrary.save(nn, SpriteUtil.copy(clip));
        open(nn, clip.width, clip.height);
    }

    void deleteSelection(){
        canvas.edit(() -> {
            SpriteDoc d = doc();
            if(d.floating != null){
                d.floating.dispose();
                d.floating = null;
                d.floatMask = null;
                d.sel = null;
                return;
            }
            Pixmap lp = d.layer().pix;
            for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++) if(d.selected(x, y)) lp.set(x, y, 0);
        });
    }

    void fillSelection(int c){
        SpriteDoc d = doc();
        d.anchor();
        Pixmap lp = d.layer().pix;
        for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++) if(d.selected(x, y)) lp.set(x, y, c);
    }

    void replaceColor(){
        canvas.edit(() -> {
            SpriteDoc d = doc();
            d.anchor();
            int from = canvas.secondary.rgba8888(), to = canvas.color.rgba8888();
            Pixmap lp = d.layer().pix;
            for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++){
                if(PixelCanvas.same(lp.get(x, y), from) && d.selected(x, y)) lp.set(x, y, to);
            }
        });
    }

    void cropToSelection(){
        SpriteDoc d = doc();
        d.anchor();
        if(d.sel == null){ ui.showInfoFade("Select something first"); return; }
        int x0 = d.w, y0 = d.h, x1 = -1, y1 = -1;
        for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++) if(d.sel[x + y * d.w]){
            x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y);
        }
        int fx0 = x0, fy0 = y0, cw = x1 - x0 + 1, ch = y1 - y0 + 1;
        canvas.edit(() -> {
            for(Layer l : d.layers){
                Pixmap n = l.pix.crop(fx0, fy0, cw, ch);
                l.pix.dispose();
                l.pix = n;
            }
            d.w = cw; d.h = ch;
            d.sel = null;
        });
        canvas.fit();
    }

    /** 0 flipX, 1 flipY, 2 rotCW, 3 rotCCW, 4 rot180, 5 scale x2, 6 scale x0.5 */
    void transform(int op){
        SpriteDoc d = doc();
        boolean local = d.floating != null || d.sel != null;
        canvas.edit(() -> {
            if(local){
                d.lift();
                if(d.floating == null) return;
                Pixmap f = d.floating;
                boolean[] m = d.floatMask;
                int fw = f.width, fh = f.height;
                float cx = d.floatX + fw / 2f, cy = d.floatY + fh / 2f;
                Pixmap nf;
                boolean[] nm;
                switch(op){
                    case 0 -> { nf = SpriteUtil.flipX(f); nm = SpriteUtil.flipMaskX(m, fw, fh); }
                    case 1 -> { nf = SpriteUtil.flipY(f); nm = SpriteUtil.flipMaskY(m, fw, fh); }
                    case 2 -> { nf = SpriteUtil.rotCW(f); nm = SpriteUtil.rotMaskCW(m, fw, fh); }
                    case 3 -> { nf = SpriteUtil.rotCCW(f); nm = SpriteUtil.rotMaskCCW(m, fw, fh); }
                    case 4 -> { Pixmap a = SpriteUtil.flipX(f); nf = SpriteUtil.flipY(a); a.dispose(); nm = SpriteUtil.flipMaskY(SpriteUtil.flipMaskX(m, fw, fh), fw, fh); }
                    case 5 -> { nf = SpriteUtil.scale(f, fw * 2, fh * 2); nm = SpriteUtil.scaleMask(m, fw, fh, fw * 2, fh * 2); }
                    default -> { int nw = Math.max(1, fw / 2), nh = Math.max(1, fh / 2); nf = SpriteUtil.scale(f, nw, nh); nm = SpriteUtil.scaleMask(m, fw, fh, nw, nh); }
                }
                f.dispose();
                d.floating = nf;
                d.floatMask = nm;
                d.floatX = Math.round(cx - nf.width / 2f);
                d.floatY = Math.round(cy - nf.height / 2f);
            }else{
                for(Layer l : d.layers){
                    Pixmap p = l.pix, n;
                    switch(op){
                        case 0 -> n = SpriteUtil.flipX(p);
                        case 1 -> n = SpriteUtil.flipY(p);
                        case 2 -> n = SpriteUtil.rotCW(p);
                        case 3 -> n = SpriteUtil.rotCCW(p);
                        case 4 -> { Pixmap a = SpriteUtil.flipX(p); n = SpriteUtil.flipY(a); a.dispose(); }
                        case 5 -> n = SpriteUtil.scale(p, p.width * 2, p.height * 2);
                        default -> n = SpriteUtil.scale(p, Math.max(1, p.width / 2), Math.max(1, p.height / 2));
                    }
                    p.dispose();
                    l.pix = n;
                }
                d.w = d.layers.first().pix.width;
                d.h = d.layers.first().pix.height;
            }
        });
        if(!local && op >= 2) canvas.fit();
        if(local && canvas.tool != Tool.move){ canvas.tool = Tool.move; rebuildOptions(); }
    }

    void showOutline(){
        BaseDialog dlg = new BaseDialog("Outline");
        Color col = mindustryOutline.cpy();
        int[] thick = {1};
        boolean[] eight = {false}, newLayer = {true};
        dlg.cont.defaults().left().pad(4f);
        dlg.cont.add("[lightgray]Adds an outline around the opaque pixels of the current layer,\nlike the ones Mindustry generates for turrets and units.").row();
        dlg.cont.table(t -> {
            t.add("Colour ");
            colorSwatch(t, () -> col, c -> col.set(c), "Outline colour");
            t.button("Mindustry block (404049)", Styles.cleart, () -> col.set(mindustryOutline)).padLeft(6f).height(40f);
            t.button("Primary", Styles.cleart, () -> col.set(canvas.color)).padLeft(6f).height(40f);
        }).row();
        dlg.cont.table(t -> {
            t.add("Thickness ");
            for(int i = 1; i <= 3; i++){
                int fi = i;
                t.button(i + "px", Styles.flatTogglet, () -> thick[0] = fi).checked(b -> thick[0] == fi).size(60f, 40f);
            }
        }).row();
        dlg.cont.check("Include diagonals (8-way)", eight[0], b -> eight[0] = b).row();
        dlg.cont.check("Put the outline on a new layer below", newLayer[0], b -> newLayer[0] = b).row();
        dlg.buttons.defaults().size(180f, 54f);
        dlg.buttons.button("@cancel", Icon.cancel, dlg::hide);
        dlg.buttons.button("@ok", Icon.ok, () -> {
            dlg.hide();
            canvas.edit(() -> {
                SpriteDoc d = doc();
                d.anchor();
                Layer l = d.layer();
                Pixmap out = SpriteUtil.outline(l.pix, col.rgba8888(), thick[0], eight[0]);
                if(newLayer[0]){
                    Pixmap only = new Pixmap(d.w, d.h);
                    for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++){
                        if((l.pix.get(x, y) & 0xff) == 0 && (out.get(x, y) & 0xff) != 0) only.set(x, y, out.get(x, y));
                    }
                    out.dispose();
                    d.layers.insert(d.active, new Layer("Outline", only));
                    d.active++;
                }else{
                    l.pix.dispose();
                    l.pix = out;
                }
            });
        });
        dlg.closeOnBack();
        dlg.show();
    }

    /** Shows a small dialog at the bottom of the screen without dimming, so live previews on the canvas stay visible. */
    void showFloating(BaseDialog dlg){
        DialogStyle st = new DialogStyle();
        st.titleFont = fullStyle.titleFont;
        st.titleFontColor = fullStyle.titleFontColor;
        st.background = Styles.black9;
        dlg.setStyle(st);
        dlg.setFillParent(false);
        dlg.show();
        Runnable place = () -> {
            dlg.pack();
            dlg.setPosition(Math.round((Core.scene.getWidth() - dlg.getWidth()) / 2f), 0f);
        };
        place.run();
        Core.app.post(() -> Core.app.post(place));
    }

    void showAdjust(){
        SpriteDoc d = doc();
        d.anchor();
        canvas.snapshot();
        Pixmap base = SpriteUtil.copy(d.layer().pix);
        float[] v = {0f, 100f, 100f};
        Runnable apply = () -> {
            Pixmap lp = d.layer().pix;
            for(int y = 0; y < d.h; y++) for(int x = 0; x < d.w; x++){
                int b = base.get(x, y);
                lp.set(x, y, d.selected(x, y) ? SpriteUtil.adjust(b, v[0], v[1] / 100f, v[2] / 100f) : b);
            }
            canvas.changed();
        };
        BaseDialog dlg = new BaseDialog("Adjust colours");
        dlg.cont.defaults().pad(4f);
        dlg.cont.add("[lightgray]Applies to the selection, or the whole current layer. Preview is live.").colspan(3).row();
        String[] names = {"Hue", "Saturation", "Brightness"};
        float[][] ranges = {{-180f, 180f}, {0f, 200f}, {0f, 200f}};
        for(int i = 0; i < 3; i++){
            int fi = i;
            dlg.cont.add(names[i]).left();
            Slider s = new Slider(ranges[i][0], ranges[i][1], 1f, false);
            s.setValue(v[i]);
            s.moved(val -> { v[fi] = val; apply.run(); });
            dlg.cont.add(s).width(320f);
            dlg.cont.label(() -> (int)v[fi] + (fi == 0 ? "°" : "%")).width(70f).row();
        }
        boolean[] done = {false};
        dlg.buttons.defaults().size(180f, 54f);
        dlg.buttons.button("@cancel", Icon.cancel, dlg::hide);
        dlg.buttons.button("@ok", Icon.ok, () -> {
            done[0] = true;
            dlg.hide();
            canvas.onStrokeEnd.run();
        });
        dlg.hidden(() -> {
            if(!done[0]){
                //restore the original pixels
                canvas.undo();
                canvas.redo.pop().dispose();
            }
            base.dispose();
            refreshAfterStroke();
        });
        dlg.closeOnBack();
        showFloating(dlg);
    }

    // ---------------------------------------------------------------- file actions

    interface SizeCons{ void get(String name, int w, int h); }

    void sizeDialog(String title, String defName, boolean askName, int w0, int h0, SizeCons done){
        BaseDialog d = new BaseDialog(title);
        int[] wh = {w0, h0};
        String[] nm = {defName};
        d.cont.defaults().pad(4f);
        if(askName){
            d.cont.table(t -> {
                t.add("Name: ");
                t.field(nm[0], s -> nm[0] = s).width(260f);
            }).row();
        }
        d.cont.add("[lightgray]Size (1 tile = 32 pixels)").row();
        TextField[] fields = new TextField[2];
        d.cont.table(t -> {
            t.defaults().size(170f, 50f).pad(3f);
            Object[][] presets = {
                {"1x1 block / floor", 32, 32}, {"2x2 block", 64, 64}, {"3x3 block", 96, 96},
                {"4x4 block", 128, 128}, {"Floor, 3 variants", 96, 32}, {"Wall, 2 variants", 64, 32},
            };
            int i = 0;
            for(Object[] p : presets){
                t.button((String)p[0], Styles.flatTogglet, () -> {
                    wh[0] = (int)p[1]; wh[1] = (int)p[2];
                    fields[0].setText(wh[0] + ""); fields[1].setText(wh[1] + "");
                }).checked(b -> wh[0] == (int)p[1] && wh[1] == (int)p[2]);
                if(++i % 3 == 0) t.row();
            }
        }).row();
        d.cont.table(t -> {
            t.add("Width ");
            fields[0] = t.field(w0 + "", TextField.TextFieldFilter.digitsOnly, s -> wh[0] = Strings.parseInt(s, wh[0])).width(90f).get();
            t.add("  Height ");
            fields[1] = t.field(h0 + "", TextField.TextFieldFilter.digitsOnly, s -> wh[1] = Strings.parseInt(s, wh[1])).width(90f).get();
        }).row();
        d.buttons.defaults().size(180f, 54f);
        d.buttons.button("@cancel", Icon.cancel, d::hide);
        d.buttons.button("@ok", Icon.ok, () -> {
            int w = Mathf.clamp(wh[0], 1, 512), h = Mathf.clamp(wh[1], 1, 512);
            d.hide();
            done.get(nm[0], w, h);
        });
        d.closeOnBack();
        d.show();
    }

    void showNew(){
        sizeDialog("New sprite", SpriteLibrary.unique("sprite"), true, 32, 32, (n, w, h) -> {
            String nn = SpriteLibrary.unique(n);
            SpriteLibrary.save(nn, new Pixmap(w, h));
            open(nn, w, h);
        });
    }

    void showResize(){
        sizeDialog("Canvas size (keeps the picture centred)", name, false, doc().w, doc().h, (n, w, h) -> {
            canvas.edit(() -> {
                SpriteDoc d = doc();
                d.anchor();
                for(Layer l : d.layers){
                    Pixmap np = SpriteUtil.resize(l.pix, w, h);
                    l.pix.dispose();
                    l.pix = np;
                }
                d.w = w; d.h = h; d.sel = null;
            });
            Core.app.post(canvas::fit);
        });
    }

    void duplicate(){
        flush();
        String nn = SpriteLibrary.unique(name);
        SpriteDoc d = doc();
        SpriteLibrary.save(nn, SpriteUtil.copy(d.flatten()));
        d.save(nn);
        open(nn, 32, 32);
    }

    void showRename(){
        ui.showTextInput("Rename sprite", "New name", 64, name, s -> {
            String nn = SpriteLibrary.sanitize(s);
            if(nn.equals(name)) return;
            if(SpriteLibrary.exists(nn)){
                ui.showInfo("A sprite called " + nn + " already exists.");
                return;
            }
            flush();
            SpriteLibrary.rename(name, nn);
            name = nn;
            Core.settings.put("wse-last", nn);
        });
    }

    void showOpen(){
        pickSprite("Open sprite", null, true, n -> open(n, 32, 32));
    }

    public void pickSprite(String title, @Nullable int[] sizeHint, boolean manage, Cons<String> picked){
        flush();
        BaseDialog d = new BaseDialog(title);
        Table list = new Table();
        Runnable[] rebuild = {null};
        String[] search = {""};
        rebuild[0] = () -> {
            list.clear();
            list.top().left();
            Seq<String> names = SpriteLibrary.list();
            if(names.isEmpty()) list.add("[gray]No sprites yet. Make one in the editor first.");
            for(String n : names){
                if(!search[0].isEmpty() && !n.toLowerCase().contains(search[0].toLowerCase())) continue;
                Pixmap p = SpriteLibrary.get(n);
                if(p == null) continue;
                boolean fits = sizeHint == null || (p.height == sizeHint[1] && (p.width == sizeHint[0] || p.width % sizeHint[0] == 0)) || (p.width <= sizeHint[0] && p.height <= sizeHint[1]);
                list.table(Tex.underline, row -> {
                    row.left();
                    Texture t = SpriteLibrary.thumb(n);
                    if(t != null){
                        float sc = Math.min(48f / p.width, 48f / p.height);
                        row.add(new Image(new TextureRegion(t))).size(p.width * sc, p.height * sc).pad(4f);
                    }
                    row.add((fits ? "" : "[gray]") + n + "\n[lightgray]" + p.width + "x" + p.height).left().growX().padLeft(8f);
                    row.button("Use", Icon.ok, Styles.cleart, () -> { d.hide(); picked.get(n); }).size(110f, 46f);
                    if(manage){
                        row.button(Icon.trash, Styles.cleari, () -> ui.showConfirm("Delete " + n + "?", () -> {
                            boolean wasOpen = n.equals(name);
                            SpriteLibrary.delete(n);
                            if(wasOpen) switchAfterDelete();
                            rebuild[0].run();
                        })).size(46f);
                    }
                }).growX().pad(2f).row();
            }
        };
        d.cont.table(t -> {
            t.image(Icon.zoom).padRight(6f);
            t.field("", s -> { search[0] = s; rebuild[0].run(); }).growX();
        }).growX().row();
        rebuild[0].run();
        d.cont.pane(list).grow().width(Math.min(600f, Core.graphics.getWidth() / Scl.scl() - 40f));
        d.addCloseButton();
        d.hidden(() -> { if(isShown()) rebuild(); });
        d.show();
    }

    void importPng(){
        FileChooser.open("png").submit(fi -> Core.app.post(() -> {
            try{
                Pixmap p = new Pixmap(fi);
                String nn = SpriteLibrary.unique(fi.nameWithoutExtension());
                SpriteLibrary.save(nn, p);
                open(nn, p.width, p.height);
            }catch(Throwable e){
                ui.showException("Could not import that image", e);
            }
        }));
    }

    void importSheet(){
        FileChooser.open("png").submit(fi -> Core.app.post(() -> sliceSheet(fi)));
    }

    void sliceSheet(Fi fi){
            Pixmap sheet;
            try{
                sheet = new Pixmap(fi);
            }catch(Throwable e){
                ui.showException("Could not import that image", e);
                return;
            }
            BaseDialog d = new BaseDialog("Slice sprite sheet");
            int[] cell = {32, 32, 0, 0};
            String[] base = {SpriteLibrary.sanitize(fi.nameWithoutExtension())};
            d.cont.defaults().pad(4f).left();
            d.cont.add("[lightgray]" + fi.name() + ": " + sheet.width + "x" + sheet.height + ". Empty cells are skipped.").colspan(4).row();
            d.cont.add("Base name");
            d.cont.field(base[0], s -> base[0] = s).width(240f).colspan(3).row();
            String[] labels = {"Cell width", "Cell height", "Gap", "Margin"};
            for(int i = 0; i < 4; i++){
                int fi2 = i;
                d.cont.add(labels[i]);
                d.cont.field(cell[i] + "", TextField.TextFieldFilter.digitsOnly, s -> cell[fi2] = Strings.parseInt(s, cell[fi2])).width(90f);
                if(i % 2 == 1) d.cont.row();
            }
            d.buttons.defaults().size(180f, 54f);
            d.buttons.button("@cancel", Icon.cancel, () -> { d.hide(); sheet.dispose(); });
            d.buttons.button("Slice", Icon.ok, () -> {
                d.hide();
                int cw = Math.max(1, cell[0]), ch = Math.max(1, cell[1]), gap = cell[2], margin = cell[3];
                int count = 0;
                String first = null;
                for(int y = margin; y + ch <= sheet.height; y += ch + gap){
                    for(int x = margin; x + cw <= sheet.width; x += cw + gap){
                        Pixmap c = sheet.crop(x, y, cw, ch);
                        boolean empty = true;
                        for(int yy = 0; yy < ch && empty; yy++) for(int xx = 0; xx < cw && empty; xx++) if((c.get(xx, yy) & 0xff) != 0) empty = false;
                        if(empty){ c.dispose(); continue; }
                        String nn = SpriteLibrary.unique(SpriteLibrary.sanitize(base[0]) + "-" + (++count));
                        SpriteLibrary.save(nn, c);
                        if(first == null) first = nn;
                    }
                }
                sheet.dispose();
                ui.showInfoFade("Made " + count + " sprites");
                if(first != null) open(first, cw, ch);
            });
            d.show();
    }

    void exportPng(){
        flush();
        FileChooser.save("png").name(name + ".png").submit(fi -> {
            try{
                PixmapIO.writePng(fi, doc().flatten());
                ui.showInfoFade("Exported " + fi.name());
            }catch(Throwable e){
                ui.showException("Could not export", e);
            }
        });
    }

    void showCopyFromGame(){
        BaseDialog d = new BaseDialog("Start from a game sprite");
        Table grid = new Table();
        String[] search = {""};
        Runnable rebuild = () -> {
            grid.clear();
            grid.top().left();
            int cols = Math.max(4, (int)((Math.min(800f, Core.graphics.getWidth() / Scl.scl() - 60f)) / 54f));
            int i = 0, shown = 0;
            Seq<UnlockableContent> all = new Seq<>();
            all.addAll(content.blocks().select(b -> b.fullIcon != null && b.fullIcon.found()));
            all.addAll(content.units().select(u -> u.fullIcon != null && u.fullIcon.found()));
            all.addAll(content.items());
            all.addAll(content.liquids());
            for(UnlockableContent c : all){
                if(!search[0].isEmpty() && !c.localizedName.toLowerCase().contains(search[0].toLowerCase()) && !c.name.contains(search[0].toLowerCase())) continue;
                if(++shown > 300) break;
                grid.button(new TextureRegionDrawable(c.uiIcon), Styles.cleari, 40f, () -> {
                    d.hide();
                    Pixmap p = SpriteUtil.readRegion(c.fullIcon);
                    flush();
                    String nn = SpriteLibrary.unique(c.name);
                    SpriteLibrary.save(nn, p);
                    open(nn, p.width, p.height);
                }).size(52f).tooltip(c.localizedName);
                if(++i % cols == 0) grid.row();
            }
        };
        d.cont.table(t -> {
            t.image(Icon.zoom).padRight(6f);
            t.field("", s -> { search[0] = s; rebuild.run(); }).growX();
        }).growX().row();
        d.cont.add("[lightgray]Copies the sprite into your library as a new sprite to edit.").row();
        rebuild.run();
        d.cont.pane(grid).grow();
        d.addCloseButton();
        d.show();
    }

    void showSlots(){
        flush();
        if(!Slots.available()){
            Sprites.provingNotice();
            return;
        }
        BaseDialog d = new BaseDialog("Show \"" + name + "\" in game");
        Table t = new Table();
        t.top().left();
        Runnable[] rebuild = {null};
        int w = doc().w, h = doc().h;
        float pw = Math.min(640f, Core.graphics.getWidth() / Scl.scl() - 40f);
        rebuild[0] = () -> {
            t.clear();
            t.add("[lightgray]Tap [accent]Use[] on a test block or tile below. Then place it in the world: [accent]Paint test tiles[] (button at the bottom) for floors, walls, overlays and props, or the build menu [accent]Effect[] tab for blocks. It updates live while you draw.").wrap().width(pw - 20f).colspan(2).padBottom(8f).row();
            Seq<Slot> fitting = Slots.all.select(s -> h == s.h && (w == s.w || (s.variants() > 1 && w % s.w == 0)));
            Seq<Slot> others = Slots.all.select(s -> !fitting.contains(s));
            for(int pass = 0; pass < 2; pass++){
                Seq<Slot> list = pass == 0 ? fitting : others;
                if(list.isEmpty()) continue;
                t.add(pass == 0 ? "[accent]Fits this sprite (" + w + "x" + h + ")" : "[lightgray]Other sizes (the sprite will be centred)").left().colspan(2).padTop(6f).row();
                t.image().color(pass == 0 ? Pal.accent : Pal.gray).height(3f).width(pw - 20f).colspan(2).padBottom(4f).row();
                for(Slot s : list){
                    boolean mine = s.assigned().equals(name);
                    t.table(Tex.underline, row -> {
                        row.left();
                        row.image(s.block.uiIcon).size(40f).pad(4f).scaling(Scaling.fit);
                        String info = s.w + "x" + s.h + (s.variants() > 1 ? ", " + s.variants() + " variants" : "");
                        String cur = s.assigned().isEmpty() ? "[gray]placeholder" : (mine ? "[accent]" : "[white]") + s.assigned();
                        row.add(s.label + "  [gray]" + info + "\n" + cur).left().growX().padLeft(6f).wrap().width(pw - 200f);
                        if(mine){
                            row.button("Clear", Icon.cancel, Styles.cleart, () -> { Slots.assign(s, ""); rebuild[0].run(); }).size(120f, 46f);
                        }else{
                            row.button("Use", Icon.ok, Styles.cleart, () -> { Slots.assign(s, name); rebuild[0].run(); }).size(120f, 46f);
                        }
                    }).width(pw - 20f).pad(1f).colspan(2).row();
                }
            }
            t.add("[gray]A sprite N tiles wide and 1 tall (e.g. 96x32 on a floor) is split into N variants.").wrap().width(pw - 20f).colspan(2).padTop(8f).row();
        };
        rebuild[0].run();
        d.cont.pane(t).growY().width(pw);
        d.addCloseButton();
        if(state.isGame()){
            d.buttons.button("Paint test tiles", Icon.terrain, () -> {
                d.hide();
                hide();
                Sprites.brush.toggle(true);
            }).size(220f, 64f);
        }
        d.show();
    }

    void peek(){
        flush();
        hide();
        Sprites.showReturnButton = true;
    }
}
