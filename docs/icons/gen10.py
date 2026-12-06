import math
cx,cy,R=300,215,115
def spokes(n,col,w=5,r0=12,r1=R-12,rot=0):
    return ''.join(f'<line x1="{cx+r0*math.cos(math.radians(rot+i*360/n)):.1f}" y1="{cy+r0*math.sin(math.radians(rot+i*360/n)):.1f}" x2="{cx+r1*math.cos(math.radians(rot+i*360/n)):.1f}" y2="{cy+r1*math.sin(math.radians(rot+i*360/n)):.1f}" stroke="{col}" stroke-width="{w}" stroke-linecap="round"/>' for i in range(n))
def wheel(ring="#fff",sp="#00f5d4",n=8,rw=26,hub=18,solid=False,ow=1):
    if solid: return f'<circle cx="{cx}" cy="{cy}" r="{R+rw/2}" fill="{ring}" opacity="{ow}"/>'
    return f'<g opacity="{ow}"><circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="{ring}" stroke-width="{rw}"/>{spokes(n,sp)}<circle cx="{cx}" cy="{cy}" r="{hub}" fill="{sp}"/></g>'
def stem(col="#fff",x=155,w=56,y0=95,y1=420,dx=0):
    return f'<rect x="{x+dx}" y="{y0}" width="{w}" height="{y1-y0}" rx="{w/2}" fill="{col}"/>'
Y0,Y1=cy-R-20,cy+R+20
def bands(n,gap=0):
    h=(Y1-Y0)/n
    return [(Y0+i*h+gap/2,Y0+(i+1)*h-gap/2) for i in range(n)]
def sliced(n,dxs,gap=0,**kw):
    out='';defs=''
    for i,(a,b) in enumerate(bands(n,gap)):
        defs+=f'<clipPath id="c{i}"><rect x="0" y="{a:.1f}" width="512" height="{b-a+.6:.1f}"/></clipPath>'
        col=kw.get('colors',[None]*n)[i]
        k={x:y for x,y in kw.items() if x!='colors'}
        if col: k['sp']=col
        out+=f'<g clip-path="url(#c{i})"><g transform="translate({dxs[i]} 0)">{wheel(**k)}</g></g>'
    return out,defs
def svg(body,defs="",bg="#240046",rx=112):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><defs>{defs}</defs><rect width="512" height="512" rx="{rx}" fill="{bg}"/>{body}</svg>'
V={}
# a: 3 grosses tranches
w,d=sliced(3,[0,40,80]); V[1]=svg(stem()+w,d)
# b: 9 tranches fines, cisaillement progressif
n=9; w,d=sliced(n,[round(i*i*0.7) for i in range(n)]); V[2]=svg(stem()+w,d)
# c: écho fantôme
ghost=''.join(wheel("#9d4edd","#9d4edd",ow=o).replace('<g ',f'<g transform="translate({-dx} 0)" ') for dx,o in [(150,.25),(100,.45),(50,.7)])
V[3]=svg(stem()+ghost+wheel(),bg="#240046")
# d: tranches séparées par des vides, colorées dégradé néon
cols=["#00f5d4","#00bbf9","#9b5de5","#f15bb5","#fee440"]
w,d=sliced(5,[0,18,36,18,0],gap=10,colors=cols,ring="#fff"); V[4]=svg(stem()+w,d)
# e: zigzag alterné
w,d=sliced(6,[36,0,36,0,36,0],gap=0); V[5]=svg(stem()+w,d,bg="#0d1b2a")
# f: disque plein en barres (tout le P tranché)
def pslice(n,dxs,gap):
    out='';defs=''
    for i,(a,b) in enumerate(bands(n,gap)):
        a=max(a,87);defs+=f'<clipPath id="p{i}"><rect x="0" y="{a:.1f}" width="512" height="{b-a:.1f}"/></clipPath>'
        out+=f'<g clip-path="url(#p{i})"><g transform="translate({dxs[i]} 0)">{stem(y0=95,y1=420)}<circle cx="{cx}" cy="{cy}" r="{R+13}" fill="#fff"/><circle cx="{cx}" cy="{cy}" r="{R-13}" fill="#ff006e"/></g></g>'
    return out,defs
w,d=pslice(5,[0,-12,-24,-12,0],10)
V[6]=svg(w,d,bg="#ff006e")
# g: P entier cisaillé vers la gauche (stem inclus) + rayons
def pshear(n):
    out='';defs=''
    h=(Y1+90-Y0)/n
    for i in range(n):
        a=Y0+i*h; defs+=f'<clipPath id="q{i}"><rect x="0" y="{a:.1f}" width="512" height="{h+.6:.1f}"/></clipPath>'
        out+=f'<g clip-path="url(#q{i})"><g transform="translate({-i*7} 0)">{stem()}{wheel()}</g></g>'
    return out,defs
w,d=pshear(8); V[7]=svg(w,d,bg="#240046")
# h: roue nette à droite + traînées horizontales à gauche
bars=''.join(f'<rect x="{cx-R-x}" y="{y}" width="{x+ 26}" height="12" rx="6" fill="#fff" opacity="{o}"/>' for x,y,o in [(70,cy-90,.5),(110,cy-45,.7),(140,cy,.9),(110,cy+45,.7),(70,cy+90,.5)])
V[8]=svg(stem(x=250,w=1,y0=0,y1=1,col="none")+f'<rect x="150" y="95" width="56" height="325" rx="28" fill="#fff"/>'+wheel()+bars.replace('x="','x="',1),bg="#240046")
# i: tranches sur fond clair orange
w,d=sliced(4,[0,26,52,26],gap=8,ring="#240046",sp="#f77f00",hub=18)
V[9]=svg(stem("#240046")+w,d,bg="#fcbf49")
# j: tranches rayons + halo, décalage asymétrique rapide, rayons tournent par tranche
out='';defs=''
for i,(a,b) in enumerate(bands(5,0)):
    defs+=f'<clipPath id="j{i}"><rect x="0" y="{a:.1f}" width="512" height="{b-a+.6:.1f}"/></clipPath>'
    out+=f'<g clip-path="url(#j{i})"><g transform="translate({[0,15,34,15,0][i]} 0)" opacity="{[1,.9,.8,.9,1][i]}"><circle cx="{cx}" cy="{cy}" r="{R}" fill="none" stroke="#fff" stroke-width="26"/>{spokes(8,"#00f5d4",rot=i*11)}<circle cx="{cx}" cy="{cy}" r="18" fill="#00f5d4"/></g></g>'
V[10]=svg(stem()+out,defs,bg="#10002b")
for k,v in V.items(): open(f"v10/pouifte-10{chr(96+k)}.svg","w").write(v)
