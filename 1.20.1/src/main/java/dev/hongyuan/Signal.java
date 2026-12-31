package dev.hongyuan;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.PacketByteBuf;

import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

public final class Signal {
    private static Vec3d readPoint(PacketByteBuf b){return new Vec3d(b.readDouble(),b.readDouble(),b.readDouble());}
    private static void writePoint(PacketByteBuf b,Vec3d v){b.writeDouble(v.x);b.writeDouble(v.y);b.writeDouble(v.z);}
    public enum Move {
        CUT_A, CUT_B, CUT_C, CALL, GARDEN, LONE, DUET, DASH, FINISH, ENTRY, EXIT, STRIKE, ART, GUARD,
        REVIVE, RING, STOP, HIT, WHIP, TWIRL, RAKE, BACKCUT, CHOP, STAB, CROSS, LAUNCH, DROP, QUAKE,
        HARE_FIRST, HARE_SECOND, HARE_ART, INTERCEPT, FLEET, GOLD_CUT, BRONZE_CUT, PINWHEEL,
        MARK, BURST, SHEATHE, BREAK, VANISH, FLANK, RESUME,
        ROOSTER_FIRST, ROOSTER_SECOND, ROOSTER_THIRD, ROOSTER_ART,
        RED_SLASH, RED_BACK, RED_THRUST, FIRE_CROSS, KINDLE, FIRE_LAND, WING_SWEEP, FIRE_DRAW,
        RED_RUSH, FIRE_SPIN, FIRE_BACK, FIRE_STORM, FIRE_FINISH,
        RAM_FIRST, RAM_SECOND, RAM_ART, RAM_BRACE, RAM_DRIVE, RAM_BRAKE, RAM_SWEEP,
        RAM_TURN, RAM_SLAM, RAM_HOOK, RAM_FINISH,
        HORSE_FIRST, HORSE_SECOND, HORSE_THIRD, HORSE_ART,
        IRON_WHEEL, IRON_ROTATE, IRON_CUT, IRON_BACK, IRON_DOWN, IRON_SPARK, IRON_WIND, IRON_SWIRL,
        IRON_RISE, IRON_AIR, IRON_MOON, IRON_PIERCE,
        SERPENT_FIRST, SERPENT_SECOND, SERPENT_ART, SERPENT_DUET,
        SNAKE_TWIST, SNAKE_RING, SNAKE_ARC, SNAKE_THRUST, SNAKE_SPIN, SNAKE_RECOIL, SNAKE_MOON,
        SNAKE_DROP, SNAKE_ECHO, SNAKE_SWEEP, SNAKE_AIM, SNAKE_SPEAR, SNAKE_PULSE, SNAKE_PLANT, SNAKE_END,
        FRONT_A, FRONT_B, FRONT_C;

        public boolean plain(){return this==FRONT_A || this==FRONT_B || this==FRONT_C;}
        public boolean bladeSwing(){return plain() || this==CUT_A || this==CUT_B || this==CUT_C;}
    }

    public record Cue(int actor, Move move, int kind, Vec3d from, Vec3d to, float yaw, int duration) implements FabricPacket {
        public static final PacketType<Cue> ID=PacketType.create(Hongyuan.id("cue"), Cue::new);
        @Override public PacketType<Cue> getType(){return ID;}
        private Cue(PacketByteBuf b) {
            this(b.readVarInt(), b.readEnumConstant(Move.class), b.readByte(), readPoint(b), readPoint(b), b.readFloat(), b.readVarInt());
        }
        @Override public void write(PacketByteBuf b) {
            b.writeVarInt(actor); b.writeEnumConstant(move); b.writeByte(kind);
            writePoint(b,from); writePoint(b,to); b.writeFloat(yaw); b.writeVarInt(duration);
        }
    }

    // Only the caster receives this extra shot. The ordinary animation cues stay unchanged
    // for nearby players and for clients that do not advertise the camera channel.
    public record DuetView(int partner,int target,Vec3d from,Vec3d to,int duration) implements FabricPacket {
        public static final PacketType<DuetView> ID=PacketType.create(Hongyuan.id("duet_view"), DuetView::new);
        @Override public PacketType<DuetView> getType(){return ID;}
        private DuetView(PacketByteBuf b){
            this(b.readVarInt(),b.readVarInt(),readPoint(b),readPoint(b),b.readVarInt());
        }
        @Override public void write(PacketByteBuf b){
            b.writeVarInt(partner);b.writeVarInt(target);writePoint(b,from);writePoint(b,to);b.writeVarInt(duration);
        }
    }
    static void duet(LivingEntity actor,Retainer partner,LivingEntity target){
        int duration=partner.kind().artDuration();
        cue(actor,Move.DUET,actor.getPos(),target.getPos(),duration);
        if(actor instanceof ServerPlayerEntity p && ServerPlayNetworking.canSend(p,DuetView.ID))
            ServerPlayNetworking.send(p,new DuetView(partner.getId(),target.getId(),partner.getPos(),target.getPos(),duration));
    }

