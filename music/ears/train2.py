# The listener that also hears what kind of sound is sung. train2.py FOLD|all STEPS OUT
import train as B, numpy as np, jax, jax.numpy as jnp, optax, feat, time, pickle, os, sys
from letters import kinds
fold,steps,out=sys.argv[1],int(sys.argv[2]),sys.argv[3]; H=B.H; NC=7; names=B.names
def init(key):
    p=B.init(key); k=jax.random.PRNGKey(9); w=jax.random.normal(k,(1,H,2+NC))*.1; p[-1]=(w,jnp.concatenate([jnp.array([0.,-2.]),jnp.zeros(NC)])); return p
tr=[i for i in range(len(names)) if fold=='all' or i%4!=int(fold)]
X={};Y={};WL={}
for i,n in enumerate(names):
    X[i]=B.norm(np.load('f/'+n+'.npy')); v,o=B.labels(n,len(X[i])); w=feat.words(n)[0]; c=np.full(len(v),-1,np.int32); WL[i]=[]
    for a,b,e,t in w:
        ks=kinds(t); a,b=round(a/feat.HOP),min(len(v),round(b/feat.HOP)); m=b-a
        if m<=0 or len(ks)>m: continue
        WL[i].append((a,b,ks)); c[a:b]=np.array(ks)[np.arange(m)*len(ks)//m]
    Y[i]=[v,o,c]
rng=np.random.default_rng(1); L=600;BS=16
def batch():
    r=[[],[],[],[]]
    for _ in range(BS):
        i=tr[rng.integers(len(tr))]; a=rng.integers(0,max(1,len(X[i])-L)); x=X[i][a:a+L].copy(); ys=[q[a:a+L] for q in Y[i]]
        if len(x)<L: q=L-len(x); x=np.pad(x,((0,q),(0,0)),mode='edge'); ys=[np.pad(ys[0],(0,q)),np.pad(ys[1],(0,q)),np.pad(ys[2],(0,q),constant_values=-1)]
        z=np.linspace(-1,1,40); x[:,:40]+=(rng.normal()*.25*z+rng.normal()*.2*(z*z-.33)+rng.normal()*.15)
        if rng.random()<.2: x[:,40:]=x[:,40:].min()
        elif rng.random()<.5: x[:,40:]+=rng.normal()*.5
        if rng.random()<.4: m=rng.integers(0,34); x[:,m:m+rng.integers(1,7)]=0
        for q,w in zip(r,[x]+ys): q.append(w)
    return [np.stack(q) for q in r]
def loss(p,x,v,o,c,k):
    y=B.net(p,x,k); a=optax.sigmoid_binary_cross_entropy(y[...,0],v*.96+.02).mean(); b=(optax.sigmoid_binary_cross_entropy(y[...,1],o)*(1+3*o)).mean()
    lp=jax.nn.log_softmax(y[...,2:]); m=c>=0; ce=-(jnp.take_along_axis(lp,jnp.maximum(c,0)[...,None],-1)[...,0]*m).sum()/m.sum(); return a+b+.6*ce
f=jax.jit(B.net)
def again(p):  # where in each word is each sound?
    for i in tr:
        y=np.array(jax.nn.log_softmax(f(p,X[i][None])[0][:,2:])); c=Y[i][2]
        for a,b,ks in WL[i]:
            e=y[a:b][:,ks]; n,m=e.shape; s=np.full((n,m),-1e9); bk=np.zeros((n,m),bool); s[0,0]=e[0,0]
            for t in range(1,n):
                mv=np.concatenate([[-1e9],s[t-1,:-1]]); bk[t]=mv>s[t-1]; s[t]=np.maximum(mv,s[t-1])+e[t]
            j=m-1; 
            for t in range(n-1,-1,-1): c[a+t]=ks[j]; j-=int(bk[t,j])
p=init(jax.random.PRNGKey(0)); sch=optax.cosine_onecycle_schedule(steps,4e-3); opt=optax.chain(optax.clip_by_global_norm(1.),optax.adamw(sch,weight_decay=2e-3)); st=opt.init(p)
@jax.jit
def step(p,st,x,v,o,c,k): l,g=jax.value_and_grad(loss)(p,x,v,o,c,k); u,st=opt.update(g,st,p); return optax.apply_updates(p,u),st,l
t0=time.time()
for n in range(steps):
    if n in (steps*35//100,steps*6//10,steps*8//10): again(p)
    p,st,l=step(p,st,*batch(),jax.random.PRNGKey(n))
pickle.dump([(np.array(a),np.array(b)) for a,b in p],open(out,'wb'))
bce=lambda q,y:-(y*np.log(np.clip(q,1e-4,1))+(1-y)*np.log(np.clip(1-q,1e-4,1))); A=[]
if fold!='all':
    for i,n in enumerate(names):
        if i%4==int(fold):
            y=np.array(f(p,X[i][None])[0]); np.save(os.environ.get('P','p2')+'/'+n+'.npy',y.astype(np.float32)); q=1/(1+np.exp(-y)); c=Y[i][2]; m=c>=0
            A.append((((q[:,0]>.5)==(Y[i][0]>.5)).mean(),bce(q[:,0],Y[i][0]).mean(),(bce(q[:,1],Y[i][1])*(1+3*Y[i][1])).mean(),(y[m,2:].argmax(1)==c[m]).mean()))
    print('fold',fold,'voice right, voice loss, word loss, sound right (even spread)',np.mean(A,0).round(4),round(time.time()-t0),'s',sum(a.size+b.size for a,b in p))
