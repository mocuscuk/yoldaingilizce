"""Writes warmup.json for every language from the lists here.

Run from anywhere: python3 tools/warmup/build.py
The warm-up words are taught first to someone who starts a language from zero.
"""
import importlib
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "..", "app", "src", "main", "assets")
CODES = ["en", "de", "it", "es", "el"]
BAD = re.compile(r"[\[\]{}<>*#_|\\/@]")

sys.path.insert(0, HERE)


def check(code, words):
    problems = []
    seen = set()
    for w, tr, ex, ext in words:
        if not (w.strip() and tr.strip() and ex.strip() and ext.strip()):
            problems.append(f"{code}: empty field in {w}")
        if len(w.split()) > 5 or not 1 <= len(ex.split()) <= 6 or any(BAD.search(s) for s in (w, tr, ex, ext)):
            problems.append(f"{code}: length or characters: {w} / {ex}")
        if w.lower() in seen:
            problems.append(f"{code}: duplicate {w}")
        seen.add(w.lower())
    if len(words) < 150:
        problems.append(f"{code}: only {len(words)} words, needs 150")
    return problems


def main():
    problems = []
    for code in CODES:
        words = importlib.import_module(code).WORDS
        problems += check(code, words)
        out = [{"w": w, "tr": tr, "ex": ex, "ext": ext, "lv": "A1"} for w, tr, ex, ext in words]
        folder = ASSETS if code == "en" else os.path.join(ASSETS, code)
        with open(os.path.join(folder, "warmup.json"), "w", encoding="utf-8") as f:
            json.dump(out, f, ensure_ascii=False, indent=1)
            f.write("\n")
        print(f"{code}: {len(out)} warm-up words")
    for p in problems:
        print(p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
