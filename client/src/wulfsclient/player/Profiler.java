package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.scene.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.mod.Mods.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import wulfsclient.*;
import wulfsclient.core.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/**
 * Performance panel: frame time graph, entity counts, and a sampling profiler that looks at what the game thread
 * is doing every few milliseconds and adds it up by mod, by class and by method. Use it to find which of your
 * blocks, units or shaders is slow without attaching a real profiler.
 */
public class Profiler extends WcModule{
    public static boolean panelShown;
    static final float[] frameMs = new float[240];
    static int frameIndex;
    static Thread gameThread, sampler;
    static volatile boolean sampling;
    static final ObjectIntMap<String> byMethod = new ObjectIntMap<>(), byMod = new ObjectIntMap<>();
    static volatile int samples;
    static final ObjectMap<String, String> packages = new ObjectMap<>();

    public Profiler(){ super("profiler"); }

    @Override
    public void load(){
        gameThread = Thread.currentThread();
        WulfsClient.action("profiler", Icon.chartBarSmall, WcKeys.profiler, () -> panelShown = !panelShown);

        Core.app.addListener(new arc.ApplicationListener(){
            @Override
            public void update(){
                frameMs[frameIndex] = Core.graphics.getDeltaTime() * 1000f;
                frameIndex = (frameIndex + 1) % frameMs.length;
            }
        });

        WulfsClient.rightPanel(() -> enabled() && panelShown, t -> t.table(panelSolid, p -> {
            p.margin(8f);
            p.defaults().left();
            p.add("[wcaccent]" + WulfsClient.bundle("action.profiler")).row();
            p.add(new Graph()).size(300f, 70f).padTop(4f).row();
            p.label(() -> {
                float avg = 0, max = 0;
                for(float f : frameMs){ avg += f; max = Math.max(max, f); }
                avg /= frameMs.length;
                return Core.bundle.format("wc.profiler.frames", Core.graphics.getFramesPerSecond(), Strings.autoFixed(avg, 1), Strings.autoFixed(max, 1));
            }).width(300f).wrap().row();
            p.label(() -> Core.bundle.format("wc.profiler.counts", Groups.unit.size(), Groups.bullet.size(), Groups.build.size(), Groups.draw.size(), Groups.player.size())).width(300f).wrap().row();
            p.label(() -> {
                long used = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1024 / 1024;
                return Core.bundle.format("wc.profiler.memory", used, Runtime.getRuntime().maxMemory() / 1024 / 1024);
            }).width(300f).wrap().row();
            p.table(b -> {
                b.button(bb -> bb.label(() -> sampling ? WulfsClient.bundle("profiler.stop") : WulfsClient.bundle("profiler.start")), flatText, () -> {
                    if(sampling) stopSampling();
                    else startSampling();
                }).size(147f, 40f);
                b.button(WulfsClient.bundle("profiler.report"), flatText, Profiler::report).size(147f, 40f).padLeft(6f);
            }).padTop(6f).row();
            p.label(() -> sampling ? Core.bundle.format("wc.profiler.sampling", samples) : "").color(Color.lightGray).width(300f).wrap();
        }).width(320f));
    }

    static void startSampling(){
        byMethod.clear();
        byMod.clear();
        samples = 0;
        packages.clear();
        for(LoadedMod m : mods.list()){
            if(m.enabled() && m.main != null) packages.put(m.main.getClass().getPackageName(), m.meta.displayName);
        }
        sampling = true;
        sampler = new Thread(() -> {
            while(sampling){
                try{
                    StackTraceElement[] st = gameThread.getStackTrace();
                    record(st);
                    Thread.sleep(3);
                }catch(InterruptedException e){
                    return;
                }catch(Throwable ignored){}
            }
        }, "wulfs-profiler");
        sampler.setDaemon(true);
        sampler.start();
    }

    static void stopSampling(){
        sampling = false;
        if(sampler != null) sampler.interrupt();
    }

