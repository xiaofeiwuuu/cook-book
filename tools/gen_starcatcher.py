#!/usr/bin/env python3
"""Starcatcher's fish say, in their own data files, where they are caught: biome, dimension, fluid, height, time of day, weather and bait.
This writes src/pack/resources/assets/cookbook/cookbook_sources/starcatcher.json from them: "catch:key=value;key=value" entries that the book turns into words."""
import glob, json, os, sys, zipfile, collections

root = sys.argv[1]
jar = glob.glob(os.path.join(root, "mods", "starcatcher-*.jar"))[0]
z = zipfile.ZipFile(jar)
MIN_Y, MAX_Y = -2147483648, 2147483647

def clock(ranges):
    out = []
    for r in ranges:
        a, b = r["first"], r["second"]
        out.append({(0, 12700): "day", (12700, 24000): "night", (16500, 19500): "midnight", (4500, 7500): "noon"}.get((a, b), "t%d-%d" % (a, b)))
    return "+".join(out)

entries, tags_used = {}, collections.Counter()
for n in sorted(z.namelist()):
    if not (n.startswith("data/starcatcher/starcatcher/fish/") and n.endswith(".json")):
        continue
    j = json.loads(z.read(n))
    item = (j.get("catch_info") or {}).get("item")
    if not item:
        continue
    parts = collections.OrderedDict()
    def add(key, vals):
        vals = [v for v in vals if v]
        if vals:
            parts[key] = ",".join(dict.fromkeys(parts.get(key, "").split(",") + vals) if key in parts else vals).strip(",")
    for r in j.get("restrictions", []):
        t = r.get("type", "").split(":")[-1]
        if t == "dimension":
            dims = r.get("dimensions", [])
            if dims and dims != ["minecraft:overworld"]:
                add("dim", [d.split(":")[1] for d in dims])
        elif t == "biome":
            ins = list(r.get("biomes", [])) + ["#" + x for x in r.get("biomes_tags", [])]
            nots = list(r.get("biomes_blacklist", [])) + ["#" + x for x in r.get("biomes_blacklist_tags", [])]
            for x in ins + nots:
                if x.startswith("#"):
                    tags_used[x[1:]] += 1
            add("in", ins); add("not", nots)
        elif t == "fluid":
            add("fluid", [f.split(":")[1] for f in r.get("fluids", [])])
        elif t == "elevation_restriction":
            lo, hi = r.get("min_y", MIN_Y), r.get("max_y", MAX_Y)
            parts["y"] = "%s:%s" % ("" if lo <= MIN_Y else lo, "" if hi >= MAX_Y else hi)
        elif t == "daytime_restriction":
            parts["time"] = clock(r.get("ranges", []))
        elif t == "weather_restriction":
            parts["weather"] = r.get("weather", "")
        elif t == "bait":
            add("bait", list(r.get("baits", {}).keys()))
    if parts:
        entries[item] = ["catch:" + ";".join("%s=%s" % kv for kv in parts.items())]
p = os.path.join(os.path.dirname(__file__), "..", "src/pack/resources/assets/cookbook/cookbook_sources/starcatcher.json")
json.dump(entries, open(p, "w"), indent=0, ensure_ascii=False, sort_keys=True)
print(len(entries), "fish")
print("biome tags used:", dict(tags_used))
for k in ("starcatcher:thunder_bass", "starcatcher:voidbiter", "starcatcher:ward", "starcatcher:sage_catfish", "starcatcher:dripfin"):
    print(k, entries.get(k))
