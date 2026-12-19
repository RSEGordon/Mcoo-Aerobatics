import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.physics.*;
import java.util.Locale;

class HandbrakeReplay {
    public static void main(String[] args) {
        System.out.println("grip,angle,tick,kmh,distance,x,z,launch");
        for(int angle:new int[]{0,65,89}) for(float grip:new float[]{1,.75f,.24f}) {
            var car=new GroundPhysicsSolver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),0,64,0,0);
            double a=Math.toRadians(angle);
            car.restore(new VehiclePhysicsState(0,64,0,Math.sin(a),0,Math.cos(a),0,0,0,1,1,0,100,100,100,100,true,true,false,0,0,0));
            var surface=new GroundTerrainSample(.6f,true,64,64,64,64,false,grip,grip);
            double distance=0;
            for(int t=1;t<=800;t++) {
                double x=car.x(), z=car.z();
                car.step(new VehiclePhysicsInput(new VehicleInput(t,angle==89?1:0,0,0,false,true),true,false,false,64,false,0,surface,true,true,0));
                distance+=Math.hypot(car.x()-x,car.z()-z);
                var s=car.groundState();
                System.out.printf(Locale.ROOT,"%.2f,%d,%d,%.4f,%.4f,%.4f,%.4f,%.4f%n",grip,angle,t,s.speedMps()*3.6,distance,car.x(),car.z(),s.launchCharge());
                if(s.speedMps()<.001) break;
            }
        }
    }
}
