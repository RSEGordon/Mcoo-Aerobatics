package dev.mcoo.aerobatics.control;

import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.FlightSimContext;
import dev.flymetothemcoo.api.RotorStatus;
import dev.mcoo.aerobatics.config.Settings;

/** Absolute collective and body-rate commands for the negotiated helicopter channel. */
public final class HeliPilot {
    private float collective, yaw, pitch, roll;
    private boolean initialized, hover, recovering, lastHover;
    private boolean captureAltitude, capturePosition;
    private double x, y, z;
    private double pendingX, pendingY, intentX, intentY;
    private float torqueTrim;
    private int cyclicIdle;

    public void clearMouse() {
        pendingX = pendingY = intentX = intentY = 0;
    }

    public void reset() {
        clearMouse();
        initialized = hover = recovering = lastHover = false;
        collective = yaw = pitch = roll = torqueTrim = 0;
        cyclicIdle = 0;
    }

    public float collective() { return collective; }
    public boolean hovering() { return hover; }
    private static float axis(double x) { return (float)Math.clamp(x,-1,1); }
    private static float approach(float current, float goal, double response) {
        if (current*goal < 0) goal = 0;
        return Math.abs(current-goal)<.006 ? goal : current+(goal-current)*(float)response;
    }
    private static float ease(float current, float goal, double response) {
        return Math.abs(current-goal)<.006 ? goal : current+(goal-current)*(float)response;
    }

