#!/usr/bin/env python3
"""Builds the word lists for correction and suggestions: assets/words/<code>.bin and assets/words/world.bin.

  python3 tools/data/words.py WORDFREQ_DATA_DIR CLDR_DATES_DIR CLDR_NAMES_DIR SCOWL_DIR OUT_DIR
  (SCOWL_DIR holds the folders us and gb, each with index.aff and index.dic from the npm packages dictionary-en and dictionary-en-gb)

How often each word is used comes from the wordfreq package (data under CC BY-SA 4.0, see CREDITS.md). Names that are
always written with a capital come from Unicode CLDR. The lists are trees, so one walk finds every word near a typed one:
  "WT1", node count (int), then for all nodes, level by level: letter (2 bytes each), number of children with 128 added
  if the word is always capitalized (1 byte each), how common the word ending here is (1 byte each, 0 for none, else 30
  times the power of ten per billion words).
world.bin holds common words of many languages, and of Indian languages as people spell them in Latin letters. It is
never used to change anything: only to notice that a word is real somewhere and leave it alone.
"""
import gzip, json, os, re, struct, sys, unicodedata
import msgpack
WF, DATES, NAMES, SCOWL, OUT = sys.argv[1:6]
os.makedirs(OUT, exist_ok=True)

def load(l):
    f = f'{WF}/large_{l}.msgpack.gz'
    if not os.path.exists(f): f = f'{WF}/small_{l}.msgpack.gz'
    x = msgpack.load(gzip.open(f), raw=False)[1:]
    return {w: 9 - i / 100 for i, ws in enumerate(x) for w in ws}

SCRIPT = {'ar': 'ARABIC', 'fa': 'ARABIC', 'ur': 'ARABIC', 'bg': 'CYRILLIC', 'mk': 'CYRILLIC', 'ru': 'CYRILLIC', 'uk': 'CYRILLIC', 'el': 'GREEK', 'he': 'HEBREW', 'hi': 'DEVANAGARI', 'bn': 'BENGALI', 'ta': 'TAMIL'}
LIST = 'ar bg bn ca cs da de el en es fa fi fil fr he hi hu id is it lt lv mk ms nb nl pl pt ro ru sh sk sl sv ta tr uk ur vi'.split()
ONE = {'en': 'a i', 'es': 'a e o u y', 'fr': 'a à y ô', 'it': 'a e è i o', 'pt': 'a e o é à', 'pl': 'a i o u w z', 'cs': 'a i o u v k s z', 'sk': 'a i o u v k s z', 'sl': 'a k o s v z', 'sh': 'a i o u k s', 'ca': 'a e i o', 'ru': 'а в и к о с у я', 'uk': 'а в і з й о у є я', 'bg': 'а в и о с', 'mk': 'а в е и о с', 'sv': 'i å ö', 'da': 'i å ø', 'nb': 'i å', 'hu': 'a s', 'ro': 'a e o', 'tr': 'o', 'el': 'η ο ή'}
MARKS = {'\u200c', "'"}

def good(w, l):
    s = SCRIPT.get(l, 'LATIN')
    if not 1 <= len(w) <= 24: return False
    if len(w) == 1: return w in ONE.get(l, '').split()
    letters = 0
    for c in w:
        if c in MARKS: continue
        k = unicodedata.category(c)
        if k[0] == 'M': continue
        if k[0] != 'L' or not unicodedata.name(c, '').startswith(s): return False
        letters += 1
    if w[0] in MARKS or w[-1] == '\u200c': return False
    return letters >= 1 and not re.search(r'(.)\1\1', w)

def names(l):
    """Days, months, languages and places that this language writes with a capital."""
    out = set(); codes = {'nb': 'no', 'sh': 'hr'}.get(l, l)
    def add(v):
        if isinstance(v, dict): [add(x) for x in v.values()]
        elif isinstance(v, str) and re.fullmatch(r"[^\W\d_]{4,}", v) and v[0].isupper() and v[1:].islower(): out.add(v)
    for f in ('ca-gregorian.json',):
        p = f'{DATES}/{codes}/{f}'
        if os.path.exists(p):
            g = json.load(open(p))['main'][codes]['dates']['calendars']['gregorian']
            for a in ('months', 'days'): add({k: g[a][k].get('wide') for k in g[a]})
    for f, k in (('languages.json', 'languages'), ('territories.json', 'territories')):
        p = f'{NAMES}/{codes}/{f}'
        if os.path.exists(p): add(json.load(open(p))['main'][codes]['localeDisplayNames'][k])
    return {w.lower() for w in out} - {'may', 'march', 'polish', 'turkey', 'latin', 'mars', 'mai', 'august', 'even'}

