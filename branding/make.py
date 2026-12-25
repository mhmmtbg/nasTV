import math,subprocess,os,sys
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
RES=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))+'/app/src/main/res'
f=lambda v:('%.2f'%v).rstrip('0').rstrip('.')
def rr(x,y,w,h,r): return f"M{f(x+r)},{f(y)}h{f(w-2*r)}a{f(r)},{f(r)} 0 0 1 {f(r)},{f(r)}v{f(h-2*r)}a{f(r)},{f(r)} 0 0 1 {f(-r)},{f(r)}h{f(-(w-2*r))}a{f(r)},{f(r)} 0 0 1 {f(-r)},{f(-r)}v{f(-(h-2*r))}a{f(r)},{f(r)} 0 0 1 {f(r)},{f(-r)}z"
def tri(P,r):
    s=''; n=len(P)
    for i in range(n):
        a,b,c=P[i-1],P[i],P[(i+1)%n]
        def off(p,q):
            dx,dy=q[0]-p[0],q[1]-p[1]; L=math.hypot(dx,dy); return (dy/L*r,-dx/L*r)
        o1,o2=off(a,b),off(b,c)
        s+=f"{'M' if i==0 else 'L'}{f(b[0]+o1[0])},{f(b[1]+o1[1])}A{f(r)},{f(r)} 0 0 1 {f(b[0]+o2[0])},{f(b[1]+o2[1])}"
    return s+'z'
# (yol, dolgu) ; dolgu = renk ya da (y0,y1,c0,c1) dikey geçiş
def mark():
    X,Y,W,H=27.5,31,53,46
    out=[(rr(X,Y,W,H,8.5),(Y,Y+H,'#666C7E','#3A3F4D')),(rr(X+3.4,Y+3.4,W-6.8,H-6.8,5.4),'#0F1014')]
    dx,dw,dh,g=X+6,W-12,9.8,2.3; y0=Y+(H-3*dh-2*g)/2
    for i in range(3):
        y=y0+i*(dh+g)
        out+=[(rr(dx,y,dw,dh,2.4),(y,y+dh,'#474D5D','#343946')),(rr(dx+2.8,y+dh/2-1.1,5,2.2,1.1),'#FFB52E'),(rr(dx+dw-10.8,y+dh/2-1,8,2,1),'#171920')]
    P=[(49.4,45.4),(63.6,54),(49.4,62.6)]
    return out+[(tri(P,5.4),'#0F1014'),(tri(P,2.7),(42.7,65.3,'#FFC94D','#F79A12'))]
def mono():
    X,Y,W,H=27.5,31,53,46; P=[(49.4,45.4),(63.6,54),(49.4,62.6)]
    return [(rr(X,Y,W,H,8.5)+rr(X+3.4,Y+3.4,W-6.8,H-6.8,5.4)+rr(X+7,Y+9.6,8.5,3,1.5)+rr(X+7,Y+H/2-1.5,8.5,3,1.5)+rr(X+7,Y+H-12.6,8.5,3,1.5)+tri(P,2.7),'#FFFFFF')]
def svg(shapes,vb,w,h,pre=''):
    d='';b=''
    for i,(p,c) in enumerate(shapes):
        if isinstance(c,tuple):
            d+=f'<linearGradient id="g{i}" gradientUnits="userSpaceOnUse" x1="0" x2="0" y1="{c[0]}" y2="{c[1]}"><stop stop-color="{c[2]}"/><stop offset="1" stop-color="{c[3]}"/></linearGradient>'; c=f'url(#g{i})'
        b+=f'<path fill-rule="evenodd" fill="{c}" d="{p}"/>'
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="{vb}"><defs>{d}</defs>{pre}{b}</svg>'
def vd(shapes,vw,vh,w,h,tx=0,ty=0):
    b=''
    for p,c in shapes:
        a=f'android:pathData="{p}" android:fillType="evenOdd"'
        if isinstance(c,tuple): b+=f'''        <path {a}>
            <aapt:attr name="android:fillColor">
                <gradient android:type="linear" android:startX="0" android:endX="0" android:startY="{f(c[0])}" android:endY="{f(c[1])}" android:startColor="{c[2]}" android:endColor="{c[3]}" />
            </aapt:attr>
        </path>\n'''
        else: b+=f'        <path android:fillColor="{c}" {a} />\n'
    return f'''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"
    android:width="{w}dp" android:height="{h}dp"
    android:viewportWidth="{f(vw)}" android:viewportHeight="{f(vh)}">
    <group android:translateX="{f(tx)}" android:translateY="{f(ty)}">
{b}    </group>
</vector>
'''
font=TTFont('/usr/share/fonts/truetype/google-fonts/Poppins-Bold.ttf'); gs=font.getGlyphSet(); cm=font.getBestCmap()
def text(t,x,y,size):
    k=size/font['head'].unitsPerEm; o=''
    for ch in t:
        g=cm[ord(ch)]; p=SVGPathPen(gs,ntos=f); gs[g].draw(TransformPen(p,(k,0,0,-k,x,y))); o+=p.getCommands(); x+=gs[g].width*k*0.985
    return o,x
