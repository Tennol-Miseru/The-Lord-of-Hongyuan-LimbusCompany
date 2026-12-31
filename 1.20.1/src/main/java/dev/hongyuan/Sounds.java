package dev.hongyuan;

import com.google.gson.JsonParser;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.*;
import net.minecraft.sound.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The generated sound manifest lists exactly the recordings present in this build. */
public final class Sounds {
    private static final Map<String,SoundEvent> events=new HashMap<>();
    public static void register(){
        try(var input=Objects.requireNonNull(Sounds.class.getResourceAsStream("/assets/hongyuan/sounds.json"));
            var in=new InputStreamReader(input,StandardCharsets.UTF_8)){
            for(String key:JsonParser.parseReader(in).getAsJsonObject().keySet()){
                var id=Hongyuan.id(key);
                events.put(key,Registry.register(Registries.SOUND_EVENT,id,SoundEvent.of(id)));
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    /** Per wielder. Each group of four is a permutation. The last sound drawn
     * occupies slot zero, so skip it when picking the next group's first sound. */
    static final class Whiffs {
        private final String[] keys={"air_1","air_2","air","air_45"};
        private int left=keys.length;
        String next(net.minecraft.util.math.random.Random random){
            int pick;
            if(left==0){
                left=keys.length;
                pick=1+random.nextInt(left-1);
            }else pick=random.nextInt(left);
            String result=keys[pick];
            keys[pick]=keys[--left];keys[left]=result;
            return result;
        }
    }
    // Speech follows the actor's entity ID. Impact and weapon effects stay at the contact point.
    static void speak(LivingEntity actor,String name,float volume){
        if(!(actor instanceof Monarch || actor instanceof Retainer))return;
        var sound=events.get(name);
        if(sound!=null)actor.getWorld().playSoundFromEntity(null,actor,sound,SoundCategory.NEUTRAL,volume,1f);
    }
    public static void play(LivingEntity actor,String name,float volume){play(actor,name,volume,1f);}
    public static void play(LivingEntity actor,String name,float volume,float pitch){
        var sound=events.get(name);
        if(sound==null)return; // Unprovided recordings are left silent.
        actor.getWorld().playSound(null,actor.getX(),actor.getY(),actor.getZ(),sound,
            actor instanceof net.minecraft.entity.player.PlayerEntity?SoundCategory.PLAYERS:SoundCategory.NEUTRAL,volume,pitch);
    }
}
