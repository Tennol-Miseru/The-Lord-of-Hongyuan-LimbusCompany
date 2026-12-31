package dev.hongyuan;

import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import static net.minecraft.block.Blocks.*;

/** A contained test set, only included by -PclientQA. It never runs in a launcher world. */
final class Backdrop {
    private final ServerWorld world;
    Backdrop(ServerWorld world){this.world=world;}
    private void block(int x,int y,int z,BlockState state){
        world.setBlockState(new BlockPos(x,80+y,z),state,Block.NOTIFY_LISTENERS|Block.FORCE_STATE);
    }
    private void put(int x,int y,int z,Block b){block(x,y,z,b.getDefaultState());}
    private void ledge(int dir,int u,int y,int v,BlockState b){
        switch(dir){
            case 0 -> block(u,y,v,b);
            case 1 -> block(-v,y,u,b);
            case 2 -> block(-u,y,-v,b);
            default -> block(v,y,-u,b);
        }
    }
    private void at(int dir,int u,int y,int v,Block b){ledge(dir,u,y,v,b.getDefaultState());}
    private void cherry(int x,int z){
        for(int y=0;y<=8;y++)put(x,y,z,CHERRY_LOG);
        var leaves=CHERRY_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT,true);
        for(int a=-4;a<=4;a++)for(int b=-3;b<=3;b++)for(int h=6;h<11;h++){
            double n=a*a+.8*b*b+2.6*(h-8)*(h-8);
            if(n<=16+(Math.floorMod(45*a+37*b+16*h,7)-3))block(x+a,h,z+b,leaves);
        }
    }
    void draw(){
        for(int x=-23;x<=23;x++)for(int z=-23;z<=23;z++){
            int r=Math.max(Math.abs(x),Math.abs(z));
            var tile=SMOOTH_STONE;
            if(r>=16)tile=POLISHED_DEEPSLATE;
            else if(r==15||r==13)tile=POLISHED_BLACKSTONE;
            else if(r==14)tile=DEEPSLATE_TILES;
            else if(x%4==2||z%4==2||x%4==-2||z%4==-2)tile=POLISHED_ANDESITE;
            if(r<13){
                double d=Math.hypot(x,z-5);
                if(Math.abs(d-7.65)<.54)tile=POLISHED_DEEPSLATE;
                if(Math.abs(d-8.65)<.47)tile=DEEPSLATE_TILES;
                if(Math.abs(d-7.92)<.28&&(x==0||z==5))tile=CUT_COPPER;
            }
            put(x,-1,z,tile);
        }
        for(int d=0;d<4;d++)for(int u=-19;u<=19;u++){
            int col=Math.abs(u)%10;
            int bay=Math.abs(u);
            boolean pier=(col==0 && u!=0)||bay==18;
            at(d,u,0,18,POLISHED_DEEPSLATE);
            for(int y=1;y<=4;y++)at(d,u,y,18,pier?STRIPPED_MANGROVE_LOG:WHITE_TERRACOTTA);
            at(d,u,5,18,DARK_OAK_PLANKS);
            if(pier){
                at(d,u,0,17,CHISELED_DEEPSLATE);
                for(int y=1;y<=4;y++)at(d,u,y,17,STRIPPED_MANGROVE_LOG);
                at(d,u,5,17,DARK_OAK_WOOD);
                at(d,u,4,16,MANGROVE_WOOD);
                ledge(d,u,3,16,LANTERN.getDefaultState().with(LanternBlock.HANGING,true));
            }else{
                at(d,u,4,17,DARK_OAK_SLAB);
            }
            int corner=bay>=18?1:0;
            ledge(d,u,5+corner,16,DEEPSLATE_TILE_SLAB.getDefaultState().with(SlabBlock.TYPE,SlabType.TOP));
            at(d,u,5+corner,17,DEEPSLATE_TILES);
            at(d,u,6+corner,17,DEEPSLATE_TILE_SLAB);
            at(d,u,6+corner,18,DEEPSLATE_TILES);
            at(d,u,6+corner,19,DEEPSLATE_TILE_SLAB);
            at(d,u,7+corner,18,POLISHED_BLACKSTONE_BRICK_SLAB);
        }
        for(int v: new int[]{-13,-4,10}){
            cherry(-21,v);cherry(21,v+1);cherry(v,21);cherry(v+2,-21);
        }
    }
}

