"""Build an annotated 10 fps sandbox capture from two LAB_RECORD runs."""
import csv, subprocess, sys
from pathlib import Path
from PIL import Image, ImageFont, ImageDraw

dest = Path('dist/starship-1.4.1')
dest.mkdir(parents=True,exist_ok=True)
fonts = {s:ImageFont.truetype('C:/Windows/Fonts/msyhbd.ttc',s) for s in (18,20,24,28)}
labels = {'normal':'普通飞行  /  模拟手柄', 'pad':'特技飞行  /  模拟手柄',
          'direct':'鼠标直控  /  键鼠','tether':'拉绳转向  /  键鼠'}
guides = {'normal':'左摇杆 · 推进 / 转向      RT / LT · 升降',
          'pad':'左摇杆 · 转向    右摇杆 · 环顾    RT / LT · 加减速    LB / RB · 横滚    B · 加力',
          'direct':'W / S · 加减速    Space / Ctrl · 升降    Shift · 加力    鼠标 · 转向    A / D · 横滚'}
guides['tether']=guides['direct']
shots={('tether',102):'half-throttle',('tether',130):'keyboard-roll',('normal',30):'normal-rise',('normal',60):'normal-bank',('pad',208):'pad-look',('pad',254):'pad-roll',
       ('tether',180):'boost',('tether',218):'tether',('direct',490):'landed'}
video=dest/'flight.mp4'
cmd=['ffmpeg','-y','-loglevel','error','-f','rawvideo','-pix_fmt','rgb24','-s','1280x864','-r','10','-i','-',
     '-c:v','libx264','-threads','4','-crf','17','-pix_fmt','yuv420p','-movflags','+faststart',str(video)]
count=0
with subprocess.Popen(cmd,stdin=subprocess.PIPE) as encoder:
    for folder in sys.argv[1:]:
        src=Path('.sandbox/runs')/folder/'frames'
        rows=list(csv.reader((src/'inputs.csv').read_text().splitlines()))
        (dest/(folder.split('-')[0]+'.csv')).write_text('tick,mode,input,mps,y,yaw,pitch,roll,ground,boost,viewX,viewY,viewZ\n'+(src/'inputs.csv').read_text())
        for row in rows:
            t,mode,key,speed,y,yaw,pitch,roll,ground,boost,*_=row
            t=int(t)
            if t%2:continue
            path=src/f'{t}.png'
            if not path.exists():raise FileNotFoundError(path)
            frame=Image.new('RGB',(1280,864),'#08141f')
            with Image.open(path) as shot: frame.paste(shot.convert('RGB').resize((1280,720),Image.Resampling.LANCZOS),(0,0))
            d=ImageDraw.Draw(frame)
            def text(x,y,s,size=20,color='white'):d.text((x,y),s,fill=color,font=fonts[size],anchor='lm')
            color='#6ae7f1' if mode in ('normal','pad') else '#ffca72'
            d.rectangle((0,720,1280,723),color)
            text(28,750,labels[mode],24,color);text(370,750,guides[mode],18,'#bdd1e3')
            text(28,796,'输入',20,'#a0b7c7');text(103,796,key.replace('mouse=','鼠标 ΔX ').replace('LS-','左杆 ').replace('RS-','右杆 ') or '松开',28)
            text(733,796,f'{float(speed):.1f} m/s',28,color);text(942,796,'接地' if ground=='true' else '加力中' if boost=='true' else '飞行中',24,color)
            text(28,839,f'俯仰 {float(pitch):+.1f}°      横滚 {float(roll):+.1f}°      航向 {float(yaw):+.1f}°',18,'#b8ccdc')
            text(730,839,'MCOO   /   STARSHIP     •     MC 26.2     /     TICK '+str(t),18,'#9db7ce')
            if (mode,t) in shots: frame.save(dest/(shots[mode,t]+'.png'))
            encoder.stdin.write(frame.tobytes());count+=1
if encoder.returncode: raise SystemExit(encoder.returncode)
print('frames',count,'duration',count/10,'bytes',video.stat().st_size)
