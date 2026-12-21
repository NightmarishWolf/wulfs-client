package wulfsinstaller;

import arc.*;
import arc.files.*;
import arc.util.*;
import arc.util.serialization.*;
import mindustry.core.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

import java.io.*;
import java.nio.file.*;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

import static mindustry.Vars.*;

/**
 * Installs Wülfs Client into the game it runs in.
 * The client ships as an "overlay": its own classes plus a few patched game classes. The installer copies the game's jar,
 * swaps those files in, and after the game closes a small helper process replaces the game jar with the new one.
 * A copy of the original jar is kept next to it so vanilla can be put back.
 */
public class WulfsInstaller extends Mod{
    /** Client versions bundled in this installer: version, game build it was made for, overlay file inside this jar. */
    public static final String[][] bundled = {
        {"0.7.1", "160.8", "wulfs-client/overlay-0.7.1.jar", "0.7.1: instant turn no longer slows units as if they were shooting sideways; tile history card updates live and skips configs that changed nothing. 0.7.0: runs on Android as a plain mod, and on PC as a mod if you pick it (no game swap). 0.6.2: auto boost no longer rubberbands you on servers. 0.6.1: no more console window when installing or updating on Windows. 0.6.0: the installer now finds new client versions on GitHub and updates by itself. 0.5.3: dock in rows, folds properly, cog to pick its buttons. 0.5.2: installer fix for the standalone Windows build. 0.5.1: theme colour squares fixed. Stage 5: themes, reorganised settings with many new options, markers, signed chat, player list, mod checker, profiler, clip recorder. Plus everything from 0.4.0."}
    };
    public static final String backupSuffix = ".vanilla-backup", newSuffix = ".wulfs-new";
    /** Where client releases are published. Each release carries one overlay per game build: wulfs-client-overlay-<version>-<build>.zip
     *  (a .zip, not a .jar, because the in-game mod browser installs the first .jar of a release, which must be the installer) */
    public static final String repo = "NightmarishWolf/wulfs-client";
    static final Pattern assetName = Pattern.compile("wulfs-client-overlay-([0-9][0-9.]*[0-9])-([0-9]+(?:\\.[0-9]+)?)\\.(?:zip|jar)");
    /** Releases found online on the last check, same layout as {@link #bundled} but with a download link instead of a resource. */
    public static final List<String[]> online = Collections.synchronizedList(new ArrayList<>());
    static boolean checking;

    public WulfsInstaller(){
        //No modified game here (Android, or a PC game that wasn't swapped and was set to mod mode): run the client from this mod.
        if(!headless && installedVersion() == null && (mobile || Core.settings.getBool("wci-mod-mode", false))){
            startModMode();
        }
        Events.on(ClientLoadEvent.class, e -> Core.app.post(this::start));
    }

    static boolean modModeRunning;

    static void startModMode(){
        try{
            wulfsclient.WulfsClient.modMode = true;
            wulfsclient.WulfsClient client = new wulfsclient.WulfsClient();
            wulfsclient.WulfsClient.instance = client;
            Core.app.addListener(client);
            modModeRunning = true;
        }catch(Throwable t){
            Log.err("[Wülfs Installer] couldn't start Wülfs Client as a mod", t);
        }
    }

