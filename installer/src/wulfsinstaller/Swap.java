package wulfsinstaller;

import java.io.*;
import java.nio.file.*;
import java.time.*;

/** Runs as its own process: waits for the game to exit, then moves the new jar over the game jar. */
public class Swap{
    public static void main(String[] args) throws Exception{
        long pid = Long.parseLong(args[0]);
        Path from = Paths.get(args[1]), to = Paths.get(args[2]);
        log("start " + args[3] + ": waiting for game " + pid);
        ProcessHandle.of(pid).ifPresent(p -> {
            try{ p.onExit().get(); }catch(Exception ignored){}
        });
        Thread.sleep(800);
        for(int i = 0; i < 60; i++){
            try{
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
                log("done: " + to);
                return;
            }catch(IOException e){
                log("retry " + i + ": " + e);
                Thread.sleep(1000);
            }
        }
        log("gave up; the new file is still at " + from);
    }

    static void log(String s){
        System.out.println(LocalDateTime.now() + " " + s);
    }
}
