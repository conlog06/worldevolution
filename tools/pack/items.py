import sys, os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from art import *
OUT=sys.argv[1]
T=OUT+'/assets/worldevolution/textures/item/'
items={}

# ⚒ Hammer – Netherit-Kopf mit Goldband
g=blank(); handle(g,8)
stamp(g,[
 "..SLLLLl..",
 ".MSLLLLLl.",
 "MMSGGGGLLl",
 "MMSgggGLLL",
 ".MMSSSLLL.",
 "..MMSSSS..",
],5,1); items['hammer']=g

# 🌾 Erntehelfer – goldene Hacke mit Blatt
g=blank(); handle(g,9)
stamp(g,[
 "hGGGGG...",
 "GGGGGGg..",
 "gg...Gg..",
 "......g..",
],5,1)
stamp(g,["N.","nN"],2,9)
items['erntehelfer']=g

# ⚡ Blitzstab – Lohenrute mit Blitz-Kristall
g=blank(); handle(g,8,'O','g')
stamp(g,[
 "...yY.",
 "..yYY.",
 ".yYY..",
 "yYYYYY",
 "..YYy.",
 ".YYy..",
 ".Yy...",
],9,0); items['blitzstab']=g

# ✚ Heilstab – weißer Stab mit rotem Kreuz-Kristall
g=blank(); handle(g,8,'l','W')
stamp(g,[
 ".RRRR.",
 "RRWWRR",
 "RWWWWR",
 "RWWWWR",
 "RRWWRR",
 ".RRRR.",
],9,0)
items['heilstab']=g

# 🧲 Magnet – Hufeisen rot/silber
g=blank()
stamp(g,[
 "...RRRRRRRR...",
 "..RRRRRRRRRR..",
 ".RRRrrrrrrRRR.",
 ".RRr......rRR.",
 ".RRr......rRR.",
 ".RRr......rRR.",
 ".RRr......rRR.",
 ".RRr......rRR.",
 ".lll......lll.",
 ".lLl......lLl.",
 ".lll......lll.",
],1,2); items['magnet']=g

# 🔑 Crate-Keys
def key(c1,c2,gem):
    g=blank()
    stamp(g,[
     ".."+c1*4+"......",
     "."+c1+c2+c2+c1+c1+".....",
     c1+c2+gem+gem+c2+c1+".....",
     c1+c2+gem+gem+c2+c1+".....",
     "."+c1+c2+c2+c1+c1+".....",
     ".."+c1+c1+c1+c1+c1+"....",
     "....."+c1+c1+"....",
     "......"+c1+c1+"...",
     ".......%s%s%s."%(c1,c1,c1),
     "........"+c1+"."+c1,
     ".........%s%s%s"%(c1,c1,c1),
     "..........."+c1,
    ],1,2)
    return g
items['key_common']=key('L','l','C')
items['key_epic']=key('P','q','W')
items['key_mythic']=key('G','h','R')

# 🔮 Boss-Siegel – violettes Siegel mit Totenkopf-Rune
g=blank()
stamp(g,[
 "....pppppp....",
 "..ppPPPPPPpp..",
 ".pPPqqqqqqPPp.",
 ".pPqqWWWWqqPp.",
 "pPPqWWWWWWqPPp",
 "pPqqWKWWKWqqPp",
 "pPqqWWWWWWqqPp",
 "pPPqqWKKWqqPPp",
 ".pPqqWqqWqqPp.",
 ".pPPqqqqqqPPp.",
 "..ppPPPPPPpp..",
 "....pppppp....",
],1,2); items['bosssiegel']=g

# 🪶 Himmelsfeder – weiß-türkise Feder
g=blank()
stamp(g,[
 "..........WW",
 ".........WlW",
 "........WlCW",
 ".......WlCW.",
 "......WlCW..",
 ".....WlCWl..",
 "....WlCWl...",
 "...WlCWl....",
 "..WlCWl.....",
 "..WCWl......",
 ".lWl........",
 "lW..........",
],2,2); items['himmelsfeder']=g

# 🪽 Flügel der Himmelsschweine (Textur für das 3D-Modell)
g=blank()
for y in range(16):
    for x in range(16):
        g[y][x]='G' if (x+y)%5 else 'h'
        if x%4==0: g[y][x]='g'
items['wings']=g

for k,g in items.items(): save(g,T+k+'.png', outline_it=(k!='wings'))

# 🍀 LuckyBlock – Schwamm wird zum goldenen ?-Block (Blocktextur, ohne Umriss)
g=[['G']*16 for _ in range(16)]
for i in range(16):
    for j in (0,15): g[i][j]='g'; g[j][i]='g'
