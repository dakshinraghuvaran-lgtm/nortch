# The logo: one calm line on one color. It begins as a 3 and ends as a 4. That's how music writes
# the beat of a waltz, the dance for two: 3 over 4.
# python3 draw.py writes every picture of it (needs numpy, scipy and pillow).
import os
import numpy as np
from PIL import Image, ImageDraw
from scipy.ndimage import gaussian_filter, zoom

N=1296                       # how large it's drawn
INK=(30,30,30); PINK=(242,161,188); BLUE=(143,183,234)
WIDE=.046; X=1.14            # half the line's width; how far it's stretched

P=lambda a,b:(.5+a*X,.5+b)
# (The app draws the same curves, so the line can write itself: Mark in ui/Base.kt and ui/bits.jsx.)
LINE=[(P(-.165,-.262),P(-.13,-.345),P(-.06,-.372),P(.01,-.372)),(P(.01,-.372),P(.175,-.372),P(.19,-.185),P(-.035,-.15)),
      (P(-.035,-.15),P(.12,-.155),P(.215,-.065),P(.150,.030)),(P(.150,.030),P(.085,.120),P(-.115,.115),P(-.195,.205)),
      (P(-.195,.205),P(-.245,.262),P(-.185,.292),P(-.115,.288)),(P(-.115,.288),P(.02,.281),P(.12,.272),P(.225,.243))]
STEM=[(P(.085,.118),P(.078,.20),P(.066,.29),P(.060,.385))]

def bez(segs,n=170):
    t=np.linspace(0,1,n)[:,None]
    return np.vstack([(1-t)**3*np.array(a)+3*(1-t)**2*t*np.array(b)+3*(1-t)*t*t*np.array(c)+t**3*np.array(d) for a,b,c,d in segs])
def far(path):
    """How far every dot is from the line (1 = the whole picture)."""
    y,x=(np.mgrid[0:N,0:N]+.5)/N; d=np.full((N,N),9.); r=.12
    for px,py in path:
        s=np.s_[max(0,int((py-r)*N)):int((py+r)*N)+1,max(0,int((px-r)*N)):int((px+r)*N)+1]
        d[s]=np.minimum(d[s],np.hypot(x[s]-px,y[s]-py))
    return d
def noise(cell,seed):
    k=int(N/cell)+4; z=zoom(np.random.default_rng(seed).standard_normal((k,k)),(N+3*cell)/k,order=3)[:N,:N]; return z/z.std()
def spot(x,y,r):
    b,a=(np.mgrid[0:N,0:N]+.5)/N; return np.exp(-((a-x)**2+(b-y)**2)/(2*r*r))
def ink():
    d=np.minimum(far(bez(LINE))-WIDE,far(bez(STEM))-WIDE*.985)
    # A steady hand; and in three places the brush was nearly dry.
    dry=.9*spot(.30,.25,.045)+1.0*spot(.245,.755,.055)+.7*spot(.42,.845,.05)+.5*spot(.70,.36,.04)+.45*spot(.565,.9,.03)
    d+=noise(N/7,5)*.0016+noise(N/22,6)*.0007+dry*(noise(N/85,7)*.0042+noise(N/34,8)*.0035)
    return np.clip(.5-gaussian_filter(d,1.2)*N/1.6,0,1)

m=ink()
here=os.path.dirname(os.path.abspath(__file__)); res=here+"/../android/app/src/main/res"
def line(c=INK): return Image.fromarray(np.dstack([np.full((N,N,3),c,np.uint8),(m*255).astype(np.uint8)]),"RGBA")
def tile(c,round=.25):
    w=Image.new("RGBA",(N,N),c+(255,)); w.alpha_composite(line())
    a=Image.new("L",(N,N)); ImageDraw.Draw(a).rounded_rectangle((0,0,N-1,N-1),N*round,fill=255); w.putalpha(a); return w
# An icon's picture is larger than what a phone shows of it (72 of 108); a round one still has all of it.
front=Image.new("RGBA",(N,N)); k=int(N*72/108*.86); front.alpha_composite(line().resize((k,k),Image.LANCZOS),((N-k)//2,(N-k)//2))
for d,n in dict(mdpi=108,hdpi=162,xhdpi=216,xxhdpi=324,xxxhdpi=432).items():
    front.resize((n,n),Image.LANCZOS).save(f"{res}/mipmap-{d}/ic_line.webp",quality=92,method=6)
    for name,c in dict(ic_launcher=PINK,ic_blue=BLUE).items(): tile(c).resize((n*48//108,)*2,Image.LANCZOS).save(f"{res}/mipmap-{d}/{name}.png",optimize=True)
line().resize((400,400),Image.LANCZOS).save(res+"/drawable-nodpi/ink_line.webp",quality=92,method=6)
# (Where a song's cover would be, before one was played.)
tile(PINK,0).convert("RGB").resize((400,400),Image.LANCZOS).save(res+"/drawable-nodpi/widget_hello.webp",quality=92,method=6)
tile(PINK).resize((1024,1024),Image.LANCZOS).save(here+"/three4.png",optimize=True)
tile(BLUE).resize((1024,1024),Image.LANCZOS).save(here+"/three4-blue.png",optimize=True)
line().resize((400,400),Image.LANCZOS).save(here+"/../windows/src/line.webp",quality=92,method=6)
