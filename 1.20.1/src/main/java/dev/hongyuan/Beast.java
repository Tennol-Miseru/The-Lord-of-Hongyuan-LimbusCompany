package dev.hongyuan;

import net.minecraft.util.Formatting;
import java.util.*;
import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;

public enum Beast {
    HARE("卯魁首 · 兔", "云解显现", 0xffed50, .52, 3.1, Formatting.GOLD),
    HORSE("午魁首 · 马", "黑风马蹄月斩", 0x76b6ff, .35, 3.5, Formatting.BLUE),
    SERPENT("巳魁首 · 蛇", "绝巳绞杀", 0xc176ff, .29, 10, Formatting.LIGHT_PURPLE),
    ROOSTER("酉魁首 · 鸡", "血天下鸡舞乱刀", 0xff632c, .34, 3.2, Formatting.GOLD),
    RAM("未 · 羊", "破碎角", 0xffcf66, .38, 3.4, Formatting.YELLOW);
    public static final Beast[] ALL = values();
    /** Shared roster for item registration, tests and production. */
    public static final List<Beast> ROSTER=roster();
    private static List<Beast> roster(){
        try(var in=Objects.requireNonNull(Beast.class.getResourceAsStream("/hongyuan.roster.json"));
            var reader=new InputStreamReader(in,StandardCharsets.UTF_8)){
            var result=Arrays.stream(new Gson().fromJson(reader,String[].class))
                .map(s->valueOf(s.toUpperCase(Locale.ROOT))).distinct().toList();
            if(result.isEmpty())throw new IllegalStateException("Empty combat roster");
            return result;
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    public boolean available(){return ROSTER.contains(this);}
    public static boolean complete(){return ROSTER.size()==ALL.length;}
    public final String title, art;
    public static final int MAX_HEALTH=250;
    public final int rgb;
    public final double speed, reach;
    public final Formatting tint;
    Beast(String title, String art, int rgb, double speed, double reach, Formatting tint) {
        this.title=title; this.art=art; this.rgb=rgb; this.speed=speed;
        this.reach=reach; this.tint=tint;
    }
    public String key() { return name().toLowerCase(Locale.ROOT); }
    public boolean flock(){return this!=HARE;}
    public int artDuration(){
        return switch(this) {
            case HARE->Score.duration(Signal.Move.HARE_ART);
            case ROOSTER->Score.duration(Signal.Move.ROOSTER_ART);
            case RAM->Score.duration(Signal.Move.RAM_ART);
            case HORSE->Score.duration(Signal.Move.HORSE_ART);
            case SERPENT->Score.duration(Signal.Move.SERPENT_ART);
        };
    }
    public int queueOffset(){
        int t=0;for(Beast b:ALL){if(b==this)break;t+=b.artDuration();}return t;
    }
    public static int fullDuration(){int total=0;for(Beast b:ALL)total+=b.artDuration();return total;}
    public static Beast of(int i) { return ALL[Math.floorMod(i,ALL.length)]; }
}
