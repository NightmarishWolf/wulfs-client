package wulfsclient.core;

import arc.*;

/** A part of the client that can be switched off in settings. */
public abstract class WcModule{
    public final String id;

    protected WcModule(String id){
        this.id = id;
    }

    public boolean enabled(){
        return Core.settings.getBool("wc-module-" + id, true);
    }

    public abstract void load();
}
