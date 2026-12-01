"""Small helpers so the Greek content can be written compactly.

A topic: T(id, title, tr, tip, intro, items)
  intro: Turkish lines as plain strings, Greek examples as I("...").
  items: R("right sentence") or W("wrong sentence", "fixed sentence", "Turkish reason").
"""


class I(str):
    """A Greek example line inside a topic explanation."""


def R(s):
    return {"s": s, "ok": True, "fix": "", "why": ""}


def W(s, fix, why):
    return {"s": s, "ok": False, "fix": fix, "why": why}


def T(id, title, tr, tip, intro, items):
    return {"id": id, "title": title, "tr": tr, "tip": tip, "intro": intro, "items": items}


def V(w, tr, ex, tp=""):
    """A word: Greek (nouns with their article), Turkish meaning, a Greek example."""
    return {"w": w, "tr": tr, "ex": ex, "tp": tp}


def L(el, tr, *wrong):
    """A listening sentence: Greek, its Turkish meaning, two close but wrong meanings."""
    return {"en": el, "tr": tr, "wrong": list(wrong)}


def D(id, tr, lines, qs):
    """A dialogue: lines as (speaker 0 or 1, text), questions as (statement, true?, line index, Turkish why)."""
    return {
        "id": id,
        "tr": tr,
        "lines": [{"who": w, "t": t} for w, t in lines],
        "qs": [{"s": s, "ok": ok, "at": at, "why": why} for s, ok, at, why in qs],
    }
