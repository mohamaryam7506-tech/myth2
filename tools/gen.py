# Builds all Myth monster models, textures and item icons. Runs automatically during the Gradle build.
import json, math, os, random, struct, zlib
ROOT=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','src','main','resources')
A=os.path.join(ROOT,'assets','myth')
for d in ('items','models/item','textures/item'): os.makedirs(os.path.join(A,d),exist_ok=True)
BK,DK,MD=(34,28,40),(20,16,26),(58,46,64)
BONE=(196,188,168); RED=(255,40,40); PUR=(190,70,255); ORG=(255,120,20); CYN=(90,230,255); GRN=(140,255,90)
GLOW={RED,PUR,ORG,CYN,GRN}
def C(a,b,r0,r1,c): return (a,b,r0,r1,c)
def chain(pts,rads,c): return [(pts[i],pts[i+1],rads[i],rads[i+1],c) for i in range(len(pts)-1)]
def rot(parts,pivot,angles):
    def f(p):
        x,y,z=(p[i]-pivot[i] for i in range(3))
        ax,ay,az=(math.radians(a) for a in angles)
        y,z=y*math.cos(ax)+z*math.sin(ax), z*math.cos(ax)-y*math.sin(ax)
        x,z=x*math.cos(ay)+z*math.sin(ay), z*math.cos(ay)-x*math.sin(ay)
        x,y=x*math.cos(az)-y*math.sin(az), x*math.sin(az)+y*math.cos(az)
        return (x+pivot[0],y+pivot[1],z+pivot[2])
    return [(f(p[0]),f(p[1]))+p[2:] for p in parts]
def mir(parts): return [((-p[0][0],)+p[0][1:],(-p[1][0],)+p[1][1:])+p[2:] for p in parts]
# ---------- animation helpers ----------
def S(frame): return {'walk1':1,'walk1h':.5,'walk2h':-.5,'walk2':-1}.get(frame,0)
def look(frame): return {'lookl':30,'lookr':-30}.get(frame,0)
def legs(x,c,k,top=19,claw=BONE):
    return chain([(x,top,0),(x*1.8,11,4),(x*1.6,5,-2),(x*1.9,1,2)],[2.8*k,2*k,1.3*k,1.4*k],c)+[C((x*1.9,1,2),(x*1.9,0,6),1.3*k,.5,claw)]
def claws(h,c=BONE): return [s for dx in(-2,0,2) for s in chain([h,(h[0]+dx,h[1]-5,h[2]+3),(h[0]+dx*1.2,h[1]-9,h[2]+4)],[1.1,.85,.4],c)]
def biped(frame,body,head,arm,leg,pivot_neck,shoulder,hip,extra_r=(),static=()):
    s=S(frame); a_r,a_l=-26*s,26*s
    if frame=='attack': a_r,a_l=75,40
    if frame=='grab': a_r=a_l=150
    if frame=='slam': a_r=a_l=45
    P=list(body)+list(static)+rot(head,pivot_neck,(0,look(frame),0))
    for side,a,ls in ((1,a_r,30*s),(-1,a_l,-30*s)):
        arms=rot(arm+(list(extra_r) if side>0 else []),shoulder,(a,0,0)); lg=rot(leg,hip,(ls,0,0))
        P+=arms+lg if side>0 else mir(arms+lg)
    return P
# ---------- monsters ----------
def demon(f):
    body=[C((0,19,0),(0,25,1),3.6,3,DK),C((0,24,1),(0,33,3),3.4,6.4,BK),C((-5,33,2),(5,33,2),3.9,3.9,BK),C((0,27,6),(0,32,8),1,1.4,RED),C((0,33,8),(0,34,8.4),.8,.8,RED)]
    for i,y in enumerate((27,30,33)): body.append(C((0,y,-1-i),(0,y+3,-6-i*1.5),1.4,.5,BONE))
    head=[C((0,34,3),(0,38,6),2.8,2.2,DK),C((0,39,6),(0,42,7.5),3.5,3,BONE),C((0,38,8),(0,36.5,9.5),2.2,1.1,BONE)]
    for x in(1,-1):
        head+=[C((x*1.6,40.5,9.4),(x*1.9,40.5,10),1.1,1.1,RED),C((x*1.1,37.5,9.4),(x*1.1,35,10.4),.6,.3,BONE)]
        head+=chain([(x*2.5,42,6),(x*8,46,5),(x*12,50,6),(x*12,56,10)],[2,1.6,1.1,.4],BONE)
    arm=[C((6,34,2),(12,27,1),3.2,2.2,BK),C((12,27,1),(13,17,5),2.6,1.6,MD),C((6,35,1),(9,40,-2),1.4,.4,BONE)]+claws((13,17,5))
    leg=[s for s in legs(3,BK,1.05) ]
    return biped(f,body,head,arm,leg,(0,34,3),(6,34,2),(3,20,0))