    public FlightController.Frame sample(FlightSimContext c, FlightControlCapabilities caps, RotorStatus rotor,
            Settings s, float lever, float pedals, float forward, float right, double dx, double dy,
            boolean hold, boolean level, boolean fine) {
        if (!initialized) {
            collective = c.onGround() ? 0 : rotor == null ? .75f : rotor.collective();
            initialized = true;
        }
        intentX = intentX*.8 + dx;
        intentY = intentY*.8 + dy;
        boolean cyclic = Math.hypot(forward,right)>.08 || Math.hypot(intentX,intentY)>=4;
        boolean activeCyclic = Math.hypot(forward,right)>.04 || Math.hypot(dx,dy)>.5;
        cyclicIdle = activeCyclic || c.onGround() ? 0 : Math.min(20,cyclicIdle+1);
        boolean upright = Math.cos(Math.toRadians(c.pitch()))*Math.cos(Math.toRadians(c.roll()))>.7;
        boolean wasHover = hover;
        if (hold && !lastHover) {
            clearMouse();
            hover = !hover && !c.onGround() && upright;
            x=c.x(); y=c.y(); z=c.z();
            captureAltitude = capturePosition = true;
            recovering=false;
        }
        lastHover=hold;
        if (level) { recovering=true; clearMouse(); }
        if (c.onGround() || cyclic) recovering=false;
        if (recovering || !upright || c.onGround()
                || rotor!=null && !rotor.governorActive()) hover=false;
        if (wasHover && !hover && !c.onGround() && (rotor==null || rotor.governorActive())) {
            collective = rotor==null ? .75f : rotor.hoverCollective();
        }
        float gain = fine ? .35f : 1;
        if (!hover) collective = Math.clamp(collective + (float)s.heliStep*lever*gain,0f,1f);
        // Counter most of the short torque transient, leaving some pedal feedback.
        float torque = rotor!=null && rotor.governorActive() ? rotor.torque() : 0;
        torqueTrim += (torque-torqueTrim)*.12f;
        float trim = c.onGround() ? 0 : (torque-torqueTrim)*.16f;
        double heading = Math.toRadians(c.yaw()), sin=Math.sin(heading), cos=Math.cos(heading);
        double speed = 20*(-sin*c.velocityX()+cos*c.velocityZ());
        float coordination = 0;
        if (!hover && upright && !recovering && speed>4) {
            coordination = (float)(Math.sin(Math.toRadians(c.roll()))*Math.min(1,(speed-4)/8)
                    * .42 * (1-Math.abs(pedals)));
        }
        float demand = axis(pedals*gain + trim + coordination);
        yaw = approach(yaw,demand,Math.abs(demand)<.03 ? .65 : s.heliResponse);
        if (hover || recovering || c.onGround()) {
            pendingX = pendingY = 0;
        } else {
            // Limit queued motion to two frames and discard it immediately when reversing.
            pendingX = Math.clamp((pendingX*dx<0?0:pendingX)+dx*s.heliRoll/Math.max(.1,caps.rollRate()),-2,2);
            pendingY = Math.clamp((pendingY*dy<0?0:pendingY)+dy*s.heliPitch/Math.max(.1,caps.pitchRate()),-2,2);
        }
        float mx=axis(pendingX*.72), my=axis(pendingY*.72);
        pendingX-=mx;
        pendingY-=my;
        float p = axis(forward-my)*gain;
        float r = axis(right+mx)*gain;
        if (!hover && !recovering && !c.onGround() && cyclicIdle>=6
                && Math.abs(c.pitch())<50 && Math.abs(c.roll())<50) {
            // Gentle SAS: roll eases back to level hands-off; deliberate cruise pitch (>8 deg) holds.
            if (Math.abs(c.roll())>.5) r = axis(-c.roll()*.032/Math.max(.1,caps.rollRate()));
            if (Math.abs(c.pitch())>.4 && Math.abs(c.pitch())<8) p = axis(-c.pitch()*.03/Math.max(.1,caps.pitchRate()));
        }
        if (hover) {
            // In hover the cyclic and collective command local travel, not accumulated bank or pitch.
            float up = Math.abs(lever)>.025 ? lever*gain : 0;
            float moveForward = axis(forward-(Math.abs(intentY)>2 ? intentY*s.heliPitch/6 : 0))*gain;
            float moveRight = axis(right+(Math.abs(intentX)>2 ? intentX*s.heliRoll/6 : 0))*gain;
            boolean moving = Math.hypot(moveForward,moveRight)>.04;
            // Capture where braking actually ends, not the position several meters behind us.
            if (up!=0 || captureAltitude) {
                y=c.y();
                captureAltitude=up!=0 || Math.abs(c.velocityY())>.009;
            }
            if (moving || capturePosition) {
                x=c.x(); z=c.z();
                capturePosition=moving || Math.hypot(c.velocityX(),c.velocityZ())>.02;
            }
            double ax = .9*(x-c.x())-38*c.velocityX(), az = .9*(z-c.z())-38*c.velocityZ();
            double targetPitch=Math.clamp(-sin*ax+cos*az+(moving?16*moveForward:0),-22,22);
            double targetRoll=Math.clamp(-cos*ax-sin*az+(moving?16*moveRight:0),-22,22);
            p=FlightController.attitude(targetPitch-c.pitch(),caps.pitchRate());
            r=FlightController.attitude(targetRoll-c.roll(),caps.rollRate());
            double base=rotor==null ? .75 : rotor.hoverCollective();
            double vertical=Math.cos(Math.toRadians(c.pitch()))*Math.cos(Math.toRadians(c.roll()));
            collective=(float)Math.clamp(base/vertical+.055*(y-c.y())-2.0*c.velocityY()+up*(up>0?.24:.32),0,1);
        } else if (recovering) {
            var f=FlightController.levelBody(c,caps,collective,yaw,0);
            p=f.pitch(); r=f.roll();
            if (Math.abs(c.pitch())<.6 && Math.abs(c.roll())<.6) recovering=false;
        }
        double cyclicResp = !hover && !recovering && Math.abs(p)<.02 && Math.abs(r)<.02 ? Math.max(.68,s.heliResponse) : Math.max(.55,s.heliResponse);
        pitch=c.onGround()?0:ease(pitch,p,cyclicResp);
        roll=c.onGround()?0:ease(roll,r,cyclicResp);
        return new FlightController.Frame(collective,yaw,pitch,roll,hover?"HOVER":recovering?"LEVEL":"MANUAL");
    }
}