    void start(){
        if(mobile){
            //phones can't swap the game, so the client always runs as a mod there
            return;
        }
        ui.settings.addCategory("Wülfs Client Installer", Icon.download, t -> {
            t.button("Open the installer", Icon.download, () -> new InstallDialog().show()).size(320f, 60f).pad(6f).row();
            t.button("Restore the vanilla game", Icon.undo, WulfsInstaller::confirmRestore).size(320f, 60f).pad(6f).disabled(b -> !backupFile().exists()).row();
            t.button("Check for updates now", Icon.refresh, () -> checkOnline(true)).size(320f, 60f).pad(6f).disabled(b -> checking).row();
            t.check("Run Wülfs Client as a mod (no game changes, restart needed)", Core.settings.getBool("wci-mod-mode", false), v -> {
                Core.settings.put("wci-mod-mode", v);
                ui.showInfo("Restart the game to " + (v ? "start" : "stop") + " Wülfs Client in mod mode.\n[lightgray]Mod mode has almost everything, but the full install is a little more seamless.");
            }).left().pad(6f).row();
                        t.check("Check for client updates when the game starts", Core.settings.getBool("wci-check-updates", true), v -> Core.settings.put("wci-check-updates", v)).left().pad(6f).row();
        });

        //a swap that never happened (for example the helper was stopped when the game closed)
        File jar = gameJar();
        File pending = jar == null ? null : new File(jar.getPath() + newSuffix);
        if(pending != null && pending.exists()){
            ui.showCustomConfirm("Wülfs Client",
                "The last change to the game didn't finish.\nPress Finish: the game closes, completes it, and starts again by itself (start it yourself if it doesn't).\n\n[lightgray]If this keeps happening, close the game and rename\n" + pending.getName() + "\nto\n" + jar.getName() + "\nin " + jar.getParent(),
                "Finish", "Cancel it", () -> {
                    try{
                        scheduleSwap(pending, jar, "finish");
                        Core.app.exit();
                    }catch(Throwable t){
                        ui.showException(t);
                    }
                }, () -> pending.delete());
            return;
        }

        String installed = installedVersion();
        if(installed == null){
            if(modModeRunning) return;
            //vanilla game: offer the client once per game build, unless turned off
            if(!Core.settings.getBool("wci-dont-ask-" + gameBuild(), false)) new InstallDialog().show();
        }else if(newer(latest()[0], installed) && latest()[1].equals(gameBuild())){
            ui.showConfirm("Wülfs Client", "Wülfs Client " + latest()[0] + " is available (you have " + installed + "). Update now?", () -> install(latest()));
            return;
        }

        if(installed != null && Core.settings.getBool("wci-check-updates", true)) checkOnline(false);
    }

    // ---- online updates (GitHub releases) ----

    /** Looks for newer client releases. Quiet unless {@code loud}: no internet, a private repo or no releases simply do nothing. */
    public static void checkOnline(boolean loud){
        if(checking) return;
        checking = true;
        //wci.releases lets a test point the check at another release list
        Http.get(System.getProperty("wci.releases", "https://api.github.com/repos/" + repo + "/releases?per_page=30"))
            .header("Accept", "application/vnd.github+json")
            .timeout(15000)
            .error(t -> {
                checking = false;
                Log.info("[Wülfs Installer] update check failed: @", t.getMessage());
                if(loud) Core.app.post(() -> ui.showInfo("Couldn't reach the Wülfs Client releases right now.\n[lightgray]" + t.getMessage()));
            })
            .submit(res -> {
                List<String[]> found = parseReleases(res.getResultAsString());
                online.clear();
                online.addAll(found);
                checking = false;
                Core.app.post(() -> afterCheck(loud));
            });
    }

    /** Reads the GitHub release list into {version, build, download url, notes}, newest version first. */
    static List<String[]> parseReleases(String json){
        List<String[]> out = new ArrayList<>();
        for(Jval rel : Jval.read(json).asArray()){
            if(rel.getBool("draft", false) || rel.getBool("prerelease", false)) continue;
            String notes = rel.getString("body", "");
            //plain text: no markdown headings or bold, and no [ ] so the game doesn't read them as colours
            notes = notes.replace("\r", "").replaceAll("(?m)^#+ *", "").replace("**", "").replace("[", "(").replace("]", ")").trim();
            if(notes.length() > 400) notes = notes.substring(0, 400) + "...";
            for(Jval asset : rel.get("assets").asArray()){
                Matcher m = assetName.matcher(asset.getString("name", ""));
                if(!m.matches()) continue;
                out.add(new String[]{m.group(1), m.group(2), asset.getString("browser_download_url", ""), notes});
            }
        }
        out.sort((a, b) -> newer(a[0], b[0]) ? -1 : newer(b[0], a[0]) ? 1 : 0);
        return out;
    }