def armor(f):
    ST,SL=(70,78,92),(120,132,148)
    body=[C((0,19,0),(0,24,0),3,2.7,DK),C((0,24,0),(0,32,1),3,5.4,ST),C((-4,32,1),(4,32,1),3.3,3.3,ST),C((0,28,6),(0,30,6),1.1,1.1,CYN)]
    head=[C((0,37,1),(0,41,1.5),3.2,2.8,SL),C((-1.5,39,4.2),(1.5,39,4.2),.8,.8,CYN)]+chain([(0,43,1),(0,46,-2),(0,43,-8)],[1.1,1.7,.5],CYN)
    arm=[C((6,33,1),(9,33,1),3.7,3.1,SL),C((9,35,1),(13,41,0),1.5,.4,BONE),C((7,32,1),(10,25,1),2.1,1.7,DK),C((10,25,1),(11,18,4),2.3,1.7,ST),C((11,17,5),(11,16,5),1.9,1.9,DK)]
    sword=chain([(11,16,5),(13,25,14),(15,34,21)],[1.2,1.6,.5],CYN)+[C((8,17,8),(14,19,5),.9,.9,SL)]
    return biped(f,body,head,arm,legs(3,ST,1.05),(0,36,1),(7,32,1),(3,20,0),extra_r=sword)
def magma(f):
    RK,RD=(70,22,20),(110,32,24)
    body=[C((0,16,0),(0,23,1),4.8,4.2,RK),C((0,23,1),(0,33,3),4.4,8.2,RD),C((-7,33,2),(7,33,2),5.2,5.2,RK),C((0,25,8),(0,32,10),1.3,2,ORG),
          C((-5,30,8),(-2,33,9.5),.9,.9,ORG),C((5,29,8),(2,26,8),.9,.9,ORG),C((0,35,10),(0,34.6,10.5),1.8,1.8,ORG)]
    for y,z in((38,-4),(33,-6),(28,-5)): body.append(C((0,y,z),(0,y+7,z-6),2.1,.5,ORG))
    head=[C((0,37,5),(0,40,8),3.6,3,RK),C((0,38,10),(0,36,11),2,1.4,DK)]
    for x in(1,-1):
        head+=[C((x*1.7,40,10.8),(x*2,40,11.4),1.1,1.1,ORG)]+chain([(x*2.5,42,7),(x*8,45,6),(x*12,44,11),(x*11,42,16)],[1.9,1.7,1.1,.5],DK)
    arm=chain([(10,33,2),(17,24,2),(18,12,6)],[4.8,3.5,3.9],RD)+[C((18,12,6),(18,8,8),4.5,3.5,RK),C((17,22,5.8),(18,14,9.4),1,1,ORG)]
    for dx in(-2.5,0,2.5): arm.append(C((18+dx,8,9),(18+dx,2,12),1.4,.5,DK))
    leg=chain([(4,17,0),(8,10,3),(7.5,3,-1),(8,2,4)],[4.2,3.4,2.7,2.7],RK)
    return biped(f,body,head,arm,leg,(0,36,4),(10,33,2),(4,17,0))
def warrior(f):
    CL=(44,34,52)
    body=[C((0,19,0),(0,30,1),2.5,4.2,CL),C((-4,30,1),(4,30,1),2.5,2.5,CL),C((0,25,4.5),(0,29,5),.9,1.1,GRN)]+chain([(0,31,-2),(0,18,-7),(0,8,-9)],[3.6,3.1,1.1],CL)
    head=[C((0,35,1.5),(0,37,2),3.5,3.1,DK),C((0,34.5,3.8),(0,36,4.3),2.1,2.1,BONE)]+chain([(0,38,0),(0,41,-4),(0,38,-8)],[2.9,1.7,.5],DK)
    head+=[C((x*1.2,36,6),(x*1.4,36,6.5),.8,.8,GRN) for x in(1,-1)]
    arm=[C((4,31,1),(9,24,2),1.8,1.4,BK),C((9,24,2),(10,18,6),1.6,1.3,BONE)]
    scythe=[C((10,12,5),(13,44,4),.9,.9,(110,76,50))]+chain([(13,44,4),(19,46,6),(23,41,8),(23,33,9)],[1.6,2,1.3,.5],GRN)
    return biped(f,body,head,arm,legs(2.4,BK,.8),(0,33,1),(5,30,1),(2.4,19,0),extra_r=scythe)
