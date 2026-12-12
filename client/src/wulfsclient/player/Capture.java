package wulfsclient.player;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import wulfsclient.*;
import wulfsclient.core.*;

import java.io.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;

import static mindustry.Vars.*;

/**
 * Records short clips of the game window, UI included. Press the capture key to start and again to stop.
 * Frames are saved as PNGs (full quality) and turned into a GIF when the recording stops,
 * in Mindustry/wulfs-client/captures/<date>/.
 */
public class Capture extends WcModule{
    public static boolean recording;
    static Fi folder;
    static int frames;
    static float timer, elapsed;
    static ExecutorService worker;

    public Capture(){ super("capture"); }

    @Override
    public void load(){
        WulfsClient.action("capture", Icon.play, WcKeys.capture, () -> {
            if(recording) stop();
            else start();
        });
        WulfsClient.command("clip", "", WulfsClient.bundle("cmd.clip"), a -> {
            if(recording) stop();
            else start();
        });

        Events.run(Trigger.uiDrawEnd, () -> {
            if(!recording) return;
            elapsed += Time.delta / 60f;
            int fps = Core.settings.getInt("wc-capture-fps", 15);
            if((timer -= Time.delta) > 0f) return;
            timer += 60f / fps;
            if(timer < 0f) timer = 0f;
            grab();
            if(elapsed > Core.settings.getInt("wc-capture-seconds", 10)) stop();
        });
    }