    /** The newest release made for this game build, online or bundled. */
    static @Nullable String[] newestForThisGame(){
        String[] best = null;
        List<String[]> all = new ArrayList<>(Arrays.asList(bundled));
        synchronized(online){ all.addAll(online); }
        for(String[] r : all){
            if(r[1].equals(gameBuild()) && (best == null || newer(r[0], best[0]))) best = r;
        }
        return best;
    }

    static void afterCheck(boolean loud){
        String installed = installedVersion();
        String[] best = newestForThisGame();
        if(best != null && (installed == null || newer(best[0], installed))){
            if(installed == null && !loud) return; //vanilla players get the install window instead
            ui.showCustomConfirm("Wülfs Client", "Wülfs Client " + best[0] + " is available" + (installed == null ? "." : " (you have " + installed + ").")
                + (best[3].isEmpty() ? "" : "\n\n[lightgray]" + best[3]) + "\n\nUpdate now?", "Update", "Later", () -> install(best), () -> {});
            return;
        }
        if(!loud) return;
        String newest = null, newestBuild = null;
        synchronized(online){
            for(String[] r : online) if(newest == null || newer(r[0], newest)){ newest = r[0]; newestBuild = r[1]; }
        }
        if(newest != null && installed != null && newer(newest, installed)){
            ui.showInfo("Wülfs Client " + newest + " is out, but it's made for Mindustry " + newestBuild + " and this game is " + gameBuild() + ".\nUpdate the game first.");
        }else{
            ui.showInfo(installed == null ? "No client release for Mindustry " + gameBuild() + " was found." : "Wülfs Client " + installed + " is the newest version.");
        }
    }

    // ---- facts about this game ----

    public static String gameBuild(){
        return Version.build + (Version.revision > 0 ? "." + Version.revision : "");
    }

    /** The version of Wülfs Client this game is running, or null when it's vanilla. */
    public static @Nullable String installedVersion(){
        try{
            Class<?> c = Class.forName("wulfsclient.WulfsClient", false, Vars_class().getClassLoader());
            return (String)c.getField("version").get(null);
        }catch(Throwable t){
            return null;
        }
    }

    static Class<?> Vars_class(){
        return mindustry.Vars.class;
    }

