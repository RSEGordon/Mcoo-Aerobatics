package lab;

import dev.hiore.adapter262.HiOreHost;
import dev.hiore.adapter262.HiOreScreenRegistry;
import dev.hiore.components.*;
import net.minecraft.client.Minecraft;

final class GarageCheck {
    static final String jeep="jurassic_park_jeep:jurassic_park_jeep";
    static String id;
    static double saved;
    static Object field(Object obj,String key) throws Exception {
        var f=obj.getClass().getDeclaredField(key);
        f.setAccessible(true);
        return f.get(obj);
    }
    static void click(OreWidget button,float fraction) {
        var b=button.bounds();
        float x=b.x()+b.width()*fraction,y=b.y()+b.height()*.5f;
        if(!button.pointerDown(x,y)) throw new AssertionError("disabled "+button+" "+b);
        button.pointerUp(x,y);
    }
    static boolean run(Minecraft mc,int t,boolean plain) throws Exception {
        if (!plain && t==0) dev.mcoo.aerobatics.AerobaticsClient.settings().groundEnabled=false;
        if(t==0) mc.player.connection.sendCommand("flymetothemcoo give @s "+jeep);
        if(t==22) HiOreScreenRegistry.open("flymetothemcoo:garage");
        var screen=mc.gui.screen();
        if(t==48) screen.getClass().getMethod("showDefinition",String.class,String.class).invoke(screen,jeep,"");
        if(t==56 || t==104 || t==149) {
            var car=screen.getClass().getMethod("selectedInstance").invoke(screen);
            var uuid=(String)car.getClass().getMethod("instanceId").invoke(car);
            if(id!=null && !id.equals(uuid)) throw new AssertionError("selection lost");
            id=uuid;
            if(mc.player.isPassenger()) throw new AssertionError("expected stored car");
            var button=(OreButton)field(field(screen,"warehouseTab"),"tuningButton");
            if((button==null)!=plain) throw new AssertionError("wrong garage integration");
            System.out.println("[LAB] stored garage "+uuid+" plain="+plain);
            if(t==56) Probe.shot(mc);
            if(t==149) return true;
        }
        if(plain) return t>=61;
        if(t==56 || t==100) {
            var tab=field(screen,"warehouseTab");
            var button=(OreButton)field(tab,"tuningButton");
            var host=(HiOreHost)field(screen,"host");
            var b=button.bounds();
            float x=b.x()+b.width()/2,y=b.y()+b.height()/2;
            if(button.isEnabled() || button.pointerDown(x,y)) throw new AssertionError("disabled tuning accepted input");
            host.scene().tree().dispatch(new dev.hiore.components.platform.InputEvent(
                    dev.hiore.components.platform.IInputEvent.Kind.POINTER_MOVE,x,y,0,0,0));
            if(!(boolean)field(tab,"tuningHovered")) throw new AssertionError("no tuning hover");
            System.out.println("[LAB] disabled and hovered "+dev.flymetothemcoo.api.GarageTuning.disabledReasonKey());
        }
        if(t==57) Probe.shot(mc);
        if(t==58 || t==104) dev.mcoo.aerobatics.AerobaticsClient.settings().groundEnabled=true;
        if(t==94) dev.mcoo.aerobatics.AerobaticsClient.settings().groundEnabled=false;
        if(t==60 || t==108) {
            var button=(OreButton)field(field(screen,"warehouseTab"),"tuningButton");
            var b=button.bounds();
            if(((HiOreHost)field(screen,"host")).scene().root().hitTest(b.x()+20,b.y()+10)!=button)
                throw new AssertionError("enabled tuning obscured");
            click(button,.5f);
        }
        if(t==68 || t==116) {
            var host=(HiOreHost)field(screen,"host");
            var sliders=host.scene().root().children().stream().filter(OreSlider.class::isInstance).map(OreSlider.class::cast).toList();
            if(sliders.size()!=8) throw new AssertionError("sliders "+sliders.size());
            click(sliders.get(0),.85f);
            click(sliders.get(4),t==68?.75f:.1f);
            if(t==68) saved=((dev.mcoo.aerobatics.config.Settings)field(screen,"settings")).groundDrift;
        }
        if(t==72) Probe.shot(mc);
        if(t==77) {
            var host=(HiOreHost)field(screen,"host");
            click((OreWidget)host.scene().root().children().stream().filter(OreButton.class::isInstance).toList().getLast(),.5f);
        }
        if(t==120) screen.onClose();
        if(t==102 || t==146) {
            var draft=dev.mcoo.aerobatics.config.Settings.load(java.nio.file.Path.of("config/mcoo_like_jagger.json")).draft(id);
            if(saved==0 || draft.groundDrift!=saved || draft.frontBias<=0) throw new AssertionError("saved draft "+draft.groundDrift);
            System.out.println("[LAB] saved after "+t+" drift="+saved+" bias="+draft.frontBias);
        }
        return false;
    }
}
