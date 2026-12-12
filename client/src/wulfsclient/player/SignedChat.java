package wulfsclient.player;

import arc.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import mindustry.gen.*;
import wulfsclient.*;
import wulfsclient.core.*;

import java.security.*;
import java.util.regex.*;

import static mindustry.Vars.*;

/**
 * Signed chat between Wülfs Client players.
 *
 * Each client keeps a secret seed and walks a hash chain backwards: message n carries H^(N-n)(seed). Anyone can check
 * that hashing a new tag gives the previous tag from the same chain, but nobody can make the next tag without the seed.
 * So once you've seen someone's messages, a message with the next tag of their chain is really from them, and a
 * message under their name without it isn't. The tag is 8 bytes hidden in two colour tags at the end of the message,
 * so players without the client see nothing.
 */
public class SignedChat extends WcModule{
    static final int chainLength = 50000, maxSkip = 64;
    static final Pattern tagPattern = Pattern.compile("\\[#([0-9a-f]{8})\\]\\[#([0-9a-f]{8})\\]\\[\\]\\[\\]$");
    /** chain head (hex) -> name it was first seen with */
    static final ObjectMap<String, String> heads = new ObjectMap<>();
    /** name (no colours) -> current chain head, to notice unsigned messages under a known name */
    static final ObjectMap<String, String> byName = new ObjectMap<>();
    static MessageDigest sha;

    public SignedChat(){ super("signedchat"); }

    @Override
    public void load(){
        try{ sha = MessageDigest.getInstance("SHA-256"); }catch(Exception e){ Log.err(e); return; }
        readKnown();

        WulfsClient.outgoingFilters.add(msg -> {
            if(!enabled() || !Core.settings.getBool("wc-signed-chat", true) || !net.active()) return msg;
            if(msg.startsWith("/") && !(msg.startsWith("/t ") || msg.startsWith("/a "))) return msg;
            if(msg.length() + 26 > maxTextLength) return msg;
            return msg + tag(nextTag());
        });

        WulfsClient.incomingFilters.add(msg -> {
            if(!enabled()) return msg;
            Matcher m = tagPattern.matcher(msg);
            String plain = Strings.stripColors(msg);
            int colon = plain.indexOf(':');
            String name = colon > 0 && colon < 48 ? clean(plain.substring(0, colon)) : null;
            if(!m.find()){
                //unsigned message under the name of someone known to sign
                if(name != null && byName.containsKey(name) && Core.settings.getBool("wc-highlight-wulfs", true)){
                    return "[gray]" + Iconc.warning + "[] " + msg;
                }
                return msg;
            }
            String tag = m.group(1) + m.group(2);
            String body = msg.substring(0, m.start());
            String verdict = check(tag, name);
            if(!Core.settings.getBool("wc-highlight-wulfs", true)) return body;
            return verdict + body;
        });

        WulfsClient.command("signing", "", WulfsClient.bundle("cmd.signing"), a -> {
            boolean on = !Core.settings.getBool("wc-signed-chat", true);
            Core.settings.put("wc-signed-chat", on);
            WulfsClient.say(WulfsClient.bundle("sign.toggle") + ": " + (on ? "[wcaccent]on" : "[lightgray]off"));
        });
        WulfsClient.command("newidentity", "", WulfsClient.bundle("cmd.newidentity"), a -> {
            Core.settings.remove("wc-sign-seed");
            Core.settings.put("wc-sign-index", 0);
            WulfsClient.say(WulfsClient.bundle("sign.newidentity"));
        });
    }

    /** Returns the marker to put in front of a signed message, and remembers the chain. */
    static String check(String tag, @Nullable String name){
        //walk back up to maxSkip steps to find a head we know (messages we missed are skipped over)
        String h = tag;
        for(int i = 0; i < maxSkip; i++){
            h = hex(hash(decode(h)));
            String known = heads.get(h);
            if(known != null){
                heads.remove(h);
                heads.put(tag, known);
                byName.put(known, tag);
                saveKnown();
                if(name != null && !name.equals(known)){
                    //same person, different name: say who it really is
                    return "[wcaccent]" + Iconc.ok + "[lightgray](" + known + ")[] ";
                }
                return "[wcaccent]" + Iconc.ok + "[] ";
            }
        }
        //a chain we haven't seen before
        if(heads.containsKey(tag)) return "[wcwarn]" + Iconc.warning + "[] "; //replayed tag
        String who = name == null ? "?" : name;
        String previous = byName.get(who);
        heads.put(tag, who);
        byName.put(who, tag);
        saveKnown();
        if(previous != null) return "[wcwarn]" + Iconc.warning + "[lightgray](" + WulfsClient.bundle("sign.otherkey") + ")[] ";
        return "[lightgray]" + Iconc.ok + "[] ";
    }

    static String clean(String name){
        return name.replace("[", "").replace("]", "").trim();
    }

    static String tag(String hex){
        return "[#" + hex.substring(0, 8) + "][#" + hex.substring(8, 16) + "][][]";
    }

    static String nextTag(){
        String seed = Core.settings.getString("wc-sign-seed", "");
        int index = Core.settings.getInt("wc-sign-index", 0);
        if(seed.isEmpty() || index >= chainLength - 1){
            byte[] b = new byte[16];
            new SecureRandom().nextBytes(b);
            seed = hex(b);
            index = 0;
            Core.settings.put("wc-sign-seed", seed);
        }
        index++;
        Core.settings.put("wc-sign-index", index);
        byte[] v = hash(decode(seed));
        for(int i = 1; i < chainLength - index; i++) v = hash(v);
        return hex(v);
    }

    static byte[] hash(byte[] in){
        byte[] full = sha.digest(in);
        byte[] out = new byte[8];
        System.arraycopy(full, 0, out, 0, 8);
        return out;
    }

    static String hex(byte[] b){
        StringBuilder sb = new StringBuilder();
        for(byte x : b) sb.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return sb.toString();
    }

    static byte[] decode(String hex){
        byte[] out = new byte[hex.length() / 2];
        for(int i = 0; i < out.length; i++) out[i] = (byte)Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    static void readKnown(){
        try{
            String raw = Core.settings.getString("wc-sign-known", "");
            if(raw.isEmpty()) return;
            for(String line : raw.split("\n")){
                int i = line.indexOf(' ');
                if(i != 16) continue;
                String head = line.substring(0, 16), name = line.substring(17);
                heads.put(head, name);
                byName.put(name, head);
            }
        }catch(Throwable t){
            Log.err(t);
        }
    }

    static void saveKnown(){
        StringBuilder b = new StringBuilder();
        int n = 0;
        for(var e : byName){
            if(n++ > 300) break;
            b.append(e.value).append(' ').append(e.key).append('\n');
        }
        Core.settings.put("wc-sign-known", b.toString());
    }
}
