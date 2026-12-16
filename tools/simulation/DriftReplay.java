import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.physics.*;

/** Replays the same partial-lock corner on any compatible FlyMe core jar. */
class DriftReplay {
    public static void main(String[] args) {
        for (var profile : GroundProfile.values()) for (boolean hand : new boolean[]{false,true}) {
            var car = new GroundPhysicsSolver(GroundPhysicsConfig.defaultsFor(profile),0,64,0,0);
            System.out.print(profile + (hand ? " hand" : " power"));
            for (int t=-45;t<65;t++) {
                float steer = t<0 || t>=47 ? 0 : t>=40 ? .55f : -.65f;
                float drive = t<0 ? 1 : t>=47 ? 0 : .8f;
                var input = new VehicleInput(t+45,drive,steer,0,false,hand && t>=0 && t<5);
                car.step(new VehiclePhysicsInput(input,true,false,false,64,false,0,null,false,true));
                if (t==4 || t==14 || t==39 || t==46 || t==64)
                    System.out.printf(" %d:%.1f/%.1f",t+1,car.groundState().driftAngleDeg(),car.speedMetersPerSecond());
            }
            System.out.println();
        }
    }
}