def scowl():
    """English words that are spelled right, with all their endings, and the names among them: those only ever written with a capital."""
    low, up = set(), set()
    for v in ('us', 'gb'):
        rules = {}
        for l in open(f'{SCOWL}/{v}/index.aff', encoding='utf-8'):
            t = l.split()
            if len(t) >= 5 and t[0] in ('PFX', 'SFX'): rules.setdefault(t[1], []).append((t[0], '' if t[2] == '0' else t[2], '' if t[3] == '0' else t[3].split('/')[0], re.compile(('^' + t[4]) if t[0] == 'PFX' else (t[4] + '$'))))
        def ends(w, fl):
            out = {w}
            for kind in ('SFX', 'PFX'):
                for x in list(out):
                    for f in fl:
                        for k, cut, add, cond in rules.get(f, ()):
                            if k == kind and cond.search(x): out.add((x[:len(x) - len(cut)] if cut else x) + add if k == 'SFX' else add + x[len(cut):])
            return out
        for l in open(f'{SCOWL}/{v}/index.dic', encoding='utf-8').read().split('\n')[1:]:
            w, _, fl = l.partition('/')
            if not w or not w[0].isalpha(): continue
            for x in ends(w, fl):
                if x.islower(): low.add(x)
                elif x[0].isupper() and x[1:].islower(): up.add(x.lower())
    return low, up - low

INFORMAL = set('gonna wanna gotta kinda sorta dunno lemme gimme tryna yeah yea nope yep haha lol btw idk omg okay hmm'.split())
gone = []
def slips(words, l):
    """The counts come from real text, so common misspellings are in them too. Out goes a word that is one classic slip away
    from another at least a hundred times as common: two letters swapped, a letter doubled or not, a vowel mixed up."""
    if l in SCRIPT and SCRIPT[l] not in ('CYRILLIC', 'GREEK'): return words
    out = {}; v = 'aeiou'; en = l == 'en'
    for w, z in words.items():
        n = len(w); bad = False; f = lambda x: words.get(x, 0) - z
        if en:
            # Spelled right, or a name, or simply too common to be a slip.
            if w not in RIGHT and any(words.get(w[:i] + "'" + w[i:], 0) >= 4.5 for i in range(1, n)): gone.append(w); continue
            if w in RIGHT or w in PEOPLE or w in INFORMAL or z >= 3.9 or n < 4: out[w] = z; continue
            near = {w[:i] + w[i+1:] for i in range(n)} | {w[:i] + w[i+1] + w[i] + w[i+2:] for i in range(n - 1)} | {w[:i] + c + w[i:] for i in range(n + 1) for c in "abcdefghijklmnopqrstuvwxyz'"} | {w[:i] + c + w[i+1:] for i in range(n) if w[i] in v for c in v}
            bad = any(x in RIGHT and f(x) >= (1.2 if n > 5 else 1.8) for x in near)
        elif n > 3 and z < 5:
            for i in range(n - 1):
                if w[i] != w[i+1] and f(w[:i] + w[i+1] + w[i] + w[i+2:]) >= (2 if n > 4 and i > 0 else 2.4): bad = True
                if w[i] == w[i+1] and n > 5 and f(w[:i] + w[i+1:]) >= 2: bad = True
            if n > 4:
                for i in range(1, n):
                    if f(w[:i] + w[i-1] + w[i:]) >= 2 and w[i-1] not in 'aiu': bad = True
            if n > 6:
                for i in range(2, n - 1):
                    if w[i] in v and any(c != w[i] and f(w[:i] + c + w[i+1:]) >= 2.2 for c in v): bad = True
        if not bad: out[w] = z
        elif en and z > 2.6: gone.append(w)
    if en: print('left out:', ' '.join(gone[:200]))
    return out

