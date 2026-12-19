package dev.mcoo.aerobatics.control;

import dev.mcoo.aerobatics.config.Settings;

public final class RoadControlTest {
    public static void main(String[] args) {
        var score=new DriftScore();
        for(int i=0;i<40;i++) score.tick(true,true,80,40);
        assert score.chain()==160 && score.multiplier()==1.5f;
        for(int i=0;i<59;i++) score.tick(true,true,80,80);
        assert score.chain()==160 && score.grace()==1;
        score.tick(true,true,80,-40);
        assert score.chain()==166 && score.grace()==60;
        for(int i=0;i<60;i++) score.tick(true,false,80,-40);
        assert score.total()==166 && score.award()==166 && score.chain()==0;
        for(int i=0;i<400;i++) score.tick(true,true,80,35);
        assert score.multiplier()==5;
        score.reset();
        assert score.total()==0 && score.chain()==0;
        var s=new Settings();
        var road=new RoadControl();
        s.roadAbs=s.roadTcs=s.roadEsc=true;
        road.step(s,"STREET",30,12,30,true,1,1,0,false,false,false,.8f,1);
        assert road.abs && road.tcs && road.esc && road.counter;
        assert road.gas<.2 && road.pressure<.8 && road.steering>0;
        s.counterAssist=s.roadEsc=false;
        road.step(s,"STREET",30,12,30,true,1,1,.34f,false,false,false,-1,-1);
        assert road.gas==1 && road.pressure==1 && road.steering==.34f;
        road.step(s,"STREET",30,12,30,true,1,0,0,true,false,false,1,1);
        assert road.gas==1 && !road.tcs;
        road.reset();
        s.manualGears=true;
        for(int tick=0;tick<20;tick++) road.step(s,"STREET",30,4,0,true,1,0,0,false,true,false,0,0);
        assert road.gear()==2 && road.gas==1;
        road.step(s,"STREET",30,14,0,true,1,0,0,false,false,true,0,0);
        assert road.gear()==2 && road.limiting && road.gas==0;
        road.reset();
        s.manualGears=false;
        for(int tick=0;tick<200;tick++) road.step(s,"FORMULA",50,tick*.25f,0,true,1,0,0,false,false,false,0,0);
        assert road.gear()==8;
        s.manualGears=true;
        road.step(s,"FORMULA",50,2,0,true,0,0,0,false,false,false,0,0);
        assert road.gear()==1;
        assert RoadControl.stick(.08f,0,20,32)==0;
        assert RoadControl.stick(1,0,20,32)==1;
        assert RoadControl.stick(.4f,0,30,32)>RoadControl.stick(.4f,0,0,32);
        System.out.println("Road assists, missing telemetry, manual shift protection, AT and steering passed");
    }
}