    static void start(){
        if(worker == null) worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "wulfs-capture");
            t.setDaemon(true);
            return t;
        });
        folder = dataDirectory.child("wulfs-client").child("captures").child(new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date()));
        folder.mkdirs();
        frames = 0;
        timer = 0f;
        elapsed = 0f;
        recording = true;
        WulfsClient.say(WulfsClient.bundle("capture.started"));
    }

    static void grab(){
        int w = Core.graphics.getWidth(), h = Core.graphics.getHeight();
        byte[] px = ScreenUtils.getFrameBufferPixels(0, 0, w, h, true);
        int scale = Core.settings.getInt("wc-capture-scale", 2);
        int index = frames++;
        Fi file = folder.child(String.format(Locale.ROOT, "frame-%04d.png", index));
        worker.submit(() -> {
            try{
                int ow = w / scale, oh = h / scale;
                Pixmap out = new Pixmap(ow, oh);
                var buf = out.getPixels();
                for(int y = 0; y < oh; y++){
                    for(int x = 0; x < ow; x++){
                        int src = ((y * scale) * w + x * scale) * 4, dst = (y * ow + x) * 4;
                        buf.put(dst, px[src]);
                        buf.put(dst + 1, px[src + 1]);
                        buf.put(dst + 2, px[src + 2]);
                        buf.put(dst + 3, (byte)255);
                    }
                }
                PixmapIO.writePng(file, out);
                out.dispose();
            }catch(Throwable t){
                Log.err("[Wülfs Client] capture", t);
            }
        });
    }

    static void stop(){
        if(!recording) return;
        recording = false;
        Fi dir = folder;
        int count = frames, fps = Core.settings.getInt("wc-capture-fps", 15);
        WulfsClient.say(Core.bundle.format("wc.capture.stopped", count));
        worker.submit(() -> {
            try{
                Fi gif = dir.child("clip.gif");
                GifWriter.write(dir, count, fps, gif);
                Core.app.post(() -> {
                    WulfsClient.say(Core.bundle.format("wc.capture.saved", gif.absolutePath()));
                    Core.app.setClipboardText(dir.absolutePath());
                });
            }catch(Throwable t){
                Log.err("[Wülfs Client] gif", t);
                Core.app.post(() -> WulfsClient.say("[scarlet]GIF failed: " + t.getMessage() + "[]. " + Core.bundle.format("wc.capture.saved", dir.absolutePath())));
            }
        });
    }

    /** A small GIF encoder: one shared 256 colour palette picked from the most used colours, LZW compressed frames. */
    static class GifWriter{
        static void write(Fi dir, int count, int fps, Fi out) throws IOException{
            if(count == 0) return;
            //palette: most common colours (5 bits per channel) across a sample of frames
            IntIntMap hist = new IntIntMap();
            int step = Math.max(1, count / 12);
            int w = 0, h = 0;
            for(int i = 0; i < count; i += step){
                Pixmap p = PixmapIO.readPNG(dir.child(String.format(Locale.ROOT, "frame-%04d.png", i)));
                w = p.width;
                h = p.height;
                for(int y = 0; y < p.height; y += 2) for(int x = 0; x < p.width; x += 2) hist.increment(key(p.get(x, y)));
                p.dispose();
            }
            IntSeq keys = new IntSeq();
            for(var e : hist) keys.add(e.key);
            int[] arr = keys.toArray();
            Integer[] boxed = new Integer[arr.length];
            for(int i = 0; i < arr.length; i++) boxed[i] = arr[i];
            Arrays.sort(boxed, (a, b) -> Integer.compare(hist.get(b, 0), hist.get(a, 0)));
            int colors = Math.min(256, boxed.length);
            int[] palette = new int[256];
            for(int i = 0; i < colors; i++) palette[i] = boxed[i];
            IntIntMap lookup = new IntIntMap();

            try(OutputStream os = new BufferedOutputStream(out.write(false))){
                os.write("GIF89a".getBytes());
                short16(os, w);
                short16(os, h);
                os.write(0xF7); //global colour table, 8 bits
                os.write(0);
                os.write(0);
                for(int i = 0; i < 256; i++){
                    int c = palette[i];
                    os.write(((c >> 10) & 31) << 3);
                    os.write(((c >> 5) & 31) << 3);
                    os.write((c & 31) << 3);
                }
                //loop forever
                os.write(new byte[]{0x21, (byte)0xFF, 0x0B});
                os.write("NETSCAPE2.0".getBytes());
                os.write(new byte[]{3, 1, 0, 0, 0});

                int delay = Math.max(2, Math.round(100f / fps));
                byte[] indices = new byte[w * h];
                for(int f = 0; f < count; f++){
                    Fi file = dir.child(String.format(Locale.ROOT, "frame-%04d.png", f));
                    if(!file.exists()) continue;
                    Pixmap p = PixmapIO.readPNG(file);
                    for(int y = 0; y < h; y++){
                        for(int x = 0; x < w; x++){
                            int k = key(p.get(x, y));
                            int idx = lookup.get(k, -1);
                            if(idx == -1){
                                idx = nearest(palette, colors, k);
                                lookup.put(k, idx);
                            }
                            indices[y * w + x] = (byte)idx;
                        }
                    }
                    p.dispose();
                    os.write(new byte[]{0x21, (byte)0xF9, 4, 0});
                    short16(os, delay);
                    os.write(new byte[]{0, 0});
                    os.write(0x2C);
                    short16(os, 0);
                    short16(os, 0);
                    short16(os, w);
                    short16(os, h);
                    os.write(0);
                    lzw(os, indices);
                }
                os.write(0x3B);
            }
        }

        static int key(int rgba){
            int r = (rgba >>> 24) & 255, g = (rgba >>> 16) & 255, b = (rgba >>> 8) & 255;
            return ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
        }

        static int nearest(int[] palette, int colors, int k){
            int r = (k >> 10) & 31, g = (k >> 5) & 31, b = k & 31;
            int best = 0, bestD = Integer.MAX_VALUE;
            for(int i = 0; i < colors; i++){
                int c = palette[i];
                int dr = ((c >> 10) & 31) - r, dg = ((c >> 5) & 31) - g, db = (c & 31) - b;
                int d = dr * dr * 3 + dg * dg * 4 + db * db * 2;
                if(d < bestD){ bestD = d; best = i; }
            }
            return best;
        }

        static void short16(OutputStream os, int v) throws IOException{
            os.write(v & 255);
            os.write((v >> 8) & 255);
        }

        /** Standard GIF LZW with 8 bit minimum code size, written in 255 byte sub-blocks. */
        static void lzw(OutputStream os, byte[] data) throws IOException{
            os.write(8);
            ByteArrayOutputStream block = new ByteArrayOutputStream();
            int clear = 256, end = 257;
            int[] bits = {0}, acc = {0};
            int codeSize = 9, next = 258;
            HashMap<Long, Integer> dict = new HashMap<>();
            BitOut out = new BitOut(block);
            out.write(clear, codeSize);
            int prefix = data[0] & 255;
            for(int i = 1; i < data.length; i++){
                int c = data[i] & 255;
                long key = ((long)prefix << 8) | c;
                Integer found = dict.get(key);
                if(found != null){
                    prefix = found;
                    continue;
                }
                out.write(prefix, codeSize);
                if(next < 4096){
                    dict.put(key, next++);
                    if(next > (1 << codeSize) && codeSize < 12) codeSize++;
                }else{
                    out.write(clear, codeSize);
                    dict.clear();
                    codeSize = 9;
                    next = 258;
                }
                prefix = c;
            }
            out.write(prefix, codeSize);
            out.write(end, codeSize);
            out.flush();
            byte[] bytes = block.toByteArray();
            for(int i = 0; i < bytes.length; i += 255){
                int n = Math.min(255, bytes.length - i);
                os.write(n);
                os.write(bytes, i, n);
            }
            os.write(0);
        }

        static class BitOut{
            final OutputStream os;
            int buffer, count;

            BitOut(OutputStream os){ this.os = os; }

            void write(int code, int size) throws IOException{
                buffer |= code << count;
                count += size;
                while(count >= 8){
                    os.write(buffer & 255);
                    buffer >>>= 8;
                    count -= 8;
                }
            }

            void flush() throws IOException{
                if(count > 0) os.write(buffer & 255);
                buffer = 0;
                count = 0;
            }
        }
    }
}
