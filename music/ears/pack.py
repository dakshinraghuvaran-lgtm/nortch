import pickle,sys,numpy as np,struct
p=pickle.load(open(sys.argv[1],'rb')); out=b''
for w,b in p:
    h=w.shape[2]; by=np.abs(w).reshape(-1,h).max(0)/127; out+=b''.join(struct.pack('<ff',by[o],b[o]) for o in range(h)); out+=np.round(w/by).astype(np.int8).tobytes()
open(sys.argv[2],'wb').write(out); print(len(out))