def golem(f):
    SN,SD=(60,84,130),(32,46,80)
    body=[C((0,18,0),(0,23,1),3.8,3.6,SD),C((0,24,1),(0,31,2),3.8,6.6,SN),C((0,29,8.5),(0,30,8.5),2,2,CYN)]
    head=[C((0,36,3),(0,39,4),3,2.6,SN),C((-1.4,38,6.4),(1.4,38,6.4),.9,.9,CYN)]
    arm=[C((7,32,2),(9,33,2),4.2,3.8,SD)]+chain([(8,35,1),(12,42,-1),(11,46,1)],[2.1,1.3,.5],CYN)+chain([(9,31,2),(13,22,2),(14,14,5)],[2.7,2.3,3.1],SN)
    arm+=[C((14,13,5),(14,10,7),3.5,3.1,SD)]+chain([(14,22,5),(15.5,18,7),(13,16,8),(15,12,10)],[.8,.8,.8,.7],CYN)
    return biped(f,body,head,arm,legs(3.2,SD,1.2),(0,35,3),(8,32,2),(3.2,19,0))
def spirit(f):
    WD,LF=(94,66,42),(58,130,54)
    body=chain([(0,17,0),(0,25,1),(0,31,2)],[2.5,2.9,3.9],WD)+[C((0,27,4),(0,29,4.5),1.4,1.4,GRN),C((0,30,-2),(0,34,-3),4,3,LF)]
    head=[C((0,35,3),(0,37,4),2.8,2.4,BONE)]
    for x in(1,-1):
        head+=[C((x*1.2,36.5,5.8),(x*1.4,36.5,6.2),.8,.8,GRN)]+chain([(x*2,38,3),(x*6,43,2),(x*7,48,3)],[1.3,.9,.4],BONE)+chain([(x*6,43,2),(x*11,45,1)],[.8,.4],BONE)
    arm=[C((4,32,1),(6,33,0),3.1,2.5,LF)]+chain([(4,31,2),(10,24,2),(11,17,5)],[1.9,1.4,1.5],WD)+claws((11,17,5),WD)
    return biped(f,body,head,arm,legs(2.4,WD,.85,claw=WD),(0,34,3),(5,31,2),(2.4,19,0))
def quad(f,glow,crest,ice=False):
    s=S(f)
    body=[C((0,16,-9),(0,17,0),3.7,4.1,BK),C((0,17,0),(0,19,6),4.1,5.5,BK),C((0,19,7),(0,22,12),3.7,2.9,DK)]
    for z,h in((7,crest),(3,crest-1),(-1,crest-2),(-5,crest-3)):
        body.append(C((0,21,z),(0,22+h,z-(1 if ice else 5)),1.8 if ice else 1.5,.4,glow))
    head=[C((0,22,13),(0,22,17),3.4,2.7,BK),C((0,22.5,17),(0,21.5,23),2,1.2,BK),C((0,19,16),(0,17 if f not in('attack','strike') else 15,21),1.6,.8,DK)]
    for x in(1,-1):
        head+=[C((x*1.8,23.4,16.6),(x*2,23.4,17.4),1.1,1.1,glow),C((x*2.4,24,13),(x*4.5,31,10),1.5,.4,DK)]
        for px,y,z in((1.1,21,23),(1.3,21.3,20.5)): head.append(C((x*px,y,z),(x*px,y-2.4,z+.3),.7,.3,BONE))
    P=body+rot(head,(0,20,11),(0,look(f),0))
    tail=chain([(0,17,-10),(0,20,-16),(0,19,-22),(0,23,-26)],[2.5,2,1.4,.5],DK)+chain([(0,19,-22),(0,23,-26),(0,29,-27)],[1.3,1.5,.4],glow)
    P+=rot(tail,(0,17,-10),(0,18*s,0))
    front=chain([(3.8,18,5),(6,10,3),(5.6,4,6),(6,1,8)],[3,1.9,1.4,1.6],BK)+[C((x,1,9),(x,0,12),.7,.3,glow) for x in(4.6,7.4)]
    back=chain([(3.2,16,-8),(5.6,10,-4),(5,5.5,-11),(5.6,1,-8)],[3,1.9,1.2,1.5],BK)+[C((x-.6,1,-7),(x-.6,0,-4),.7,.3,BONE) for x in(4.6,7.4)]
    fr,fl=28*s,-28*s
    if f=='attack': fr=95
    if f=='strike': fr=40
    P+=rot(front,(3.8,18,5),(fr,0,0))+mir(rot(front,(3.8,18,5),(fl,0,0)))
    P+=rot(back,(3.2,16,-8),(-28*s,0,0))+mir(rot(back,(3.2,16,-8),(28*s,0,0)))
    return P
def merged(f):
    P=quad(f,PUR,10)
    for x in(1,-1):
        P+=chain([(x*5,21,3),(x*10,29,-2),(x*9,34,-8)],[2.2,1.4,.4],PUR)
        P+=chain([(x*2.5,25,16),(x*6,29,17),(x*7,34,15)],[1.3,.9,.4],BONE)
    return P
