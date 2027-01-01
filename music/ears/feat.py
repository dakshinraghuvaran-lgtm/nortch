# What's heard, 50 times a second: 40 bands of what both sides share, 10 of what they don't. The same sums go into the apps.
import numpy as np, subprocess, sys, os, csv
D=os.environ.get('SONGS','jamendolyrics')+'/'
HOP=.02; WIN=.04; NM=40; NS=10; LO,HI=80.,7600.
def hz(m): return 700*(10**(m/2595)-1)
def mel(f): return 2595*np.log10(1+f/700)
def bank(rate,n,k):
    e=hz(np.linspace(mel(LO),mel(HI),k+2)); f=np.arange(n//2+1)*rate/n; B=np.zeros((k,n//2+1))
    for i in range(k):
        a,b,c=e[i:i+3]; w=np.maximum(0,np.minimum((f-a)/(b-a),(c-f)/(c-b)))
        if w.sum()<1e-9: w[np.argmin(abs(f-b))]=1
        B[i]=w/w.sum()
    return B
def features(x,rate):
    """x: (samples, 2) from -1 to 1."""
    hop=round(rate*HOP); win=round(rate*WIN); n=2048 if rate>24000 else 1024
    w=np.hanning(win+1)[:win]; w=w/w.sum()*2
    T=max(0,(len(x))//hop); pad=np.zeros((win,2)); y=np.concatenate([pad[:win//2],x,pad])
    M,S=bank(rate,n,NM),bank(rate,n,NS); out=np.zeros((T,NM+NS),np.float32)
    mid=(y[:,0]+y[:,1])/2; side=(y[:,0]-y[:,1])/2
    for a in range(0,T,2000):
        b=min(T,a+2000); idx=np.arange(a,b)[:,None]*hop+np.arange(win)
        fm=np.abs(np.fft.rfft(mid[idx]*w,n))**2; fs=np.abs(np.fft.rfft(side[idx]*w,n))**2
        out[a:b,:NM]=np.log(fm@M.T+1e-8); out[a:b,NM:]=np.log(fs@S.T+1e-8)
    return out
def load(p,rate=44100):
    b=subprocess.run(['ffmpeg','-v','error','-i',p,'-ac','2','-ar',str(rate),'-f','f32le','-'],capture_output=True).stdout
    return np.frombuffer(b,np.float32).reshape(-1,2)
def songs(): return list(csv.DictReader(open(D+'JamendoLyrics.csv')))
def words(name):
    r=list(csv.reader(open(D+'annotations/words/'+name+'.csv')))[1:]; t=[l.rstrip('\n') for l in open(D+'lyrics/'+name+'.words.txt')]
    t=[x for x in t if x!='']
    return [(float(a),float(b),c not in('nan',''),w) for (a,b,c),w in zip(r,t)],len(r),len(t)
if __name__=='__main__':
    k,n=int(sys.argv[1]),int(sys.argv[2])
    for s in songs()[k::n]:
        name=s['Filepath'][:-4]; o='f/'+name+'.npy'
        if os.path.exists(o): continue
        np.save(o,features(load(D+'mp3/'+s['Filepath']),44100).astype(np.float16))
