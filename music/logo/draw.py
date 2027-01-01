# The app's logo: an open hand, drawn with ink, and hearts that fly up from it. 108 units wide, like Android's icons.
# python3 draw.py writes every picture of it (needs numpy, scipy and pillow).
import numpy as np, os
from PIL import Image, ImageDraw
K=16; N=108*K; rng=np.random.default_rng(7)
def spline(p,n=60):
    p=np.array(p,float); q=np.vstack([2*p[0]-p[1],p,2*p[-1]-p[-2]]); out=[]
    for i in range(1,len(q)-2):
        a,b,c,d=q[i-1:i+3]; t=np.linspace(0,1,n,endpoint=False)[:,None]
        # centripetal enough for these short steps
        out.append(0.5*((2*b)+(c-a)*t+(2*a-5*b+4*c-d)*t**2+(3*b-a-3*c+d)*t**3))
    out=np.vstack(out+[p[-1:]])
    s=np.r_[0,np.cumsum(np.hypot(*np.diff(out,axis=0).T))]; m=int(s[-1]*K/1.5)
    u=np.linspace(0,s[-1],m); return np.c_[np.interp(u,s,out[:,0]),np.interp(u,s,out[:,1])],u
def smooth(n,step):
    k=max(2,int(n/step)+2); return np.interp(np.linspace(0,k-1,n),np.arange(k),rng.normal(size=k))
def noise(cell):
    from scipy.ndimage import zoom
    k=int(N/cell)+3; a=rng.normal(size=(k,k)); z=zoom(a,cell,order=3)[:N,:N]; return z/z.std()
field=np.zeros((N,N),np.float32)
def stroke(p,w,press=(0.72,1.0,0.8),taper=(0.5,0.5),wob=0.22):
    c,u=spline(p); n=len(c)
    c=c+np.c_[smooth(n,90*K/16),smooth(n,90*K/16)]*wob
    t=np.linspace(0,1,n); wid=w*np.interp(t,[0,0.5,1],press)*(1+0.07*smooth(n,60*K/16))
    L=u[-1]; wid*=np.clip(taper[0]+(1-taper[0])*u/(0.16*L+1),0,1)*np.clip(taper[1]+(1-taper[1])*(L-u)/(0.16*L+1),0,1)
    for (x,y),r in zip(c*K,wid*K/2):
        R=int(r)+4; x0,y0=int(x)-R,int(y)-R; x1,y1=x0+2*R+1,y0+2*R+1
        a,b=max(x0,0),max(y0,0); e,f=min(x1,N),min(y1,N)
        if a>=e or b>=f: continue
        Y,X=np.mgrid[b:f,a:e]; d=r-np.hypot(X-x,Y-y)
        np.maximum(field[b:f,a:e],np.clip(d/3+0.5,0,None),out=field[b:f,a:e])
def heart(cx,cy,s,rot,w,fill=False):
    import math
    def P(x,y): x*=s/2;y*=s/2; r=math.radians(rot); return (cx+x*math.cos(r)-y*math.sin(r),cy+x*math.sin(r)+y*math.cos(r))
    left=[(0.03,-0.42),(-0.3,-0.86),(-0.78,-0.84),(-1.0,-0.38),(-0.82,0.12),(-0.4,0.56),(0.02,0.95)]
    right=[(-0.03,-0.36),(0.28,-0.84),(0.76,-0.9),(1.02,-0.44),(0.86,0.1),(0.45,0.52),(-0.04,0.92)]
    if fill:
        a,_=spline([P(*q) for q in left]); b,_=spline([P(*q) for q in right])
        im=Image.new('L',(N,N)); ImageDraw.Draw(im).polygon([tuple(v*K) for v in np.vstack([a,b[::-1]])],fill=255)
        np.maximum(field,np.asarray(im,np.float32)/255*6,out=field); w*=0.6
    stroke([P(*q) for q in left],w,(0.95,1,0.75),(0.8,0.6),0.08); stroke([P(*q) for q in right],w,(0.85,1,0.9),(0.7,0.7),0.08)