def rabbit(f):
    s=S(f)
    body=[C((0,8,-5),(0,10,2),5.6,4.1,BK),C((0,11,3),(0,15,6),3.1,2.9,DK),C((0,9,-10),(0,11,-11),2.1,1.1,PUR)]
    head=[C((0,16,6),(0,15,11),3.5,1.8,BK),C((0,18,7),(0,24,9),1.1,.4,BONE)]
    for x in(1,-1):
        head+=[C((x*2,17,9),(x*2.2,17,9.6),1.1,1.1,RED),C((x*.8,14,11),(x*.8,11.5,11.6),.65,.4,BONE)]+chain([(x*2,18,4),(x*3.8,25,1),(x*4.6,32,-4),(x*4,35,-9)],[1.6,1.9,1.3,.5],DK)
    P=body+rot(head,(0,13,5),(40 if f=='attack' else 0,look(f),0))
    front=chain([(3,9,3),(4,4,6),(4,1,8)],[1.9,1.2,1.3],BK)+[C((x,1,9),(x,0,11.5),.6,.3,BONE) for x in(3,5.4)]
    back=chain([(4,8,-6),(7,7,0),(6,2,-7),(6,1,2)],[3.1,2.1,1.3,1.1],BK)
    for side in(1,-1):
        g=rot(front,(3,9,3),(35*s,0,0))+rot(back,(4,8,-6),(-35*s,0,0))
        P+=g if side>0 else mir(g)
    return P
def flap(f): return {'walk1':35,'walk1h':18,'walk2h':-18,'walk2':-35,'fly':0,'attack':30}.get(f,0)
def bird(f):
    ground=f in('idle','lookl','lookr')
    body=[C((0,18,-6),(0,21,4),3.4,5,BK),C((0,23,5),(0,29,9),2.7,2.2,DK)]
    head=[C((0,31,9),(0,31,12),3.3,2.7,BONE),C((0,30.5,13),(0,28,20),1.7,.5,(225,180,60))]
    for x in(1,-1): head+=[C((x*2.4,32,11),(x*2.7,32,11.8),1,1,CYN)]+chain([(x*1.5,33,9),(x*3,38,4),(x*3.5,39,-2)],[1.1,.8,.4],CYN)
    wing=chain([(3,23,1),(13,32,-2),(23,33,-4)],[2.5,1.8,1.2],BK)
    for i,(a,t) in enumerate((((8,28,-1),(12,13,-5)),((13,32,-2),(19,15,-6)),((18,33,-3),(27,19,-7)),((23,33,-4),(34,25,-8)),((23,33,-4),(35,34,-8)))):
        wing+=chain([a,t],[2.4,.6],MD if i%2 else DK)+[C(t,(t[0]+1.2,t[1]-2.5,t[2]),.8,.3,CYN)]
    if ground: wing=rot(wing,(3,23,1),(0,55,-48))
    else: wing=rot(wing,(3,23,1),(0,0,flap(f)))
    leg=chain([(2,17,-2),(3.5,10,1),(3.5,3,0)],[1.9,1.1,.9],BONE)+[C((3.5,3,0),(3.5+d,0,4),.75,.3,BONE) for d in(-1.5,1.5)]
    if not ground: leg=rot(leg,(2,17,-2),(-70 if f!='attack' else 45,0,0))
    tail=chain([(2,16,-12),(4,9,-19),(3,7,-26)],[1.1,.8,.4],CYN)+chain([(0,18,-7),(0,14,-14),(0,13,-20)],[2.7,1.7,.6],DK)
    return body+rot(head,(0,27,7),(0,look(f),0))+wing+mir(wing)+leg+mir(leg)+tail+mir(tail)
