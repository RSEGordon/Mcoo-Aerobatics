package dev.flymetothemcoo.adapter262.definition;

import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.*;
import dev.flymetothemcoo.core.physics.*;
import java.io.*;
import java.util.*;
import java.util.zip.ZipFile;

public class DriveReplay {
    static GroundPhysicsConfig parse(String text) {
        return GroundSectionReader.read(JsonParser.parseString(text).getAsJsonObject(),VehicleType.GROUND,new DefinitionJsonSupport.UnknownKeys());
    }
    static GroundPhysicsConfig pack(String path) throws Exception {
        try(var z=new ZipFile(path)) {
            var m=JsonParser.parseReader(new InputStreamReader(z.getInputStream(z.getEntry("manifest.json")))).getAsJsonObject();
            return parse(new String(z.getInputStream(z.getEntry(m.get("entry").getAsString())).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
        }
    }
    static GroundTerrainSample flat=GroundTerrainSample.fourWheel(.6f,64,64,64,64,false);
    static GroundTerrainSample split=new GroundTerrainSample(.6f,true,64,64,64,64,false,.6f,.6f,.2f,1,.2f,1);
    static void step(GroundPhysicsSolver car,int tick,float gas,float steer,boolean hand,boolean brake,boolean sport,GroundTerrainSample terrain) {
        car.step(new VehiclePhysicsInput(new VehicleInput(tick,gas,steer,0,brake,hand),true,false,false,64,false,0,terrain,true,sport,0));
    }
    static List<VehiclePhysicsState> run(String name, GroundPhysicsConfig c,boolean sport) {
        var car=new GroundPhysicsSolver(c,0,64,0,0);
        if(name.startsWith("tuned")) car.setTuning(-.35f,.85f,.65f,.35f,.55f);
        var states=new ArrayList<VehiclePhysicsState>();
        double peak=0,corner=0;
        for(int i=0;i<420;i++) {
            int phase=i<120?1:i<143?2:i<165?3:i<260?4:i<315?5:6;
            boolean brake=phase==4||phase==6;
            float steer=phase==2?-1:phase==3?.36f:phase==5?1:0;
            step(car,i,brake?0:1,steer,i>=120&&i<126,brake,sport,flat);
            states.add(car.state());
            var s=car.groundState();
            if(i==119)corner=s.speedMps()*3.6;
            if(phase==2 || phase==3) peak=Math.max(peak,Math.abs(s.driftAngleDeg()));
            if(sport)System.out.printf(Locale.ROOT,"%s,%d,%d,%.4f,%.4f,%.3f,%.3f,%.3f%n",name,i+1,phase,car.x(),car.z(),s.speedMps()*3.6,s.driftAngleDeg(),car.yaw());
            if(!Double.isFinite(car.x()+car.z()+car.yaw())) throw new AssertionError(name);
        }
        if(sport) {
            var diff=new GroundPhysicsSolver(c,0,64,0,0);
            for(int i=0;i<40;i++) step(diff,i,1,0,false,false,true,split);
            var burn=new GroundPhysicsSolver(c,0,64,0,0);
            for(int i=0;i<20;i++) step(burn,i,1,0,true,false,true,flat);
            String mask="";
            for(int i=0;i<4;i++) {
                var w=burn.wheelDynamics().patch(i);
                mask+=w.power()>0?"1":"0";
                if(w.driven()!=(w.power()>0)) throw new AssertionError(name+" power "+i+" "+w.power()+" drive="+w.driven()+" rim="+w.rimSpeed()+" launch="+burn.groundState().launchCharge()+" load="+w.load());
            }
            System.err.printf(Locale.ROOT,"%s entry=%.1f peak=%.2f split2=%.2f burnout=%s stop=%.2f%n",name,corner,peak,diff.groundState().speedMps()*3.6,mask,car.groundState().speedMps());
        }
        return states;
    }
    public static void main(String[] args) throws Exception {
        System.out.println("case,tick,phase,x,z,kmh,slip,yaw");
        if(args.length==0) {
            var nativeRun=run("stock",parse("{ground:{}}"),false);
            for(String type:List.of("FWD","RWD","AWD")) for(double lock:new double[]{0,.8}) {
                var c=parse("{ground:{drivetrain:'"+type+"',lsd_accel:"+lock+",lsd_coast:0.2}}");
                if(!nativeRun.equals(run(type,c,false)))throw new AssertionError("native mismatch");
                run(type+lock,c,true);
            }
        } else for(int i=0;i<args.length;i+=2) {
            var a=pack(args[i]); var b=pack(args[i+1]);
            if(!run("native",a,false).equals(run("native",b,false))) throw new AssertionError("native mismatch "+args[i]);
            run("old"+i,a,true);run("new"+i,b,true);
            if(i==2) {run("tunedOld",a,true);run("tunedNew",b,true);}
        }
    }
}
