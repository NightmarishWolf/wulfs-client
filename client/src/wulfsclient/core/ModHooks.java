package wulfsclient.core;

import arc.*;
import arc.func.*;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.net.*;
import mindustry.net.Net.*;
import mindustry.world.*;
import wulfsclient.*;

import java.io.*;
import java.lang.reflect.*;

import static mindustry.Vars.*;

/**
 * When the client runs as a plain mod (Android, or a PC game that wasn't swapped), the game files have no Wülfs hooks.
 * This puts the same hooks in from the outside:
 * - outgoing chat: the network sender is wrapped, so ! commands stay local and signing still works
 * - incoming chat: new lines in the chat box are run through the incoming filters
 * - hide units / effects / blocks: hidden things are taken out of the draw list for the frame
 */
public class ModHooks{
    static boolean installed;
    static Seq<String> chatMessages;
    static int seenChat;
    static final Seq<Drawc> hiddenNow = new Seq<>();
    static Field tileview;
    static Object savedTiles;

    public static void install(){
        if(installed) return;
        installed = true;
        wrapNet();
        hostChat();
        Events.run(Trigger.update, ModHooks::filterIncoming);
        Events.run(Trigger.drawOver, ModHooks::beforeEntities);
        Events.run(Trigger.postDraw, ModHooks::afterEntities);
        Log.info("[Wülfs Client] running as a mod: hooks installed");
    }

    // ---- outgoing chat ----

    static void wrapNet(){
        try{
            Field f = Net.class.getDeclaredField("provider");
            f.setAccessible(true);
            NetProvider real = (NetProvider)f.get(net);
            if(real instanceof Wrapped) return;
            f.set(net, new Wrapped(real));
        }catch(Throwable t){
            Log.err("[Wülfs Client] couldn't hook outgoing chat; ! commands only work from the tool search", t);
        }
    }

    /** A host's own chat never goes through the network sender, so catch it in the server's chat filter instead. */
    static void hostChat(){
        if(netServer == null){ Core.app.post(ModHooks::hostChat); return; }
        netServer.admins.addChatFilter((p, msg) -> {
            if(p != player || !net.server() || msg == null) return msg;
            if(WulfsClient.onChat(msg)) return null;
            return WulfsClient.outgoing(msg);
        });
    }

    static class Wrapped implements NetProvider{
        final NetProvider real;
        Wrapped(NetProvider real){ this.real = real; }

        @Override public void sendClient(Object object, boolean reliable){
            if(object instanceof SendChatMessageCallPacket p && p.message != null){
                if(WulfsClient.onChat(p.message)) return; //a ! command: run here, never sent
                p.message = WulfsClient.outgoing(p.message);
            }
            real.sendClient(object, reliable);
        }
        @Override public void connectClient(String ip, int port, Runnable success) throws IOException{ real.connectClient(ip, port, success); }
        @Override public void disconnectClient(){ real.disconnectClient(); }
        @Override public void discoverServers(Cons<Host> callback, Runnable done){ real.discoverServers(callback, done); }
        @Override public void pingHost(String address, int port, Cons<Host> valid, Cons<Exception> failed){ real.pingHost(address, port, valid, failed); }
        @Override public void hostServer(int port) throws IOException{ real.hostServer(port); }
        @Override public Iterable<? extends NetConnection> getConnections(){ return real.getConnections(); }
        @Override public void closeServer(){ real.closeServer(); }
        @Override public void sendAllServer(Object object, Iterable<NetConnection> connections, boolean reliable){ real.sendAllServer(object, connections, reliable); }
        @Override public void sendAllServer(Object object, boolean reliable){ real.sendAllServer(object, reliable); }
        @Override public void sendExceptServer(NetConnection except, Object object, boolean reliable){ real.sendExceptServer(except, object, reliable); }
        @Override public void dispose(){ real.dispose(); }
    }

    // ---- incoming chat ----

    @SuppressWarnings("unchecked")
    static void filterIncoming(){
        if(ui == null || ui.chatfrag == null) return;
        try{
            if(chatMessages == null){
                Field f = ui.chatfrag.getClass().getDeclaredField("messages");
                f.setAccessible(true);
                chatMessages = (Seq<String>)f.get(ui.chatfrag);
                seenChat = chatMessages.size;
            }
        }catch(Throwable t){
            return;
        }
        Seq<String> m = chatMessages;
        if(m.size < seenChat) seenChat = 0; //cleared
        int fresh = m.size - seenChat;
        //new lines are inserted at the front
        for(int i = fresh - 1; i >= 0; i--){
            String out = WulfsClient.incoming(m.get(i));
            if(out == null) m.remove(i);
            else m.set(i, out);
        }
        seenChat = m.size;
    }

    // ---- hide units, effects and blocks ----

    static void beforeEntities(){
        hiddenNow.clear();
        Groups.draw.each(d -> { if(WulfsClient.skipDraw(d)) hiddenNow.add(d); });
        for(Drawc d : hiddenNow) Groups.draw.remove(d);

        if(WulfsClient.hideBlocks){
            try{
                if(tileview == null){
                    tileview = renderer.blocks.getClass().getDeclaredField("tileview");
                    tileview.setAccessible(true);
                }
                savedTiles = tileview.get(renderer.blocks);
                tileview.set(renderer.blocks, new Seq<Tile>());
            }catch(Throwable t){
                savedTiles = null;
            }
        }
    }

    static void afterEntities(){
        for(Drawc d : hiddenNow) if(d.isAdded()) Groups.draw.add(d);
        hiddenNow.clear();
        if(savedTiles != null){
            try{ tileview.set(renderer.blocks, savedTiles); }catch(Throwable ignored){}
            savedTiles = null;
        }
    }
}
