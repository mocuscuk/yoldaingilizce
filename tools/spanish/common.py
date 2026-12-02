"""Small helpers so the Spanish content can be written compactly.

A topic: T(id, title, tr, tip, intro, items)
  intro: Turkish lines as plain strings, Spanish examples as I("...").
  items: R("right sentence") or W("wrong sentence", "fixed sentence", "Turkish reason").
"""


class I(str):
    """A Spanish example line inside a topic explanation."""


def R(s):
    return {"s": s, "ok": True, "fix": "", "why": ""}


def W(s, fix, why):
    return {"s": s, "ok": False, "fix": fix, "why": why}


def T(id, title, tr, tip, intro, items):
    return {"id": id, "title": title, "tr": tr, "tip": tip, "intro": intro, "items": items}


def V(w, tr, ex, tp=""):
    """A word: Spanish (nouns with their article), Turkish meaning, a Spanish example."""
    return {"w": w, "tr": tr, "ex": ex, "tp": tp}


def L(it, tr, *wrong):
    """A listening sentence: Spanish, its Turkish meaning, two close but wrong meanings."""
    return {"en": it, "tr": tr, "wrong": list(wrong)}


def D(id, tr, lines, qs):
    """A dialogue: lines as (speaker 0 or 1, text), questions as (statement, true?, line index, Turkish why)."""
    return {
        "id": id,
        "tr": tr,
        "lines": [{"who": w, "t": t} for w, t in lines],
        "qs": [{"s": s, "ok": ok, "at": at, "why": why} for s, ok, at, why in qs],
    }
