"""Makes assets/emoji.txt and assets/emoji/<lang>.txt from npm emojibase-data (MIT). Run: python3 -I emoji.py <package> <assets>"""
import json, os, sys
pkg, out = sys.argv[1], sys.argv[2]
G = {0:"Smileys",1:"People",3:"Animals",4:"Food",5:"Places",6:"Play",7:"Things",8:"Symbols",9:"Flags"}
en = json.load(open(os.path.join(pkg,"en/compact.json"),encoding="utf-8"))
items = sorted((e for e in en if e.get("group") in G), key=lambda e: e["order"])
with open(os.path.join(out,"emoji.txt"),"w",encoding="utf-8") as f:
    last=None
    for e in items:
        if e["group"]!=last: last=e["group"]; f.write("@@"+G[last]+"\n")
        s=[x["unicode"] for x in e.get("skins",[])][:5]
        f.write(e["unicode"]+(("\t"+" ".join(s)) if len(s)==5 else "")+"\n")
os.makedirs(os.path.join(out,"emoji"),exist_ok=True)
n=0
for d in sorted(os.listdir(pkg)):
    p=os.path.join(pkg,d,"compact.json")
    if not os.path.isfile(p) or d in("en-gb","es-mx"): continue
    by={e["hexcode"]:e for e in json.load(open(p,encoding="utf-8"))}
    with open(os.path.join(out,"emoji",d+".txt"),"w",encoding="utf-8") as f:
        for e in items:
            x=by.get(e["hexcode"],{}); f.write(" ".join(dict.fromkeys((x.get("label","")+" "+" ".join(x.get("tags",[]))).replace("\n"," ").replace(":","").lower().split()))+"\n")
    n+=1
print(len(items),"emoji",n,"languages")