    static synchronized void record(StackTraceElement[] st){
        if(st.length == 0) return;
        samples++;
        String mod = null, method = null;
        for(StackTraceElement e : st){
            String c = e.getClassName();
            if(mod == null){
                for(var p : packages){
                    if(c.startsWith(p.key)){ mod = p.value; break; }
                }
            }
            if(method == null && !c.startsWith("java.") && !c.startsWith("jdk.") && !c.startsWith("sun.") && !c.startsWith("arc.struct") && !c.startsWith("arc.func")
                && !c.startsWith("arc.util") && !c.startsWith("arc.graphics") && !c.startsWith("arc.backend") && !c.startsWith("wulfsclient.player.Profiler")){
                method = simple(c) + "." + e.getMethodName();
            }
            if(mod != null && method != null) break;
        }
        String top = st[0].getClassName(), topMethod = st[0].getMethodName();
        if(topMethod.contains("SwapWindow")) method = "(" + WulfsClient.bundle("profiler.idle") + ")";
        else if(top.contains("SDLGL") || top.contains("lwjgl")) method = "(" + WulfsClient.bundle("profiler.gpu") + ") " + (method == null ? "" : method);
        byMethod.increment(method == null ? simple(top) + "." + st[0].getMethodName() : method);
        byMod.increment(mod == null ? WulfsClient.bundle("profiler.game") : mod);
    }

    static String simple(String c){
        int i = c.lastIndexOf('.');
        return i < 0 ? c : c.substring(i + 1);
    }

    static synchronized void report(){
        BaseDialog d = new BaseDialog(WulfsClient.bundle("profiler.reporttitle"));
        d.addCloseButton();
        int total = Math.max(1, samples);
        StringBuilder text = new StringBuilder();
        Table t = new Table();
        t.top().left().defaults().left().pad(2f);
        t.add(Core.bundle.format("wc.profiler.total", samples)).color(stoneText).colspan(2).row();
        t.add("[wcaccent]" + WulfsClient.bundle("profiler.bymod")).colspan(2).padTop(8f).row();
        for(var e : sorted(byMod)){
            t.add(e.key).width(380f);
            t.add(Strings.autoFixed(e.value * 100f / total, 1) + "%").row();
            text.append(e.key).append('\t').append(Strings.autoFixed(e.value * 100f / total, 1)).append("%\n");
        }
        t.add("[wcaccent]" + WulfsClient.bundle("profiler.bymethod")).colspan(2).padTop(8f).row();
        int n = 0;
        for(var e : sorted(byMethod)){
            if(n++ >= 40) break;
            t.add(e.key).width(380f).wrap();
            t.add(Strings.autoFixed(e.value * 100f / total, 1) + "%").row();
            text.append(e.key).append('\t').append(Strings.autoFixed(e.value * 100f / total, 1)).append("%\n");
        }
        d.cont.pane(t).grow().row();
        d.buttons.button("@wc.modcheck.copy", Icon.copy, () -> {
            Core.app.setClipboardText(text.toString());
            ui.showInfoFade("@copied");
        }).size(210f, 64f);
        d.show();
    }

    static Seq<ObjectIntMap.Entry<String>> sorted(ObjectIntMap<String> map){
        Seq<ObjectIntMap.Entry<String>> out = new Seq<>();
        for(var e : map){
            var c = new ObjectIntMap.Entry<String>();
            c.key = e.key;
            c.value = e.value;
            out.add(c);
        }
        out.sort(e -> -e.value);
        return out;
    }

    /** Frame times as bars; the line is 60 fps (16.7 ms). */
    static class Graph extends Element{
        @Override
        public void draw(){
            Draw.color(0f, 0f, 0f, 0.4f * parentAlpha);
            Fill.crect(x, y, width, height);
            float maxMs = 50f, bw = width / frameMs.length;
            for(int i = 0; i < frameMs.length; i++){
                float ms = frameMs[(frameIndex + i) % frameMs.length];
                Draw.color(ms > 33f ? rust : ms > 17.5f ? Color.valueOf("d8b25a") : mossLight, parentAlpha);
                Fill.crect(x + i * bw, y, Math.max(bw, 1f), Math.min(ms / maxMs, 1f) * height);
            }
            Draw.color(Color.white, 0.4f * parentAlpha);
            Fill.crect(x, y + 16.7f / maxMs * height, width, 1f);
            Draw.reset();
        }
    }
}
