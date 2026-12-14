package wulfsclient.core;

import arc.*;
import arc.input.*;
import arc.math.geom.*;

import static mindustry.Vars.*;

/**
 * Where "the cursor" is in the world. On PC that's the mouse. On phones there's no hover, so it's the last spot
 * tapped on the map (taps on the UI don't count), which lets cursor tools like the inspector, tile history,
 * markers and go-to work by tapping the map first and then the tool.
 */
public class WcCursor{
    static final Vec2 lastTap = new Vec2();
    static boolean haveTap;

    public static void init(){
        Core.input.getInputProcessors().insert(0, new InputProcessor(){
            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, KeyCode button){
                //arc already gives y from the bottom here, like Core.input.mouse()
                if(state.isGame() && Core.scene.hit(screenX, screenY, true) == null){
                    lastTap.set(Core.camera.unproject(screenX, screenY));
                    haveTap = true;
                }
                return false;
            }
        });
    }

    public static boolean touch(){
        return mobile;
    }

    public static float x(){
        return touch() ? (haveTap ? lastTap.x : Core.camera.position.x) : Core.input.mouseWorldX();
    }

    public static float y(){
        return touch() ? (haveTap ? lastTap.y : Core.camera.position.y) : Core.input.mouseWorldY();
    }

    public static Vec2 world(){
        return new Vec2(x(), y());
    }
}
