package dev.hongyuan;

import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/** Only a Monarch NPC queues orders. Spoken time excludes the long silent tails in the supplied OGGs. */
final class CommandVoice {
    private static final Map<String,Integer> TICKS=lengths();
    private static Map<String,Integer> lengths(){
        var spans=new HashMap<String,Integer>();
        try(var stream=Objects.requireNonNull(CommandVoice.class.getResourceAsStream("/assets/hongyuan/command_voice.json"));
            var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
            JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(e->spans.put(e.getKey(),e.getValue().getAsInt()));
        }catch(IOException e){throw new UncheckedIOException(e);}
        return Map.copyOf(spans);
    }
    private record Word(long at,String id){}
    private final ArrayDeque<Word> words=new ArrayDeque<>();
    private long spokenUntil;
    private long add(long at,String key){
        words.addLast(new Word(at,key));
        return at+TICKS.get(key);
    }
    void begin(long now,Beast selected,boolean all){
        begin(now,all?Beast.ROSTER:List.of(selected),all);
    }
    void begin(long now,List<Beast> roster,boolean all){
        // A fresh command supersedes unfinished instructions, never two simultaneous voices.
        words.clear();
        long next=add(Math.max(now,spokenUntil),"order_open");
        int offset=0;
        for(Beast beast:roster){
            String name="name_"+beast.key();
            if(all)next=Math.max(next,now+Orders.plantTick()+offset-TICKS.get(name));
            next=add(next,name);
            next=add(next,"order_"+beast.key());
            offset+=beast.artDuration();
        }
    }
    void skip(Beast beast){
        words.removeIf(w->w.id.equals("name_"+beast.key()) || w.id.equals("order_"+beast.key()));
    }
    void tick(long now,Consumer<String> play){
        if(words.isEmpty() || words.getFirst().at>now || now<spokenUntil)return;
        Word word=words.removeFirst();
        spokenUntil=now+TICKS.get(word.id);
        play.accept(word.id);
    }
    boolean speaking(long now){return now<spokenUntil || (!words.isEmpty() && words.getFirst().at<=now);}
    void stop(){words.clear();}
}