def dragon(f):
    s=S(f)
    body=[C((0,16,-8),(0,22,4),4.7,5.7,BK),C((0,20,7),(0,30,12),1.4,1.4,ORG)]+chain([(0,22,5),(0,29,10),(0,36,9)],[4.1,3.1,2.5],BK)
    for z in(-6,-1,4): body.append(C((0,21,z),(0,28,z-4),1.2,.4,BONE))
    neck=chain([(0,36,9),(0,39,14)],[2.5,2.7],BK)+[C((0,39,14),(0,38,23),2.7,1.4,BK),C((0,36.5,15),(0,32 if f=='attack' else 34,21),1.7,.8,DK),C((0,36,17),(0,36,20),.9,.9,ORG)]
    for x in(1,-1): neck+=[C((x*1.7,40,17),(x*2,40,18),1,1,ORG)]+chain([(x*1.8,41,13),(x*4,46,8),(x*5,47,2)],[1.3,.9,.4],BONE)
    tail=chain([(0,16,-9),(0,11,-18),(0,7,-22),(6,5,-24),(12,8,-21)],[3.6,2.7,1.9,1.2,.5],BK)
    wing=chain([(4,25,2),(14,38,-3),(24,44,-6)],[2.2,1.6,1],MD)
    tips=[(33,36,-9),(30,25,-9),(21,19,-8)]
    for t in tips: wing+=chain([(24,44,-6),t],[1,.5],MD)
    for a,b,c in(((4,25,2),(14,38,-3),(8,17,-6)),((14,38,-3),(8,17,-6),(21,19,-8)),((14,38,-3),(24,44,-6),(21,19,-8)),((24,44,-6),(30,25,-9),(21,19,-8)),((24,44,-6),(33,36,-9),(30,25,-9))):
        for i in range(11):
            u=i/10; p=tuple(a[k]+(b[k]-a[k])*u for k in range(3)); q=tuple(a[k]+(c[k]-a[k])*u for k in range(3))
            wing.append(C(p,q,.8,.8,(96,28,34)))
    wing=rot(wing,(4,25,2),(0,0,flap(f)*.7))
    leg=chain([(3,16,-4),(7,9,0),(7,3,-5),(7.5,1,-1)],[3.1,1.9,1.2,1.5],DK)+[C((x,1,0),(x,0,4),.75,.3,BONE) for x in(6,9)]
    P=body+rot(neck,(0,36,9),(-25 if f=='attack' else 0,look(f),0))+rot(tail,(0,16,-9),(0,16*s,0))+wing+mir(wing)
    return P+rot(leg,(3,16,-4),(28*s,0,0))+mir(rot(leg,(3,16,-4),(-28*s,0,0)))
def spider(f):
    s=S(f)
    body=[C((0,14,-16),(0,15,-9),6.6,7.6,DK),C((0,13,-5),(0,13,2),3.6,4.1,BK),C((0,14,3),(0,23,6),3.1,3.7,MD),C((0,17,-12),(0,23,-12),2.1,.9,GRN),C((0,16,-18),(0,19,-20),1.7,.9,GRN)]
    head=[C((0,25,7),(0,28,8),3.2,2.8,BONE)]
    for x in(1,-1): head+=[C((x*1.2,28,10.4),(x*1.4,28,11),1,1,GRN),C((x*2.4,29.6,9.2),(x*2.6,29.6,9.6),.75,.75,GRN),C((x*1,25,9.8),(x*.6,22,11.4),.75,.4,BONE)]
    P=body+rot(head,(0,23,6),(0,look(f),0))
    arm=chain([(3,21,5),(9,19,9),(8,24,15),(6,18,18)],[1.7,1.2,1,.4],BONE)
    if f=='attack': arm=rot(arm,(3,21,5),(45,0,0))
    P+=arm+mir(arm)
    for side in(1,-1):
        for i,(z,zz) in enumerate(((2,16),(-1,7),(-3,-9),(-5,-21))):
            w=1 if (i+(side>0))%2 else -1
            g=chain([(3,13,z),(11,24,(z+zz)/2),(18,13,zz*.8),(20,0,zz)],[1.8,1.4,1.1,.5],BK)
            g=rot(g,(3,13,z),(0,14*s*w,6*max(0,s*w)))
            P+=g if side>0 else mir(g)
    return P
def hand(f,side):
    curl=2.5 if f=='attack' else 0
    W,W2=(134,96,56),(96,64,36)
    P=chain([(3,0,0),(3,8,0),(3,16,0)],[3.5,3,4.5],W2)+[C((3,15,0),(3,25,0),4.5,5.5,W),C((-1,19,0),(-1,22,0),1.6,1.6,GRN),C((3,9,0),(3,12,0),3.6,3.6,(52,140,60))]
    for z,top in((-6,10),(-2,14),(2,13),(6,10)):
        P+=chain([(3,27,z),(2-curl,27+top*.6,z),(-1-curl*2.4,27+top-curl*2,z)],[1.8,1.5,.8],W)
    P+=chain([(3,18,6),(1-curl,23,10),(-2-curl*1.5,27,10)],[2,1.6,.9],W)
    return P if side>0 else mir(P)
def roots(f):
    P=[C((0,1,0),(0,2,0),7,6,(62,40,24))]
    for i in range(6):
        a=i*math.pi/3; pts=[]
        for j in range(5):
            r=12-j*2; t=a+j*.45; pts.append((r*math.cos(t),j*6,r*math.sin(t)))
        P+=chain(pts,[2.4,2,1.6,1.2,.6],(96,64,36) if i%2 else (134,96,56))+[C(pts[2],(pts[2][0]*1.4,pts[2][1]+3,pts[2][2]*1.4),.9,.6,(98,180,70))]
    return P
