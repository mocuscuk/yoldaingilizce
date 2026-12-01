"""Writes the Italian content into app/src/main/assets/it/ from the level files here.

Run from anywhere: python3 tools/italian/build.py
Then check it: python3 tools/check_content.py it
"""
import importlib
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "..", "app", "src", "main", "assets", "it")
LEVELS = ["A1", "A2", "B1", "B2", "C1"]

sys.path.insert(0, HERE)


def load(name):
    try:
        return importlib.import_module(name)
    except ModuleNotFoundError as e:
        if e.name == name:
            return None
        raise


def main():
    topics, items, words, topic_words, listening, dialogues = [], [], [], [], [], []
    for lv in LEVELS:
        g = load(lv.lower())
        if g is not None:
            for t in g.TOPICS:
                intro = [{"t": str(line), "en": True} if type(line).__name__ == "I" else {"t": line} for line in t["intro"]]
                topics.append({"id": t["id"], "title": t["title"], "tr": t["tr"], "lv": lv, "tip": t["tip"], "intro": intro})
                items.extend(dict(it, topic=t["id"]) for it in t["items"])
        m = load(lv.lower() + "_more")
        if m is not None:
            words.extend(dict(w, lv=lv) for w in m.WORDS)
            topic_words.extend(dict(w, lv=lv) for w in m.TOPIC_WORDS)
            listening.extend(dict(x, lv=lv) for x in m.LISTENING)
            dialogues.extend(dict(d, lv=lv) for d in m.DIALOGUES)

    def strip_tp(ws):
        return [{k: v for k, v in w.items() if not (k == "tp" and v == "")} for w in ws]

    items = [{"topic": i["topic"], "s": i["s"], "ok": i["ok"], "fix": i["fix"], "why": i["why"]} for i in items]
    out = {
        "grammar.json": {"topics": topics, "items": items},
        "words.json": strip_tp(words),
        "topic_words.json": topic_words,
        "listening.json": [{"lv": x["lv"], "en": x["en"], "tr": x["tr"], "wrong": x["wrong"]} for x in listening],
        "dialogues.json": [{"id": d["id"], "lv": d["lv"], "tr": d["tr"], "lines": d["lines"], "qs": d["qs"]} for d in dialogues],
    }
    os.makedirs(OUT, exist_ok=True)
    for name, data in out.items():
        with open(os.path.join(OUT, name), "w", encoding="utf-8") as f:
            json.dump(data, f, ensure_ascii=False, indent=1)
            f.write("\n")
    print(f"{len(topics)} topics, {len(items)} sentences, {len(words)}+{len(topic_words)} words, "
          f"{len(listening)} listening, {len(dialogues)} dialogues")


if __name__ == "__main__":
    main()
