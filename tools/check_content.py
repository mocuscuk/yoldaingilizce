"""Checks a language's bundled content the way the app checks AI content, and more.

python3 tools/check_content.py it
Prints every problem and exits with 1 when there is one.
"""
import json
import os
import re
import sys
import unicodedata

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets")
LEVELS = ["A1", "A2", "B1", "B2", "C1"]
BAD = re.compile(r"[\[\]{}<>*#_|\\/@]")
WORD_RANGE = {"A1": (35, 110), "A2": (50, 140), "B1": (70, 180), "B2": (90, 220), "C1": (100, 240)}


def plain(s):
    s = s.lower().replace("’", "'").replace("ς", "σ").replace("ß", "ss")
    s = "".join(c for c in unicodedata.normalize("NFD", s) if unicodedata.category(c) != "Mn")
    return re.sub(r"\s+", " ", re.sub(r"[^\w' ]", " ", s)).strip()


def nwords(s):
    return len(s.split())


def clean(s, n):
    return bool(s.strip()) and len(s) <= n and not BAD.search(s)


def main(code):
    folder = ROOT if code == "en" else os.path.join(ROOT, code)
    load = lambda n: json.load(open(os.path.join(folder, n), encoding="utf-8"))
    problems = []
    p = problems.append

    g = load("grammar.json")
    ids = [t["id"] for t in g["topics"]]
    if len(set(ids)) != len(ids):
        p("duplicate topic ids")
    order = [LEVELS.index(t["lv"]) for t in g["topics"]]
    if order != sorted(order):
        p("topics are not ordered by level")
    seen = set()
    for t in g["topics"]:
        tid = t["id"]
        for k in ("title", "tr", "tip"):
            if not t[k].strip():
                p(f"{tid}: empty {k}")
        if len(t["intro"]) < 5 or not any(l.get("en") for l in t["intro"]):
            p(f"{tid}: explanation too short or without examples")
        for l in t["intro"]:
            if BAD.search(l["t"]):
                p(f"{tid}: odd character in explanation: {l['t']}")
        its = [i for i in g["items"] if i["topic"] == tid]
        ok = sum(i["ok"] for i in its)
        if len(its) < 12 or ok < 4 or len(its) - ok < 4:
            p(f"{tid}: {len(its)} sentences, {ok} right")
    for i in g["items"]:
        s = i["s"]
        if i["topic"] not in ids:
            p(f"unknown topic {i['topic']}")
        if not clean(s, 200) or not 3 <= nwords(s) <= 18:
            p(f"sentence length or characters: {s}")
        key = plain(s)
        if key in seen:
            p(f"duplicate sentence: {s}")
        seen.add(key)
        if i["ok"]:
            if i["fix"] and plain(i["fix"]) != plain(s):
                p(f"right sentence with a fix: {s}")
        else:
            if not clean(i["fix"], 200) or not i["why"].strip() or plain(i["fix"]) == plain(s):
                p(f"wrong sentence without a proper fix or reason: {s}")

    words = load("words.json") + load("topic_words.json")
    wseen = set()
    for w in words:
        if not (clean(w["w"], 60) and w["tr"].strip() and len(w["tr"]) <= 80 and clean(w["ex"], 200)
                and nwords(w["w"]) <= 5 and 3 <= nwords(w["ex"]) <= 16 and plain(w["w"]) != plain(w["ex"])):
            p(f"word: {w}")
        if w["lv"] not in LEVELS:
            p(f"word level: {w}")
        if plain(w["w"]) in wseen:
            p(f"duplicate word: {w['w']}")
        wseen.add(plain(w["w"]))

    if os.path.exists(os.path.join(folder, "warmup.json")):
        warm = load("warmup.json")
        if len(warm) < 150:
            p(f"only {len(warm)} warm-up words")
        for w in warm:
            if not (clean(w["w"], 60) and w["tr"].strip() and clean(w["ex"], 200) and w["ext"].strip()
                    and 1 <= nwords(w["ex"]) <= 6):
                p(f"warm-up word: {w}")
        if len({plain(w["w"]) for w in warm}) != len(warm):
            p("duplicate warm-up words")

    for x in load("listening.json"):
        if not (clean(x["en"], 200) and x["tr"].strip() and len(x["wrong"]) == 2 and x["tr"] not in x["wrong"]):
            p(f"listening: {x}")

    dseen = set()
    for d in load("dialogues.json"):
        did = d["id"]
        if did in dseen:
            p(f"duplicate dialogue {did}")
        dseen.add(did)
        lines, qs = d["lines"], d["qs"]
        n = sum(nwords(l["t"]) for l in lines)
        lo, hi = WORD_RANGE[d["lv"]]
        if not 4 <= len(lines) <= 16:
            p(f"{did}: {len(lines)} lines")
        if any(not l["t"].strip() or len(l["t"]) > 400 or l["who"] not in (0, 1) or BAD.search(l["t"]) for l in lines):
            p(f"{did}: bad line")
        if len({l["who"] for l in lines}) < 2:
            p(f"{did}: one speaker")
        if not lo <= n <= hi:
            p(f"{did}: {n} words, needs {lo} to {hi}")
        if not 3 <= len(qs) <= 5:
            p(f"{did}: {len(qs)} questions")
        if any(not q["s"].strip() or len(q["s"]) > 250 or not 0 <= q["at"] < len(lines) or BAD.search(q["s"]) for q in qs):
            p(f"{did}: bad question")
        if all(q["ok"] for q in qs) or not any(q["ok"] for q in qs):
            p(f"{did}: answers all the same")
        if len({q["s"].strip().lower() for q in qs}) != len(qs):
            p(f"{did}: repeated question")

    for x in problems:
        print(x)
    print(f"{len(g['topics'])} topics, {len(g['items'])} sentences, {len(words)} words, {len(problems)} problems")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "it"))
