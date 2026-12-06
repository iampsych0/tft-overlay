#!/usr/bin/env python3
"""Builds app/src/main/assets/items-data.js (the item combination chart).

Item names, recipes, stats and descriptions come from the live set as OP.GG's
item guide lists it (Community Dragon lags behind new sets). Icons come from
Community Dragon where it has the item, otherwise from OP.GG. If OP.GG cannot
be read, the newest complete set in Community Dragon is used instead.

Run from the repository root:

    python3 tools/gen_items.py
    python3 tools/gen_items.py OPGG.html CDRAGON.json   # local copies
"""
import json
import re
import sys
import urllib.request

OPGG_URL = "https://op.gg/ko/tft/game-guide/items"
CDRAGON_URL = "https://raw.communitydragon.org/latest/cdragon/tft/ko_kr.json"
ICON_BASE = "https://raw.communitydragon.org/latest/game/"
OUT = "app/src/main/assets/items-data.js"

# Base components in the order the game lists them (without prefix).
COMPONENT_NAMES = [
    "BFSword", "RecurveBow", "NeedlesslyLargeRod", "TearOfTheGoddess", "ChainVest",
    "NegatronCloak", "GiantsBelt", "SparringGloves", "Spatula", "FryingPan",
]

# OP.GG stat icon token -> label
STAT_TOKENS = {
    "scaleAD": "공격력", "scaleAP": "주문력", "scaleAS": "공격 속도", "scaleHealth": "체력",
    "scaleArmor": "방어력", "scaleMR": "마법 저항력", "scaleManaRegen": "마나 회복",
    "scaleMana": "마나", "scaleCrit": "치명타 확률", "scaleDA": "피해 증폭",
    "scaleSV": "모든 피해 흡혈", "scaleDR": "내구력", "goldCoins": "골드",
}

# Community Dragon effect key -> (label, multiplier, suffix)
CD_STATS = {
    "AD": ("공격력", 100, "%"), "AP": ("주문력", 1, ""), "AS": ("공격 속도", 1, "%"),
    "Health": ("체력", 1, ""), "Armor": ("방어력", 1, ""), "MagicResist": ("마법 저항력", 1, ""),
    "ManaRegen": ("마나 회복", 1, ""), "Mana": ("마나", 1, ""), "CritChance": ("치명타 확률", 1, "%"),
}


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (tft-overlay build)"})
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read().decode("utf-8")


def icon_url(path):
    return ICON_BASE + re.sub(r"\.(tex|dds)$", ".png", path.lower())


def num(v):
    v = round(v, 1)
    return str(int(v)) if v == int(v) else str(v)


def tidy(s):
    s = re.sub(r"%i:[^%]*%", "", s)           # inline stat icons
    s = re.sub(r"\{\{[^}]*\}\}", "", s)        # keyword tooltips we cannot resolve
    s = re.sub(r"<br\s*/?>", "\n", s)
    s = re.sub(r"<[^>]+>", "", s)              # remaining markup, keep its text
    s = re.sub(r"[ \t]+", " ", s)
    s = re.sub(r"\n{3,}", "\n\n", s)
    return s.strip()


# ---------- OP.GG (live set) ----------

def opgg_items(html):
    """Item objects embedded in the page's Next.js data stream, by apiName."""
    chunks = re.findall(r'self\.__next_f\.push\(\[1,"(.*?)"\]\)</script>', html, flags=re.S)
    text = "".join(json.loads('"' + c + '"') for c in chunks)
    dec, items = json.JSONDecoder(), {}
    for m in re.finditer(r'\{"key":"[^"]+","apiName":', text):
        try:
            obj, _ = dec.raw_decode(text, m.start())
        except ValueError:
            continue
        if "category" in obj and "name" in obj:
            items[obj["apiName"]] = obj
    return items


def opgg_stats(s):
    out = []
    for value, token in re.findall(r"(\S+)\s*%i:(\w+)%", s or ""):
        label = STAT_TOKENS.get(token)
        if label:
            out.append(f"{label} +{value}")
    return out