# ---------- soldiers and villagers ----------
SKIN=(224,172,132)
def human(f,cloth,armor_c,trim,extra_head,weapon,static=()):
    body=[C((0,19,0),(0,30,0),3,4.2,cloth),C((-3.5,30,0),(3.5,30,0),2.6,2.6,armor_c),C((0,22,3.6),(0,27,4),1.2,1.6,trim),C((-3,20,0),(3,20,0),1.6,1.6,trim)]
    head=[C((0,36,0),(0,39,0),3.6,3.4,SKIN)]+[C((x*1.4,38,3.4),(x*1.4,38,3.8),.6,.6,(40,30,30)) for x in(1,-1)]+extra_head
    arm=[C((5.5,31,0),(7.5,24,0),2.1,1.6,armor_c),C((7.5,24,0),(8,18,3),1.6,1.3,cloth),C((8,17,3.5),(8,16,3.5),1.4,1.4,SKIN)]
    leg=chain([(2.4,19,0),(2.8,10,.5),(2.8,2,0)],[2.4,1.9,1.5],cloth)+[C((2.8,1.5,0),(2.8,1.5,3.5),1.7,1.5,(60,40,30))]
    return biped(f,body,head,arm,leg,(0,34,0),(5.5,31,0),(2.4,19,0),extra_r=weapon,static=static)
STEEL,IRON,GOLD,WOOD=(150,160,175),(90,96,110),(230,180,60),(110,76,50)
def soldier_sword(f):
    helm=[C((0,40,0),(0,42,0),4,2.6,STEEL),C((0,43,2),(0,45,-3),1,1.4,(180,30,30))]
    return human(f,(60,50,80),STEEL,GOLD,helm,chain([(8,16,5),(9,22,13),(10,29,19)],[.9,1.2,.5],STEEL)+[C((6,17,5),(10,18,5.5),.8,.8,GOLD)])
def soldier_archer(f):
    hood=[C((0,39,-1.2),(0,42,-1.6),4.2,2.6,(50,100,50))]
    bow=chain([(8,6,2),(8,11,7),(8,17,8),(8,23,7),(8,28,2)],[.7,.9,1,.9,.7],WOOD)
    quiver=[C((-2,20,-5),(3,31,-5),1.6,1.8,WOOD),C((3,31,-5),(4,35,-5),.8,.6,(230,230,230))]
    return human(f,(70,60,44),(50,100,50),GOLD,hood,bow,static=quiver)
def soldier_tank(f):
    helm=[C((0,39,0),(0,42,0),4.4,3.4,IRON),C((-3,38.5,3.8),(3,38.5,3.8),.8,.8,ORG)]+[s for x in(1,-1) for s in chain([(x*3,41,0),(x*6,45,0)],[1.2,.5],BONE)]
    shield=[C((9,14,6),(9,26,6),3.6,3.6,IRON),C((9,18,9),(9,22,9),1.4,1.4,GOLD)]
    return human(f,(50,40,40),IRON,(170,40,40),helm,shield)
def npc_captain(f):
    hat=[C((0,40.5,0),(0,42,0),4.4,3,(140,30,40)),C((1,43,0),(3,47,-3),1.1,.5,GOLD),C((0,33.5,2.8),(0,31,3.2),2,1,(70,45,30))]
    cape=[C((0,31,-4.5),(0,8,-7),3.4,3.6,(140,30,40))]
    return human(f,(40,45,80),STEEL,GOLD,hat,chain([(8,3,4),(8,33,5)],[.7,.7],WOOD)+[C((8,34,5),(8,38,5),1.6,.5,STEEL)],static=cape)
def npc_merchant(f):
    hat=[C((0,41,0),(0,41.5,0),5.4,5.4,(190,140,60)),C((0,42,0),(0,45,0),3.2,2.4,(190,140,60)),C((0,34,3),(0,32,3.4),1.6,.8,(120,90,60))]
    sack=[C((0,23,-6),(0,28,-6),4.6,3.6,WOOD),C((0,31,-5.5),(0,32,-5.5),1.6,1.6,GOLD)]
    return human(f,(130,60,120),(130,60,120),GOLD,hat,[],static=sack)
def npc_sage(f):
    hat=[C((0,40.5,0),(0,41,0),5,5,(40,50,120)),C((0,42,0),(1,50,-3),3,.5,(40,50,120)),C((0,34,3),(0,26,5),2.4,.8,(225,225,230))]
    robe=[C((0,19,0),(0,6,0),4,5.6,(40,50,120))]
    staff=[C((8,2,4),(8,36,4.5),.8,.8,WOOD),C((8,39,4.5),(8,40,4.5),2.2,2.2,CYN)]
    return human(f,(40,50,120),(40,50,120),CYN,hat,staff,static=robe)
