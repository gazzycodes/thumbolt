"""Makes app/src/main/assets/langs.txt from Unicode CLDR (npm cldr-misc-full): one line per language,
code <tab> script <tab> letters <tab> punctuation. Run: python3 -I langs.py <package folder> <out file>"""
import json, os, re, sys, unicodedata
SCRIPTS = ["LATIN","CYRILLIC","GREEK","HEBREW","ARABIC","DEVANAGARI","BENGALI","GUJARATI","GURMUKHI","TAMIL","TELUGU","KANNADA","MALAYALAM","ORIYA","THAI","GEORGIAN","ARMENIAN","HANGUL"]
def parse(s):
    s = s.strip()
    if s.startswith("["): s = s[1:-1]
    s = re.sub(r"\\u([0-9A-Fa-f]{4})", lambda m: chr(int(m[1],16)), s)
    out, i = [], 0
    while i < len(s):
        c = s[i]
        if c == " ": i += 1; continue
        if c == "{":
            j = s.index("}", i); out.append(s[i+1:j].replace("\\","")); i = j+1; continue
        if c == "\\": out.append(s[i+1]); i += 2; continue
        if i+2 < len(s) and s[i+1] == "-" and s[i+2] not in " ]":
            out += [chr(x) for x in range(ord(c), ord(s[i+2])+1)]; i += 3; continue
        out.append(c); i += 1
    return out
root, out = os.path.join(sys.argv[1], "main"), sys.argv[2]
rows = []
for d in sorted(os.listdir(root)):
    if re.search(r"-([A-Z]{2}|\d{3})$", d) or d == "und": continue
    try: c = json.load(open(os.path.join(root, d, "characters.json"), encoding="utf-8"))["main"][d]["characters"]
    except (OSError, KeyError): continue
    main = parse(c.get("exemplarCharacters", "[]"))
    if not main: continue
    count = {}
    for x in main:
        for ch in x:
            n = unicodedata.name(ch, "").split(" ")[0]
            if n in SCRIPTS: count[n] = count.get(n, 0) + 1
    if not count: continue
    script = max(count, key=count.get)
    aux = parse(c.get("auxiliary", "[]"))
    ok = lambda x: x and all(unicodedata.category(ch)[0] in "LM" or ch in "'’ʼ\u200c\u200d" for ch in x)
    if script == "HANGUL": main, aux = [], []
    letters = [x for x in dict.fromkeys(unicodedata.normalize("NFC", x) for x in main) if ok(x)]
    more = [x for x in dict.fromkeys(unicodedata.normalize("NFC", x) for x in aux) if ok(x) and x not in letters]
    punct = [x for x in parse(c.get("punctuation", "[]")) if len(x) == 1 and unicodedata.category(x)[0] == "P" and ord(x) > 0x2ff and not 0x2000 <= ord(x) <= 0x206f]
    rows.append("\t".join([d, script, " ".join(letters), " ".join(more), " ".join(punct)]))
open(out, "w", encoding="utf-8").write("\n".join(rows) + "\n")
print(len(rows), "languages")
