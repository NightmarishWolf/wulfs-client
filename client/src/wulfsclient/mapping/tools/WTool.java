package wulfsclient.mapping.tools;

import arc.*;
import arc.scene.style.*;
import arc.scene.ui.layout.*;
import wulfsclient.mapping.*;

/** A tool added to the vanilla editor. Coordinates are in tiles (floats keep the sub-tile position). */
public abstract class WTool{
    public final String id;
    public final Drawable icon;

    protected WTool(String id, Drawable icon){
        this.id = id;
        this.icon = icon;
    }

    public String name(){
        return Core.bundle.get("wme.tool." + id);
    }

    public String description(){
        return Core.bundle.get("wme.tool." + id + ".description", "");
    }

    public void down(float x, float y){}

    public void drag(float x, float y){}

    public void up(float x, float y){}

    /** Mouse moved without pressing (desktop only). */
    public void hover(float x, float y){}

    /** Right click / back: cancel what you're doing. */
    public void cancel(){}

    public void draw(Overlay o){}

    public void options(Table t){}

    /** Called when the tool is picked or put away. */
    public void activated(){}

    public void deactivated(){}

    protected static int tx(float x){
        return (int)Math.floor(x);
    }
}
