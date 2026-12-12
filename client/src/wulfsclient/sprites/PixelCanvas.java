package wulfsclient.sprites;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.graphics.*;

/**
 * Zoomable pixel canvas on a layered {@link SpriteDoc}.
 * Mouse: left = primary colour, right = secondary colour, middle drag or Space+drag pans, wheel zooms.
 * Touch: one finger draws, two fingers pan + pinch zoom.
 */
public class PixelCanvas extends Element{
    public enum Tool{ pencil, eraser, fill, picker, line, rect, ellipse, shade, select, lasso, wand, move, pan }
    public enum SelMode{ replace, add, subtract }

    public SpriteDoc doc;
    Texture tex;
    TextureRegion texRegion;
    static Texture checker;
    /** Background behind transparent pixels: 0 light checker, 1 mid checker, 2 dark checker. */
    public static final String[] bgNames = {"Light checker", "Grey checker", "Dark checker"};
    static final Color[] bgTints = {Color.valueOf("c8c8d0"), Color.valueOf("7c7c88"), Color.valueOf("3a3a42")};
    boolean texDirty, changedThisFrame;

    public Tool tool = Tool.pencil;
    public Color color = new Color(0x6e7080ff), secondary = new Color(0, 0, 0, 0);
    public boolean mirrorX, mirrorY, grid = true, snap45 = true, pixelPerfect = true, filled, contiguous = true, tiled, shadeDarker;
    public boolean roundBrush;
    /** 0 = solid, 1 = 50% checker, 2 = 25% dots */
    public int dither;
    public int brush = 1;
    public SelMode selMode = SelMode.replace;
    public float zoom = 10f, panX, panY;
    /** Colours the shading tool steps through. */
    public Prov<Seq<Color>> shadePalette = Seq::new;

    final Seq<SpriteDoc.State> undo = new Seq<>(), redo = new Seq<>();

    public Runnable onLiveChange = () -> {};
    public Runnable onStrokeEnd = () -> {};
    public Cons<Color> onPick = c -> {};

    boolean stroking, panning, useSecondary, moving;
    int startX, startY, lastX, lastY, moveStartFX, moveStartFY;
    @Nullable Pixmap strokeBase;
    final IntSeq strokePts = new IntSeq();
    final IntSet touched = new IntSet();
    final FloatSeq lasso = new FloatSeq();
    @Nullable boolean[] selBase;
    final Vec2[] ptr = {new Vec2(), new Vec2()};
    final boolean[] down = new boolean[2];
    float pinchDist0, zoom0, pan0x, pan0y;
    final Vec2 mid0 = new Vec2(), lastPan = new Vec2();
    int hoverX = -1, hoverY = -1;

    public PixelCanvas(SpriteDoc doc){
        setDoc(doc, true);
        if(checker == null){
            Pixmap c = new Pixmap(2, 2);
            c.set(0, 0, 0xffffffff); c.set(1, 1, 0xffffffff);
            c.set(1, 0, 0xccccccff); c.set(0, 1, 0xccccccff);
            checker = new Texture(c);
            checker.setFilter(Texture.TextureFilter.nearest);
            checker.setWrap(Texture.TextureWrap.repeat);
            c.dispose();
        }

        addListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                Core.scene.setScrollFocus(PixelCanvas.this);
                Core.scene.setKeyboardFocus(PixelCanvas.this);
                if(pointer > 1) return false;
                ptr[pointer].set(x, y);
                down[pointer] = true;

                if(pointer == 1){
                    cancelStroke();
                    pinchDist0 = ptr[0].dst(ptr[1]);
                    zoom0 = zoom;
                    mid0.set(ptr[0]).add(ptr[1]).scl(0.5f);
                    pan0x = panX; pan0y = panY;
                    return true;
                }

                if(button == KeyCode.mouseMiddle || tool == Tool.pan || Core.input.keyDown(KeyCode.space)){
                    panning = true;
                    lastPan.set(x, y);
                    return true;
                }
                useSecondary = button == KeyCode.mouseRight;
                beginStroke(x, y);
                return true;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                if(pointer > 1) return;
                ptr[pointer].set(x, y);
                if(down[0] && down[1]){
                    float d = ptr[0].dst(ptr[1]);
                    if(pinchDist0 > 1f) zoom = Mathf.clamp(zoom0 * d / pinchDist0, 1f, 80f);
                    Vec2 mid = Tmp.v1.set(ptr[0]).add(ptr[1]).scl(0.5f);
                    panX = pan0x + (mid.x - mid0.x);
                    panY = pan0y + (mid.y - mid0.y);
                    return;
                }
                if(panning){
                    panX += x - lastPan.x;
                    panY += y - lastPan.y;
                    lastPan.set(x, y);
                    return;
                }
                if(stroking) dragStroke(x, y);
                updateHover(x, y);
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(pointer > 1) return;
                down[pointer] = false;
                if(panning && pointer == 0){
                    panning = false;
                    return;
                }
                if(stroking && pointer == 0) endStroke(x, y);
            }