W=3.5
def H(p,k=0.875): return [(6+(x-6)*k, 62+(y-62)*k) for x,y in p]
stroke(H([(2,71),(14,65.5),(24,58.5),(32,52),(40,46),(45.5,40.5),(49.8,38),(52.7,40.4),(50.9,45.6),(46,50.6),(42.6,55.4),(43,60.4),(48,63.6)]),W,(0.95,1.05,0.8),(1,0.5))
stroke(H([(47.2,60.6),(56.5,57.6),(64,51.6),(70.2,47.2),(74.8,47.8),(74.6,52.2),(68.4,57.2),(60.5,61.6),(54,63.8)]),W,(0.8,1.05,0.7),(0.6,0.4))
stroke(H([(71,56.2),(78,53),(84,53),(85.9,56.8),(82,60.6),(73.6,64.2),(65,67),(58.5,68.3)]),W,(0.75,1.05,0.7),(0.5,0.4))
stroke(H([(83,61),(88.6,61.2),(90.9,64.8),(87.6,68.4),(80,70.8),(72,72.4),(64.5,73)]),W,(0.75,1.05,0.7),(0.5,0.4))
stroke(H([(87.6,69.2),(91.2,71.6),(91,76),(85.4,78.4),(74,78.8),(60,79.8),(44,81.8),(26,84.4),(0,87.6)]),W,(0.8,1.0,1.0),(0.5,1))
hand=field; field=np.zeros((N,N),np.float32)
heart(61.5,32.2,14.5,8,W*0.9); heart(75.6,41.0,8,20,W*0.8,True); heart(47.6,28.4,7.6,-14,W*0.8,True)
# The ink: it runs a little into the paper, and is thin where the pen was quick.
from scipy.ndimage import gaussian_filter
def inked(field):
    f=gaussian_filter(np.clip(field,0,8),1.2)
    edge=f+0.24*noise(5)+0.15*noise(13)
    ink=np.clip((edge-0.45)*1.6,0,1)
    deep=np.clip(field/5,0,1)
    gap=(noise(4)*0.6+noise(9)*0.8 > 2.05)&(rng.random((N,N))>0.12)
    ink=ink*(1-gaussian_filter(gap.astype(np.float32),1.0)*0.85*np.clip(deep*3,0,1))
    ink[field<=0.02]=0
    ink=gaussian_filter(ink,0.8)
    return Image.fromarray((ink*255).astype(np.uint8))
here=os.path.dirname(os.path.abspath(__file__)); res=here+"/../android/app/src/main/res"
parts={"hand":inked(hand),"hearts":inked(field)}
both=Image.fromarray(np.maximum(np.asarray(parts["hand"]),np.asarray(parts["hearts"])))
INK=(20,12,18); PINK=(255,150,190)
def black(a,n): a=a.resize((n,n),Image.LANCZOS); m=Image.new("RGBA",(n,n),INK+(0,)); m.putalpha(a); return m
# The icon's front, for each kind of screen; its two parts for inside the app; and whole pictures.
for d,n in dict(mdpi=108,hdpi=162,xhdpi=216,xxhdpi=324,xxxhdpi=432).items():
    black(both,n).save(f"{res}/mipmap-{d}/ic_ink.webp",quality=90,method=6)
    c=N*18//108; w=Image.new("RGB",(N,N),PINK); w.paste(INK,(0,0),both); w=w.crop((c,c,N-c,N-c)); k=w.size[0]
    m=Image.new("L",(k,k)); ImageDraw.Draw(m).rounded_rectangle((0,0,k-1,k-1),k*0.25,fill=255); w.putalpha(m)
    w.resize((n*48//108,)*2,Image.LANCZOS).save(f"{res}/mipmap-{d}/ic_launcher.png",optimize=True)
    if d=="xxxhdpi": w.resize((1024,1024),Image.LANCZOS).save(here+"/toggle.png",optimize=True)
os.makedirs(res+"/drawable-nodpi",exist_ok=True)
for name,a in parts.items(): black(a,540).save(f"{res}/drawable-nodpi/ink_{name}.webp",quality=88,method=6)
# (Where a song's cover would be, before one was played.)
c=N*20//108; w=Image.new("RGB",(N,N),PINK); w.paste(INK,(0,0),both); w.crop((c,c,N-c,N-c)).resize((400,400),Image.LANCZOS).save(res+"/drawable-nodpi/widget_hello.webp",quality=86,method=6)