    /** The jar the game runs from (desktop.jar on Steam, Mindustry.jar elsewhere). */
    public static @Nullable File gameJar(){
        try{
            File f = new File(mindustry.Vars.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return f.isFile() && f.getName().endsWith(".jar") ? f : null;
        }catch(Throwable t){
            return null;
        }
    }

    public static Fi backupFile(){
        File jar = gameJar();
        return jar == null ? Core.files.local("none" + backupSuffix) : new Fi(new File(jar.getPath() + backupSuffix));
    }

    static String[] latest(){
        return bundled[bundled.length - 1];
    }

    static boolean newer(String a, String b){
        String[] x = a.split("\\."), y = b.split("\\.");
        for(int i = 0; i < Math.max(x.length, y.length); i++){
            int p = i < x.length ? Strings.parseInt(x[i], 0) : 0, q = i < y.length ? Strings.parseInt(y[i], 0) : 0;
            if(p != q) return p > q;
        }
        return false;
    }

    // ---- install / restore ----

    public static void install(String[] release){
        File jar = gameJar();
        if(jar == null){
            ui.showErrorMessage("Couldn't find the game's jar file, so the client can't be installed here.");
            return;
        }
        if(!release[1].equals(gameBuild())){
            ui.showErrorMessage("Wülfs Client " + release[0] + " is made for Mindustry " + release[1] + ", but this game is " + gameBuild() + ".\nWait for a client update for this game version.");
            return;
        }
        ui.loadAnd("Installing Wülfs Client " + release[0] + "...", () -> {
            try{
                //1. keep the vanilla jar (only the first time, so a reinstall never backs up a modified jar)
                File backup = new File(jar.getPath() + backupSuffix);
                if(installedVersion() == null || !backup.exists()){
                    if(installedVersion() != null && !backup.exists()) throw new IOException("This game is already modified and has no vanilla backup.");
                    Files.copy(jar.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }

                //2. build the new jar from the vanilla backup + the overlay
                File out = new File(jar.getPath() + newSuffix);
                merge(backup, overlayBytes(release), out);

                //3. swap after the game closes
                scheduleSwap(out, jar, "install " + release[0]);
                Core.app.post(() -> ui.showInfoOnHidden("Wülfs Client " + release[0] + " is ready.\nThe game will close now" + (OS.isWindows ? " and start again by itself." : ". Start it again to use the client."), () -> Core.app.exit()));
            }catch(Throwable t){
                Log.err("[Wülfs Installer] install failed", t);
                Core.app.post(() -> ui.showException("Installing Wülfs Client failed. Your game was not changed.", t));
            }
        });
    }

    /** The overlay jar of a release: downloaded for online releases, read from this installer for bundled ones. */
    static byte[] overlayBytes(String[] release) throws Exception{
        if(release[2].contains("://")){
            byte[][] result = {null};
            Exception[] fail = {null};
            Http.get(release[2]).timeout(60000).error(t -> fail[0] = t instanceof Exception ex ? ex : new Exception(t)).block(res -> result[0] = res.getResult());
            if(fail[0] != null) throw fail[0];
            if(result[0] == null || result[0].length < 4 || result[0][0] != 'P' || result[0][1] != 'K') throw new IOException("The download of " + release[0] + " wasn't a jar file.");
            return result[0];
        }
        try(InputStream overlay = WulfsInstaller.class.getClassLoader().getResourceAsStream(release[2])){
            if(overlay == null) throw new IOException("Missing " + release[2] + " in the installer.");
            return overlay.readAllBytes();
        }
    }

    static void confirmRestore(){
        ui.showConfirm("Restore vanilla", "Put the original game back? The game will close, and the next start will be vanilla Mindustry.", WulfsInstaller::restore);
    }

    public static void restore(){
        File jar = gameJar();
        File backup = jar == null ? null : new File(jar.getPath() + backupSuffix);
        if(backup == null || !backup.exists()){
            ui.showErrorMessage("There's no vanilla backup to restore.");
            return;
        }
        try{
            File out = new File(jar.getPath() + newSuffix);
            Files.copy(backup.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Core.settings.put("wci-dont-ask-" + gameBuild(), true);
            Core.settings.forceSave();
            scheduleSwap(out, jar, "restore");
            ui.showInfoOnHidden("Vanilla Mindustry is restored.\nThe game will close now. Start it again.", () -> Core.app.exit());
        }catch(Throwable t){
            Log.err("[Wülfs Installer] restore failed", t);
            ui.showException("Restoring failed. Your game was not changed.", t);
        }
    }

    /** Copies every entry of the vanilla jar except the ones the overlay replaces (and their inner classes), then adds the overlay. */
    static void merge(File vanilla, byte[] overlay, File out) throws IOException{
        Map<String, byte[]> add = new LinkedHashMap<>();
        Set<String> replacedClasses = new HashSet<>();
        try(ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(overlay))){
            ZipEntry e;
            while((e = in.getNextEntry()) != null){
                if(e.isDirectory() || e.getName().startsWith("META-INF/")) continue;
                add.put(e.getName(), in.readAllBytes());
                if(e.getName().endsWith(".class") && !e.getName().contains("$")) replacedClasses.add(e.getName().substring(0, e.getName().length() - 6));
            }
        }
        try(ZipFile zip = new ZipFile(vanilla); ZipOutputStream zout = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))){
            Enumeration<? extends ZipEntry> en = zip.entries();
            while(en.hasMoreElements()){
                ZipEntry e = en.nextElement();
                String name = e.getName();
                if(add.containsKey(name)) continue;
                if(name.endsWith(".class")){
                    String base = name.substring(0, name.length() - 6);
                    int inner = base.indexOf('$');
                    if(inner != -1 && replacedClasses.contains(base.substring(0, inner))) continue;
                }
                zout.putNextEntry(new ZipEntry(name));
                try(InputStream s = zip.getInputStream(e)){ s.transferTo(zout); }
                zout.closeEntry();
            }
            for(var entry : add.entrySet()){
                zout.putNextEntry(new ZipEntry(entry.getKey()));
                zout.write(entry.getValue());
                zout.closeEntry();
            }
        }
    }

