# The app's logo: a hand like a claw, drawn with ink, that holds a burning heart; its aura burns behind it,
# and little hearts fly off. 108 units wide, like Android's icons.
# python3 draw.py writes every picture of it (needs numpy, scipy and pillow).
import numpy as np, math, os
from PIL import Image, ImageDraw
from scipy.ndimage import gaussian_filter, zoom
K=16; N=108*K; rng=np.random.default_rng(7)
def spline(p,n=60):
    p=np.array(p,float); q=np.vstack([2*p[0]-p[1],p,2*p[-1]-p[-2]]); out=[]
    for i in range(1,len(q)-2):
        a,b,c,d=q[i-1:i+3]; t=np.linspace(0,1,n,endpoint=False)[:,None]
        out.append(0.5*((2*b)+(c-a)*t+(2*a-5*b+4*c-d)*t**2+(3*b-a-3*c+d)*t**3))
    out=np.vstack(out+[p[-1:]]); s=np.r_[0,np.cumsum(np.hypot(*np.diff(out,axis=0).T))]; m=max(int(s[-1]*K/1.2),8)
    u=np.linspace(0,s[-1],m); return np.c_[np.interp(u,s,out[:,0]),np.interp(u,s,out[:,1])],u/s[-1]
def new(): return np.zeros((N,N),np.float32)
def blade(f,p,prof,wob=0.0):
    """A stroke whose width is given along its way: prof = [(where 0..1, width)...]"""
    c,u=spline(p); w=np.interp(u,[a for a,_ in prof],[b for _,b in prof])
    if len(prof)>2: w=gaussian_filter(w,len(w)*0.03,mode='nearest'); w*=np.clip((1-u)/0.03,0,1) if prof[-1][1]==0 else 1
    for (x,y),r in zip(c*K,w*K/2):
        R=int(r)+3; x0,y0=int(x)-R,int(y)-R; a,b=max(x0,0),max(y0,0); e,g=min(x0+2*R+1,N),min(y0+2*R+1,N)
        if a>=e or b>=g: continue
        Y,X=np.mgrid[b:g,a:e]; np.maximum(f[b:g,a:e],np.clip(r-np.hypot(X-x,Y-y)+0.5,0,6),out=f[b:g,a:e])
def poly(f,pts,closed=True):
    c,_=spline(list(pts)+[pts[0]]); im=Image.new('L',(N,N)); ImageDraw.Draw(im).polygon([tuple(v*K) for v in c],fill=255); np.maximum(f,np.asarray(im,np.float32)/255*6,out=f)
def heart(f,cx,cy,s,rot):
    def P(x,y): x*=s/2;y*=s/2; r=math.radians(rot); return (cx+x*math.cos(r)-y*math.sin(r),cy+x*math.sin(r)+y*math.cos(r))
    l=[(0.0,-0.44),(-0.26,-0.84),(-0.74,-0.86),(-1.0,-0.42),(-0.84,0.1),(-0.42,0.54),(0.02,0.98)]; r=[(0.0,-0.44),(0.28,-0.86),(0.76,-0.88),(1.02,-0.44),(0.86,0.1),(0.44,0.54),(0.02,0.98)]
    a,_=spline([P(*q) for q in l]); b,_=spline([P(*q) for q in r]); im=Image.new('L',(N,N)); ImageDraw.Draw(im).polygon([tuple(v*K) for v in np.vstack([a,b[::-1]])],fill=255); np.maximum(f,np.asarray(im,np.float32)/255*6,out=f)
def noise(cell):
    k=int(N/cell)+3; a=rng.normal(size=(k,k)); z=zoom(a,cell,order=1)[:N,:N]; return z/z.std()
def cut(f,g): return np.where(g>0.5,0,f)
def mask(f): return gaussian_filter(np.clip(f,0,1),0.6)
def paint(bg,layers,ink=True):
    im=np.ones((N,N,3),np.float32)*np.array(bg,np.float32)
    for m,c in layers: im=im*(1-m[...,None])+np.array(c,np.float32)*m[...,None]
    return Image.fromarray(im.clip(0,255).astype(np.uint8))
