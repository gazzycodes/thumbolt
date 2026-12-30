#!/usr/bin/env python3
"""Fails if a private name is in the code, in a commit or in a commit's note.
The words are kept outside the repo: give the list with --words or in KEYBOARD_PRIVATE_WORDS.
usage: check-names.py [--words FILE] [commits...]   Without commits, everything under version control as it stands now.
Prints where a word was found, never the word."""
import os, re, subprocess, sys

def git(*a): return subprocess.run(["git", *a], capture_output=True, check=True).stdout
args = sys.argv[1:]; path = os.environ.get("KEYBOARD_PRIVATE_WORDS", "")
if "--words" in args: i = args.index("--words"); path = args[i + 1]; del args[i:i + 2]
if not path or not os.path.isfile(path): sys.exit("No list of private words. Say where it is with --words or KEYBOARD_PRIVATE_WORDS.")
words = [re.compile(w.strip().encode(), re.I) for w in open(path, encoding="utf-8") if w.strip() and not w.startswith("#")]
if not words: sys.exit("The list of private words is empty.")
bad = []
def look(data, where):
    if b"\0" in data: return  # packed word lists and pictures are only noise here
    for n, line in enumerate(data.split(b"\n"), 1):
        if any(w.search(line) for w in words): bad.append(f"{where}:{n}")
if args:
    for c in git("rev-list", *args).decode().split():
        look(git("log", "-1", "--format=%an %ae %cn %ce%n%B", c), f"{c[:8]} note")
        for f in git("diff-tree", "--root", "-m", "--no-commit-id", "--name-only", "-r", "-z", "--diff-filter=d", c).split(b"\0"):
            if f: look(f, f"{c[:8]} file name"); look(git("show", c + ":" + f.decode()), f"{c[:8]} {f.decode()}")
else:
    for f in git("ls-files", "-z").split(b"\0"):
        if f and os.path.isfile(f): look(f, "file name"); look(open(f, "rb").read(), f.decode())
if bad: sys.exit("Private words found, nothing may go out:\n  " + "\n  ".join(sorted(set(bad))))
print("No private words.")
