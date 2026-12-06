import math
cx,cy,R=300,215,115
def spokes(n,r0=0,r1=R-8,w=5,col="#fff",rot=0,extra=""):
    s=""
    for i in range(n):
        a=math.radians(rot+i*360/n)
        s+=f'<line x1="{cx+r0*math.cos(a):.1f}" y1="{cy+r0*math.sin(a):.1f}" x2="{cx+r1*math.cos(a):.1f}" y2="{cy+r1*math.sin(a):.1f}" stroke="{col}" stroke-width="{w}" stroke-linecap="round" {extra}/>'
    return s
def stem(col="#fff",x=155,w=56,y0=95,y1=420):
    return f'<rect x="{x}" y="{y0}" width="{w}" height="{y1-y0}" rx="{w/2}" fill="{col}"/>'
def svg(body,defs="",bg="#14213d",rx=112):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><defs>{defs}</defs><rect width="512" height="512" rx="{rx}" fill="{bg}"/>{body}</svg>'
I={}
# 1 classique
I[1]=svg(stem("#fca311")+f'<circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#fff" stroke-width="26"/>'+spokes(12,14,R-12,4)+f'<circle cx="{cx}" cy="{cy}" r="20" fill="#fca311"/>')
# 2 lignes de vitesse
sl=''.join(f'<rect x="{x}" y="{y}" width="{w}" height="12" rx="6" fill="#e5e5e5" opacity="{o}"/>' for x,y,w,o in [(20,150,80,.5),(36,215,70,.8),(10,280,100,.4)])
I[2]=svg(stem("#fff",x=150,w=54)+f'<circle cx="{cx+10}" cy="{cy}" r="{R}" fill="none" stroke="#2ec4b6" stroke-width="24"/>'+spokes(10,12,R-12,4,"#2ec4b6",rot=10).replace(f'x1="{cx}',f'x1="{cx}')+sl,bg="#0b132b")
I[2]=I[2].replace('<line','<line transform="translate(10 0)"')
# 3 flou de mouvement : moitié rayons, moitié arcs flous
blur=''.join(f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="none" stroke="#fff" stroke-width="5" stroke-dasharray="{d}" opacity="{o}" transform="rotate({rt} {cx} {cy})"/>' for r,d,o,rt in [(40,"60 200",.7,0),(65,"90 320",.55,30),(90,"130 440",.4,60)])
I[3]=svg(stem("#ff6b6b")+f'<circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#fff" stroke-width="24"/>'+blur+spokes(5,0,R-12,5,rot=-90,extra='opacity=".9"')+f'<circle cx="{cx}" cy="{cy}" r="16" fill="#ff6b6b"/>',bg="#1d1e2c")
# 4 flèche de rotation
a0,a1=math.radians(-40),math.radians(250)
x0,y0_=cx+R*math.cos(a0),cy+R*math.sin(a0);x1,y1=cx+R*math.cos(a1),cy+R*math.sin(a1)
arc=f'<path d="M{x0:.1f} {y0_:.1f} A{R} {R} 0 1 1 {x1:.1f} {y1:.1f}" fill="none" stroke="#fff" stroke-width="26" stroke-linecap="round"/>'
head=f'<path d="M-30 -34 L34 0 L-30 34Z" fill="#fff" transform="translate({x1:.1f} {y1:.1f}) rotate(340)"/>'
I[4]=svg(stem("#7bdff2")+arc+head+spokes(8,10,R-26,4,"#7bdff2",rot=22)+f'<circle cx="{cx}" cy="{cy}" r="16" fill="#fff"/>',bg="#3a0ca3")
# 5 route + fourche
I[5]=svg(stem("#fff")+f'<circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#fff" stroke-width="24"/>'+spokes(16,12,R-12,3,"#ffd166")+f'<circle cx="{cx}" cy="{cy}" r="18" fill="#ffd166"/>'+'<line x1="60" y1="450" x2="452" y2="450" stroke="#ffd166" stroke-width="10" stroke-linecap="round" stroke-dasharray="40 26"/>',bg="#118ab2")
# 6 espace négatif : P plein, rayons découpés
I[6]=svg(f'<mask id="m"><rect width="512" height="512" fill="#fff"/>{spokes(8,0,R-38,12,"#000",rot=11)}<circle cx="{cx}" cy="{cy}" r="{R-38}" fill="none" stroke="#000" stroke-width="12"/><circle cx="{cx}" cy="{cy}" r="22" fill="#000"/></mask>'
 +f'<g mask="url(#m)">{stem("#fff",x=135,w=70)}<circle cx="{cx}" cy="{cy}" r="{R+10}" fill="#fff"/></g>',bg="#06d6a0")
I[6]=I[6].replace('fill="#fff"/></g>','fill="#fff"/></g>').replace('<rect width="512" height="512" rx="112" fill="#06d6a0"/>','<rect width="512" height="512" rx="112" fill="#073b4c"/>',1)
I[6]=I[6].replace('<g mask','<g fill="#06d6a0" mask')
# 7 pneu cranté
tread=f'<circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#111" stroke-width="40"/><circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#f4f4f4" stroke-width="40" stroke-dasharray="10 12.0" opacity=".9"/><circle cx="{cx}" cy="{cy}" r="{R-28}" fill="none" stroke="#fff" stroke-width="6"/>'
I[7]=svg(stem("#111")+tread+spokes(18,10,R-28,2.5,"#111")+f'<circle cx="{cx}" cy="{cy}" r="14" fill="#111"/>',bg="#ffd60a")
# 8 spirale
sp=''.join(f'<path d="M{cx} {cy} Q{cx+50*math.cos(math.radians(a+40)):.1f} {cy+50*math.sin(math.radians(a+40)):.1f} {cx+(R-12)*math.cos(math.radians(a+75)):.1f} {cy+(R-12)*math.sin(math.radians(a+75)):.1f}" fill="none" stroke="#fff" stroke-width="7" stroke-linecap="round"/>' for a in range(0,360,45))
I[8]=svg(stem("#fff")+f'<circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#fff" stroke-width="24"/>'+sp+f'<circle cx="{cx}" cy="{cy}" r="16" fill="#fff"/>',defs='<linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ff9a3c"/><stop offset="1" stop-color="#e5195e"/></linearGradient>',bg="url(#g)")
# 9 minimal 3 branches
I[9]=svg(stem("#222",x=155)+f'<circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#222" stroke-width="30"/>'+spokes(3,0,R-10,22,"#222",rot=-90)+f'<circle cx="{cx}" cy="{cy}" r="26" fill="#f25c54"/>',bg="#f7f3e9")
# 10 tranches décalées
cl=lambda i:f'<clipPath id="c{i}"><rect x="0" y="{cy-R-20+i*(2*R+40)/5}" width="512" height="{(2*R+40)/5+.5}"/></clipPath>'
defs=''.join(cl(i) for i in range(5))
body=stem("#fff")
for i in range(5):
    dx=[0,-22,-44,-22,0][i]*1
    body+=f'<g clip-path="url(#c{i})"><g transform="translate({dx} 0)"><circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#fff" stroke-width="26"/>{spokes(8,12,R-12,5,"#00f5d4",rot=0)}<circle cx="{cx}" cy="{cy}" r="18" fill="#00f5d4"/></g></g>'
I[10]=svg(body,defs,bg="#240046")
for k,v in I.items(): open(f"pouifte-icon-{k:02d}.svg","w").write(v)
names=["Classique","Lignes de vitesse","Flou de rotation","Flèche de rotation","Fourche + route","Espace négatif","Pneu cranté","Rayons spirale","Minimal 3 branches","Tranches décalées"]
h='<body style="font-family:sans-serif;background:#eee;display:grid;grid-template-columns:repeat(5,1fr);gap:20px;padding:20px">'+''.join(f'<figure style="margin:0;text-align:center"><img src="pouifte-icon-{k:02d}.svg" width="100%"><figcaption>{k}. {names[k-1]}</figcaption></figure>' for k in I)
open("preview.html","w").write(h)