def from_opgg(html, cd_by):
    src = opgg_items(html)
    comps = {}
    for api, it in src.items():
        if it.get("category") == "component":
            for n in COMPONENT_NAMES:
                if api.endswith("_" + n):
                    comps[n] = api
    if len(comps) != len(COMPONENT_NAMES):
        raise ValueError("components not found")
    components = [comps[n] for n in COMPONENT_NAMES]

    pairs = {}
    for api, it in src.items():
        comp = it.get("compositions") or []
        if len(comp) == 2 and all(c in components for c in comp):
            pairs["|".join(sorted(comp))] = api
    total = len(components) * (len(components) + 1) // 2
    if len(pairs) < total - 1:
        raise ValueError(f"only {len(pairs)} recipes")

    m = re.search(r"/img/set/(\d+)/", src[components[0]].get("imageUrl", ""))
    set_no = int(m.group(1)) if m else 0

    items = {}
    for api in set(components) | set(pairs.values()):
        it = src[api]
        cd = cd_by.get(api)
        icon = icon_url(cd["icon"]) if cd and cd.get("icon") else it.get("imageUrl", "")
        st = opgg_stats(it.get("statDescription"))
        desc = tidy(it.get("description") or "")
        if it.get("category") == "component":
            desc = ""                                   # just the stat line again
        items[api] = {"name": it["name"], "icon": icon, "stats": st, "desc": desc,
                      "from": it.get("compositions") or []}
    return set_no, components, pairs, items, "OP.GG · Community Dragon"


# ---------- Community Dragon (fallback) ----------

def cd_desc(desc, effects):
    def sub(m):
        v = effects.get(m.group(1))
        if not isinstance(v, (int, float)):
            return "?"
        return num(v * (float(m.group(2)) if m.group(2) else 1))
    return tidy(re.sub(r"@([A-Za-z0-9_{}]+)(?:\*([0-9.]+))?@", sub, desc))


def from_cdragon(data):
    by = {i["apiName"]: i for i in data["items"]}
    components = ["TFT_Item_" + n for n in COMPONENT_NAMES]
    total = len(components) * (len(components) + 1) // 2
    sets = sorted((s for s in data["setData"] if re.fullmatch(r"TFTSet\d+", s["mutator"])),
                  key=lambda s: s["number"], reverse=True)
    for s in sets:
        pairs = {}
        for api in s["items"]:
            comp = (by.get(api) or {}).get("composition") or []
            if len(comp) == 2 and all(c in components for c in comp):
                pairs["|".join(sorted(comp))] = api
        if len(pairs) >= total - 1:
            break
    else:
        raise SystemExit("no set with a complete item chart")
    items = {}
    for api in set(components) | set(pairs.values()):
        it = by[api]
        eff = {k: v for k, v in (it.get("effects") or {}).items() if isinstance(v, (int, float))}
        st = [f"{lab} +{num(eff[k] * mul)}{suf}" for k, (lab, mul, suf) in CD_STATS.items() if eff.get(k)]
        items[api] = {"name": it["name"], "icon": icon_url(it["icon"]), "stats": st,
                      "desc": cd_desc(it.get("desc") or "", eff), "from": it.get("composition") or []}
    return s["number"], components, pairs, items, "Community Dragon"


def existing_set():
    try:
        m = re.search(r'"set":(\d+)', open(OUT, encoding="utf-8").read())
        return int(m.group(1)) if m else 0
    except OSError:
        return 0


def main():
    opgg_src = sys.argv[1] if len(sys.argv) > 1 else None
    cd_src = sys.argv[2] if len(sys.argv) > 2 else None
    cd = json.load(open(cd_src, encoding="utf-8")) if cd_src else json.loads(fetch(CDRAGON_URL))
    cd_by = {i["apiName"]: i for i in cd["items"]}
    try:
        html = open(opgg_src, encoding="utf-8").read() if opgg_src else fetch(OPGG_URL)
        result = from_opgg(html, cd_by)
    except Exception as e:  # noqa: BLE001 - any failure means: use the fallback
        print(f"OP.GG unavailable ({e}); using Community Dragon", file=sys.stderr)
        result = from_cdragon(cd)
    set_no, components, pairs, items, source = result

    old = existing_set()
    if old and set_no < old:
        print(f"set {set_no} is older than the current data (set {old}); keeping {OUT}")
        return

    out = {"set": set_no, "source": source, "components": components, "pairs": pairs, "items": items}
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("// Generated by tools/gen_items.py. Do not edit.\n")
        f.write("window.ITEM_DATA = ")
        json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
        f.write(";\n")
    print(f"set {set_no} ({source}): {len(pairs)} recipes, {len(items)} items -> {OUT}")


if __name__ == "__main__":
    main()