    /** Script Host reads UTF-16 with a byte order mark, so paths with any letters in them survive. */
    static void writeVbs(File file, String text) throws IOException{
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF); out.write(0xFE);
        out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_16LE));
        Files.write(file.toPath(), out.toByteArray());
    }

    /** Starts the helper that waits for this game to close, then moves {@code from} over {@code to}. */
    static void scheduleSwap(File from, File to, String what) throws IOException{
        File dir = dataDirectory.child("wulfs-installer").file();
        dir.mkdirs();
        File log = new File(dir, "swap.log");
        long pid = ProcessHandle.current().pid();

        if(OS.isWindows){
            //The Windows builds start the game from Mindustry.exe, which runs Java inside its own process, so there may be
            //no java.exe to start a helper with. A small batch script needs nothing but Windows itself.
            File bat = new File(dir, "swap.bat");
            //start the game again afterwards with whatever launched it (Mindustry.exe, or java)
            String relaunch = ProcessHandle.current().info().command().orElse("");
            boolean exe = relaunch.toLowerCase().endsWith("mindustry.exe");
            //start the game again from Windows Script Host, like a double click: in its own folder and not attached to any console
            File relaunchVbs = new File(dir, "relaunch.vbs");
            if(exe){
                String q = relaunch.replace("\"", "\"\"");
                writeVbs(relaunchVbs, ("Set sh = CreateObject(\"WScript.Shell\")\r\n"
                    + "sh.CurrentDirectory = \"" + new File(relaunch).getParent().replace("\"", "\"\"") + "\"\r\n"
                    + "sh.Run \"\"\"" + q + "\"\"\", 1, False\r\n"));
            }
            //no parentheses blocks: game folders like "Mindustry (1)" would break them
            String script = "@echo off\r\n"
                + "echo %date% %time% start " + what + ": waiting for game " + pid + ">> \"" + log.getPath() + "\"\r\n"
                + ":wait\r\n"
                + "tasklist /FI \"PID eq " + pid + "\" 2>nul | find \" " + pid + " \" >nul\r\n"
                + "if errorlevel 1 goto gone\r\n"
                + "timeout /t 1 /nobreak >nul\r\n"
                + "goto wait\r\n"
                + ":gone\r\n"
                + "timeout /t 1 /nobreak >nul\r\n"
                + "set tries=0\r\n"
                + ":move\r\n"
                + "move /Y \"" + from.getPath() + "\" \"" + to.getPath() + "\" >nul 2>&1\r\n"
                + "if not errorlevel 1 goto done\r\n"
                + "set /a tries+=1\r\n"
                + "if %tries% geq 60 goto fail\r\n"
                + "timeout /t 1 /nobreak >nul\r\n"
                + "goto move\r\n"
                + ":done\r\n"
                + "echo %date% %time% done>> \"" + log.getPath() + "\"\r\n"
                + (exe ? "wscript.exe //B //Nologo \"" + relaunchVbs.getPath() + "\"\r\n" : "")
                + "goto end\r\n"
                + ":fail\r\n"
                + "echo %date% %time% gave up, the new file is still next to the game jar>> \"" + log.getPath() + "\"\r\n"
                + ":end\r\n";
            Files.write(bat.toPath(), script.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            //Run the script with no window at all. A console window (even minimized) is easy to close, and the game it
            //starts again would be tied to it, so closing the window would close the game too.
            File runVbs = new File(dir, "swap.vbs");
            writeVbs(runVbs, "CreateObject(\"WScript.Shell\").Run \"\"\"" + bat.getPath() + "\"\"\", 0, False\r\n");
            try{
                new ProcessBuilder("wscript.exe", "//B", "//Nologo", runVbs.getPath()).start();
            }catch(IOException noScriptHost){
                //Windows Script Host turned off: fall back to a minimized console
                new ProcessBuilder("cmd.exe", "/c", "start", "\"wulfs-swap\"", "/min", bat.getPath()).start();
            }
            Log.info("[Wülfs Installer] swap script started (@): @ -> @", what, from, to);
            return;
        }

        //elsewhere: a Java helper. Use the JVM's own java binary, never the launcher that started the game.
        File javaBin = new File(System.getProperty("java.home"), "bin/java");
        String java = javaBin.exists() ? javaBin.getPath() : ProcessHandle.current().info().command().orElse("java");

        File self = new File(Swap.class.getProtectionDomain().getCodeSource().getLocation().getPath().replace("%20", " "));
        try{ self = new File(Swap.class.getProtectionDomain().getCodeSource().getLocation().toURI()); }catch(Exception ignored){}

        //the mod jar may be replaced while the game runs, so give the helper its own copy
        File helper = new File(dir, "swap-helper.jar");
        Files.copy(self.toPath(), helper.toPath(), StandardCopyOption.REPLACE_EXISTING);

        new ProcessBuilder(java, "-cp", helper.getPath(), Swap.class.getName(), String.valueOf(pid), from.getPath(), to.getPath(), what)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(log))
            .start();
        Log.info("[Wülfs Installer] swap helper started (@): @ -> @", what, from, to);
    }

    /** "Install Wülfs Client?" window. */
    static class InstallDialog extends BaseDialog{
        InstallDialog(){
            super("Wülfs Client");
            String installed = installedVersion();
            File jar = gameJar();

            cont.defaults().width(620f).left();
            cont.add("[accent]Wülfs Client[] is a modified Mindustry build with tools for players and mod makers.").wrap().row();
            cont.add("[lightgray]This game: Mindustry " + gameBuild() + (installed == null ? " (vanilla)" : " with Wülfs Client " + installed)).wrap().padTop(8f).row();
            cont.add("[lightgray]Game file: " + (jar == null ? "not found" : jar.getPath())).wrap().fontScale(0.8f).padTop(4f).row();
            cont.add("Before installing, a copy of your game is kept so you can go back to vanilla any time from Settings > Wülfs Client Installer.").wrap().padTop(10f).row();

            cont.pane(Styles.smallPane, list -> {
                //bundled releases plus any found online (a bundled copy wins, it needs no download)
                List<String[]> all = new ArrayList<>(Arrays.asList(bundled));
                synchronized(online){
                    for(String[] o : online){
                        if(all.stream().noneMatch(b -> b[0].equals(o[0]) && b[1].equals(o[1]))) all.add(o);
                    }
                }
                all.sort((a, b) -> newer(a[0], b[0]) ? -1 : newer(b[0], a[0]) ? 1 : 0);
                for(String[] r : all){
                    boolean fits = r[1].equals(gameBuild());
                    list.table(Tex.button, row -> {
                        row.left().margin(10f);
                        row.table(info -> {
                            info.left();
                            info.add("[accent]" + r[0] + "[lightgray]  for Mindustry " + r[1] + (r[2].contains("://") ? "  [sky](download)" : "") + (fits ? "" : "  [scarlet](not this game)")).left().row();
                            info.add("[gray]" + r[3]).wrap().width(420f).left().fontScale(0.85f);
                        }).growX();
                        row.button(r[0].equals(installed) ? "Reinstall" : "Install", Icon.download, () -> { hide(); install(r); })
                            .size(170f, 54f).disabled(b -> !fits || jar == null);
                    }).growX().padTop(6f).row();
                }
            }).maxHeight(320f).padTop(10f).row();

            buttons.defaults().size(220f, 60f);
            buttons.button("@back", Icon.left, this::hide);
            buttons.button("Run as a mod", Icon.box, () -> {
                Core.settings.put("wci-mod-mode", true);
                hide();
                ui.showInfo("Wülfs Client will run as a mod from the next start.\nNothing in your game is changed. Restart the game now.");
            }).visible(() -> installed == null);
                        buttons.button("Don't ask again", Icon.cancel, () -> {
                Core.settings.put("wci-dont-ask-" + gameBuild(), true);
                hide();
            });
            closeOnBack();
        }
    }
}
