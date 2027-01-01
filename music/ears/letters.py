import re,unicodedata
# 0 a  1 e i y  2 o u  3 s z sh ch j x  4 p t k b d g  5 m n l r v w  6 h f
def kinds(w):
    w=unicodedata.normalize('NFD',w.lower().replace('ß','ss').replace('œ','oe').replace('æ','ae').replace('ñ','n')); w=''.join(c for c in w if c.isalpha() and not unicodedata.combining(c))
    w=re.sub(r'tch|sch|ch|sh|th(?=s)','S',w); w=w.replace('th','D').replace('ph','f').replace('qu','k').replace('ck','k'); w=re.sub(r'c(?=[eiy])','s',w); w=re.sub(r'ng\b','n',w)
    o=[]
    for c in w:
        k=next((i for i,g in enumerate(['a','eiy','ou','szxSj','ptkbdgcqD','mnlrvw','hf']) if c in g),None)
        if k is not None and (not o or o[-1]!=k): o.append(k)
    return o or [5]