def write(name, words, caps=()):
    root = {}
    for w, z in words.items():
        n = root
        for c in w: n = n.setdefault(c, {})
        n[''] = max(1, min(255, round(z * 30))); 
        if w in caps: n['^'] = 1
    lab, kids, freq = [], bytearray(), bytearray(); level = [('\0', root)]
    while level:
        nxt = []
        for c, n in level:
            ch = sorted(k for k in n if len(k) == 1 and k != '^'); assert len(ch) < 128
            lab.append(ord(c)); kids.append(len(ch) | (128 if '^' in n else 0)); freq.append(n.get('', 0)); nxt += [(k, n[k]) for k in ch]
        level = nxt
    b = b'WT1\0' + struct.pack('>i', len(lab)) + struct.pack(f'>{len(lab)}H', *lab) + bytes(kids) + bytes(freq)
    open(f'{OUT}/{name}.bin', 'wb').write(b)
    print(name, len(words), 'words', len(lab), 'nodes', len(gzip.compress(b)) // 1024, 'KB packed')

# ---- Indian languages in Latin letters, spelled the many ways people do
CONS = dict(zip(range(0x15, 0x3A), 'k kh g gh n ch chh j jh n t th d dh n t th d dh n n p ph b bh m y r r l l zh v sh sh s h'.split())); CONS.update(dict(zip(range(0x58, 0x60), 'q kh g z d dh f y'.split())))
VOW = {5: 'a', 6: 'A', 7: 'i', 8: 'I', 9: 'u', 10: 'U', 11: 'ri', 13: 'e', 14: 'e', 15: 'e', 16: 'ai', 17: 'o', 18: 'o', 19: 'o', 20: 'au'}
SIGN = {k + 0x38: v for k, v in VOW.items()}; DOT = {'k': 'q', 'j': 'z', 'ph': 'f'}
def roman(w):
    block = (ord(next(c for c in w if 0x900 <= ord(c) < 0xD80)) - 0x900) // 128; L = []; i = 0
    at = lambda i: ord(w[i]) - 0x900 - block * 128 if i < len(w) else -1
    while i < len(w):
        o = at(i)
        if o in CONS:
            c = CONS[o]; i += 1
            if at(i) == 0x3C: c = DOT.get(c, c); i += 1
            if at(i) in SIGN: L.append([c, SIGN[at(i)], '']); i += 1
            elif at(i) == 0x4D: L.append([c, None, '']); i += 1
            else: L.append([c, '', ''])
            continue
        if o in VOW: L.append(['', VOW[o], ''])
        elif o in (1, 2) and L: L[-1][2] += 'n'
        i += 1
    if block < 4 and len(L) > 1 and L[-1][1] == '' and not L[-1][2]:
        a, b = L[-2][0], L[-1][0]
        if L[-2][1] is not None or block == 0 and not (b in 'ry' or b in 'vn' and a != 'r'): L[-1][1] = None
    if block in (0, 2, 3):
        for k in range(len(L) - 2, 0, -1):
            if L[k][1] == '' and not L[k][2] and L[k-1][1] is not None and L[k+1][1] is not None and L[k+1][0] and not (k + 1 == len(L) - 1 and L[k+1][1] == ''): L[k][1] = None
    return ''.join(c + ('o' if block == 1 else 'a' if v == '' else v or '') .replace('oa', 'o') + e if v is not None else c + e for c, v, e in L)
def spellings(r):
    out = {r.replace('A', 'a').replace('I', 'i').replace('U', 'u'): 0.0}
    def add(f, cost):
        for w, c in list(out.items()):
            x = f(w)
            if x != w and len(x) > 1: out[x] = min(out.get(x, 99), c + cost)
    base = r
    for a, i, u, c in (('aa', 'i', 'u', .5), ('a', 'ee', 'oo', .5), ('aa', 'ee', 'oo', .9), ('a', 'i', 'oo', .4), ('a', 'ee', 'u', .4)): out.setdefault(base.replace('A', a).replace('I', i).replace('U', u), c)
    add(lambda w: w[:-1] if w.endswith('n') and len(w) > 3 else w, .2); add(lambda w: w.replace('v', 'w'), .2); add(lambda w: w.replace('chh', 'ch'), .1)
    add(lambda w: re.sub(r'([bcdfgjklmnprst])\1', r'\1', w), .4); add(lambda w: w.replace('ph', 'f'), .2); add(lambda w: w.replace('z', 'j'), .3); add(lambda w: w.replace('q', 'k'), .1); add(lambda w: re.sub('en$', 'ein', w), .1); add(lambda w: re.sub('e$', 'ay', w), .9); add(lambda w: re.sub('ay', 'ai', w), .6)
    return out

if __name__ == '__main__':
    world = {}; RIGHT, PEOPLE = scowl(); print(len(RIGHT), 'right,', len(PEOPLE), 'names')
    def meet(w, z, cap=9):
        if z > world.get(w, 0): world[w] = z
    for l in LIST:
        f = load(l); most = 110000 if l == 'en' else 60000
        words = {w: z for w, z in f.items() if good(w, l)}
        words = slips(dict(sorted(words.items(), key=lambda x: -x[1])[:most]), l); caps = names(l)
        for c in caps:
            if c not in words and good(c, l): words[c] = 2.0
        write(l, words, caps)
        if l == 'en':
            en = words; people = sorted(w for w in PEOPLE if words.get(w, 0) >= 2.4 and w not in caps and "'" not in w); open(f'{OUT}/en-names.txt', 'w').write('\n'.join(people)); print(len(people), 'names kept, like', people[::len(people) // 12])
        if l not in SCRIPT and l not in ('en', 'vi'):
            for w, z in list(words.items())[:9000]: meet(w, z)
        if l in ('hi', 'bn', 'ta'):
            for w, z in list(words.items())[:14000 if l == 'hi' else 6000]:
                if len(w) < 2: continue
                for s, c in spellings(roman(w)).items():
                    if re.fullmatch('[a-z]{2,20}', s): meet(s, z - c)
    # Slips in English far more often than words of a language nobody chose.
    for w in 'adress tommorow tommorrow tomorow liek tiem heloo helo wich im ive dont cant wont didnt doesnt isnt thats'.split(): world.pop(w, None)
    # A common English word with two letters swapped is far more often a slip than a word of a language nobody chose.
    for w in [w for w, z in world.items() if len(w) > 2 and z < 5.6 and any(w[i] != w[i+1] and en.get(w[:i] + w[i+1] + w[i] + w[i+2:], 0) > max(6, z + 1.5) for i in range(len(w) - 1))]: print(w, end=' '); del world[w]
    write('world', world)
    print({w: round(world.get(w, 0), 1) for w in 'hai hain nahi nahin kya kyu kyun acha achha accha bahut bohot yaar tha thi main mein karna krna raha rha abhi bhi tum mera theek thik baat ghar aur matlab chalo batao wala'.split()})
