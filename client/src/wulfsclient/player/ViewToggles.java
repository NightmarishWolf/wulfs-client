package wulfsclient.player;

import arc.*;
import mindustry.game.*;
import mindustry.gen.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static wulfsclient.WulfsClient.*;

/** Hide units, hide blocks, extra zoom out, and a shortcut to the game's free camera. */
public class ViewToggles extends WcModule{
    public ViewToggles(){ super("view"); }

    @Override
    public void load(){
        WulfsClient.action("hideunits", Icon.units, WcKeys.hideUnits, () -> {
            hideUnits = !hideUnits;
            say(bundle("action.hideunits") + ": " + (hideUnits ? "[wcaccent]on" : "[lightgray]off"));
        });
        WulfsClient.action("hideblocks", Icon.layers, WcKeys.hideBlocks, () -> {
            hideBlocks = !hideBlocks;
            say(bundle("action.hideblocks") + ": " + (hideBlocks ? "[wcaccent]on" : "[lightgray]off"));
        });
        WulfsClient.action("freecam", Icon.move, null, () -> {
            boolean d = !Core.settings.getBool("detach-camera", false);
            Core.settings.put("detach-camera", d);
            say(bundle("action.freecam") + ": " + (d ? "[wcaccent]on" : "[lightgray]off"));
        });
        Events.run(EventType.Trigger.update, ViewToggles::applyZoom);
    }

    /** Extra zoom out beyond the game's own slider: 1 = vanilla, up to 4x further. */
    public static void applyZoom(){
        int extra = Core.settings.getInt("wc-zoomout", 1);
        if(extra > 1 && Core.settings.getFloat("minzoomingamemultiplier", 1f) != extra) Core.settings.put("minzoomingamemultiplier", (float)extra);
    }
}