for i in range(1,15): g[1][i]='h'; g[i][1]='h'
for x,y in ((2,2),(13,2),(2,13),(13,13)): g[y][x]='g'   # Nieten
Q=[
 ".WWWW.",
 "WW..WW",
 "WW..WW",
 "....WW",
 "...WW.",
 "..WW..",
 "..WW..",
 "......",
 "..WW..",
 "..WW..",
]
for y,row in enumerate(Q):                 # Schatten
    for x,ch in enumerate(row):
        if ch=='W' and g[4+y][6+x]=='G': g[4+y][6+x]='g'
for y,row in enumerate(Q):
    for x,ch in enumerate(row):
        if ch=='W': g[3+y][5+x]='W'
save(g,OUT+'/assets/minecraft/textures/block/sponge.png',False)

# Font-Glyphen (WE-Coin, Kristall)
F=OUT+'/assets/worldevolution/textures/font/'
g=blank(); stamp(g,[
 "..EEEE..",
 ".EeeeeE.",
 "EeEEEEeE",
 "EeEWWEeE",
 "EeEWWEeE",
 "EeEEEEeE",
 ".EeeeeE.",
 "..EEEE..",
],0,0); save(g,F+'we_coin.png',size=8)
g=blank(); stamp(g,[
 "...qq...",
 "..qPPq..",
 ".qPPPpq.",
 "qPPPPppq",
 ".pPPPpp.",
 "..pPpp..",
 "...pp...",
],0,0); save(g,F+'crystal.png',size=8)

# ── Modelle & Item-Definitionen ──────────────────────────
import json
def wj(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    json.dump(obj, open(path,'w'), indent=2)
M=OUT+'/assets/worldevolution/models/item/'
for k in items:
    if k=='wings':
        face={"uv":[0,0,16,16],"texture":"#0"}
        faces={f:face for f in ("north","south","east","west","up","down")}
        wj(M+k+'.json',{"textures":{"0":"worldevolution:item/wings","particle":"worldevolution:item/wings"},
            "elements":[
              {"from":[-6,8,7.5],"to":[6,20,8.5],"rotation":{"angle":-45,"axis":"x","origin":[0,8,8]},"faces":faces},
              {"from":[10,8,7.5],"to":[22,20,8.5],"rotation":{"angle":-45,"axis":"x","origin":[16,8,8]},"faces":faces}],
            "display":{"fixed":{"rotation":[0,90,0]}}})
        continue
    parent = 'minecraft:item/handheld' if k in ('hammer','erntehelfer','blitzstab','heilstab') else 'minecraft:item/generated'
    wj(M+k+'.json', {"parent":parent,"textures":{"layer0":"worldevolution:item/"+k}})
# Vanilla-Items: custom_model_data → eigenes Modell, sonst normales Item (ohne Pack sieht man das Original)
VAN={
 'netherite_pickaxe':('minecraft:item/netherite_pickaxe',[(1001,'hammer')]),
 'golden_hoe':('minecraft:item/golden_hoe',[(1002,'erntehelfer')]),
 'blaze_rod':('minecraft:item/blaze_rod',[(1003,'blitzstab')]),
 'end_rod':('minecraft:block/end_rod',[(1004,'heilstab')]),
 'lodestone':('minecraft:block/lodestone',[(1005,'magnet')]),
 'echo_shard':('minecraft:item/echo_shard',[(1006,'bosssiegel')]),
 'feather':('minecraft:item/feather',[(1007,'himmelsfeder'),(1008,'wings')]),
 'tripwire_hook':('minecraft:item/tripwire_hook',[(2001,'key_common'),(2002,'key_epic'),(2003,'key_mythic')]),
}
for item,(fallback,entries) in VAN.items():
    wj(OUT+'/assets/minecraft/items/'+item+'.json', {"model":{
        "type":"minecraft:range_dispatch","property":"minecraft:custom_model_data","index":0,
        "fallback":{"type":"minecraft:model","model":fallback},
        "entries":[{"threshold":t,"model":{"type":"minecraft:model","model":"worldevolution:item/"+m}} for t,m in entries]}})
# Font-Glyphen:  WE-Coin,  Kristall
FONT=[{"type":"bitmap","file":"worldevolution:font/we_coin.png","ascent":7,"height":8,"chars":[""]},
      {"type":"bitmap","file":"worldevolution:font/crystal.png","ascent":7,"height":8,"chars":[""]}]
json.dump(FONT, open(os.path.join(OUT, 'font_providers.json'),'w'), indent=2)
