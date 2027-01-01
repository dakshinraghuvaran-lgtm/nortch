# A tiny listener: is somebody singing, and does a word begin here? train.py FOLD|all STEPS OUT
import os,sys; os.environ['XLA_FLAGS']='--xla_cpu_multi_thread_eigen=false intra_op_parallelism_threads=1'
import numpy as np, jax, jax.numpy as jnp, optax, feat, time, pickle
fold,steps,out=sys.argv[1],int(sys.argv[2]),sys.argv[3]
H=int(os.environ.get('H','28')); DIL=[int(v) for v in os.environ.get('DIL','1,2,4,8,16').split(',')]; K=5; KEEP=float(os.environ.get('KEEP','.88')); WD=float(os.environ.get('WD','2e-3'))
S=feat.songs(); names=[s['Filepath'][:-4] for s in S]
def norm(x):
    x=x.astype(np.float32); m=x[:,:40]; top=np.percentile(m.mean(1),90); x=np.maximum(x,top-9)  # (quiet is quiet)
    mu=x.mean(0); mu[40:]=mu[40:]*0+x[:,:40].mean()  # what's beside the middle is told against the middle
    return (x-mu)/3
def labels(n,T):
    v=np.zeros(T,np.float32); o=np.zeros(T,np.float32); t=np.arange(T)*feat.HOP
    for a,b,e,w in feat.words(n)[0]:
        v[max(0,round(a/feat.HOP)):max(0,round(b/feat.HOP))]=1
        i=round(a/feat.HOP); k=np.arange(max(0,i-6),min(T,i+7)); o[k]=np.maximum(o[k],np.exp(-.5*((t[k]-a)/.035)**2))
    return v,o
def init(key):
    p=[];c=feat.NM+feat.NS
    for d in DIL: key,k=jax.random.split(key); p.append((jax.random.normal(k,(K,c,H))*np.sqrt(2/(K*c)),jnp.zeros(H))); c=H
    key,k=jax.random.split(key); p.append((jax.random.normal(k,(1,c,2))*.1,jnp.array([0.,-2.]))); return p
def net(p,x,drop=None):
    for i,((w,b),d) in enumerate(zip(p[:-1],DIL)):
        y=jax.lax.conv_general_dilated(x,w,(1,),'SAME',rhs_dilation=(d,),dimension_numbers=('NWC','WIO','NWC'))+b
        y=jax.nn.relu(y); x=y if i==0 else x+y
        if drop is not None: k=jax.random.fold_in(drop,i); x=x*jax.random.bernoulli(k,KEEP,(x.shape[0],1,x.shape[2]))/KEEP
    w,b=p[-1]; return jnp.einsum('btc,co->bto',x,w[0])+b
if __name__=='__main__':
    tr=[i for i in range(len(names)) if fold=='all' or i%4!=int(fold)]
    X={};Y={}
    for i in range(len(names)): x=norm(np.load('f/'+names[i]+'.npy')); X[i]=x; Y[i]=labels(names[i],len(x))
    L=600;B=16;rng=np.random.default_rng(1)
    def batch():
        xs=[];vs=[];os_=[]
        for _ in range(B):
            i=tr[rng.integers(len(tr))]; a=rng.integers(0,max(1,len(X[i])-L)); x=X[i][a:a+L].copy(); v=Y[i][0][a:a+L]; o=Y[i][1][a:a+L]
            if len(x)<L: q=L-len(x); x=np.pad(x,((0,q),(0,0)),mode='edge'); v=np.pad(v,(0,q)); o=np.pad(o,(0,q))
            z=np.linspace(-1,1,40); x[:,:40]+=(rng.normal()*.25*z+rng.normal()*.2*(z*z-.33)+rng.normal()*.15)
            if rng.random()<.2: x[:,40:]=x[:,40:].min()
            elif rng.random()<.5: x[:,40:]+=rng.normal()*.5
            if rng.random()<.4: m=rng.integers(0,34); x[:,m:m+rng.integers(1,7)]=0
            xs.append(x);vs.append(v);os_.append(o)
        return np.stack(xs),np.stack(vs),np.stack(os_)
    def loss(p,x,v,o,k):
        y=net(p,x,k); a=optax.sigmoid_binary_cross_entropy(y[...,0],v*.96+.02); b=optax.sigmoid_binary_cross_entropy(y[...,1],o)*(1+3*o)
        return a.mean()+b.mean()
    p=init(jax.random.PRNGKey(0)); sch=optax.cosine_onecycle_schedule(steps,4e-3); opt=optax.chain(optax.clip_by_global_norm(1.),optax.adamw(sch,weight_decay=WD)); st=opt.init(p)
    @jax.jit
    def step(p,st,x,v,o,k): l,g=jax.value_and_grad(loss)(p,x,v,o,k); u,st=opt.update(g,st,p); return optax.apply_updates(p,u),st,l
    f=jax.jit(net); t0=time.time(); run=0
    for n in range(steps):
        p,st,l=step(p,st,*batch(),jax.random.PRNGKey(n)); run+=float(l)
        if (n+1)%(steps//4)==0: print(fold,n+1,round(run/(steps//4),4),round(time.time()-t0),'s',flush=True); run=0
    pickle.dump([(np.array(a),np.array(b)) for a,b in p],open(out,'wb'))
    if fold!='all':
        acc=[]; bv=[]; bo=[]; bce=lambda q,y:-(y*np.log(np.clip(q,1e-4,1))+(1-y)*np.log(np.clip(1-q,1e-4,1)))
        for i in range(len(names)):
            if i%4==int(fold):
                y=np.array(jax.nn.sigmoid(f(p,X[i][None])[0])); np.save(os.environ.get('P','p')+'/'+names[i]+'.npy',y.astype(np.float32)); acc.append(((y[:,0]>.5)==(Y[i][0]>.5)).mean()); bv.append(bce(y[:,0],Y[i][0]).mean()); bo.append((bce(y[:,1],Y[i][1])*(1+3*Y[i][1])).mean())
        print('fold',fold,'heard right',round(float(np.mean(acc)),3),'worst',round(float(min(acc)),3),'voice loss',round(float(np.mean(bv)),4),'word loss',round(float(np.mean(bo)),4),'numbers',sum(a.size+b.size for a,b in p))
