package dev.hongyuan;

import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.client.texture.NativeImage;

/** QA only. One contiguous RGBA stream avoids spending the rehearsal compressing PNGs. */
public final class Film {
    static final int LAST=switch(System.getProperty("hongyuan.scenario","film")){
        case "duetcamera"->208;case "sword"->721;case "handling"->429;case "walking"->404;case "flock"->1119;case "zodiac"->1519;default->942;
    };
    public static volatile boolean offscreen,stepping;
    private static final java.util.concurrent.Semaphore stepClient=new java.util.concurrent.Semaphore(0);
    private static final java.util.concurrent.Semaphore stepServer=new java.util.concurrent.Semaphore(0);
    private static boolean issued;
    static void register(){
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_SERVER_TICK.register(s->{
            if(stepping){issued=await(stepClient);}
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s->{
            if(issued){issued=false;stepServer.release();}
        });
    }
    private static boolean await(java.util.concurrent.Semaphore step){
        try{
            if(step.tryAcquire(42,java.util.concurrent.TimeUnit.SECONDS))return true;
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        Rehearsal.log("timing lost");
        finish();return false;
    }
    static void finish(){
        stepping=false;
        stepClient.release();
        stepServer.release();
    }
    static void sync(int t){
        if(t==25)stepping=true;
        if(stepping){
            stepClient.release();
            await(stepServer);
        }
    }
    private static FileChannel output;
    private static ByteBuffer rgba;
    static void save(MinecraftClient client,int t){
        try(NativeImage frame=ScreenshotRecorder.takeScreenshot(client.getFramebuffer())){
            int bytes=frame.getWidth()*frame.getHeight()*4;
            if(output==null){
                Path base=client.runDirectory.toPath();
                Files.writeString(base.resolve("film.size"),frame.getWidth()+" "+frame.getHeight());
                output=FileChannel.open(base.resolve("film.rgba"),StandardOpenOption.CREATE,
                      StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
                rgba=ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
                Rehearsal.log("film "+frame.getWidth()+"x"+frame.getHeight());
            }
            if(bytes!=rgba.capacity())throw new IOException("Frame size changed during the capture");
            rgba.clear();
            rgba.asIntBuffer().put(frame.copyPixelsRgba());
            while(rgba.hasRemaining())output.write(rgba);
            if(t==LAST){output.close();output=null;rgba=null;}
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
}