W=lambda n,s:open(f'{RES}/{n}','w').write(s)
M=mark(); BG='#15161B'
W('drawable/ic_launcher_fg.xml',vd(M,108,108,108,108)); W('drawable/ic_launcher_mono.xml',vd(mono(),108,108,108,108))
W('drawable/ic_launcher.xml',vd([(rr(18,18,72,72,16),BG)]+M,72,72,48,48,-18,-18))
W('drawable/logo_mark.xml',vd(M,53,46,53,46,-27.5,-31))
n,x=text('nas',0,75,100); t,x2=text('TV',x,75,100)
W('drawable/logo_nas.xml',vd([(n,'#FFFFFF')],x2,80,f(x2/80*24),24)); W('drawable/logo_tv.xml',vd([(t,'#FFAE21')],x2,80,f(x2/80*24),24))
# TV afişi 320x180
def banner(w,h):
    s=1.45; ts=50; a,e=text('nas',0,0,ts); b,e2=text('TV',e,0,ts); gap=16; tot=53*s+gap+e2; x0=(320-tot)/2
    a,e=text('nas',x0+53*s+gap,108,ts); b,_=text('TV',e,108,ts)
    m=svg(M,'27.5 31 53 46',53*s,46*s).replace('<svg ',f'<svg x="{x0}" y="{90-23*s}" ')
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 320 180"><rect width="320" height="180" fill="{BG}"/>{m}<path fill="#F4F5F7" d="{a}"/><path fill="#FFAE21" d="{b}"/></svg>'
for d,k in (('xhdpi',1),('xxhdpi',1.5),('xxxhdpi',2)):
    os.makedirs(f'{RES}/drawable-{d}',exist_ok=True); open('/tmp/b.svg','w').write(banner(int(320*k),int(180*k))); subprocess.check_call(['rsvg-convert','/tmp/b.svg','-o',f'{RES}/drawable-{d}/tv_banner.png'])
# önizleme
o='<svg xmlns="http://www.w3.org/2000/svg" width="1500" height="900"><rect width="1500" height="900" fill="#777"/>'
def ic(x,y,s,r,sh=M): 
    return f'<svg x="{x}" y="{y}" width="{s}" height="{s}" viewBox="18 18 72 72"><rect x="18" y="18" width="72" height="72" rx="{r}" fill="{BG}"/>'+svg(sh,'0 0 108 108',108,108)+'</svg>'
o+=ic(30,30,420,18)+ic(480,30,420,36)+ic(930,30,96,36)+ic(1050,30,64,18)+ic(1140,30,48,36)+ic(930,160,300,36,mono())
o+=banner(640,360).replace('<svg ','<svg x="30" y="490" ',1)+banner(320,180).replace('<svg ','<svg x="700" y="490" ',1)
o+='<rect x="700" y="700" width="300" height="80" fill="#1B1B17"/>'+svg(M,'27.5 31 53 46',30,26).replace('<svg ','<svg x="720" y="727" ')+f'<svg x="760" y="725" width="{x2*.32}" height="{80*.32}" viewBox="0 0 {x2} 80"><path fill="#fff" d="{n}"/><path fill="#FFAE21" d="{t}"/></svg></svg>'
import re
# gradyan kimlikleri çakışmasın
open('/tmp/p.svg','w').write(o); subprocess.check_call(['rsvg-convert','/tmp/p.svg','-o','/tmp/p.png'])
open('/tmp/i.svg','w').write(f'<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="18 18 72 72"><rect x="18" y="18" width="72" height="72" fill="{BG}"/>'+svg(M,'0 0 108 108',108,108)+'</svg>'); subprocess.check_call(['rsvg-convert','/tmp/i.svg','-o',os.path.dirname(os.path.abspath(__file__))+'/nasTV-logo.png'])
