import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.physics.*;

class SteeringReplay {
    public static void main(String[] args) {
        var config = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        for (float steering : new float[]{.10f,.25f,.40f,.55f,.80f,1f}) {
            var car = new GroundPhysicsSolver(config,0,64,0,0);
            double peak = 0, overshoot = 0;
            for (int i=0; i<130; i++) {
                float steer = i<70 || i>=97 ? 0 : i<90 ? -steering : steering;
                car.step(new VehiclePhysicsInput(new VehicleInput(i,1,steer,0,false),true,false,false,64,false,0,null,false,true));
                double slip = car.groundState().driftAngleDeg();
                if (i<90) peak = Math.max(peak,Math.abs(slip));
                else overshoot = Math.max(overshoot,-slip);
                if (i==89) System.out.printf("input=%.2f turn=%.2f slip=%.2f", steering, car.yaw(), peak);
            }
            System.out.printf(" opposite=%.2f%n",overshoot);
        }
    }
}
