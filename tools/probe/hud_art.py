"""Generate the original dial and slanted digits used by the in-game overlay."""
from pathlib import Path
import math
from PIL import Image, ImageDraw, ImageFilter

out = Path('src/main/resources/assets/mcoo_like_jagger/textures/gui')
out.mkdir(parents=True, exist_ok=True)
S=8
def make(w,h):
    global im,pen
    im=Image.new('RGBA',(w*S,h*S))
    pen=ImageDraw.Draw(im)
def save(name):
    shadow=Image.new('RGBA',im.size,(12,17,30,0))
    shadow.putalpha(im.getchannel('A').filter(ImageFilter.GaussianBlur(S*.8)).point(lambda i:min(180,int(i*1.4))))
    shadow.alpha_composite(im)
    shadow.resize((im.width//2,im.height//2),Image.Resampling.LANCZOS).save(out/(name+'.png'))
def arc(r,start,end,width,color):
    pen.arc(((64-r)*S,(64-r)*S,(64+r)*S,(64+r)*S),start,end,fill=color,width=round(width*S))
make(128,128)
arc(59,135,337.5,1.4,'#ffffffaa')
arc(59,337.5,405,2,'#ff4274')
arc(17,0,360,.85,'#ffffffba')
for i in range(61):
    a=math.radians(135+i*4.5)
    def pos(r):return ((64+r*math.cos(a))*S,(64+r*math.sin(a))*S)
    pen.line([pos(55),pos(48 if i%5==0 else 52)],fill=('#ff4274' if i>=45 else '#ffffffed'),width=12 if i%5==0 else 6)
save('road_dial')
make(200,30)
segments=[[(4,2),(15,2),(16,3),(13,6),(5,6),(2,3)],[(16,4),(17,5),(17,13),(15,15),(13,13),(13,7)],
          [(15,15),(17,17),(17,25),(16,26),(13,23),(13,17)],[(4,28),(15,28),(16,27),(13,24),(5,24),(2,27)],
          [(2,26),(1,25),(1,17),(3,15),(5,17),(5,23)],[(1,5),(2,4),(5,7),(5,13),(3,15),(1,13)],
          [(3.5,15),(5.5,13),(12.5,13),(14.5,15),(12.5,17),(5.5,17)]]
for n,parts in enumerate(['012345','12','01643','01623','5612','05623','056234','012','0123456','012356']):
    for k in parts:
        pen.polygon([((20*n+x+1+(15-y)*.095)*S,y*S) for x,y in segments[int(k)]],fill='white')
save('road_digits')