            @Override
            public boolean mouseMoved(InputEvent event, float x, float y){
                updateHover(x, y);
                return false;
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Element toActor){
                if(pointer == -1){ hoverX = hoverY = Integer.MIN_VALUE / 4; }
            }

            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                zoomAt(x, y, amountY > 0 ? 1f / 1.2f : 1.2f);
                return true;
            }
        });
    }

    // ------------------------------------------------------------ view

    public void zoomAt(float x, float y, float factor){
        float nz = Mathf.clamp(zoom * factor, 1f, 80f);
        float f = nz / zoom;
        float cx = width / 2f + panX, cy = height / 2f + panY;
        panX = (cx - x) * f + x - width / 2f;
        panY = (cy - y) * f + y - height / 2f;
        zoom = nz;
    }

    public void fit(){
        if(width <= 0 || height <= 0) return;
        float span = tiled ? 1.6f : 1f;
        zoom = Math.max(1f, Mathf.floor(Math.min((width - Scl.scl(16f)) / (doc.w * span), (height - Scl.scl(16f)) / (doc.h * span))));
        panX = panY = 0;
    }

    public void setDoc(SpriteDoc d, boolean resetHistory){
        doc = d;
        refreshTexture();
        if(resetHistory){
            undo.each(SpriteDoc.State::dispose); undo.clear();
            redo.each(SpriteDoc.State::dispose); redo.clear();
        }
    }

    void refreshTexture(){
        if(tex == null || tex.width != doc.w || tex.height != doc.h){
            if(tex != null) tex.dispose();
            tex = SpriteUtil.texture(doc.flatten());
            texRegion = new TextureRegion(tex);
            texDirty = false;
        }else{
            texDirty = true;
        }
    }

    public Pixmap image(){
        return doc.flatten();
    }

    // ------------------------------------------------------------ history

    public void snapshot(){
        undo.add(doc.snapshot());
        if(undo.size > 60) undo.remove(0).dispose();
        redo.each(SpriteDoc.State::dispose);
        redo.clear();
    }

    public void undo(){
        if(stroking) return;
        if(undo.isEmpty()) return;
        redo.add(doc.snapshot());
        doc.restore(undo.pop());
        refreshTexture();
        changed(); onStrokeEnd.run();
    }

    public void redo(){
        if(stroking) return;
        if(redo.isEmpty()) return;
        undo.add(doc.snapshot());
        doc.restore(redo.pop());
        refreshTexture();
        changed(); onStrokeEnd.run();
    }

    /** Runs an edit as one undo step. */
    public void edit(Runnable r){
        snapshot();
        r.run();
        refreshTexture();
        changed();
        onStrokeEnd.run();
    }

    public void changed(){
        texDirty = true;
        changedThisFrame = true;
    }

    // ------------------------------------------------------------ coordinates

    float imgX(){ return width / 2f + panX - doc.w * zoom / 2f; }
    float imgY(){ return height / 2f + panY - doc.h * zoom / 2f; }

    int toPx(float x){ return Mathf.floor((x - imgX()) / zoom); }
    int toPy(float y){ return doc.h - 1 - Mathf.floor((y - imgY()) / zoom); }

    void updateHover(float x, float y){
        hoverX = toPx(x); hoverY = toPy(y);
    }

    int wrapX(int x){ return tiled ? Mathf.mod(x, doc.w) : x; }
    int wrapY(int y){ return tiled ? Mathf.mod(y, doc.h) : y; }

    // ------------------------------------------------------------ strokes

    int paintColor(){
        if(tool == Tool.eraser) return 0;
        return (useSecondary ? secondary : color).rgba8888();
    }

    boolean isSelectTool(){
        return tool == Tool.select || tool == Tool.lasso || tool == Tool.wand;
    }

    void beginStroke(float x, float y){
        int px = toPx(x), py = toPy(y);
        if(tool == Tool.picker){
            int wx = wrapX(px), wy = wrapY(py);
            if(wx >= 0 && wy >= 0 && wx < doc.w && wy < doc.h){
                int v = doc.flatten().get(wx, wy);
                if((v & 0xff) != 0){
                    Color target = useSecondary ? secondary : color;
                    target.set(v);
                    onPick.get(target);
                }
            }
            return;
        }

        if(tool == Tool.move){
            snapshot();
            if(doc.floating == null) doc.lift();
            if(doc.floating == null){ undo.pop().dispose(); return; }
            stroking = moving = true;
            startX = px; startY = py;
            moveStartFX = doc.floatX; moveStartFY = doc.floatY;
            changed();
            return;
        }

        snapshot();
        //anything else drops a floating selection first
        if(doc.floating != null) doc.anchor();
        stroking = true;
        startX = lastX = px; startY = lastY = py;
        strokePts.clear();
        touched.clear();

        if(tool == Tool.fill){
            fill(wrapX(px), wrapY(py), paintColor());
            changed();
            return;
        }
        if(isSelectTool()){
            SelMode mode = effectiveSelMode();
            selBase = mode == SelMode.replace || doc.sel == null ? null : doc.sel.clone();
            if(tool == Tool.lasso){
                lasso.clear();
                lasso.add(px + 0.5f, py + 0.5f);
            }else if(tool == Tool.wand){
                wandSelect(wrapX(px), wrapY(py));
                changed();
            }else{
                dragStroke(x, y);
            }
            return;
        }
        strokeBase = SpriteUtil.copy(doc.layer().pix);
        dragStroke(x, y);
    }

    SelMode effectiveSelMode(){
        if(Core.input.keyDown(KeyCode.shiftLeft) || Core.input.keyDown(KeyCode.shiftRight)) return SelMode.add;
        if(Core.input.keyDown(KeyCode.altLeft) || Core.input.keyDown(KeyCode.altRight)) return SelMode.subtract;
        return selMode;
    }

    void dragStroke(float x, float y){
        int px = toPx(x), py = toPy(y);
        Pixmap lp = doc.layer().pix;
        switch(tool){
            case pencil, eraser -> {
                SpriteUtil.line(lastX, lastY, px, py, (ax, ay) -> {
                    int packed = Point2.pack(ax, ay);
                    if(strokePts.size > 0 && packed == strokePts.peek()) return;
                    strokePts.add(packed);
                    plot(ax, ay);
                    //pixel-perfect: remove the corner pixel of an L shape
                    if(pixelPerfect && brush == 1 && strokePts.size >= 3){
                        int a = strokePts.get(strokePts.size - 3), b = strokePts.get(strokePts.size - 2), c = strokePts.peek();
                        int ax0 = Point2.x(a), ay0 = Point2.y(a), bx = Point2.x(b), by = Point2.y(b), cx = Point2.x(c), cy = Point2.y(c);
                        if(Math.abs(ax0 - cx) == 1 && Math.abs(ay0 - cy) == 1 && (bx == ax0 || by == ay0) && (bx == cx || by == cy)){
                            restorePixel(bx, by);
                            strokePts.removeIndex(strokePts.size - 2);
                        }
                    }
                });
                lastX = px; lastY = py;
                changed();
            }
            case shade -> {
                SpriteUtil.line(lastX, lastY, px, py, this::shadePlot);
                lastX = px; lastY = py;
                changed();
            }
            case line -> {
                resetToBase(lp);
                int ex = px, ey = py;
                if(snap45){
                    int dx = px - startX, dy = py - startY;
                    int adx = Math.abs(dx), ady = Math.abs(dy);
                    if(adx > ady * 2){ ey = startY; }
                    else if(ady > adx * 2){ ex = startX; }
                    else{
                        int d = Math.max(adx, ady);
                        ex = startX + (int)Math.signum(dx) * d;
                        ey = startY + (int)Math.signum(dy) * d;
                    }
                }
                SpriteUtil.line(startX, startY, ex, ey, this::plot);
                changed();
            }
            case rect -> {
                resetToBase(lp);
                int[] r = box(px, py);
                if(filled){
                    for(int yy = r[1]; yy <= r[3]; yy++) for(int xx = r[0]; xx <= r[2]; xx++) plot1(xx, yy);
                }else{
                    SpriteUtil.line(r[0], r[1], r[2], r[1], this::plot);
                    SpriteUtil.line(r[0], r[3], r[2], r[3], this::plot);
                    SpriteUtil.line(r[0], r[1], r[0], r[3], this::plot);
                    SpriteUtil.line(r[2], r[1], r[2], r[3], this::plot);
                }
                changed();
            }
            case ellipse -> {
                resetToBase(lp);
                int[] r = box(px, py);
                if(filled) SpriteUtil.ellipse(r[0], r[1], r[2], r[3], true, this::plot1);
                else SpriteUtil.ellipse(r[0], r[1], r[2], r[3], false, this::plot);
                changed();
            }
            case select -> {
                lastX = px; lastY = py;
                int[] r = box(px, py);
                boolean[] m = new boolean[doc.w * doc.h];
                for(int yy = Math.max(0, r[1]); yy <= Math.min(doc.h - 1, r[3]); yy++)
                    for(int xx = Math.max(0, r[0]); xx <= Math.min(doc.w - 1, r[2]); xx++) m[xx + yy * doc.w] = true;
                applySel(m);
                changed();
            }
            case lasso -> {
                float lx = px + 0.5f, ly = py + 0.5f;
                if(lasso.get(lasso.size - 2) != lx || lasso.get(lasso.size - 1) != ly) lasso.add(lx, ly);
                changed();
            }
            case move -> {
                if(moving){
                    doc.floatX = moveStartFX + (px - startX);
                    doc.floatY = moveStartFY + (py - startY);
                    changed();
                }
            }
            default -> {}
        }
    }

    int[] box(int px, int py){
        int x0 = Math.min(startX, px), x1 = Math.max(startX, px), y0 = Math.min(startY, py), y1 = Math.max(startY, py);
        if((Core.input.keyDown(KeyCode.shiftLeft) || Core.input.keyDown(KeyCode.shiftRight)) && !isSelectTool()){
            int d = Math.max(x1 - x0, y1 - y0);
            if(px < startX) x0 = x1 - d; else x1 = x0 + d;
            if(py < startY) y0 = y1 - d; else y1 = y0 + d;
        }
        return new int[]{x0, y0, x1, y1};
    }

    void resetToBase(Pixmap lp){
        if(strokeBase != null) lp.draw(strokeBase, 0, 0, lp.width, lp.height, 0, 0, lp.width, lp.height, false, false);
    }

    void restorePixel(int x, int y){
        if(strokeBase == null) return;
        Pixmap lp = doc.layer().pix;
        int[] pts = mirrored(wrapX(x), wrapY(y));
        for(int i = 0; i < pts.length; i += 2){
            if(lp.in(pts[i], pts[i + 1])) lp.set(pts[i], pts[i + 1], strokeBase.get(pts[i], pts[i + 1]));
        }
    }

    void endStroke(float x, float y){
        stroking = false;
        if(tool == Tool.lasso){
            if(lasso.size >= 6){
                boolean[] m = new boolean[doc.w * doc.h];
                for(int yy = 0; yy < doc.h; yy++) for(int xx = 0; xx < doc.w; xx++){
                    if(SpriteUtil.inPolygon(lasso, xx + 0.5f, yy + 0.5f)) m[xx + yy * doc.w] = true;
                }
                for(int i = 0; i < lasso.size; i += 2){
                    int lx = (int)lasso.get(i), ly = (int)lasso.get(i + 1);
                    if(lx >= 0 && ly >= 0 && lx < doc.w && ly < doc.h) m[lx + ly * doc.w] = true;
                }
                applySel(m);
                changed();
            }
            lasso.clear();
        }
        if(tool == Tool.select && startX == lastX && startY == lastY && effectiveSelMode() == SelMode.replace){
            //a single click with the marquee deselects
            doc.sel = null;
            changed();
        }
        moving = false;
        selBase = null;
        if(strokeBase != null){ strokeBase.dispose(); strokeBase = null; }
        onStrokeEnd.run();
    }

    void cancelStroke(){
        if(!stroking) return;
        stroking = false;
        moving = false;
        if(!undo.isEmpty()){
            doc.restore(undo.pop());
            refreshTexture();
            changed();
        }
        if(strokeBase != null){ strokeBase.dispose(); strokeBase = null; }
        lasso.clear();
    }

    void applySel(boolean[] m){
        SelMode mode = effectiveSelMode();
        if(selBase == null || mode == SelMode.replace){
            doc.sel = any(m) ? m : null;
            return;
        }
        boolean[] out = selBase.clone();
        for(int i = 0; i < out.length; i++){
            if(mode == SelMode.add) out[i] |= m[i];
            else if(m[i]) out[i] = false;
        }
        doc.sel = any(out) ? out : null;
    }

    static boolean any(boolean[] m){
        for(boolean b : m) if(b) return true;
        return false;
    }

    void wandSelect(int x, int y){
        Pixmap lp = doc.layer().pix;
        if(!lp.in(x, y)) return;
        int target = lp.get(x, y);
        boolean[] m = new boolean[doc.w * doc.h];
        if(contiguous){
            IntSeq stack = new IntSeq();
            stack.add(Point2.pack(x, y));
            while(!stack.isEmpty()){
                int p = stack.pop();
                int cx = Point2.x(p), cy = Point2.y(p);
                if(tiled){ cx = Mathf.mod(cx, doc.w); cy = Mathf.mod(cy, doc.h); }
                if(!lp.in(cx, cy) || m[cx + cy * doc.w] || !same(lp.get(cx, cy), target)) continue;
                m[cx + cy * doc.w] = true;
                stack.add(Point2.pack(cx + 1, cy)); stack.add(Point2.pack(cx - 1, cy));
                stack.add(Point2.pack(cx, cy + 1)); stack.add(Point2.pack(cx, cy - 1));
            }
        }else{
            for(int yy = 0; yy < doc.h; yy++) for(int xx = 0; xx < doc.w; xx++) m[xx + yy * doc.w] = same(lp.get(xx, yy), target);
        }
        applySel(m);
    }

    static boolean same(int a, int b){
        return a == b || ((a & 0xff) == 0 && (b & 0xff) == 0);
    }

    void fill(int x, int y, int c){
        Pixmap lp = doc.layer().pix;
        if(!lp.in(x, y) || !doc.selected(x, y)) return;
        int target = lp.get(x, y);
        if(contiguous){
            if(target == c && dither == 0) return;
            boolean[] seen = new boolean[doc.w * doc.h];
            IntSeq stack = new IntSeq();
            stack.add(Point2.pack(x, y));
            while(!stack.isEmpty()){
                int p = stack.pop();
                int cx = Point2.x(p), cy = Point2.y(p);
                if(tiled){ cx = Mathf.mod(cx, doc.w); cy = Mathf.mod(cy, doc.h); }
                if(!lp.in(cx, cy) || seen[cx + cy * doc.w] || !same(lp.get(cx, cy), target) || !doc.selected(cx, cy)) continue;
                seen[cx + cy * doc.w] = true;
                stack.add(Point2.pack(cx + 1, cy)); stack.add(Point2.pack(cx - 1, cy));
                stack.add(Point2.pack(cx, cy + 1)); stack.add(Point2.pack(cx, cy - 1));
            }
            for(int i = 0; i < seen.length; i++){
                if(seen[i] && ditherOk(i % doc.w, i / doc.w)) lp.set(i % doc.w, i / doc.w, c);
            }
        }else{
            //replace this colour everywhere (inside the selection)
            for(int yy = 0; yy < doc.h; yy++) for(int xx = 0; xx < doc.w; xx++){
                if(same(lp.get(xx, yy), target) && doc.selected(xx, yy) && ditherOk(xx, yy)) lp.set(xx, yy, c);
            }
        }
    }

    boolean ditherOk(int x, int y){
        return switch(dither){
            case 1 -> ((x + y) & 1) == 0;
            case 2 -> (x & 1) == 0 && (y & 1) == 0;
            default -> true;
        };
    }

    /** Plots with the brush (size, shape, mirror, dither, selection, tiling). */
    void plot(int x, int y){
        int r = brush - 1, lo = -(r / 2), hi = r - r / 2;
        float c = (lo + hi) / 2f, rad = brush / 2f;
        for(int ox = lo; ox <= hi; ox++){
            for(int oy = lo; oy <= hi; oy++){
                if(roundBrush && brush > 2 && Mathf.dst(ox - c, oy - c) > rad - 0.25f) continue;
                plot1(x + ox, y + oy);
            }
        }
    }

    void plot1(int x, int y){
        int c = paintColor();
        int[] pts = mirrored(wrapX(x), wrapY(y));
        Pixmap lp = doc.layer().pix;
        for(int i = 0; i < pts.length; i += 2){
            int px = pts[i], py = pts[i + 1];
            if(!lp.in(px, py) || !doc.selected(px, py) || !ditherOk(px, py)) continue;
            lp.set(px, py, c);
        }
    }

    int[] mirrored(int x, int y){
        int mx = doc.w - 1 - x, my = doc.h - 1 - y;
        if(mirrorX && mirrorY) return new int[]{x, y, mx, y, x, my, mx, my};
        if(mirrorX) return new int[]{x, y, mx, y};
        if(mirrorY) return new int[]{x, y, x, my};
        return new int[]{x, y};
    }

    /** Shading ink: steps each pixel one colour lighter (or darker) along its hue's ramp, once per stroke. */
    void shadePlot(int x, int y){
        int r = brush - 1, lo = -(r / 2), hi = r - r / 2;
        Seq<Color> pal = shadePalette.get();
        boolean darker = shadeDarker != useSecondary;
        Pixmap lp = doc.layer().pix;
        for(int ox = lo; ox <= hi; ox++) for(int oy = lo; oy <= hi; oy++){
            int[] pts = mirrored(wrapX(x + ox), wrapY(y + oy));
            for(int i = 0; i < pts.length; i += 2){
                int px = pts[i], py = pts[i + 1];
                if(!lp.in(px, py) || !doc.selected(px, py) || !touched.add(Point2.pack(px, py))) continue;
                int v = lp.get(px, py);
                if((v & 0xff) == 0) continue;
                int next = SpriteUtil.shadeStep(v, pal, darker);
                if(next != v) lp.set(px, py, next);
            }
        }
    }

    // ------------------------------------------------------------ drawing

    @Override
    public void act(float delta){
        super.act(delta);
        if(changedThisFrame){
            changedThisFrame = false;
            onLiveChange.run();
        }
    }

    public void syncTexture(){
        if(texDirty){
            refreshTexture();
            if(texDirty){
                tex.draw(doc.flatten());
                texDirty = false;
            }
        }
    }

    @Override
    public void draw(){
        validate();
        syncTexture();

        Draw.color(0.08f, 0.08f, 0.1f, parentAlpha);
        Fill.crect(x, y, width, height);

        if(clipBegin()){
            float iw = doc.w * zoom, ih = doc.h * zoom;
            float ix = x + imgX(), iy = y + imgY();

            int range = tiled ? 1 : 0;
            for(int i = -range; i <= range; i++) for(int j = -range; j <= range; j++){
                Tmp.tr1.set(checker);
                Tmp.tr1.set(0f, 0f, doc.w / 2f, doc.h / 2f);
                Draw.color(bgTints[Mathf.clamp(Core.settings.getInt("wse-bg", 0), 0, 2)], parentAlpha);
                Draw.rect(Tmp.tr1, ix + iw / 2f + i * iw, iy + ih / 2f + j * ih, iw, ih);
                Draw.color(1f, 1f, 1f, parentAlpha);
                Draw.rect(texRegion, ix + iw / 2f + i * iw, iy + ih / 2f + j * ih, iw, ih);
            }
            if(tiled){
                Draw.color(0f, 0f, 0f, 0.3f * parentAlpha);
                Fill.crect(ix - iw, iy - ih, iw * 3, ih);
                Fill.crect(ix - iw, iy + ih, iw * 3, ih);
                Fill.crect(ix - iw, iy, iw, ih);
                Fill.crect(ix + iw, iy, iw, ih);
            }

            if(grid && zoom >= 6f){
                Lines.stroke(1f);
                Draw.color(1f, 1f, 1f, 0.09f * parentAlpha);
                for(int i = 1; i < doc.w; i++) if(i % 32 != 0) Lines.line(ix + i * zoom, iy, ix + i * zoom, iy + ih);
                for(int i = 1; i < doc.h; i++) if(i % 32 != 0) Lines.line(ix, iy + i * zoom, ix + iw, iy + i * zoom);
            }
            if(grid){
                Lines.stroke(Scl.scl(1.5f));
                Draw.color(Pal.accent, 0.45f * parentAlpha);
                for(int i = 32; i < doc.w; i += 32) Lines.line(ix + i * zoom, iy, ix + i * zoom, iy + ih);
                for(int i = 32; i < doc.h; i += 32) Lines.line(ix, iy + i * zoom, ix + iw, iy + i * zoom);
            }

            Lines.stroke(Scl.scl(1f));
            if(mirrorX){
                Draw.color(Color.sky, 0.6f * parentAlpha);
                Lines.line(ix + iw / 2f, iy, ix + iw / 2f, iy + ih);
            }
            if(mirrorY){
                Draw.color(Color.sky, 0.6f * parentAlpha);
                Lines.line(ix, iy + ih / 2f, ix + iw, iy + ih / 2f);
            }

            Draw.color(Color.gray, parentAlpha);
            Lines.rect(ix, iy, iw, ih);

            drawSelection(ix, iy);

            if(tool == Tool.lasso && lasso.size >= 4){
                Draw.color(Color.white, parentAlpha);
                Lines.stroke(Scl.scl(1.5f));
                for(int i = 0; i + 3 < lasso.size; i += 2){
                    Lines.line(ix + lasso.get(i) * zoom, iy + (doc.h - lasso.get(i + 1)) * zoom, ix + lasso.get(i + 2) * zoom, iy + (doc.h - lasso.get(i + 3)) * zoom);
                }
            }

            boolean hoverOn = tiled ? hoverX > -doc.w && hoverY > -doc.h && hoverX < doc.w * 2 && hoverY < doc.h * 2 : hoverX >= 0 && hoverY >= 0 && hoverX < doc.w && hoverY < doc.h;
            if(hoverOn && tool != Tool.pan && tool != Tool.move){
                Draw.color(Color.white, 0.8f * parentAlpha);
                Lines.stroke(Math.max(1f, zoom / 10f));
                int r = (tool == Tool.pencil || tool == Tool.eraser || tool == Tool.shade || tool == Tool.line || tool == Tool.rect || tool == Tool.ellipse) ? brush - 1 : 0;
                int lo = -(r / 2);
                float hx = ix + (hoverX + lo) * zoom, hy = iy + (doc.h - 1 - hoverY - (r - r / 2)) * zoom;
                Lines.rect(hx, hy, zoom * (r + 1), zoom * (r + 1));
            }
            Draw.flush();
            clipEnd();
        }
        Draw.reset();
    }

    /** Marching-ants outline of the selection or the floating image. */
    void drawSelection(float ix, float iy){
        boolean[] mask;
        int ox = 0, oy = 0, mw = doc.w, mh = doc.h;
        if(doc.floating != null){
            mask = doc.floatMask; ox = doc.floatX; oy = doc.floatY; mw = doc.floating.width; mh = doc.floating.height;
        }else if(doc.sel != null){
            mask = doc.sel;
        }else return;

        Lines.stroke(Scl.scl(1.5f));
        int t = (int)(Time.globalTime / 10f);
        for(int y = 0; y < mh; y++){
            for(int x = 0; x < mw; x++){
                if(!mask[x + y * mw]) continue;
                boolean l = x == 0 || !mask[x - 1 + y * mw], r = x == mw - 1 || !mask[x + 1 + y * mw];
                boolean top = y == 0 || !mask[x + (y - 1) * mw], bot = y == mh - 1 || !mask[x + (y + 1) * mw];
                if(!(l || r || top || bot)) continue;
                float sx = ix + (x + ox) * zoom, sy = iy + (doc.h - 1 - (y + oy)) * zoom;
                Draw.color(((x + y + t) & 1) == 0 ? Color.white : Color.black, parentAlpha);
                if(l) Lines.line(sx, sy, sx, sy + zoom);
                if(r) Lines.line(sx + zoom, sy, sx + zoom, sy + zoom);
                if(top) Lines.line(sx, sy + zoom, sx + zoom, sy + zoom);
                if(bot) Lines.line(sx, sy, sx + zoom, sy);
            }
        }
    }

    public String hoverText(){
        return hoverX >= 0 && hoverY >= 0 && hoverX < doc.w && hoverY < doc.h ? hoverX + ", " + hoverY : "";
    }
}
