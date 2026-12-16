from PIL import Image
import os, sys
PAL = {
 'K':(27,27,31),'B':(107,68,35),'b':(150,98,48),'M':(48,46,58),'S':(84,82,98),'L':(141,141,158),'l':(196,196,210),
 'G':(242,201,76),'g':(184,134,11),'h':(255,236,150),'P':(155,89,255),'p':(91,42,158),'q':(205,160,255),
 'Y':(255,225,77),'y':(255,250,200),'W':(255,255,255),'R':(224,49,49),'r':(139,26,26),'C':(58,209,255),'c':(27,111,138),
 'N':(61,220,132),'n':(30,132,73),'O':(255,159,28),'E':(20,200,170),'e':(10,110,95),'A':(120,120,130),'D':(70,70,80),'T':(205,127,50),'t':(140,80,30),'F':(225,242,255),'f':(150,200,235),'U':(90,170,255),'u':(40,90,190),
}
def blank(): return [[None]*16 for _ in range(16)]
def stamp(g, rows, ox, oy):
    for y,row in enumerate(rows):
        for x,ch in enumerate(row):
            if ch!='.' and 0<=ox+x<16 and 0<=oy+y<16: g[oy+y][ox+x]=ch
def handle(g, n=9, c1='B', c2='b', x0=1, y0=14):
    for i in range(n):
        x,y=x0+i,y0-i
        g[y][x]=c1
        if x+1<16: g[y][x+1]=c2
def outline(g):
    out=[r[:] for r in g]
    for y in range(16):
        for x in range(16):
            if g[y][x] is None:
                for dx,dy in ((1,0),(-1,0),(0,1),(0,-1)):
                    X,Y=x+dx,y+dy
                    if 0<=X<16 and 0<=Y<16 and g[Y][X] not in (None,'K'):
                        out[y][x]='K'; break
    return out
def save(g, path, outline_it=True, size=16):
    if outline_it: g=outline(g)
    im=Image.new('RGBA',(size,size),(0,0,0,0))
    for y in range(size):
        for x in range(size):
            c=g[y][x]
            if c: im.putpixel((x,y),PAL[c]+(255,))
    os.makedirs(os.path.dirname(path),exist_ok=True)
    im.save(path)
    return im
