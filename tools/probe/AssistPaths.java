import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.physics.*;
import dev.mcoo.aerobatics.config.Settings;
import dev.mcoo.aerobatics.control.*;
import java.util.Locale;

/** Identical driver commands, one option at a time. Zero network latency, wheel feedback 10 Hz. */
class AssistPaths {
    public static void main(String[] args) {
        System.out.println("mode,tick,phase,rt,lt,stick,hand,up,down,gas,brake,steer,gear,active,x,z,kmh,slip,yaw,locked,spin,chain,total");
        for (String mode : new String[]{"Base","ABS","TCS","ESC","Counter","MT","Daily"}) run(mode);
    }
    static void run(String mode) {
        var cfg=new Settings();
        boolean all=mode.equals("Daily");
        cfg.roadAbs=all || mode.equals("ABS");
        cfg.roadTcs=all || mode.equals("TCS");
        cfg.roadEsc=all || mode.equals("ESC");
        cfg.counterAssist=all || mode.equals("Counter");
        cfg.manualGears=mode.equals("MT");
        var car=new GroundPhysicsSolver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),0,64,0,0);
        var road=GroundTerrainSample.fourWheel(.6f,64,64,64,64,false);
        var assist=new RoadControl();
        var score=new DriftScore();
        float spin=-1,skid=-1;
        double yaw=0;
        for(int t=0;t<420;t++) {
            if(t%2==0 && car.wheelDynamics().valid()) {
                spin=skid=0;
                for(int j=0;j<4;j++) {
                    var w=car.wheelDynamics().patch(j);
                    if(w.grounded() && j>=2) spin=Math.max(spin,w.ratio());
                    if(w.grounded()) skid=Math.max(skid,-w.ratio());
                }
            }
            int phase=t<110?1:t<135?2:t<155?3:t<260?4:t<315?5:6;
            float rt=phase==4||phase==6 ? 0:1;
            float lt=rt==0 ? 1:0;
            float stick=switch(phase){case 2->-1;case 3->t<145?0:.36f;case 4->t<168?.32f:0;case 5->1;default->0;};
            boolean hand=t>=110 && t<116;
            boolean up=t==29||t==51||t==72||t==92||t==106||t==289||t==309;
            boolean down=t>=221 && t<=253 && (t-221)%8==0;
            var s=car.groundState();
            float slip=s.forwardSpeedMps()>2?s.driftAngleDeg():0;
            assist.step(cfg,"STREET",28,s.forwardSpeedMps(),slip,s.onGround(),rt,lt,
                    RoadControl.stick(stick,0,slip,s.forwardSpeedMps()),hand,up,down,spin,skid);
            float old=car.yaw();
            // Dedicated foot pedal for a fixed brake window without selecting reverse when stopped.
            var input=new VehicleInput(t,assist.gas,assist.steering,0,false,hand);
            car.step(new VehiclePhysicsInput(input,true,false,false,64,false,0,road,true,true,assist.pressure));
            yaw+=Math.IEEEremainder(car.yaw()-old,360);
            s=car.groundState();
            score.tick(s.drifting() && s.forwardSpeedMps()>0,s.onGround(),s.speedMps()*3.6f,s.driftAngleDeg());
            int locks=0;
            for(int i=0;i<4;i++) if(car.wheelDynamics().patch(i).locked()) locks++;
            int active=(assist.abs?1:0)|(assist.tcs?2:0)|(assist.esc?4:0)|(assist.counter?8:0);
            System.out.printf(Locale.ROOT,"%s,%d,%d,%.2f,%.2f,%.2f,%b,%b,%b,%.3f,%.3f,%.3f,%d,%d,%.4f,%.4f,%.3f,%.3f,%.3f,%d,%.4f,%d,%d%n",
                    mode,t+1,phase,rt,lt,stick,hand,up,down,assist.gas,assist.pressure,assist.steering,assist.gear(),active,
                    car.x(),car.z(),s.speedMps()*3.6f,s.driftAngleDeg(),yaw,locks,car.wheelDynamics().patch(2).ratio(),score.chain(),score.total());
        }
    }
}
