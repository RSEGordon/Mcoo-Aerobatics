package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.ui.AerobaticsScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

public final class ShipCheck {
    public static void reversal(int tick, String source) throws Exception {
        if (tick<1 || tick>9) return;
        var provider = AerobaticsClient.class.getDeclaredField("provider");
        provider.setAccessible(true);
        var client=provider.get(null);
        var cursor=client.getClass().getDeclaredField("cursor");
        cursor.setAccessible(true);
        float roll=((dev.mcoo.aerobatics.control.ShipPilot.Output)cursor.get(client)).roll();
        System.out.println("[ROLL] "+source+" "+tick+" "+roll);
        if (tick<=3 && roll<=0 || tick==4 && roll!=0 || tick>4 && roll>=0) throw new AssertionError("roll reversal "+roll);
    }
    private static double ground, x, z, peakBank;
    private static boolean touched;
    private static double serverX,serverZ;
    private static boolean serverGround;

    public static void frame(Minecraft mc,int t,String mode,String input) throws Exception {
        var p = FlyMeApi.currentVehicleAttitude().orElseThrow();
        double speed = Math.sqrt(p.velocityX()*p.velocityX()+p.velocityY()*p.velocityY()+p.velocityZ()*p.velocityZ())*20;
        var dir = mc.gameRenderer.mainCamera().forwardVector();
        String row = String.format(Locale.ROOT,"%d,%s,%s,%.3f,%.3f,%.3f,%.3f,%.3f,%s,%s,%.3f,%.3f,%.3f%n",
                t,mode,input,speed,p.y(),p.yaw(),p.pitch(),p.roll(),p.onGround(),
                FlyMeApi.currentVehicleStatus().map(s -> s.afterburner()).orElse(false),dir.x(),dir.y(),dir.z());
        if (t%20==0) System.out.print("[SHIP] " + row);
        var folder = Path.of("frames");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("inputs.csv"),row,java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
        if (!Boolean.getBoolean("lab.record") || t%2!=0) return;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            java.util.concurrent.CompletableFuture.runAsync(() -> {
            try (image) { image.writeToFile(folder.resolve(t+".png")); }
            catch (Exception e) { throw new IllegalStateException(e); }
            });
        });
    }

    static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
        System.out.println("[LAB] "+message);
    }

    static boolean step(Minecraft mc,int t) throws Exception {
        if (t==0) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:droplet");
        }
        if (t==32) AerobaticsScreen.open();
        if (t==46) Probe.shot(mc);
        if (t==53) mc.gui.setScreen(null);
        if (t<70) return false;
        var p=FlyMeApi.currentVehicleAttitude().orElseThrow();
        var keys=AerobaticsClient.shipBindings();
        if (t==70) ground=p.y();
        keys[0].setDown(t>=80 && t<92 || t>=106 && t<123 || t>=350 && t<455);
        keys[3].setDown(t>=111 && t<126);
        keys[2].setDown(t>=126 && t<142);
        reversal(t-126,"D-A");
        if (t==102 || t==144 || t==291 || t==515) {
            float hud=FlyMeApi.currentVehicleStatus().orElseThrow().throttle();
            check(Math.abs(hud-(t==102?.528f:t==144?1f:0f))<.02,"HUD tick="+t+" throttle="+hud);
        }
        keys[4].setDown(t>=98 && t<134);
        keys[6].setDown(t>=148 && t<189);
        keys[1].setDown(t>=267 && t<284 || t>=314 && t<338);
        keys[5].setDown(t>=398 && t<520);
        int dx=t>=205 && t<218 ? 14 : t>=302 && t<310 ? -6 : 0;
        if(t==293) AerobaticsClient.settings().shipTether=false;
        if(dx!=0) Probe.mouse(dx,0);
        String input="";
        String[] names={"W","S","A","D","Space","Ctrl","Shift","Z","C"};
        for(int i=0;i<keys.length;i++) if(keys[i].isDown()) input+=names[i]+" ";
        if(dx!=0) input+="mouse="+dx;
        if(t<550) frame(mc,t,AerobaticsClient.settings().shipTether?"tether":"direct",input.trim());
        if(t==97) check(!p.onGround() && p.y()>ground+.3,"W launch");
        if(t==145) check(p.velocityZ()*20>40,"cruise after release");
        if(t==182) check(FlyMeApi.currentVehicleStatus().orElseThrow().afterburner() && p.velocityZ()*20>51,"hold boost");
        if(t==204) check(!FlyMeApi.currentVehicleStatus().orElseThrow().afterburner() && p.velocityZ()*20<46,"boost released");
        if(t>=205 && t<260) peakBank=Math.max(peakBank,Math.abs(p.roll()));
        if(t==291) {
            check(peakBank>6 && Math.abs(p.roll())<2,"bank and recovery peak="+peakBank+" end="+p.roll());
            check(Math.hypot(p.velocityX(),p.velocityZ())<.08,"brake to hover");
            x=p.yaw();
        }
        if(t==313) check(Math.abs(p.yaw()-x)>1,"direct mouse steering");
        if (t>=398 && t<=545) {
            var server = mc.getSingleplayerServer();
            var uuid = mc.player.getUUID();
            server.submit(() -> {
                var v = server.getPlayerList().getPlayer(uuid).getVehicle();
                if (!serverGround && Math.abs(v.getY()-ground)<.01) {
                    serverGround=true; serverX=v.getX(); serverZ=v.getZ();
                }
                if (serverGround && Math.hypot(v.getX()-serverX,v.getZ()-serverZ)>.001) throw new AssertionError("server slide");
            }).join();
        }
        if(t>=400 && p.onGround() && Math.abs(p.y()-ground)<.001 && !touched) { touched=true; x=p.x(); z=p.z(); System.out.println("[LAB] touchdown tick="+t); }
        if(t==545) check(serverGround,"server touchdown stable");
        if(t==545) check(touched && p.onGround() && Math.hypot(p.x()-x,p.z()-z)<.15,"landing drift="+Math.hypot(p.x()-x,p.z()-z));
        return t>559;
    }

    static boolean reticle(Minecraft mc,int t) {
        if (t==0) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:droplet");
        }
        if (t<35) return false;
        var keys=AerobaticsClient.shipBindings();
        keys[4].setDown(t>=40 && t<55);
        if (t==75) {
            var w = mc.getWindow();
            System.out.println("[LAB] reticle idle gui="+w.getGuiScaledWidth()+"x"+w.getGuiScaledHeight()+" fb="+w.getWidth()+"x"+w.getHeight()+" scale="+w.getGuiScale());
            Probe.shot(mc);
        }
        if (t>=80 && t<84) AerobaticsClient.capture(40, -20);
        if (t==84) Probe.shot(mc);
        return t>92;
    }
}
