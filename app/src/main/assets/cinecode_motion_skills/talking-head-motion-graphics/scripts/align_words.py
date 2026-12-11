"""align_words.py <segs.json> <parakeet.json> <audio16k.wav> <words.json>   ->   [["word", seconds], ...]

segs.json = [[start, end, "text of this segment in Roman script", {optional pins}], ...]
  - start/end: speech segment bounds (take them from whisper_segments.py; split further at the creator's cuts)
  - text: what is said, one token per spoken word, Roman script (Hinglish as "aapko sirf ek PDF banana hai")
  - pins: {"word#occurrence": seconds} for words you verified by probing, e.g. {"lakh#1": 96.97}

How a word gets its time, per segment:
  1. words are spread over the segment's syllable nuclei (energy peaks), proportional to syllable counts;
  2. a DP matches words to Parakeet anchors (same/similar spelling, within 1.6 s) and warps the spread onto them
     (anchor time - 0.05 s: Parakeet stamps slightly after the onset);
  3. pins override everything; the first word sits on the segment's energy onset, the last near its offset.
Prints the indexed list "i:word@time" - those indices are what the edit refers to.
Accuracy: anchored/pinned words ~+-0.05 s, words between two close anchors ~+-0.1 s, long unanchored
stretches can drift 0.2-0.4 s -> shorten segments or probe + pin the cue words there."""
import soundfile as sf, numpy as np, json, re, sys
SEG=json.load(open(sys.argv[1])); PKr=json.load(open(sys.argv[2])); a,sr=sf.read(sys.argv[3])
def nz(w): return re.sub(r'[^a-z0-9]','',w.lower())
# merge duplicate parakeet hits (same word within 0.15s) -> median
PK=[]
for w in PKr:
    k=nz(w['w'])
    if not k: continue
    if PK and PK[-1][0]==k and abs(PK[-1][2][-1]-w['t'])<0.15: PK[-1][2].append(w['t'])
    else: PK.append([k,0,[w['t']]])
PK=[(k,float(np.median(ts)),len(ts)) for k,_,ts in PK]
def syl(w):
    w=nz(w); n=len(re.findall(r'[aeiouy]+',w))
    if w.endswith('e') and n>1 and not w.endswith(('ee','ye','ie')): n-=1
    if re.fullmatch(r'\d+',w): n=max(1,len(w))
    return max(1,n)
def nuclei(s,e):
    h=int(sr*0.01); t=np.arange(s,e,0.01)
    d=np.array([20*np.log10(np.sqrt(np.mean(a[int(x*sr):int(x*sr)+h]**2))+1e-6) for x in t])
    ds=np.convolve(d,np.ones(7)/7,'same'); thr=np.max(ds)-24; pk=[]
    for i in range(6,len(ds)-6):
        if ds[i]>=thr and ds[i]==max(ds[i-6:i+7]) and (not pk or t[i]-pk[-1]>0.09): pk.append(t[i])
    return pk or [s]
def lev(x,y):
    if not x or not y: return 0
    m=[[0]*(len(y)+1) for _ in range(len(x)+1)]
    for i in range(len(x)+1): m[i][0]=i
    for j in range(len(y)+1): m[0][j]=j
    for i in range(1,len(x)+1):
        for j in range(1,len(y)+1): m[i][j]=min(m[i-1][j]+1,m[i][j-1]+1,m[i-1][j-1]+(x[i-1]!=y[j-1]))
    return 1-m[-1][-1]/max(len(x),len(y))
def sim(k,p):
    if k==p: return 1.0
    n=min(len(k),len(p),4)
    if n>=3 and k[:n]==p[:n]: return 0.8
    if min(len(k),len(p))>=3 and (k in p or p in k): return 0.7
    return 0
