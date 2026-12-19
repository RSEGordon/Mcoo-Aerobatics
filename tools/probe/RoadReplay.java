import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.physics.*;
import dev.mcoo.aerobatics.control.RoadControl;
import dev.mcoo.aerobatics.config.Settings;

/** Closed-loop assist comparison with wheel samples at 10 Hz and controls at 20 Hz. */
class RoadReplay {
    static double run(String test,boolean enabled) {
        var cfg=new Settings();
        cfg.counterAssist=false;
        cfg.roadAbs=enabled && test.equals("ABS");
        cfg.roadTcs=enabled && test.equals("TCS");
        cfg.roadEsc=enabled && test.equals("ESC");
        var settings=GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        var car=new GroundPhysicsSolver(settings,0,64,0,0);
        var road=GroundTerrainSample.fourWheel(.6f,64,64,64,64,false);
        var assist=new RoadControl();
        double score=0;
        float spin=-1, skid=-1;
        for(int i=0;i<180;i++) {
            if(i%2==0 && car.wheelDynamics().valid()) {
                spin=skid=0;
                for(int j=0;j<4;j++) {
                    var w=car.wheelDynamics().patch(j);
                    if(w.grounded() && j>=2) spin=Math.max(spin,w.ratio());
                    if(w.grounded()) skid=Math.max(skid,-w.ratio());
                }
            }
            var state=car.groundState();
            boolean braking=test.equals("ABS") && i>=130;
            boolean turn=test.equals("ESC") && i>=130;
            boolean hand=turn && i<136;
            assist.step(cfg,"STREET",28,state.forwardSpeedMps(),state.driftAngleDeg(),true,
                    braking?0:1,braking?1:0,turn && i<146?-1:0,hand,false,false,spin,skid);
            var input=new VehicleInput(i,braking?-assist.pressure:assist.gas,assist.steering,0,false,hand);
            car.step(new VehiclePhysicsInput(input,true,false,false,64,false,0,road,true,true,0));
            if(braking && car.wheelDynamics().patch(0).locked()) score+=.05;
            if(test.equals("TCS") && i<65) score+=car.wheelDynamics().patch(2).power()*.05;
            if(turn) score=Math.max(score,Math.abs(car.groundState().driftAngleDeg()));
        }
        return score;
    }
    public static void main(String[] args) {
        for(String test:new String[]{"ABS","TCS","ESC"}) {
            double off=run(test,false),on=run(test,true);
            System.out.printf("%s off %.2f on %.2f%n",test,off,on);
            if (!(off>on)) throw new AssertionError(test);
        }
    }
}
