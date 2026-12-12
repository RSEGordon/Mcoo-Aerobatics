package dev.mcoo.aerobatics.input;

import dev.mcoo.aerobatics.control.FlightController.Input;

public final class PadInputTest {
    public static void main(String[] args) {
        Input idle = new Input(0,0,0,0,false);
        assert PadInput.read(idle, 3, .15) == idle;
        var analog = new PadInput(.45f,0,0,.25f,.75f,.25f,0,.5f);
        Input f = analog.merge(idle,3,.15);
        assert f.mouseDx() == 10 && f.pitch() == .45f && f.throttle() == .5f && f.roll() == .25f;
        var curve = new PadInput(.5f, 0, .5f, 0, .75f, .25f, 0, .5f, 0, .5f);
        f = curve.merge(idle,3,.15,1);
        assert f.mouseDx() == 2.5 && f.pitch() == .125f && f.roll() == -.125f
                && f.lateral() == .125f && f.throttle() == .5f;
        f = curve.merge(idle,3,.15,-1);
        assert f.mouseDx() == 15 && f.pitch() == .75f && f.roll() == -.75f && f.lateral() == .75f;
        assert curve.merge(idle,3,.15,Double.NaN).pitch() == .5f;
        assert curve.merge(new Input(0, -1, 1, 0, false),3,.15,1).pitch() == -1;
        var opposed = new PadInput(.01f,Float.NaN,0,0,1,1,.5f,.5f).merge(idle,2,.4);
        assert opposed.throttleHeld() && opposed.throttle()==0 && opposed.mouseDx()==0 && !opposed.pitchHeld();
        var held = Input.keys(false,true,false,true,true,false,100,false);
        f = analog.merge(held,3,.15);
        assert f.pitch()==-1 && f.throttle()==-1 && f.roll()==-1 && f.mouseDx()==110;
        f = analog.merge(new Input(0,0,0,20,true),2,.25);
        assert f.freeLook() && f.mouseDx()==0 && f.throttle()==.5f;
        assert new PadInput(0,0,0,0,.99f,0,1,0).merge(idle,2,.25).throttle()==1;
        assert new PadInput(.625f,0,0,0,0,0,0,0).merge(idle,2,.15).pitch() == .625f;
        var strafe = new PadInput(0,0,0,0,0,0,0,0,0,.625f);
        assert strafe.merge(idle,2,.15).lateral() == .625f;
        var pilot = new PilotAxes();
        var cyclic = new Input(0,-1,1,0,false).withLateral(true, false);
        f = pilot.sample(strafe.merge(cyclic, 2, .15), cyclic, true);
        assert f.lateral() == -.2f && f.pitch() == -.2f && f.roll() == .2f;
        for (int i = 0; i < 4; i++) f = pilot.sample(cyclic, cyclic, true);
        assert f.lateral() == -1 && f.pitch() == -1 && f.roll() == 1;
        f = pilot.sample(idle, idle, true);
        assert f.pitch() == -.65f && f.roll() == .65f && f.lateral() == -.65f;
        pilot.sample(idle, idle, true);
        assert pilot.sample(idle, idle, true).pitch() == 0;
        var forward = new Input(1, 1, 0, 0, false);
        var reverse = new Input(-1, -1, 0, 0, false);
        for (int i = 0; i < 4; i++) pilot.sample(forward, forward, false);
        f = pilot.sample(reverse, reverse, false);
        assert f.throttle() > 0 && f.throttle() < .5f && f.pitch() > 0 && f.pitch() < .5f;
        assert pilot.sample(reverse, reverse, false).pitch() == 0;
        assert pilot.sample(reverse, reverse, false).pitch() == -.27f;
        var opposedKeys = Input.keys(true, true, true, true, false, false, 0, false);
        assert pilot.sample(opposedKeys, opposedKeys, false).pitch() == 0;
        pilot.reset();
        assert pilot.sample(strafe.merge(idle, 2, .15), idle, false).lateral() == .6f;
        assert pilot.sample(strafe.merge(idle, 2, .15), idle, false).lateral() == .625f;
        pilot.reset();
        assert pilot.sample(idle, idle, false).lateral() == 0;
        var airplaneRoll = new PilotAxes();
        var shipRoll = new PilotAxes();
        var left = Input.keys(false, false, false, false, true, false, 0, false);
        var right = Input.keys(false, false, false, false, false, true, 0, false);
        for (var command : new Input[] {right, right, right, right, left, left, left, idle, idle}) {
            assert airplaneRoll.sample(command, command, false).roll()
                    == shipRoll.sample(command, idle, false, true).roll();
        }
        System.out.println("Controlify analog channels, yaw and multi-axis inertia passed");
    }
}