out=[]
for sg in SEG:
    s,e,txt=sg[0],sg[1],sg[2]; pins=sg[3] if len(sg)>3 else {}
    words=txt.split(); sy=[syl(w) for w in words]
    pk=nuclei(s,e); S=sum(sy); cum=0; loc=[]
    for w,n in zip(words,sy):
        idx=cum*len(pk)/S; i0=int(idx); fr_=idx-i0
        tp=pk[min(i0,len(pk)-1)] if i0>=len(pk)-1 else pk[i0]+(pk[i0+1]-pk[i0])*fr_
        loc.append(max(s,tp-0.09)); cum+=n
    h=int(sr*0.01); en=[20*np.log10(np.sqrt(np.mean(a[int(x*sr):int(x*sr)+h]**2))+1e-6) for x in np.arange(s,e,0.01)]
    mx=max(en); on=s+next(i for i,v in enumerate(en) if v>mx-28)*0.01
    anc=[(0,on)]
    off_=s+max(i for i,v in enumerate(en) if v>mx-28)*0.01
    cand=[(i,p,t) for i,(p,t,cnt) in enumerate(PK) if s-0.05<=t<=e]
    nW,nP=len(words),len(cand)
    sc=[[0.0]*(nP+1) for _ in range(nW+1)]; bk=[[None]*(nP+1) for _ in range(nW+1)]
    for i in range(1,nW+1):
        k=nz(words[i-1])
        for j in range(1,nP+1):
            best=(sc[i-1][j],'u'); 
            if sc[i][j-1]>best[0]: best=(sc[i][j-1],'l')
            p,t=cand[j-1][1],cand[j-1][2]
            r=lev(k,p) if (len(k)>=3 or k in ('ai','10')) and abs(t-loc[i-1])<1.6 else 0
            if r>=0.5 and sc[i-1][j-1]+r>best[0]: best=(sc[i-1][j-1]+r,'d')
            sc[i][j],bk[i][j]=best
    i,j=nW,nP; pairs=[]
    while i>0 and j>0:
        b=bk[i][j]
        if b=='d': pairs.append((i-1,cand[j-1][2]-0.05)); i-=1; j-=1
        elif b=='u': i-=1
        else: j-=1
    pairs.sort()
    for x in pairs: print('  anchor',words[x[0]],'->',round(x[1],2),file=sys.stderr)
    pj={}
    for key,tv in pins.items():
        nm,_,occ=key.partition('#'); occ=int(occ or 1); c=0
        for j,w in enumerate(words):
            if nz(w)==nz(nm):
                c+=1
                if c==occ: pj[j]=tv; break
    anc=[x for x in anc if x[0] not in pj]+[(j,tv) for j,tv in pj.items()]
    anc+= [x for x in pairs if x[0]>0 and x[0] not in pj and all(abs(x[0]-j)>1 or (x[1]-tv)*(x[0]-j)>0 for j,tv in pj.items())]
    if nW>1 and all(x[0]!=nW-1 for x in anc): anc.append((nW-1,off_-0.08-0.16*sy[-1]))
    good=[]
    pinned=set(pj)
    anc=sorted(anc,key=lambda x:(x[0] not in pinned and x[0]!=0, x[0]))
    tmp=[]
    for x in anc:
        if all((x[1]-y[1])*(x[0]-y[0])>0 for y in tmp if y[0]!=x[0]) and all(y[0]!=x[0] for y in tmp): tmp.append(x)
    anc=sorted(tmp)
    for x in sorted(anc):
        if all(x[1]>y[1]+0.05*(x[0]-y[0]) for y in good): good.append(x)
    if good:
        js=[x[0] for x in good]; off=[x[1]-loc[x[0]] for x in good]
        loc=[loc[j]+np.interp(j,js,off) for j in range(len(words))]
    for w,t in zip(words,loc): out.append([w,round(min(e-0.08,max(s,t)),3)])
for j in range(1,len(out)):
    if out[j][1]<out[j-1][1]+0.06: out[j][1]=round(out[j-1][1]+0.06,3)
json.dump(out,open(sys.argv[4],'w'))
print(' | '.join(f"{i}:{w}@{t}" for i,(w,t) in enumerate(out)))
