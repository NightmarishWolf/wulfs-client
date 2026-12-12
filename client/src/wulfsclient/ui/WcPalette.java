package wulfsclient.ui;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import mindustry.ui.*;

/** The Nyfalis menu palette, plus flat panel drawables and button styles built from it. */
public class WcPalette{
    public static final Color
        stoneFill = Color.valueOf("151913d9"),
        stoneFillSolid = Color.valueOf("151913e6"),
        stoneHover = Color.valueOf("222a1de6"),
        stoneDown = Color.valueOf("0e110ce6"),
        mossDark = Color.valueOf("3b4a31"),
        moss = Color.valueOf("657a4e"),
        mossLight = Color.valueOf("a6c47a"),
        rust = Color.valueOf("c0612a"),
        rustDark = Color.valueOf("7a3512"),
        stoneText = Color.valueOf("a7aab2"),
        panelDarkFill = Color.valueOf("121610f2"),
        onFill = Color.valueOf("2c3626e6"),
        rustFill = Color.valueOf("1c150fe0");

    public static Panel panel, panelSolid, panelRust;
    public static ImageButton.ImageButtonStyle dockButton, dockButtonOn;
    public static TextButton.TextButtonStyle flatText, flatTextOn;

    public static void load(){
        panel = new Panel(stoneFill, mossDark);
        panelSolid = new Panel(panelDarkFill, mossDark);
        panelRust = new Panel(rustFill, rustDark);

        Panel up = new Panel(stoneFill, mossDark), over = new Panel(stoneHover, mossLight), down = new Panel(stoneDown, mossLight),
            on = new Panel(onFill, mossLight);

        dockButton = new ImageButton.ImageButtonStyle(){{
            this.up = up; this.over = over; this.down = down;
            imageUpColor = stoneText; imageOverColor = mossLight;
        }};
        dockButtonOn = new ImageButton.ImageButtonStyle(){{
            this.up = on; this.over = over; this.down = down;
            imageUpColor = mossLight; imageOverColor = Color.white;
        }};
        flatText = new TextButton.TextButtonStyle(){{
            this.up = up; this.over = over; this.down = down;
            font = Fonts.def; fontColor = Color.white; overFontColor = mossLight; disabledFontColor = Color.gray;
        }};
        flatTextOn = new TextButton.TextButtonStyle(){{
            this.up = on; this.over = over; this.down = down;
            font = Fonts.def; fontColor = mossLight; overFontColor = Color.white;
        }};
    }

    public static class Panel extends BaseDrawable{
        public Color fill, border;
        public float stroke = 2f;

        public Panel(Color fill, Color border){
            this.fill = fill;
            this.border = border;
            setMinWidth(Scl.scl(6f));
            setMinHeight(Scl.scl(6f));
            setPadding(Scl.scl(4f), Scl.scl(4f), Scl.scl(4f), Scl.scl(4f));
        }

        void setPadding(float l, float r, float t, float b){
            setLeftWidth(l); setRightWidth(r); setTopHeight(t); setBottomHeight(b);
        }

        @Override
        public void draw(float x, float y, float width, float height){
            float a = Draw.getColor().a;
            Draw.color(fill.r, fill.g, fill.b, fill.a * a);
            Fill.crect(x, y, width, height);
            float s = Math.max(1f, Scl.scl(stroke));
            Draw.color(border.r, border.g, border.b, border.a * a);
            Fill.crect(x, y, width, s);
            Fill.crect(x, y + height - s, width, s);
            Fill.crect(x, y, s, height);
            Fill.crect(x + width - s, y, s, height);
            Draw.color(1f, 1f, 1f, a);
        }
    }
}