INK=(18,8,14); PINK=(255,150,190); DEEP=(232,40,106); HOT=(255,98,152); PALE=(255,226,238)
FIN=[(0,7),(0.2,6.3),(0.36,7.3),(0.43,7.3),(0.56,5.3),(0.68,6.0),(0.74,5.7),(0.86,3.4),(0.95,1.5),(1,0)]
def T(p,k=0.8,dx=-2.2,dy=-3.6): return [(54+(x-54)*k+dx,60+(y-60)*k+dy) for x,y in p]
def hand():
    h=new(); g=new(); s=new()
    fingers=[[(56,79),(62.4,70),(67.6,61.4),(68.2,55),(66.2,47.6),(59.4,36)],
             [(60,81.5),(69.4,73.6),(77.4,66),(78.8,59),(77,50.4),(70,38)],
             [(61,86),(74,79.6),(84.6,73),(87,66),(86,57.6),(80,45.6)],
             [(60,91),(74,87.4),(85.4,82),(90,75.4),(90.6,67.8),(86.8,57.6)]]
    thumb=[(41,90),(33,80.6),(27,70),(26.8,62.6),(35.6,50.4)]
    palm=[(33.4,84),(41,82.4),(50,79),(57,74.6),(63.6,76.6),(67.6,82.4),(67.4,90),(63,96),(56,101),(51,106.4),(49,114),(50,134),(24,134),(27.4,116),(30,106),(30.6,97),(30.6,90)]
    creases=[[(37.4,86.6),(45,92),(43.6,104)],[(50,84),(57,88.4),(60.6,95.6)],[(33,110),(39,112.6),(46,111)]]
    gaps=[[(56,82.4),(62,77.6),(69.4,69.4)],[(57.6,86.4),(67,81.6),(77,75)],[(58,91),(69,87.4),(79.4,82.2)]]
    for p in fingers: blade(h,T(p),[(a,b*(0.84 if p is not fingers[3] else 0.76)) for a,b in FIN])
    blade(h,T(thumb),[(0,10),(0.2,7.8),(0.4,6),(0.54,6.9),(0.62,6.5),(0.78,4.3),(0.92,1.9),(1,0)])
    poly(h,T(palm))
    for p in gaps: blade(g,T(p),[(0,0.3),(0.5,1.5),(1,0.3)])
    for p in creases: blade(g,T(p),[(0,0.1),(0.45,1.7),(1,0)])
    # Light on the knuckles and along the nails.
    for p in fingers+[thumb]:
        c,u=spline(T(p))
        for a,b,w in ((0.30,0.60,1.0),(0.74,0.93,1.0)):
            i,j=int(len(c)*a),int(len(c)*b); q=c[i:j]; d=np.gradient(q,axis=0); nrm=np.c_[-d[:,1],d[:,0]]/np.hypot(*d.T)[:,None]
            off=1.2 if a<0.7 else 0.75
            blade(s,(q+nrm*off)[::max(1,len(q)//5)],[(0,0),(0.5,w*0.9),(1,0)])
    return h,g,s
def aura(grow,seed,k):
    """Flames that stand around the hand, leaning a little to the side they're on."""
    f=new(); r=np.random.default_rng(seed)
    base=[(19,98,-3,34),(91,98,4,30),(31,88,-5,30),(26,76,-7,36),(25,62,-6,38),(31,52,-4,40),(41,54,-2,44),(52,54,1,48),(62,52,2,44),(71,52,4,42),(79,58,6,36),(84,70,7,32),(80,82,7,26)]
    for x,y,s,H in base:
        H*=grow*(0.9+0.2*r.random()); q=r.normal()*1.2
        blade(f,[(x,y),(x+s*0.1-2.4+q,y-H*0.33),(x+s*0.6+2.2+q,y-H*0.68),(x+s,y-H)],[(0,k),(0.3,k*1.06),(0.62,k*0.56),(1,0)])
    poly(f,[(14,128),(18,100),(20,76),(28,56),(46,49),(66,49),(81,56),(88,74),(92,100),(96,128)])
    return f
def flaming(cx,cy,s,rot):
    t=new(); heart(t,cx,cy,s,rot); f=new()
    heart(f,cx,cy+0.6,s*1.34,rot)
    k=s*0.36
    for x,y,dx,H in ((-0.58,-0.1,-2.6,1.05),(-0.2,-0.3,-1,1.45),(0.2,-0.3,1.6,1.75),(0.6,-0.1,2.6,1.15)): X=cx+x*s*0.8; Y=cy+y*s; H*=s; blade(f,[(X,Y),(X-1.6,Y-H*0.36),(X+dx*0.5+1.4,Y-H*0.68),(X+dx,Y-H)],[(0,k),(0.3,k*1.05),(0.65,k*0.5),(1,0)])
    return t,f
def inked(f,amount=1.0):
    e=gaussian_filter(np.clip(f,0,2),1.0)+0.16*noise(5)*amount+0.1*noise(13)*amount; m=np.clip((e-0.5)*2.0,0,1)
    gap=(noise(4)*0.6+noise(9)*0.8>2.25)&(rng.random((N,N))>0.15); m*=1-gaussian_filter(gap.astype(np.float32),1.1)*0.8; m[f<=0]*=0.0; return gaussian_filter(m,0.9)

h,g,s=hand(); h=cut(h,g)
t,hf=flaming(45.6,46,13.6,4)
little=new(); heart(little,27.5,33,5.8,-18); heart(little,80.6,31,6.4,18); heart(little,69.5,23.6,4.2,8)
a1=aura(0.98,3,13); a2=aura(0.62,8,10)
fire=paint(PINK,[(mask(a1)*0.9,HOT),(mask(a2),DEEP)])
hand_=inked(h); beat=inked(t); small=inked(little)
def see(layers):
    """Layers on nothing: their colors, and how much of them there is."""
    a=np.zeros((N,N),np.float32); c=np.zeros((N,N,3),np.float32)
    for m,k in layers: c=c*(1-m[...,None])+np.array(k,np.float32)*m[...,None]; a=a*(1-m)+m
    return Image.fromarray(np.dstack([(c/np.maximum(a,1e-3)[...,None]).clip(0,255),a*255]).astype(np.uint8),"RGBA")
claw=see([(hand_,INK),(mask(s)*np.clip(hand_*2,0,1),HOT)]); hearts=see([(mask(hf),PALE),(beat,INK),(small,INK)])
front=see([(hand_,INK),(mask(s)*np.clip(hand_*2,0,1),HOT),(mask(hf),PALE),(beat,INK),(small,INK)])
# One color: what the phone tints to go with its wallpaper.
plain=see([(np.maximum(np.maximum(hand_*(1-mask(s)),beat),small),INK)])
whole=fire.convert("RGBA"); whole.alpha_composite(front); whole=whole.convert("RGB")
here=os.path.dirname(os.path.abspath(__file__)); res=here+"/../android/app/src/main/res"
def put(im,n,to): im.resize((n,n),Image.LANCZOS).save(to,quality=88,method=6)
for d,n in dict(mdpi=108,hdpi=162,xhdpi=216,xxhdpi=324,xxxhdpi=432).items():
    put(front,n,f"{res}/mipmap-{d}/ic_ink.webp"); put(fire,n,f"{res}/mipmap-{d}/ic_fire.webp"); put(plain,n,f"{res}/mipmap-{d}/ic_plain.webp")
    c=N*18//108; w=whole.crop((c,c,N-c,N-c)); k=w.size[0]
    m=Image.new("L",(k,k)); ImageDraw.Draw(m).rounded_rectangle((0,0,k-1,k-1),k*0.25,fill=255); w.putalpha(m)
    w.resize((n*48//108,)*2,Image.LANCZOS).save(f"{res}/mipmap-{d}/ic_launcher.png",optimize=True)
    if d=="xxxhdpi": w.resize((1024,1024),Image.LANCZOS).save(here+"/toggle.png",optimize=True); w.resize((256,256),Image.LANCZOS).save(here+"/../windows/src/mark.webp",quality=90,method=6)
# Inside the app: the parts, cut like an icon is.
c=N*18//108; cut4=(c,c,N-c,N-c)
for name,a in dict(ink_fire=fire,ink_hand=claw,ink_hearts=hearts).items(): put(a.crop(cut4),400,f"{res}/drawable-nodpi/{name}.webp")
# (Where a song's cover would be, before one was played.)
put(whole.crop(cut4),400,res+"/drawable-nodpi/widget_hello.webp")
