package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import dev.mcoo.aerobatics.AerobaticsClient;
import net.minecraft.client.Minecraft;

final class HeliCheck {
    private static double ground, hold;
    static boolean step(Minecraft mc,int t) {
        if(t==0) {
            AerobaticsClient.settings().heliEnabled=true;
            AerobaticsClient.settings().heliPitch=.29;
            AerobaticsClient.settings().heliRoll=.27;
            mc.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:helicopter");
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        }
        if(t<40) return false;
        var p=FlyMeApi.currentVehicleAttitude().orElseThrow();
        var r=FlyMeApi.currentRotorStatus().orElseThrow();
        if(t==40) ground=p.y();
        var keys=AerobaticsClient.heliBindings();
        keys[0].setDown(t>=45 && t<85);
        keys[4].setDown(t==130 || t==131);
        keys[3].setDown(t>=165 && t<178);
        if(t%10==0) System.out.println("[LAB] heli "+t+" y="+p.y()+" col="+r.collective()+" rpm="+r.rotorRpm()+" yaw="+p.yaw());
        if(t==120) {
            if(p.onGround() || p.y()<ground+2 || r.collective()<.98f) throw new AssertionError("no launch/hold");
            Probe.shot(mc);
        }
        if(t==170) hold=p.y();
        if(t==180) AerobaticsClient.capture(1,-1);
        if(t==215) {
            if(Math.abs(p.y()-hold)>.55 || p.onGround()) throw new AssertionError("unstable hover");
            Probe.shot(mc);
        }
        if(t==225) dev.mcoo.aerobatics.ui.AerobaticsScreen.open();
        if(t==238) Probe.shot(mc);
        if(t==245) mc.gui.setScreen(null);
        if(t>=255 && t<261) AerobaticsClient.capture(18,-12);
        if(t==270) {
            System.out.println("[LAB] mouse pitch="+p.pitch()+" roll="+p.roll());
            if(p.pitch()<2 || p.roll()<2) throw new AssertionError("mouse cyclic direction");
        }
        keys[6].setDown(t>=270 && t<276);
        if(t==325 && (Math.abs(p.pitch())>1 || Math.abs(p.roll())>1)) throw new AssertionError("leveling");
        if(t>=325) keys[1].setDown(t<337);
        if(t==352) {
            if(r.collective()>.45 || p.y()>=hold) throw new AssertionError("descent");
            Probe.shot(mc);
        }
        if(t>=355) keys[4].setDown(t<358);
        if(t==415 && (p.onGround() || Math.abs(r.collective()-.75)>.035)) throw new AssertionError("hover recovery");
        return t>=415;
    }
}
