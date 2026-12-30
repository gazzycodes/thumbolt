"""Makes ime/IconData.kt from lucide-static (ISC). Run: python3 -I icons.py <icons folder> <out.kt> name..."""
import sys, os, xml.etree.ElementTree as E
def n(a, k, d=0.0): return float(a.get(k, d))
def f(x): return ("%.3f" % x).rstrip("0").rstrip(".")
def conv(e):
    t = e.tag.split("}")[-1]; a = e.attrib
    if t == "path": return a["d"]
    if t in ("circle", "ellipse"):
        cx, cy = n(a,"cx"), n(a,"cy"); rx = n(a,"r") or n(a,"rx"); ry = n(a,"r") or n(a,"ry")
        return f"M{f(cx-rx)} {f(cy)}a{f(rx)} {f(ry)} 0 1 0 {f(2*rx)} 0a{f(rx)} {f(ry)} 0 1 0 {f(-2*rx)} 0"
    if t == "rect":
        x,y,w,h = n(a,"x"),n(a,"y"),n(a,"width"),n(a,"height"); r = n(a,"rx") or n(a,"ry")
        if r == 0: return f"M{f(x)} {f(y)}h{f(w)}v{f(h)}h{f(-w)}z"
        c = lambda dx,dy: f"a{f(r)} {f(r)} 0 0 1 {f(dx)} {f(dy)}"
        return f"M{f(x+r)} {f(y)}h{f(w-2*r)}{c(r,r)}v{f(h-2*r)}{c(-r,r)}h{f(-(w-2*r))}{c(-r,-r)}v{f(-(h-2*r))}{c(r,-r)}z"
    if t == "line": return f"M{a['x1']} {a['y1']}L{a['x2']} {a['y2']}"
    if t in ("polyline","polygon"):
        p = a["points"].replace(","," ").split(); s = "M"+" ".join(p[:2])+"".join("L"+" ".join(p[i:i+2]) for i in range(2,len(p),2)); return s + ("z" if t=="polygon" else "")
    return ""
src, out, names = sys.argv[1], sys.argv[2], sys.argv[3:]
L = ["package com.urujlabs.thumbolt.ime", "", "/** Icon outlines on a 24 by 24 sheet, from Lucide (ISC licence, see CREDITS.md). Made by tools/data/icons.py. */", "object IconData {", "    val PATHS: Map<String, String> = mapOf("]
for i in sorted(set(names)):
    d = "|".join(conv(e) for e in E.parse(os.path.join(src, i + ".svg")).getroot())
    L.append(f'        "{i}" to "{d.strip()}",')
L += ["    )", "}", ""]
open(out, "w").write("\n".join(L)); print(len(set(names)), "icons")
