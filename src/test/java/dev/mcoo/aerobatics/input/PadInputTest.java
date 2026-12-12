package dev.mcoo.aerobatics.input;

import dev.mcoo.aerobatics.control.FlightController.Input;

public final class PadInputTest {
    public static void main(String[] args) {
        Input idle = new Input(0,0,0,0,false);
        assert PadInput.read(idle, 3, .15) == idle;
        var analog = new PadInput(.45f,0,0,.25f,.75f,.25f,0,.5f);
        Input f = analog.merge(idle,3,.15);
        assert f.mouseDx() == 10 && f.pitch() == .45f && f.throttle() == .5f && f.roll() == .25f;
        var opposed = new PadInput(.01f,Float.NaN,0,0,1,1,.5f,.5f).merge(idle,2,.4);
        assert opposed.throttleHeld() && opposed.throttle()==0 && opposed.mouseDx()==0 && !opposed.pitchHeld();
        var held = Input.keys(false,true,false,true,true,false,100,false);
        f = analog.merge(held,3,.15);
        assert f.pitch()==-1 && f.throttle()==-1 && f.roll()==-1 && f.mouseDx()==110;
        f = analog.merge(new Input(0,0,0,20,true),2,.25);
        assert f.freeLook() && f.mouseDx()==0 && f.throttle()==.5f;
        assert new PadInput(0,0,0,0,.99f,0,1,0).merge(idle,2,.25).throttle()==1;
        var keyboard = new KeyboardAxes();
        assert keyboard.sample(held).pitch() == -1f/3f;
        assert keyboard.sample(held).pitch() == -2f/3f;
        assert keyboard.sample(held).pitch() == -1f;
        assert keyboard.sample(idle).pitch() == -.5f;
        assert keyboard.sample(idle).pitch() == 0f;
        keyboard.sample(held);
        assert keyboard.sample(new Input(0, 1, 0, 0, false)).pitch() == 1f/3f;
        assert new PadInput(.625f,0,0,0,0,0,0,0).merge(idle,2,.15).pitch() == .625f;
        var strafe = new PadInput(0,0,0,0,0,0,0,0,0,.625f);
        assert strafe.merge(idle,2,.15).lateral() == .625f;
        keyboard.reset();
        var cyclic = new Input(0,-1,1,0,false).withLateral(true, false);
        f = strafe.merge(keyboard.sample(cyclic, true),2,.15);
        assert f.lateral() == -.2f && f.pitch() == -.2f && f.roll() == .2f;
        for (int i = 0; i < 4; i++) f = keyboard.sample(cyclic, true);
        assert f.lateral() == -1 && f.pitch() == -1 && f.roll() == 1;
        System.out.println("Controlify analog channels, keyboard priority, idle and Free Look passed");
    }
}