BASE=['idle','walk1','walk1h','walk2','walk2h','attack','lookl','lookr']
MODELS={ # name : (builder, frames, height in blocks)
 'rabbit':(rabbit,BASE,1.4),'bird':(bird,BASE+['fly'],3.6),
 'wolf_fire':(lambda f:quad(f,ORG,8),BASE+['strike'],2.4),'wolf_ice':(lambda f:quad(f,CYN,8,True),BASE+['strike'],2.4),
 'wolf_merged':(merged,BASE+['strike'],3.8),'armor':(armor,BASE,3.4),'warrior':(warrior,BASE,2.9),'golem':(golem,BASE,3.6),
 'spirit':(spirit,BASE,3.0),'magma':(magma,BASE+['grab','slam'],6.5),
 'hand_right':(lambda f:hand(f,1),['idle','attack'],2.4),'hand_left':(lambda f:hand(f,-1),['idle','attack'],2.4),'roots':(roots,['idle'],2.4),
 'demon':(demon,BASE,6.5),
 'soldier_sword':(soldier_sword,BASE,2.1),'soldier_archer':(soldier_archer,BASE,2.1),'soldier_tank':(soldier_tank,BASE,2.4),
 'npc_captain':(npc_captain,BASE,2.2),'npc_merchant':(npc_merchant,BASE,2.1),'npc_sage':(npc_sage,BASE,2.3),'dragon':(dragon,BASE+['fly'],7.0),'spider':(spider,BASE,3.6)}
# ---------- voxels -> boxes ----------
V=0.9
def voxelize(parts,k,yoff):
    grid={}
    for a,b,r0,r1,c in parts:
        a=(a[0]*k,a[1]*k-yoff,a[2]*k); b=(b[0]*k,b[1]*k-yoff,b[2]*k); r0=max(r0*k,.52); r1=max(r1*k,.52); r=max(r0,r1)
        d=(b[0]-a[0],b[1]-a[1],b[2]-a[2]); dd=d[0]*d[0]+d[1]*d[1]+d[2]*d[2] or 1e-6
        rng=[range(math.floor((min(a[i],b[i])-r)/V),math.ceil((max(a[i],b[i])+r)/V)+1) for i in range(3)]
        for i in rng[0]:
            x=(i+.5)*V-a[0]
            for j in rng[1]:
                y=(j+.5)*V-a[1]
                for l in rng[2]:
                    z=(l+.5)*V-a[2]
                    t=(x*d[0]+y*d[1]+z*d[2])/dd; t=0 if t<0 else 1 if t>1 else t
                    rr=r0+(r1-r0)*t
                    if (x-t*d[0])**2+(y-t*d[1])**2+(z-t*d[2])**2<=rr*rr: grid[i,j,l]=c
    return grid
def boxes(grid):
    inner={p for p in grid if all((p[0]+a,p[1]+b,p[2]+c) in grid for a,b,c in ((1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1)))}
    todo=set(grid)-inner; out=[]
    for p in sorted(todo):
        if p not in todo: continue
        c=grid[p]; lo=list(p); hi=list(p)
        ok=lambda q: q in grid and (grid[q]==c or q in inner)
        for axis in(1,0,2):
            while True:
                n=hi[axis]+1
                rs=[range(lo[i],hi[i]+1) if i!=axis else (n,) for i in range(3)]
                cells=[(i,j,l) for i in rs[0] for j in rs[1] for l in rs[2]]
                if all(ok(q) for q in cells) and any(q in todo for q in cells): hi[axis]=n
                else: break
        for i in range(lo[0],hi[0]+1):
            for j in range(lo[1],hi[1]+1):
                for l in range(lo[2],hi[2]+1): todo.discard((i,j,l))
        out.append((lo,hi,c))
    return out
# ---------- png ----------
def png(path,w,h,rows):
    raw=b''.join(b'\0'+bytes(v for px in row for v in px) for row in rows)
    chunk=lambda t,d: struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d)&0xffffffff)
    open(path,'wb').write(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(raw,9))+chunk(b'IEND',b''))
def tile(c):
    rnd=random.Random(c[0]*65536+c[1]*256+c[2]); glow=c in GLOW
    px=[]
    for y in range(16):
        row=[]
        for x in range(16):
            k=1+rnd.uniform(-.08,.08) if glow else 1.25-.45*(y/15)+rnd.uniform(-.2,.2)
            row.append(tuple(int(max(0,min(255,v*k+(0 if glow else 3)))) for v in c)+(255,))
        px.append(row)
    return px
