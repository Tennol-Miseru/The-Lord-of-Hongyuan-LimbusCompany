package dev.hongyuan;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.*;
import net.minecraft.world.World;

public final class Regalia {
    public static final class Blade extends SwordItem {
        Blade() {
            super(ToolMaterials.NETHERITE,new Item.Settings().maxCount(1).fireproof().rarity(Rarity.EPIC)
                .attributeModifiers(SwordItem.createAttributeModifiers(ToolMaterials.NETHERITE,5,-1.6f)));
        }
        @Override public TypedActionResult<ItemStack> use(World world,PlayerEntity user,Hand hand){
            if(hand==Hand.OFF_HAND)return TypedActionResult.pass(user.getStackInHand(hand));
            if (user instanceof ServerPlayerEntity p && !p.isSpectator()) Orders.get(p).use(p);
            return TypedActionResult.success(user.getStackInHand(hand),world.isClient);
        }
    }
    public static final class Mirror extends Item {
        Mirror(){super(new Settings().maxCount(1).rarity(Rarity.RARE).fireproof());}
        @Override public TypedActionResult<ItemStack> use(World world,PlayerEntity user,Hand hand){
            if(user instanceof ServerPlayerEntity p)Projection.use(p,this==Hongyuan.BLOOD_MIRROR);
            return TypedActionResult.success(user.getStackInHand(hand),world.isClient);
        }
    }
    public static final class Bridle extends Item {
        Bridle(){super(new Settings().maxCount(1).rarity(Rarity.EPIC).fireproof());}
        @Override public TypedActionResult<ItemStack> use(World world,PlayerEntity user,Hand hand){
            if(user instanceof ServerPlayerEntity p && !p.isSpectator())Signal.roster(p,true);
            return TypedActionResult.success(user.getStackInHand(hand),world.isClient);
        }
    }
    // Save compatibility for the five original item IDs. New worlds only distribute BRIDLE.
    public static final class Pin extends Item {
        public final Beast beast;
        Pin(Beast b){super(new Settings().maxCount(1).rarity(Rarity.RARE).fireproof());beast=b;}
        @Override public TypedActionResult<ItemStack> use(World world,PlayerEntity user,Hand hand){
            if(user instanceof ServerPlayerEntity p && !p.isSpectator()){
                if(p.isSneaking())fuse(p,p.getStackInHand(hand));
                else select(p,p.getStackInHand(hand));
            }
            return TypedActionResult.success(user.getStackInHand(hand),world.isClient);
        }
    }
    public static boolean combined(PlayerEntity p){
        var inv=p.getInventory();
        for(int i=0;i<inv.size();i++)if(inv.getStack(i).isOf(Hongyuan.BRIDLE))return true;
        return false;
    }
    static boolean choose(PlayerEntity p,Beast b){
        if(!combined(p) || !b.available() || Orders.get(p).blocked(p,b))return false;
        Orders.get(p).selected=b;
        return true;
    }
    static boolean fuse(ServerPlayerEntity p,ItemStack held){
        if(!(held.getItem() instanceof Pin first))return false;
        var inv=p.getInventory();
        int[] slots=new int[Beast.ALL.length];
        java.util.Arrays.fill(slots,-1);
        for(int i=0;i<inv.size();i++){
            var stack=inv.getStack(i);
            if(stack.getItem() instanceof Pin pin && (stack==held || slots[pin.beast.ordinal()]<0))
                slots[pin.beast.ordinal()]=i;
        }
        if(slots[first.beast.ordinal()]<0 || inv.getStack(slots[first.beast.ordinal()])!=held)return false;
        for(var b:Beast.ROSTER)if(slots[b.ordinal()]<0){Orders.tell(p,"集齐五种旧辔头后可合并");return false;}
        var selected=scan(p).selected();
        for(var b:Beast.ROSTER)inv.setStack(slots[b.ordinal()],b==first.beast?new ItemStack(Hongyuan.BRIDLE):ItemStack.EMPTY);
        if(selected!=null)Orders.get(p).selected=selected;
        inv.markDirty();p.currentScreenHandler.sendContentUpdates();return true;
    }
    public static boolean active(ItemStack s){return s.getOrDefault(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE,false);}
    public static void select(ServerPlayerEntity p,ItemStack stack){
        if(stack.isOf(Hongyuan.BRIDLE)){Signal.roster(p,true);return;}
        if(stack.getItem() instanceof Pin pin && combined(p)){choose(p,pin.beast);return;}
        if(!activate(p,stack))return;
        p.currentScreenHandler.sendContentUpdates();
    }
    static boolean activate(PlayerEntity p,ItemStack stack){
        if(!(stack.getItem() instanceof Pin pin))return false;
        var inv=p.getInventory();
        boolean carried=false;
        for(int i=0;i<inv.size();i++)if(inv.getStack(i)==stack){carried=true;break;}
        if(!carried || Orders.get(p).blocked(p,pin.beast))return false;
        for(int i=0;i<inv.size();i++){
            ItemStack s=inv.getStack(i);
            if(s.getItem() instanceof Pin && active(s)!=(s==stack))
                s.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE,s==stack);
        }
        inv.markDirty();
        return true;
    }
    // The glint marks the next call. Iterate species rather than slots, so
    // duplicate bridles cannot reset the rotation or revive a different copy.
    private static Beast following(PlayerEntity p,Pins pins,Beast from){
        int first=from==null?-1:Beast.ROSTER.indexOf(from);
        var orders=Orders.get(p);
        for(int step=1;step<=Beast.ROSTER.size();step++){
            Beast b=Beast.ROSTER.get((first+step)%Beast.ROSTER.size());
            if(pins.has(b) && orders.resummonIn(p,b)==0)return b;
        }
        return null;
    }
    static Beast callChoice(PlayerEntity p,Pins pins){
        Beast chosen=pins.selected();
        var orders=Orders.get(p);
        Beast next=chosen!=null && orders.resummonIn(p,chosen)==0?chosen:following(p,pins,chosen);
        if(next!=null){
            if(orders.find(p,next)==null)return next;
            // A muster can keep the chosen fighter. A single active fighter
            // gives way even if the highlighted bridle was removed or reselected.
            for(Beast b:Beast.ROSTER)if(b!=next && orders.find(p,b)!=null)return next;
            return following(p,pins,next);
        }
        // All cooling: let the normal server check report the remaining time.
        if(chosen!=null)return chosen;
        for(Beast b:Beast.ROSTER)if(pins.has(b))return b;
        return null;
    }
    private static void pointToNext(PlayerEntity p,Pins pins,Beast from){
        Beast next=following(p,pins,from);
        if(next==null || next==pins.selected())return;
        if(combined(p)){choose(p,next);return;}
        var inv=p.getInventory();
        for(int i=0;i<inv.size();i++){
            var stack=inv.getStack(i);
            if(stack.isOf(Hongyuan.PINS[next.ordinal()]) && activate(p,stack)){
                p.currentScreenHandler.sendContentUpdates();
                return;
            }
        }
    }
    static void advance(PlayerEntity player,Beast fallen){
        Pins pins=scan(player);
        if(pins.selected()==fallen)pointToNext(player,pins,fallen);
    }
    static void afterCall(PlayerEntity player,Beast called,Beast selectedAtStart){
        Pins pins=scan(player);
        // A manual selection during the wind-up is the player's next instruction.
        if(pins.selected()==selectedAtStart)pointToNext(player,pins,called);
    }
    public record Pins(int bits,Beast selected) {
        public boolean has(Beast b){return b!=null && (bits & (1<<b.ordinal()))!=0;}
        public boolean full(){return Beast.complete() && bits==(1<<Beast.ALL.length)-1;}
    }
    public static Pins scan(PlayerEntity p){
        var inv=p.getInventory(); int bits=0; Beast selected=null;
        if(combined(p)){
            for(var b:Beast.ROSTER)bits|=1<<b.ordinal();
            return new Pins(bits,Orders.get(p).selected);
        }
        for(int i=0;i<inv.size();i++){
            var s=inv.getStack(i);
            if(s.getItem() instanceof Pin pin){
                bits|=1<<pin.beast.ordinal();
                if(active(s)){
                    if(selected==null)selected=pin.beast;
                    else s.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE,false);
                }
            }
        }
        return new Pins(bits,selected);
    }
    public static boolean hasBlade(PlayerEntity p){
        var inv=p.getInventory();
        for(int i=0;i<inv.size();i++)if(inv.getStack(i).isOf(Hongyuan.BLADE))return true;
        return false;
    }
}
