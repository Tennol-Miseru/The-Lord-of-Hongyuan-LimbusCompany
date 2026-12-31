package dev.hongyuan;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The server and the renderer share a single authored clock, with no client-supplied damage. */
public final class Score {
    public record Key(int t,String pose) {}
    public record Beat(int t,Signal.Move effect,String sound,float lane,int power,boolean instant) {}
    public record Clip(int length,Key[] keys,Beat[] beats,String source) {
        public int when(Signal.Move move){
            for(Beat b:beats)if(b.effect==move)return b.t;
            throw new IllegalArgumentException("Missing beat "+move+" in "+source);
        }
    }
    public record Hold(float amount,float shoulder,float lift,float slide,float yaw,float pitch) {}
    public record Pose(float[] body,float[] main,float[] free,float[] right,float[] left,float[] head,
                       float[] blade,float[] off,float drop,float[] cloak,float spin,float flip,float roll,float hot,float blood,float[] coil,float carry,Hold hold) {
        public Pose gripping(float[] torso,float[] rear,float[] front,float[] weapon,Hold grip){
            return new Pose(torso,rear,front,right,left,head,weapon,off,drop,cloak,spin,flip,roll,hot,blood,coil,carry,grip);
        }
    }
    public record Book(Map<String,Pose> poses,Map<String,Clip> clips) {}
    private static final EnumMap<Signal.Move,Clip> clips=new EnumMap<>(Signal.Move.class);
    static {
        for(String name:List.of("monarch","hare","rooster","ram","horse","serpent")){
            String path="/assets/hongyuan/animations/"+name+".json";
            try(var in=new InputStreamReader(Objects.requireNonNull(Score.class.getResourceAsStream(path),path),StandardCharsets.UTF_8)){
                Book book=new Gson().fromJson(in,Book.class);
                book.clips.forEach((k,c)->{
                    if(c.length<=0 || c.length>1000 || c.keys.length<2 || c.keys[0].t!=0
                            || c.keys[c.keys.length-1].t!=c.length)
                        throw new IllegalArgumentException("Invalid timeline "+k);
                    int last=-1;
                    for(Key key:c.keys){
                        if(key.t<=last || !book.poses.containsKey(key.pose))throw new IllegalArgumentException("Bad key "+key);
                        last=key.t;
                    }
                    for(Beat b:c.beats)if(b.t<=0 || b.t>=c.length || b.power<0 || b.instant && !k.equals("FRONT_A"))
                        throw new IllegalArgumentException("Bad event "+b);
                    if(clips.put(Signal.Move.valueOf(k),c)!=null)throw new IllegalArgumentException("Duplicate clip "+k);
                });
            }catch(IOException ex){throw new UncheckedIOException(ex);}
        }
    }
    public static Clip find(Signal.Move move){return clips.get(move);}
    public static int duration(Signal.Move move){return clips.get(move).length;}
}