# ---------- build ----------
sizes=[]
for name,(fn,frames,blocks) in MODELS.items():
    every=[p for f in frames for p in fn(f)]
    pts=[(p[i],max(p[2],p[3])) for p in every for i in(0,1)]
    top=max(q[1]+r for q,r in pts); bottom=min(0,min(q[1]-r for q,r in pts))
    wide=max(abs(q[0])+r for q,r in pts); deep=max(abs(q[2])+r for q,r in pts)
    raw=max(max(p[0][1],p[1][1])+max(p[2],p[3]) for p in fn('idle'))
    k=min(1.0,22.5/wide,22.5/deep,23/max(1,top-raw/2),23/(raw/2-bottom))
    ref=raw*k   # height of the standing pose
    yoff=ref/2
    cols=[]
    for p in every:
        if p[4] not in cols: cols.append(p[4])
    assert len(cols)<=16,name
    atlas=[[(0,0,0,0)]*64 for _ in range(64)]
    for i,c in enumerate(cols):
        t=tile(c)
        for y in range(16): atlas[(i//4)*16+y][(i%4)*16:(i%4)*16+16]=t[y]
    png(f'{A}/textures/item/beast_{name}.png',64,64,atlas)
    for f in frames:
        el=[]
        for lo,hi,c in boxes(voxelize(fn(f),k,yoff)):
            i=cols.index(c); u,v=(i%4)*4,(i//4)*4
            x0,y0,z0=(lo[a]*V for a in range(3)); x1,y1,z1=((hi[a]+1)*V for a in range(3))
            clamp=lambda n: round(max(-16,min(32,n)),2)
            e={"from":[clamp(x0+8),clamp(y0+8),clamp(8-z1)],"to":[clamp(x1+8),clamp(y1+8),clamp(8-z0)],
               "faces":{s:{"uv":[u+.1,v+.1,u+3.9,v+3.9],"texture":"#0"} for s in("north","south","east","west","up","down")}}
            if c in GLOW: e["light_emission"]=15
            el.append(e)
        key=f'beast_{name}_{f}'
        json.dump({"textures":{"0":f"myth:item/beast_{name}","particle":f"myth:item/beast_{name}"},"elements":el},open(f'{A}/models/item/{key}.json','w'),separators=(',',':'))
        json.dump({"model":{"type":"minecraft:model","model":f"myth:item/{key}"}},open(f'{A}/items/{key}.json','w'))
    scale=round(blocks*16/ref,3)
    sizes.append(f'{name}={round(ref,2)},{scale}')
    print(name,'k=%.2f'%k,'boxes=%d'%len(el))
open(os.path.join(ROOT,'myth_skins.properties'),'w').write('\n'.join(sizes)+'\n')
# ---------- item icons ----------
def icon(name,shape,main,light):
    px=[[(0,0,0,0)]*16 for _ in range(16)]
    for y,row in enumerate(shape):
        for x,ch in enumerate(row):
            if ch!='.': px[y][x]={'o':(18,12,22),'m':main,'l':light,'b':BONE}[ch]+(255,)
    png(f'{A}/textures/item/{name}.png',16,16,px)
    json.dump({"parent":"minecraft:item/generated","textures":{"layer0":f"myth:item/{name}"}},open(f'{A}/models/item/{name}.json','w'))
    json.dump({"model":{"type":"minecraft:model","model":f"myth:item/{name}"}},open(f'{A}/items/{name}.json','w'))
SIGIL=['................','.....oooooo.....','...oobbbbbboo...','..obbooooooobo..','..obooommooobo..','.oboomm..mmoobo.','.obomlmmmmlmobo.','.obomllmmllmobo.',
       '.obommmmmmmmobo.','.obooommmmooobo.','..oboomoomoobo..','..obbooooooobo..','...oobbbbbboo...','.....oooooo.....','................','................']
HEART=['................','..ooo....ooo....','.ommmo..ommmo...','omllmmoommmmmo..','omlmmmmmmmmmmo..','ommmmmmmmmmmmo..','ommmmmllmmmmmo..','.ommmllllmmmo...',
       '.ommmmllmmmmo...','..ommmmmmmmo....','...ommmmmmo.....','....ommmmo......','.....ommo.......','......oo........','................','................']
MAP=['................','..oooooooooo....','..obbbbbbbbbo...','..obmmbbmmbbo...','..obbbbbbbbbo...','..obbmmmmbbbo...','..obbmbbmbbbo...',
     '..obbmmmmbbbo...','..obbbbbbbbbo...','..obmbbbbmbbo...','..obbbllbbbbo...','..obbbbbbbbbo...','..ooooooooooo...','................','................','................']
icon('fortress_blueprint',MAP,(90,96,110),(190,20,30))
icon('camp_blueprint',MAP,(70,140,60),(230,100,10))
for n,m,l in(('demon',(190,20,30),(255,90,90)),('dragon',(230,100,10),(255,210,80)),('spider',(70,190,50),(180,255,130))):
    icon(n+'_sigil',SIGIL,m,l); icon(n+'_heart',HEART,m,l)
