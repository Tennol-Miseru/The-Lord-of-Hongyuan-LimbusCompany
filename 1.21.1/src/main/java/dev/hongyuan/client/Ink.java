package dev.hongyuan.client;

import dev.hongyuan.*;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import static java.lang.Math.*;
import static dev.hongyuan.Signal.Move.*;

/** The dark interior, narrow lit lip and broken splinters share an analytic blade path in world space. */
final class Ink {
    private static final Vec3d UP=new Vec3d(0,1,0);
    private static final double TAU=2*PI;
    private record Paint(int ink,int tint,int light,int rim){}
    private static final Paint RED=new Paint(0x17070c,0x9e030b,0xff140d,0xff8a48);
    private static final Paint GOLD=new Paint(0x24170a,0xc99805,0xffed24,0xfffbc4);
    private static final Paint FIRE=new Paint(0x351006,0xea4205,0xff9809,0xffde50);
    private static final Paint WOOD=new Paint(0x25151b,0x824633,0xb66a46,0xffb981);
    private static final Paint COAL=new Paint(0x24040b,0xca1305,0xff5a09,0xffce67);
    private static final Paint IVORY=new Paint(0x32231f,0xbb8858,0xffe0a4,0xfffce0);
    private static final Paint STEEL=new Paint(0x0c0b11,0x747680,0xe2e3e5,0xfffaf3);
    private static final Paint VENOM=new Paint(0x170326,0x581086,0xae23fc,0xf184ff);
    private static final Paint VIPER=new Paint(0x240632,0x9a1179,0xf80a98,0xff94ec);
    private static final Paint HORN=new Paint(0x261b1a,0x5c493f,0xfbf2d9,0xfffdf5);
    private final Matrix4f frame;
    private final VertexConsumer v;
    private final Vec3d right,up,eye;
    private final boolean glow;
    Ink(Matrix4f frame,VertexConsumer sink,Vec3d right,Vec3d up,Vec3d eye,boolean glow){
        this.frame=frame;this.v=sink;this.right=right;this.up=up;this.eye=eye;this.glow=glow;
    }
    static double sat(double v){return max(0,min(1,v));}
    private static double ease(double v){v=sat(v);return v*v*(3-2*v);}
    private static double noise(int i){double x=sin(61.73*i+23.66)*18137.18;return x-floor(x);}
    private void vertex(Vec3d p,int col,double a){
        v.vertex(frame,(float)p.x,(float)p.y,(float)p.z).color(((int)(sat(a)*255)<<24)|col);
    }
    private void strip(Vec3d a,Vec3d b,Vec3d c,Vec3d d,int outer,int inner,double start,double end,double fade){
        vertex(a,outer,start);vertex(b,outer,end);vertex(c,inner,end*fade);vertex(d,inner,start*fade);
    }
    private void lance(Vec3d a,Vec3d b,double w,int color,double alpha){
        Vec3d axis=b.subtract(a),l=axis.crossProduct(eye).normalize().multiply(w);
        if(l.lengthSquared()<.0000002)return;
        Vec3d mid=a.lerp(b,.54);
        vertex(a,color,alpha*.27);vertex(mid.add(l),color,alpha);vertex(b,color,alpha);
        vertex(mid.subtract(l),color,alpha);
    }
    // A crescent in any local plane. A smooth outer curve and splintered ink edge taper together.
    private void arc(Vec3d c,Vec3d a,Vec3d b,double start,double sweep,double w,double opacity,Paint col,int seed){
        if(opacity<.025 || abs(sweep)<.03)return;
        int n=max(11,(int)(abs(sweep)*10));
        Vec3d lp=null,lo=null,ll=null,li=null;
        double last=0;
        for(int j=0;j<=n;j++){
            double t=j/(double)n,theta=start+t*sweep,k=sin(PI*t);
            Vec3d r=a.multiply(cos(theta)).add(b.multiply(sin(theta)));
            Vec3d normal=r.normalize();
            double depth=w*pow(max(0,k),.72)*(.47+.86*t);
            double flick=noise(seed+17*j);
            double alpha=opacity*min(1,k*3.42);
            Vec3d p=c.add(r);
            boolean scarlet=col==RED || col==COAL;
            Vec3d outer=p.add(normal.multiply((glow?(scarlet?.52:.25):.016)*depth));
            Vec3d lip=p.subtract(normal.multiply(depth*(glow?.19:.24+.14*flick)));
            Vec3d inner=p.subtract(normal.multiply(depth*(.78+.31*flick)));
            if(lp!=null){
                if(glow){
                    strip(lp,p,outer,lo,col.light,col.tint,last*.64,alpha*.64,0);
                    if(scarlet){
                        double exposure=col==COAL?.78:.45;
                        strip(ll,lip,inner,li,col==COAL?0xff6b0d:0xfa1b06,col.tint,last*exposure,alpha*exposure,.1);
                        if(flick>.5)lance(lip,outer,.027*k,col.light,.65*alpha);
                    }
                    strip(lp,p,lip,ll,col.rim,col.light,last*.67,alpha*.67,.14);
                }else{
                    strip(lp,p,lip,ll,col.light,col.tint,last,alpha,.95);
                    strip(ll,lip,inner,li,col.ink,col.ink,last*.96,alpha*.96,.69);
                    if(flick>.68){
                        double tail=theta-sweep*(.035+.054*flick);
                        var v1=c.add(a.multiply(cos(tail))).add(b.multiply(sin(tail)));
                        lance(inner,v1.subtract(normal.multiply(depth*1.25)),.041*k,col.tint,alpha*.87);
                    }
                }
            }
            lp=p;lo=outer;ll=lip;li=inner;last=alpha;
        }
    }
    // Short, broken fragments follow the outside edge of the arc, with a dark trailing brush stroke.
    private void embers(Vec3d c,Vec3d a,Vec3d b,double start,double sweep,double u,double strength,Paint col){
        double drift=1-(1-u)*(1-u);
        for(int i=0;i<23;i++){
            double z=noise(11*i+13),f=noise(13*i+71);
            double rad=start+sweep*(.1+.79*f);
            var dir=a.multiply(cos(rad)).add(b.multiply(sin(rad)));
            var tangent=b.multiply(cos(rad)).subtract(a.multiply(sin(rad))).normalize().multiply(signum(sweep));
            var p=c.add(dir.multiply(.89+z*drift*.26)).add(0,(noise(i+1)-.38)*u*.47,0);
            var q=p.subtract(tangent.multiply((.1+.62*z)*(1-u)));
            double fade=strength*(.53+.45*z)*(1-u*u);
            if(!glow)lance(q,p,.058*strength,col.ink,fade);
            lance(q,p,(glow?.071:.027)*strength,i%6==1?col.rim:col.light,fade);
        }
    }
    private void sparks(Vec3d p,double u,double size,int count,Paint col){
        double travel=1-pow(1-u,3);
        for(int i=0;i<count;i++){
            double theta=i*2.399963;
            double y=noise(9*i)-.32;
            Vec3d d=new Vec3d(cos(theta),y*1.72,sin(theta)).multiply(size*(.38+.78*noise(i*3+2)));
            Vec3d loc=p.add(d.multiply(travel)).add(0,-.53*u*u,0);
            Vec3d v=d.normalize().multiply((.14+.46*noise(i*7))*(1-u));
            lance(loc.subtract(v),loc,.017+.033*noise(i+19),i%4==0?col.rim:col.light,(glow?.51:1)*(1-u*u));
        }
    }
    private void rush(Vec3d a,Vec3d b,double u,Paint color){
        var d=b.subtract(a);
        var side=new Vec3d(d.z,0,-d.x).normalize();
        double lead=ease(.38+u*2.3),trail=ease(u*1.1);
        for(int j=0;j<11;j++){
            double height=(noise(4*j)-.5)*.8;
            var skew=side.multiply((noise(j+5)-.5)*.72).add(0,height,0);
            var p=a.lerp(b,trail+.28*noise(j)*(1-trail)).add(skew);
            var q=a.lerp(b,lead).add(skew.multiply(.41));
            double w=.014+.07*noise(j+44);
            if(!glow)lance(p,q,w*1.84,color.ink,.83*(1-u));
            else lance(p,q,w,j==4?color.rim:color.light,.95*(1-u*u));
        }
    }
    private void shock(Vec3d c,double u,double size,boolean finalHit){
        double t=1-pow(1-u,3),r=size*(.12+.88*t),q=1-u*u;
        Vec3d east=new Vec3d(1,0,0),south=new Vec3d(0,0,1);
        for(int j=0;j<3;j++){
            var centre=c.add(0,.103+.081*j+.32*(1-u)*j,0);
            double rr=r*(1-.144*j);
            arc(centre,east.multiply(rr),south.multiply(rr).add(0,.04*j,0),u*4+2.1*j,PI*(1.32-.06*j),
                (.17+.19*j)*q,.96*q,RED,13+j);
        }
        for(int i=0;i<13;i++){
            double theta=i*TAU/13+.09*sin(17*i);
            Vec3d d=new Vec3d(cos(theta),0,sin(theta));
            Vec3d base=c.add(d.multiply(.23+r*(.08+.14*noise(23*i)))).add(0,.05,0);
            double high=(.47+noise(7*i)*1.9)*(finalHit?1.6:1)*pow(1-u,1.45);
            var tip=base.add(d.multiply(.14+.47*noise(i))).add(0,high,0);
            if(glow)lance(base,tip,.09*q,RED.light,.85*q);
            else lance(base,tip,.198*q,i%4==0?RED.light:RED.ink,q);
        }
        sparks(c.add(0,.24,0),u,size*.75,finalHit?29:17,RED);
    }
    private void mark(Vec3d c,double u,boolean explode){
        Vec3d focus=c.add(0,1.08+.36*sin(PI*u),0).subtract(eye.multiply(.49));
        double scale=explode?.69+.27*u:.45+.24*ease(4*u);
        double a=explode?1-u:1;
        // Angular mirrored curls of the orange sigil appearing during the held strike.
        for(int s:new int[]{-1,1}){
            Vec3d last=null;
            for(double[] v:GLYPH){
                double k=s*scale;
                var p=focus.add(right.multiply(v[0]*k)).add(up.multiply(v[1]*k));
                if(last!=null){
                    if(!glow)lance(last,p,.074*scale,FIRE.ink,a);
                    lance(last,p,(glow?.061:.037)*scale,glow?FIRE.light:FIRE.rim,a);
                }
                last=p;
            }
        }
        if(!explode)return;
        for(int s:new int[]{-1,1}){
            var dir=right.multiply(s*2.42).add(up.multiply(.6));
            lance(focus.subtract(dir),focus.add(dir),.086*(1-u),GOLD.rim,a);
            if(glow)lance(focus.subtract(dir),focus.add(dir),.27*(1-u),FIRE.light,a*.43);
        }
        arc(focus,right.multiply(1.7),up.multiply(.88),-.9+u*2.4,PI*1.6,.52,a,FIRE,23);
        sparks(focus,u,2.12,21,FIRE);
    }
    private static final double[][] GLYPH={{.55,1.04},{.77,.72},{.42,.58},{.51,.35},{.38,.28},{.11,.43},
            {.26,.62},{.43,.32},{.07,.09},{.16,-.12},{.27,.03},{.48,-.14}};
    /** A pair of tilted ribbons around the target. The thin red blade overtakes the heated edge. */
    private void dance(Signal.Move move,Vec3d base,Vec3d end,Vec3d f,Vec3d s,double u,double life,double tail){
        double a=1-u*u;
        Vec3d hip=base.add(0,1.03,0),hit=end.add(0,1.03,0);
        switch(move){
            case FIRE_DRAW,KINDLE->{
                boolean shortBlade=move==KINDLE;
                var dir=f.multiply(shortBlade?.32:.49).add(s.multiply(shortBlade?.68:-1.05)).add(0,-.36,0);
                var hilt=base.add(0,.94,0).add(s.multiply(shortBlade?.37:-.42));
                var tip=hilt.add(dir.multiply(ease(.15+u*2.2)));
                var color=shortBlade?RED:COAL;
                lance(hilt,tip,glow?.107:.048,glow?color.light:color.rim,a*.85);
                sparks(tip,u,.61,7,color);
                for(int j=0;j<9;j++){
                    Vec3d p=hilt.add(dir.multiply(.92*noise(13*j))).add(0,u*.47,0);
                    var q=p.add(f.multiply(.12*u)).add(0,.11+.21*noise(17*j),0);
                    lance(p,q,glow?.064:.031,j%3==0?color.rim:color.light,a*.78);
                }
            }
            case RED_RUSH,FIRE_LAND->{
                var from=hip.subtract(f.multiply(1.81));
                rush(from,hip.add(f.multiply(1.35)),u,COAL);
                grit(base,f,s,u,1.34);
                sparks(base.add(0,.18,0),u,1.15,9,COAL);
            }
            case WING_SWEEP->{
                for(int d:new int[]{-1,1}){
                    var tip=s.multiply(1.72*d).add(0,.62,0);
                    arc(hip,f.multiply(1.12),tip,.1+u*1.4,1.95*life,.29,a*.84,RED,7);
                    for(int i=0;i<9;i++){
                        Vec3d dir=s.multiply(d*(.65+1.08*noise(i+6))).add(0,noise(i+9)*1.1-.23,0)
                            .subtract(f.multiply(.45+.57*noise(i)));
                        var p=hip.add(dir.multiply(.51+u*1.12));
                        lance(p,p.add(dir.multiply(.37-.24*u)),.05*a,glow?COAL.light:COAL.ink,glow?.32*a:a);
                    }
                }
            }
            case RED_SLASH,RED_BACK,RED_THRUST->{
                boolean back=move==RED_BACK;
                double d=back?1:-1;
                var h=hip.lerp(hit,.33);
                if(move==RED_THRUST){
                    rush(hip.subtract(f.multiply(1.17)),hit.add(f.multiply(1.12)),u,RED);
                    lance(hip,hit.add(f.multiply(1.6)),glow?.046:.093,glow?COAL.rim:RED.ink,a);
                }else{
                    var radius=f.multiply(2.14);
                    var cross=s.multiply(1.83).add(0,back?-1.14:.83,0);
                    arc(h,radius,cross,d*(-2.34+4.56*tail),d*4.56*life,.45,a,RED,11);
                    arc(h,radius.multiply(1.08),cross.multiply(1.13),d*(-2.1+4.11*tail),d*4.11*life,.104,.92*a,COAL,41);
                    embers(h,radius,cross,d*(-2.25+4.36*tail),d*4.36*life,u,.57,COAL);
                }
            }
            case FIRE_SPIN,FIRE_BACK,FIRE_STORM,FIRE_CROSS,FIRE_FINISH->{
                boolean finish=move==FIRE_FINISH;
                boolean cross=move==FIRE_CROSS || finish;
                boolean storm=move==FIRE_STORM;
                double dir=move==FIRE_BACK?-1:1;
                Vec3d hub=hit.lerp(hip,finish?.21:.36).add(0,finish?.04:.42+.24*sin(PI*u),0);
                double r=(finish?2.95:storm?2.61:2.33)*(.82+.2*ease(u*3.7));
                int layers=storm?3:2;
                for(int i=0;i<layers;i++){
                    double d=dir*(i==1?-1:1);
                    double angle=(i==1?-.24:.19)*dir+(cross?.42*d:.145*cos(PI*u));
                    Vec3d across=f.multiply(r*cos(angle)).add(0,r*sin(angle),0);
                    var depth=s.multiply(r*(.75-.11*i)).add(0,d*(i==1?1.19:1.44),0);
                    var center=hub.add(0,i==1?.16:-.09,0);
                    double first=d*(i*1.38-.87+3.67*u+4.96*tail),sweep=d*5.83*life;
                    var hue=i==1?RED:COAL;
                    arc(center,across,depth,first,sweep,i==1?.44:.69,a,hue,57+i);
                    arc(center,across.multiply(1.044),depth.multiply(1.05),first+.65*d,sweep*.75,.083,a,i==1?COAL:FIRE,32+i);
                    embers(center,across,depth,first,sweep,u,i==1?.67:.97,hue);
                }
                if(cross || storm){
                    for(int i=0;i<(cross?2:1);i++){
                        var d=f.multiply(i==0?1.48:1.01).add(s.multiply(.63)).add(0,i==0?.63:-1.42,0);
                        Vec3d p=hit.subtract(d.multiply(.82)),q=hit.add(d.multiply(1.03+u*.43));
                        if(glow)lance(p,q,.139*a,FIRE.light,.65*a);
                        else lance(p,q,.096*a,COAL.ink,.85*a);
                        lance(p,q,.044*a,FIRE.rim,a);
                    }
                }
                if(finish){
                    rush(hip.subtract(f.multiply(1.88)),hit.add(f.multiply(2.23)),u,COAL);
                    Vec3d start=hip.subtract(f.multiply(.93)),to=hit.add(f.multiply(2.46));
                    lance(start,to,glow?.126:.061,glow?COAL.light:FIRE.rim,a);
                    sparks(hit,u,2.68,24,COAL);
                    grit(end,f,s,u,1.82);
                }
            }
            default->{}
        }
    }
    // Ground streaks break into a trail of lifted grit at the braking point.
    private void grit(Vec3d base,Vec3d f,Vec3d s,double u,double radius){
        if(glow)return;
        double t=1-pow(1-u,3);
        for(int j=0;j<16;j++){
            var v=s.multiply((noise(j*11)-.5)*1.37).subtract(f.multiply(.57+noise(j*23)));
            Vec3d p=base.add(v.multiply(radius*t)).add(0,.065+(.17+.41*noise(j))*sin(PI*u),0);
            double fade=(1-u)*(.32+.43*noise(5*j));
            double w=.116*(1-u*u)+.142*noise(j*19);
            lance(p.subtract(f.multiply(.71*w)),p.add(v.multiply(w*1.93)),w*.51,j%3==0?0x292324:0x9e9181,fade);
            if(j%2==0)lance(p,p.add(0,w*.44,0).add(s.multiply(.11)),.034,0x342a26,fade);
        }
    }
    private void impactRing(Vec3d hit,Vec3d f,Vec3d s,double u,boolean finish){
        double advance=1-pow(1-u,3),a=(1-u*u);
        double radius=(finish?1.07:.69)*(.27+advance);
        Vec3d p=hit.add(f.multiply(.53*u)),uphill=UP.add(f.multiply(.32));
        s=s.multiply(.87).add(f.multiply(.49));
        for(int j=0;j<23;j++){
            double k=TAU*j/23+.78*u,t=k+.41;
            var dir=s.multiply(cos(k)).add(uphill.multiply(sin(k)));
            var next=s.multiply(cos(t)).add(uphill.multiply(sin(t)));
            var from=p.add(dir.multiply(radius*.72));
            var to=p.add(next.multiply(radius*(1+.22*noise(j))));
            if(!glow)lance(from,to,.124*a,HORN.ink,a);
            lance(from,to,(glow?.112:.062)*a,glow?IVORY.light:j%3==0?IVORY.tint:IVORY.rim,glow?.69*a:a);
        }
        arc(p,s.multiply(radius*.76),uphill.multiply(radius*.76),.83+u*3.4,5.78,.13,a,IVORY,13);
        if(finish){
            for(int j=0;j<18;j++){
                double k=TAU*j/18;
                var v=s.multiply(cos(k)).add(uphill.multiply(sin(k)));
                var flare=hit.add(f.multiply((.37+noise(j+4))*(.51+advance)));
                var from=flare.add(v.multiply(radius*(.7+.5*noise(j+1))));
                var to=from.add(v.multiply(.23+.55*noise(j*17))).add(f.multiply(.23+u));
                lance(from,to,glow?.072:.045,glow?IVORY.light:HORN.rim,a);
            }
        }
    }
    private void charge(Signal.Move move,Vec3d base,Vec3d end,Vec3d f,Vec3d s,double u,double life,double tail){
        Vec3d hip=base.add(0,.84,0),hit=end.add(0,.91,0);
        double a=1-u*u;
        switch(move){
            case RAM_BRACE,RAM_BRAKE->{
                grit(base,f,s,u,1.08);
                arc(base.add(0,.082,0),f.multiply(1.29),s.multiply(.9),.62+u,1.79,.087,a,HORN,2);
            }
            case RAM_HOOK,RAM_SWEEP,RAM_TURN->{
                boolean turn=move==RAM_TURN;
                double d=move==RAM_HOOK?-1:1;
                Vec3d center=turn?hip.add(0,.71,0):hip.lerp(hit,.43);
                Vec3d axis=f.multiply(turn?1.56:2.17).add(0,.27,0);
                var cross=turn?UP.multiply(1.42).add(s.multiply(.44)):s.multiply(1.75).add(0,d*.55,0);
                for(int i=0;i<2;i++){
                    double rad=d*(-2.51+tail*4.94+u*1.31+i*(turn?PI:.21));
                    arc(center,axis.multiply(1+i*.068),cross.multiply(1+i*.072),rad,d*life*(turn?2.92:4.84),
                        i==0?.29:.106,a,i==0?IVORY:HORN,43+i);
                }
                if(!turn){
                    sparks(hit,u,1.53,13,IVORY);
                    if(move==RAM_SWEEP)impactRing(hit,f,s,u,false);
                    grit(base,f,s,u,1.23);
                }
            }
            case RAM_SLAM->{
                Vec3d c=hip.lerp(hit,.39);
                for(int j=0;j<3;j++){
                    var horizontal=f.multiply(1.39+.095*j);
                    var rise=UP.multiply(2.17+.085*j).add(s.multiply(-.41));
                    arc(c,horizontal,rise,2.12-3.05*tail,-3.17*life,j==0?.35:.094,a,j==0?HORN:IVORY,26+j);
                }
                sparks(end.add(0,.14,0),u,1.87,19,IVORY);grit(end,f,s,u,1.38);
            }
            case RAM_DRIVE,RAM_FINISH->{
                boolean last=move==RAM_FINISH;
                Vec3d from=hip.subtract(f.multiply(last?2.22:1.63));
                var to=hit.add(f.multiply(.49));
                rush(from,to,u,HORN);
                for(int i=0;i<7;i++){
                    double spread=noise(11*i)-.5;
                    Vec3d off=UP.multiply(.61*spread).add(s.multiply(.87*(noise(i+5)-.5)));
                    var head=to.add(off.multiply(.59)).add(f.multiply(.34*u));
                    var stem=from.add(off).lerp(head,.42*noise(7*i)+.48*u);
                    double w=(last?.107:.071)*(.38+noise(7*i));
                    lance(stem,head,w*(glow?1.72:1),glow?IVORY.light:i%3==0?IVORY.tint:HORN.rim,glow?.44*a:a);
                }
                impactRing(hit,f,s,u,last);
                sparks(hit,u,last?2.29:1.39,last?25:11,IVORY);
                grit(base,f,s,u,last?1.83:1.26);
                if(last){
                    arc(base.add(0,.09,0),f.multiply(2.61),s.multiply(1.66),.42+u*2.4,4.88*life,.18,a,IVORY,9);
                    arc(hip,f.multiply(2.51),UP.multiply(.68),.61+u*2.4,3.78*life,.14,a,IVORY,11);
                }
            }
            default->{}
        }
    }
    // 10114 uses cold monochrome pressure strokes. Only the collisions throw warm sparks.
    private void iron(Signal.Move move,Vec3d base,Vec3d end,Vec3d f,Vec3d s,double u,double life,double tail){
        var chest=base.add(0,1.02,0);var hit=end.add(0,.92,0);
        double a=1-u*u;
        switch(move){
            case IRON_WHEEL,IRON_ROTATE->{
                boolean high=move==IRON_WHEEL;
                var c=chest.add(0,high?1.09:.38,0);
                var x=high?f.multiply(2.5):UP.multiply(1.71);
                var y=high?s.multiply(2.59).add(0,.45,0):f.multiply(1.93).add(s.multiply(.72));
                for(int j=0;j<2;j++){
                    double start=PI*j+u*5.8;
                    arc(c,x,y,start,.83*PI,.247,a,STEEL,237+j);
                    arc(c,x.multiply(.91),y.multiply(.91),start+.43,2.41,.051,.77*a,STEEL,68+j);
                }
            }
            case IRON_CUT,IRON_BACK,IRON_DOWN,IRON_SWIRL,IRON_MOON->{
                boolean moon=move==IRON_MOON,turn=move==IRON_SWIRL,big=moon||turn;
                double slope=switch(move){case IRON_DOWN->1.38;case IRON_BACK->-.47;case IRON_CUT->.28;default->.16;};
                double sign=move==IRON_BACK||move==IRON_DOWN?-1:1;
                double length=big?6.1:4.12;
                var x=f.multiply(big?3.53:2.89);
                var y=s.multiply(cos(slope)*(big?3.71:2.92)).add(UP.multiply(sin(slope)*2.53));
                var c=chest.lerp(hit,.22).add(0,moon?.48*(1-u):0,0);
                double start=sign*length*(-.55+tail);
                for(int j=0;j<(big?5:3);j++){
                    double scale=1+.07*j;
                    var at=c.add(0,(.054+.09*u)*j,0);
                    arc(at,x.multiply(scale),y.multiply(scale),start-.17*j,sign*length*life*(1-.07*j),
                            (j==0?(big?.55:.35):.14/j),a*(j==0?1:.84),STEEL,42+j*3);
                }
                embers(c,x,y,start,sign*length*life,u,big?1.31:.74,STEEL);
                if(big)grit(base,f,s,u,2.69);
                sparks(hit,u,big?1.46:.89,big?21:9,FIRE);
            }
            case IRON_WIND,IRON_SPARK,IRON_AIR,IRON_RISE->{
                boolean airborne=move==IRON_AIR||move==IRON_RISE;
                var floor=base.add(0,.14,0);
                if(move==IRON_SPARK){sparks(floor.add(f.multiply(1.76)),u,.8,9,FIRE);return;}
                for(int j=0;j<5;j++){
                    double t=(u+.2*j)%1;
                    double height=airborne?t*2.28:.12+.22*j;
                    double width=airborne?1.44-.71*t:1.72*(1-t)+.36;
                    arc(floor.add(0,height,0),f.multiply(width),s.multiply(width).add(0,.28,0),
                        t*6.11+j,2.76,.08,.58*a*sin(PI*t),STEEL,241+j);
                }
                if(airborne)grit(floor,f,s,u,1.68);
            }
            case IRON_PIERCE->{
                var start=chest.subtract(f.multiply(1.13)).add(0,.63,0);
                var tip=hit.add(f.multiply(2.46)).add(0,-.56,0);
                var axis=tip.subtract(start).normalize();
                var cross=axis.crossProduct(s).normalize();
                var pos=start.lerp(tip,ease(.39+1.38*u));
                var back=start.lerp(pos,ease(u));
                rush(start,pos,u,STEEL);
                lance(back,pos,glow?.122:.273,glow?STEEL.rim:STEEL.ink,a);
                lance(back.add(0,.08,0),pos,.073,STEEL.light,a);
                for(int j=0;j<5;j++){
                    var c=start.lerp(pos,.18+j*.172);
                    double radius=(.42+.83*u)*(.67+.19*j);
                    arc(c,cross.multiply(radius),s.multiply(radius),-j*.59+u*5.82,4.61,
                        (.12+.07*sin(j))*a,.89*a,STEEL,126+j);
                }
                sparks(hit,u,2.29,26,FIRE);grit(end,f,s,u,1.64);
            }
            default->{}
        }
    }
    // Tessellated overlapping diamonds run along the lance, matching the bright scales of the supplied video.
    private void viperTrail(Vec3d from,Vec3d end,Vec3d side,double u,double radius,double a){
        var axis=end.subtract(from);
        double reach=axis.length();if(reach<.08)return;
        var dir=axis.normalize();var normal=side.crossProduct(dir).normalize();
        if(normal.lengthSquared()<.2)return;
        int n=(int)min(32,6+reach*3.2);
        for(int i=0;i<n;i++){
            double t=(i+.84*u)/n;
            var p=from.lerp(end,t);
            var step=dir.multiply(reach*.72/n);
            double w=radius*pow(max(0,sin(t*PI)),.52);
            for(int j=0;j<6;j++){
                double phi=j*TAU/6+1.33*t-2.91*u;
                var out=side.multiply(cos(phi)).add(normal.multiply(sin(phi)));
                var edge=side.multiply(-sin(phi)).add(normal.multiply(cos(phi)));
                var m=p.add(out.multiply(w));
                var back=m.subtract(step);var tip=m.add(step);
                var l=m.subtract(edge.multiply(w*.48));var r=m.add(edge.multiply(w*.48));
                if(!glow){
                    strip(back,l,tip,r,VENOM.ink,j%2==0?VENOM.tint:VIPER.tint,a,a,.92);
                    lance(l,tip,.021,VENOM.light,a);lance(r,tip,.018,VIPER.light,a);
                }else{
                    lance(l,tip,.033,VIPER.light,.68*a);lance(r,tip,.02,VENOM.light,.55*a);
                }
            }
        }
    }
    private void serpent(Signal.Move move,Vec3d base,Vec3d hit,Vec3d f,Vec3d s,double u,double life,double tail){
        double a=1-u*u;var chest=base.add(0,1.23,0);
        double length=min(10.8,max(2.1,hit.distanceTo(chest)));
        switch(move){
            case SNAKE_SPIN,SNAKE_TWIST,SNAKE_RING,SNAKE_SWEEP,SNAKE_ARC,SNAKE_MOON->{
                boolean vertical=move==SNAKE_MOON||move==SNAKE_TWIST;
                boolean high=move==SNAKE_SPIN;
                boolean big=move==SNAKE_RING||move==SNAKE_MOON;
                var c=high?chest.add(0,1.24,0):chest.lerp(hit,.51).add(0,vertical?.52:.09,0);
                var x=f.multiply(high?2.57:length*.52+1.23);
                var y=vertical?UP.multiply(2.14).add(s.multiply(1.31)):s.multiply(2.57).add(0,move==SNAKE_ARC?1.29:.41,0);
                double angle=vertical?3.98:high?2.58:5.83;
                double dir=move==SNAKE_SWEEP||move==SNAKE_ARC?-1:1;
                double start=dir*(angle*tail-(vertical?1.12:3.74));
                double arc=dir*life*angle;
                arc(c,x,y,start,arc,big?.61:.29,a,VENOM,23);
                arc(c,x.multiply(1.04),y.multiply(1.05),start+.11,arc*.95,.135,a,VIPER,7);
                if(high)arc(c,x,y,start+PI,arc,.25,a,VENOM,26);
                embers(c,x,y,start,arc,u,big?1.06:.64,VIPER);
                if(big)sparks(hit,u,1.26,14,VENOM);
            }
            case SNAKE_SPEAR,SNAKE_THRUST,SNAKE_PULSE->{
                boolean art=move==SNAKE_SPEAR;
                boolean pulse=move==SNAKE_PULSE;
                var dir=hit.subtract(chest).normalize();
                var tip=hit.add(dir.multiply(art?1.83:.88));
                var tailPos=chest.lerp(hit,.04+tail*.94);var head=chest.lerp(tip,ease(.53+1.82*u));
                if(!pulse){
                    viperTrail(tailPos,head,s,u,art?.372:.213,a);
                    rush(tailPos,head,u,VENOM);
                    lance(tailPos,head,glow?.086:.163,glow?VIPER.light:VENOM.ink,a);
                }
                for(int j=0;j<(art?3:1);j++){
                    double radius=(art?1.53:.84)*(.21+u*1.19)*(1-j*.18);
                    var at=hit.add(f.multiply((j-1)*.47));
                    arc(at,UP.multiply(radius),s.multiply(radius),u*5.6+2.09*j,5.07,.182*a,a,j==0?VIPER:VENOM,65+j);
                }
                sparks(hit,u,art?2.39:1.08,art?25:10,VIPER);
            }
            case SNAKE_ECHO,SNAKE_DROP,SNAKE_END->{
                boolean end=move==SNAKE_END;
                int layers=move==SNAKE_ECHO?2:1;
                for(int j=0;j<layers;j++){
                    var at=hit.add(s.multiply(j*.53));
                    var from=at.add(f.multiply(-1.89)).add(0,2.36+.53*j,0);
                    var tip=at.add(f.multiply(.68)).add(0,-.92,0);
                    viperTrail(from.lerp(tip,.81*tail),tip,s,u,end?.326:.181,a);
                    lance(from,tip,.093,VIPER.light,a);
                    rush(from,tip,u,VENOM);
                }
                for(int j=0;j<3;j++){
                    double rr=(end?2.75:1.53)*(.23+u)*(1-.12*j);
                    arc(hit.add(0,-.69+.14*j,0),s.multiply(rr),f.multiply(rr),j*2.15+u*3.27,3.1,.15*a,a,VENOM,27+j);
                }
                sparks(hit,u,end?2.57:1.34,end?29:12,VIPER);
            }
            case SNAKE_AIM,SNAKE_RECOIL,SNAKE_PLANT->{
                boolean draw=move==SNAKE_RECOIL;
                var spot=draw?hit:base.add(0,.31,0);
                var radius=.48+u*1.18;
                arc(spot,f.multiply(radius),s.multiply(radius).add(0,.32,0),6*u,4.73,.15,a,VENOM,10);
                sparks(spot,u,draw?1.42:.68,9,VENOM);
            }
            default->{}
        }
    }
    void show(Signal.Cue e,Vec3d origin,Vec3d end,double u,int ticks,BladeSwing.Sweep sweep){
        double theta=toRadians(e.yaw());
        var forward=new Vec3d(-sin(theta),0,cos(theta));
        if((e.move()==RAKE||e.move()==BACKCUT||e.move()==STAB||e.move()==CROSS||e.move()==CHOP)
                && origin.squaredDistanceTo(end)>.03)forward=end.subtract(origin).multiply(1,0,1).normalize();
        var side=new Vec3d(forward.z,0,-forward.x);
        var chest=origin.add(0,1.02,0);
        var goal=end.add(0,1.09,0);
        double a=1-u*u,lead=ease(min(1,u*2.05+.29)),tail=ease((u-.23)*1.32);
        double life=lead-tail;
        boolean ram=e.kind()==Beast.RAM.ordinal();
        boolean horse=e.kind()==Beast.HORSE.ordinal(),snake=e.kind()==Beast.SERPENT.ordinal();
        var col=e.kind()==0?GOLD:ram?IVORY:horse?STEEL:snake?VENOM:e.kind()==Beast.ROOSTER.ordinal()?COAL:RED;
        if(e.kind()>0 && Beast.of(e.kind()).flock() && e.move()!=DASH && e.move()!=ENTRY && e.move()!=EXIT && e.move()!=HIT){
            if(ram)charge(e.move(),origin,end,forward,side,u,life,tail);
            else if(horse)iron(e.move(),origin,end,forward,side,u,life,tail);
            else if(snake)serpent(e.move(),origin,end,forward,side,u,life,tail);
            else dance(e.move(),origin,end,forward,side,u,life,tail);
            return;
        }
        switch(e.move()){
            case RAKE,BACKCUT,CHOP,STAB,CROSS->{
                boolean reverse=e.move()==BACKCUT;
                var tilt=reverse?-.91:e.move()==CHOP?1.36:e.move()==CROSS?-.44:.49;
                if(sweep!=null){
                    // One tick of approach, followed by the strike and its fading tail.
                    tilt=sweep.tilt();
                    if(sweep.hand()<0)side=side.negate();
                    chest=origin.add(0,1.09,0);
                    // Let the actual head of the heavy cut lead the ink. The
                    // trail fills out after the crossing instead of masking the hands.
                    boolean finish=e.move()==CHOP;
                    lead=finish?ease(.28+u*1.23):ease(.38+u*1.04);
                    tail=ease((u-.09)*1.09);
                    life=lead-tail;
                    a*=finish?.87*ease(u*5):.87;
                }
                double dir=reverse?-1:1;
                var lateral=side.multiply(cos(tilt)).add(UP.multiply(sin(tilt)));
                var impact=chest.add(forward.multiply(1.28));
                if(e.move()==STAB||e.move()==CROSS){
                    var from=chest.subtract(forward.multiply(1.6));var to=goal.add(forward.multiply(1.84));
                    rush(from,to,u,RED);
                    lance(from,to,glow?.09:.21,glow?RED.rim:RED.ink,a);
                }
                if(e.move()!=STAB){
                    arc(chest,forward.multiply(2.65),lateral.multiply(2.42),
                        (-2.07+4.12*tail)*dir,4.12*life*dir,sweep==null?.84:e.move()==CHOP?.36+.20*ease(u*2):.55,a,RED,1);
                    embers(chest,forward.multiply(2.65),lateral.multiply(2.42),
                        (-2.07+4.12*tail)*dir,4.12*life*dir,u,1,RED);
                    arc(chest.add(side.multiply(.12)),forward.multiply(2.28),lateral.multiply(2.02),
                        (-1.91+3.67*tail)*dir,3.67*life*dir,.18,.79*a,RED,9);
                    arc(chest,forward.multiply(2.81),lateral.multiply(2.54),
                        (-1.66+3.46*tail)*dir,3.46*life*dir,.085,a,RED,6);
                }
                if(sweep==null && (e.move()==CHOP||e.move()==CROSS))
                    arc(impact,forward.multiply(1.89),UP.multiply(1.29),.86-3.77*tail,-3.77*life,.58,a,RED,4);
            }
            case TWIRL->{
                double spin=u*TAU*(ticks>7?2:1);
                Vec3d center=origin.add(0,ticks>7?2.31:1.34,0);
                Vec3d across=forward.multiply(2.06).add(0,ticks>7?.33:.91,0);
                arc(center,side.multiply(1.94),across,spin,4.89,.35,a,ticks>7?WOOD:RED,3);
                arc(center,side.multiply(1.91),across,spin+3.16,2.71,.137,a,RED,8);
            }
            case RING,QUAKE,REVIVE,FINISH->{
                boolean last=e.move()==FINISH;
                var floor=e.move()==QUAKE||last?end:origin;
                shock(floor,u,last?5.05:e.move()==REVIVE?2.39:4.48,last);
                if(last){
                    arc(goal,forward.multiply(2.14),UP.multiply(2.27),.64-4*u,-3.16,.95,a,RED,23);
                    embers(goal,forward.multiply(2.14),UP.multiply(2.27),.64-4*u,-3.16,u,1.4,RED);
                    for(int i=0;i<15;i++){
                        double variance=noise(4*i+83)-.5;
                        var offset=right.multiply(1.13*variance*(1-u));
                        var base=floor.add(offset);
                        var tip=base.add(0,2.76+noise(7*i)*2.35,0).add(right.multiply(.22+variance*.44));
                        double size=(.055+.19*noise(3*i+87))*(1-u*u);
                        lance(tip,base,size*(glow?1:1.5),glow?RED.light:i%3==0?RED.tint:RED.ink,a*.92);
                    }
                    lance(goal.add(0,3.55,0),floor,glow?.25:.44,glow?RED.light:RED.ink,a);
                    lance(goal.subtract(right.multiply(3.2)),goal.add(right.multiply(3.2)),.063,RED.rim,a);
                }
            }
            case LAUNCH->{
                var centre=chest.add(0,1.92*u,0);
                arc(centre,forward.multiply(1.93),UP.multiply(1.53),-1.6+2.52*u,3.68,.42,a,RED,2);
                sparks(origin.add(0,.14,0),u,1.71,9,RED);
            }
            case DROP->{
                Vec3d p=chest.add(0,2.9,0);
                lance(p,goal,.13,RED.light,a);
                arc(goal,forward.multiply(2.27),UP.multiply(2.53),2.78-1.9*u,-3.84,.41,a,RED,9);
            }
            case DASH,ENTRY,EXIT,GUARD->{
                rush(chest,goal,u,col);
                if(e.move()==GUARD){
                    arc(goal,forward.multiply(1.27),side.multiply(1.4),-.9+1.8*u,3.9,.34,a,GOLD,4);
                    sparks(goal,u,1.38,9,GOLD);
                }
            }
            case HIT->sparks(goal,u,.97,7,col);
            case FLEET,VANISH,SHEATHE->{
                var floor=origin.add(0,.11+u*.21,0);
                var r=1.19+.36*u;
                arc(floor,forward.multiply(r),side.multiply(r).add(0,.2,0),u*4.8,4.86,.14,a,GOLD,5);
                arc(floor,forward.multiply(r*1.19),side.multiply(r).add(0,-.18,0),u*5.7-2.7,4.54,.069,a,GOLD,14);
                if(e.move()==VANISH)sparks(floor,u,1.31,11,GOLD);
            }
            case GOLD_CUT,BRONZE_CUT,FLANK,PINWHEEL,BREAK->{
                var shade=e.move()==BRONZE_CUT || e.move()==PINWHEEL || e.move()==BREAK?FIRE:GOLD;
                boolean upper=e.move()==FLANK||e.move()==GOLD_CUT;
                boolean big=e.move()==PINWHEEL||e.move()==BREAK||e.move()==FLANK;
                double dir=upper?1:-1;
                var axis=forward.multiply(1.85);
                var cross=side.multiply(upper?.61:-.51).add(0,upper?1.54:1.28,0);
                var center=chest.lerp(goal,.52).add(0,big?.41:.24,0);
                arc(center,axis,cross,dir*(-2.42+4.65*tail),dir*4.65*life,big?.52:.34,a,shade,13);
                if(big){
                    arc(center,axis.multiply(1.13),cross.multiply(-1.07).add(side.multiply(-.55)),
                        dir*(2.61-4.11*tail),dir*-4.11*life,.29,a,shade==FIRE?GOLD:FIRE,5);
                    sparks(goal,u,1.6,10,shade);
                    embers(center,axis,cross,dir*(-2.42+4.65*tail),dir*4.65*life,u,.65,shade);
                }
                if(e.move()==FLANK)rush(chest.subtract(axis.multiply(1.34)),goal.add(axis),u,GOLD);
            }
            case MARK->mark(end,u,false);
            case BURST->mark(end,u,true);
            default->{}
        }
    }
}
