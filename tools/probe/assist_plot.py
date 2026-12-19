"""Draw paired paths, intervention windows and metrics from AssistPaths.java."""
import csv, math, itertools
from pathlib import Path
import matplotlib as mpl
mpl.use('Agg')
from matplotlib import pyplot as plt, font_manager
from PIL import Image
root=Path('dist')
font_manager.fontManager.addfont('C:/Windows/Fonts/msyh.ttc')
mpl.rcParams.update({'font.family':'Microsoft YaHei','axes.unicode_minus':False,'font.size':10,
                     'axes.spines.top':False,'axes.spines.right':False,'axes.spines.bottom':False,'axes.spines.left':False,
                     'xtick.color':'#53647b','ytick.color':'#53647b','text.color':'#10253e','axes.titlecolor':'#10253e'})
with (root/'assist-paths.csv').open() as f:
    data={k:list(v) for k,v in itertools.groupby(csv.DictReader(f),lambda r:r['mode'])}
names=['基准 · 全关 AT','仅 ABS','仅 TCS','仅 ESC','仅自动反打','手动挡 MT','日常 · 四项全开']
assert list(data)==['Base','ABS','TCS','ESC','Counter','MT','Daily']
assert len({tuple(tuple(r[k] for k in ('tick','phase','rt','lt','stick','hand','up','down')) for r in a) for a in data.values()})==1
assert all(len(a)==420 and float(a[259]['kmh'])==float(a[-1]['kmh'])==0 for a in data.values())
colors=['#337cbe','#e69712','#ae4bb2','#da4854','#008670','#5335ad']
bounds=[0,110,135,155,260,315,420]
phase=['① 加速','② 右转','③ 回中 / 反打','④ 刹停','⑤ 满左起步','⑥ 刹停']
def xy(a):return [(0.,0.)]+[(-float(r['x']),float(r['z'])) for r in a]
def section(p,i):return p[bounds[i]:bounds[i+1]+1]
def length(p):return sum(math.dist(a,b) for a,b in zip(p,p[1:]))
base=xy(data['Base'])
summary=[]
fig,axes=plt.subplots(2,3,figsize=(14,10))
fig.subplots_adjust(left=.055,right=.978,top=.785,bottom=.125,hspace=.45,wspace=.16)
fig.text(.05,.94,'驾驶辅助与挡位   /   同一条指令，六组路径对照',size=21,weight='bold')
fig.text(.05,.897,'STREET 原厂街车   ·   灰色虚线为全关自动挡   ·   彩色为测试组   ·   圆点切换阶段   ·   黑方块为终点   ·   横轴向右、纵轴向前（格）',size=11)
for i,label in enumerate(phase):fig.text(.05+.15*i,.858,label,color=colors[i],size=12,weight='bold')
for j,(key,a) in enumerate(data.items()):
    p=xy(a); end=math.dist(p[-1],base[-1]); peak=max(abs(float(r['slip'])) for r in a)
    stops=[length(section(p,i)) for i in (3,5)]
    lock=sum(int(r['locked'])>0 for r in a if r['phase'] in ('4','6'))/20
    summary.append([key,round(end,2),round(peak,2),*map(lambda x:round(x,2),stops),lock,a[-1]['total']]);print(summary[-1])
    if not j:continue
    ax=axes.flat[j-1];ax.set_axisbelow(True);ax.grid(color='#e4eaf2');ax.set_aspect('equal');ax.set_xlim(-9,103);ax.set_ylim(52,158)
    ax.set_title(f'{names[j]}     终点偏移 {end:.1f} 格',loc='left',weight='bold',fontsize=12,pad=10)
    ax.plot(*zip(*base),color='#8896aa',lw=4,ls='--',alpha=.65)
    for i,c in enumerate(colors):
        part=section(p,i);ax.plot(*zip(*part),color=c,lw=2.6);ax.scatter(*part[-1],s=26,c=c,ec='white',zorder=4)
        moving=[(a,b) for a,b in zip(part,part[1:]) if math.dist(a,b)>.05]
        if moving and i>0:
            u,v=moving[len(moving)//2];ax.annotate('',v,u,arrowprops=dict(arrowstyle='-|>',color=c,mutation_scale=14,shrinkA=0,shrinkB=0))
    ax.scatter(*p[-1],s=36,c='#142940',marker='s',zorder=5)
    ax.text(0,-.19,f'峰值 {peak:.1f}°   ·   两次制动 {stops[0]:.1f} / {stops[1]:.1f} 格',transform=ax.transAxes,color='#415470')
fig.text(.05,.025,'各车从 (0, 0) 起步，图中省略前 52 格直线。每组 21 秒，制动阶段使用独立脚刹避免停稳后倒车。手动挡按固定时刻升降挡。',size=10)
fig.savefig(root/'assist-paths.png',dpi=160)
im=Image.open(root/'assist-paths.png');im.thumbnail((850,620));im.save('.sandbox/assist-preview.png')
with (root/'assist-summary.csv').open('w',newline='') as f:
    csv.writer(f).writerows([['mode','endpoint_delta','peak_abs_slip','brake1_distance','brake2_distance','any_locked_braking_sec','banked_score'],*summary])
fig,axes=plt.subplots(6,1,figsize=(13,9),sharex=True)
fig.subplots_adjust(left=.16,right=.96,bottom=.10,top=.855,hspace=.25)
fig.text(.05,.94,'转弯时的侧滑角   /   辅助在哪一拍介入？',size=20,weight='bold')
fig.text(.05,.895,'灰虚线为基准，蓝线为测试组，底部色带表示辅助介入。MT 行色带表示实际换挡。',size=11)
times=[(i+1)/20 for i in range(420)]
for j,(key,a) in enumerate(list(data.items())[1:]):
    ax=axes[j];ax.grid(color='#e5edf5');ax.set_xlim(0,21);ax.set_ylim(-38,38);ax.set_yticks([-25,0,25]);ax.set_xticks(range(22));ax.tick_params(length=0)
    ax.text(-.15,.46,names[j+1],transform=ax.transAxes,weight='bold');ax.plot(times,[float(r['slip']) for r in data['Base']],ls='--',c='#8493a5');ax.plot(times,[float(r['slip']) for r in a],c='#16759c',lw=2)
    for bit,c in enumerate(['#e69712','#008670','#ae4bb2','#da4854']):
        ticks=[(i/20,.05) for i,r in enumerate(a) if int(r['active'])&(1<<bit)]
        ax.broken_barh(ticks,(-38+bit*3,3),facecolors=c)
    if key=='MT':ax.broken_barh([(i/20,.12) for i in range(1,len(a)) if a[i]['gear']!=a[i-1]['gear']],(-38,10),facecolors='#5335ad')
axes[-1].set_xlabel('时间（秒）');fig.text(.05,.025,'纵轴为侧滑角（度）    橙色 ABS    绿色 TCS    紫色 ESC    红色 自动反打    深紫色 手动换挡')
fig.savefig(root/'assist-timing.png',dpi=150)