    /** Positive entries are current health. Negative entries are seconds to respawn. */
    public record Roster(boolean open,int selected,int deployed,int[] state) implements FabricPacket {
        public static final PacketType<Roster> ID=PacketType.create(Hongyuan.id("roster"), Roster::new);
        @Override public PacketType<Roster> getType(){return ID;}
        private Roster(PacketByteBuf b){
            this(b.readBoolean(),b.readVarInt(),b.readVarInt(),b.readIntArray(Beast.ALL.length));
        }
        @Override public void write(PacketByteBuf b){
            b.writeBoolean(open);b.writeVarInt(selected);b.writeVarInt(deployed);b.writeIntArray(state);
        }
    }
    static Roster snapshot(ServerPlayerEntity p,boolean open){
        var o=Orders.get(p);int mask=0;
        int[] state=new int[Beast.ALL.length];
        for(var b:Beast.ROSTER){
            int i=b.ordinal();
            if(o.find(p,b)!=null)mask|=1<<i;
            long left=o.resummonIn(p,b);
            state[i]=left>0?-(int)((left+19)/20):o.health(p,b);
        }
        return new Roster(open,o.selected.ordinal(),mask,state);
    }
    static void roster(ServerPlayerEntity p,boolean open){
        if(Regalia.combined(p) && ServerPlayNetworking.canSend(p,Roster.ID))
            ServerPlayNetworking.send(p,snapshot(p,open));
    }
    // Only gestures cross the wire. Ownership, inventory, targets and health are server-side.
    public record Input(int slot) implements FabricPacket {
        public static final int REFRESH=-8,RECALL_MENU=-9,CHOOSE=-10;
        public static final int ATTACK=-1,USE=-2,DISMISS=-3,HOLD=-4,RELEASE=-5,SWITCH_SKILL=-6,SNEAK_USE=-7;
        public static final PacketType<Input> ID=PacketType.create(Hongyuan.id("input"), Input::read);
        @Override public PacketType<Input> getType(){return ID;}
        private static Input read(PacketByteBuf buf) {
            return new Input(buf.readVarInt());
        }
        @Override public void write(PacketByteBuf buf) {
            buf.writeVarInt(slot);
        }
    }
    public static void register() {

        ServerPlayNetworking.registerGlobalReceiver(Input.ID,(v, receivingPlayer, replySender)->handle(receivingPlayer,v));
    }
    static void handle(ServerPlayerEntity p,Input v){
        if(!p.isAlive() || p.isSpectator())return;
        if(v.slot>=0){
            if((v.slot<36 || v.slot==40) && p.currentScreenHandler.getCursorStack().isEmpty())
                Regalia.select(p,p.getInventory().getStack(v.slot));
            return;
        }
        var orders=Orders.get(p);
        if(v.slot<=Input.REFRESH && v.slot>Input.CHOOSE-Beast.ALL.length){
            if(!Regalia.combined(p))return;
            if(v.slot==Input.RECALL_MENU)orders.recall(p);
            else if(v.slot<=Input.CHOOSE)Regalia.choose(p,Beast.ALL[Input.CHOOSE-v.slot]);
            roster(p,false);return;
        }
        if(v.slot==Input.DISMISS){orders.recall(p);return;}
        if(v.slot==Input.RELEASE){orders.holdAttack(p,false);return;}
        if(!p.getMainHandStack().isOf(Hongyuan.BLADE))return;
        switch(v.slot){
            case Input.ATTACK -> orders.swing(p);
            case Input.HOLD -> orders.holdAttack(p,true);
            case Input.SWITCH_SKILL -> orders.switchSkill(p);
            case Input.USE,Input.SNEAK_USE -> orders.use(p,v.slot==Input.SNEAK_USE);
        }
    }
    public static void cue(LivingEntity actor, Move type) { cue(actor,type,actor.getPos(),actor.getPos()); }
    public static void cue(LivingEntity actor, Move type, Vec3d start, Vec3d end) {
        cue(actor,type,start,end,0);
    }
    public static void cue(LivingEntity actor, Move type, Vec3d start, Vec3d end, int duration) {
        int k=actor instanceof Retainer r ? r.kind().ordinal() : -1;
        Cue packet = new Cue(actor.getId(),type,k,start,end,actor.getYaw(),duration);
        for (ServerPlayerEntity p: PlayerLookup.around((ServerWorld)actor.getWorld(),start,72)) {
            if(ServerPlayNetworking.canSend(p,Cue.ID)) ServerPlayNetworking.send(p,packet);
        }
    }
}

