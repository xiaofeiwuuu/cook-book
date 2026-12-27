#!/usr/bin/env python3
"""
Builds src/pack/resources/assets/cookbook/cookbook_sources/pack.json (and cookbook_recipes/pack.json, cookbook_sources/vanilla_chests.json beside it) for the modpack the book is used with, by reading the mods' own data:
  * where the raw ingredients of food recipes come from (block, mob, chest and fishing loot tables), and
  * the Crock Pot dishes, which have no ingredient list, only conditions.
Usage: gen_pack_data.py <version folder>      (the folder that holds mods/ and kubejs/)
It is a best guess from the files: scripts that change loot or recipes at run time are not seen.
"""
import glob, json, re, sys, os, zipfile, collections

root = sys.argv[1]
out_path = os.path.join(os.path.dirname(__file__), "..", "src/pack/resources/assets/cookbook/cookbook_sources/pack.json")
FOOD_TYPES = {"farmersdelight:cooking", "kaleidoscope_cookery:pot", "kaleidoscope_cookery:stockpot", "dungeonsdelight:monster_cooking",
              "farm_and_charm:stove", "farm_and_charm:mincer", "brewinandchewin:fermenting", "brewinandchewin:keg_pouring",
              "ltc2:latiao_oven", "kaleidoscope_tavern:barrel", "immortalers_delight:enchantal_cooler", "create:mixing"}
VANILLA_FOODS = {"apple", "baked_potato", "beetroot_soup", "bread", "cake", "cooked_beef", "cooked_chicken", "cooked_cod", "cooked_mutton", "cooked_porkchop",
                 "cooked_rabbit", "cooked_salmon", "cookie", "dried_kelp", "golden_apple", "golden_carrot", "honey_bottle", "mushroom_stew", "pumpkin_pie",
                 "rabbit_stew", "suspicious_stew"}
FOODISH = re.compile(r"delight|cook|food|kitchen|chef|meal|bake|brew|farm|cuisine|crock|tavern|dish|snack|latiao|ltc|fruit|veggie|cosmo|butcher|meadow|bakery", re.I)

def norm(i, default_ns="minecraft"):
    return i if ":" in i else default_ns + ":" + i

tags = {}                      # "ns:path" -> list of values
recipes = []                   # (type, json, namespace-of-file)
# every loot table: (kind, id) -> {"items": set, "src": "jar" | "pack"}. kind is mob, harvest (a block), chest or fishing.
# A table the pack defines itself replaces the mods' table of the same id; scripts then add to tables and take things out.
tables = {}
def add_table(kind, arg, items, src):
    cur = tables.get((kind, arg))
    if cur is None or (src == "pack" and cur["src"] == "jar"):
        tables[(kind, arg)] = {"items": set(items), "src": src}
    elif src == cur["src"]:
        cur["items"] |= set(items)
chest_names = {}                 # chest table id -> the name the pack's own scripts give the structure
food_ns = set()

def read_json(b):
    try:
        return json.loads(b)
    except Exception:
        try:
            return json.loads(re.sub(r"//.*|/\*.*?\*/", "", b.decode("utf8", "ignore"), flags=re.S))
        except Exception:
            return None

def loot_items(node, acc):
    if isinstance(node, dict):
        if node.get("type") in ("minecraft:item", "item") and isinstance(node.get("name"), str):
            acc.add(norm(node["name"]))
        for k in ("entries", "children", "pools"):
            if k in node:
                loot_items(node[k], acc)
    elif isinstance(node, list):
        for n in node:
            loot_items(n, acc)

placed_f, configured_f, biome_json, biome_tags, placed_tags, modifiers = {}, {}, {}, {}, {}, []
loot_by_id, glm_list = {}, []

def handle_worldgen(name, data):
    m = re.match(r"data/([^/]+)/worldgen/(placed_feature|configured_feature|biome)/(.+)\.json$", name)
    if m:
        j = read_json(data)
        if j is not None:
            {"placed_feature": placed_f, "configured_feature": configured_f, "biome": biome_json}[m.group(2)][m.group(1) + ":" + m.group(3)] = j
        return
    m = re.match(r"data/([^/]+)/tags/worldgen/(biome|placed_feature)/(.+)\.json$", name)
    if m:
        j = read_json(data)
        if j is not None:
            (biome_tags if m.group(2) == "biome" else placed_tags).setdefault(m.group(1) + ":" + m.group(3), []).extend(j.get("values", []))
        return
    m = re.match(r"data/([^/]+)/forge/biome_modifier/(.+)\.json$", name)
    if m:
        j = read_json(data)
        if isinstance(j, dict):
            modifiers.append(j)
        return
    m = re.match(r"data/([^/]+)/loot_modifiers/(.+)\.json$", name)
    if m:
        j = read_json(data)
        if isinstance(j, dict):
            glm_list.append(j)

def handle(name, data, source_ns, src="jar"):
    handle_worldgen(name, data)
    m = re.match(r"data/([^/]+)/tags/items/(.+)\.json$", name)
    if m:
        j = read_json(data)
        if j:
            tags.setdefault(m.group(1) + ":" + m.group(2), []).extend(j.get("values", []))
        return
    m = re.match(r"data/([^/]+)/recipes?/(.+)\.json$", name)
    if m:
        j = read_json(data)
        if isinstance(j, dict) and j.get("type"):
            recipes.append((j["type"], j, m.group(1)))
        return
    m = re.match(r"data/([^/]+)/loot_tables/(.+)\.json$", name)
    if m:
        ns, path = m.group(1), m.group(2)
        j = read_json(data)
        if not j:
            return
        acc = set()
        loot_items(j.get("pools", []), acc)
        loot_by_id[ns + ":" + path] = acc
        last = path.split("/")[-1]
        if path.startswith("blocks/"):
            add_table("harvest", ns + ":" + last, acc, src)
        elif path.startswith("entities/"):
            add_table("mob", ns + ":" + last, acc, src)
        elif path.startswith(("chests/", "chest/")):
            add_table("chest", ns + ":" + path, acc, src)
        elif path.startswith("gameplay/fishing"):
            add_table("fishing", "", acc, src)

for jar in sorted(glob.glob(os.path.join(root, "mods", "*.jar"))):
    try:
        z = zipfile.ZipFile(jar)
    except Exception:
        continue
    names = z.namelist()
    mid = None
    if "META-INF/mods.toml" in names:
        mm = re.search(r'modId\s*=\s*"([^"]+)"', z.read("META-INF/mods.toml").decode("utf8", "ignore"))
        mid = mm.group(1) if mm else None
    elif "fabric.mod.json" in names:
        j = read_json(z.read("fabric.mod.json")); mid = j.get("id") if j else None
    if mid and FOODISH.search(os.path.basename(jar)):
        food_ns.add(mid)
    for n in names:
        if n.startswith("data/") and n.endswith(".json"):
            handle(n, z.read(n), mid, "jar")
# the pack's own data pack files
for f in glob.glob(os.path.join(root, "kubejs", "data", "**", "*.json"), recursive=True):
    rel = "data/" + os.path.relpath(f, os.path.join(root, "kubejs", "data")).replace(os.sep, "/")
    handle(rel, open(f, "rb").read(), None, "pack")

# the game's own loot tables (the mods folder does not have them)
VANILLA_JAR = os.path.expanduser("~/.gradle/caches/forge_gradle/minecraft_repo/versions/1.20.1/client-extra.jar")
if os.path.exists(VANILLA_JAR):
    vz = zipfile.ZipFile(VANILLA_JAR)
    for n in vz.namelist():
        if n.startswith("data/minecraft/loot_tables/") and n.endswith(".json"):
            handle(n, vz.read(n), "minecraft", "jar")

for extra_jar in (VANILLA_JAR, *glob.glob(os.path.expanduser("~/.gradle/caches/forge_gradle/maven_downloader/net/minecraftforge/forge/1.20.1-*/forge-*-universal.jar"))):
    if os.path.exists(extra_jar):
        ez = zipfile.ZipFile(extra_jar)
        for n in ez.namelist():
            if n.endswith(".json") and ("/worldgen/" in n or "/forge/biome_modifier/" in n):
                handle_worldgen(n, ez.read(n))

ID = r"['\"]([a-z0-9_.\-]+:[a-z0-9_/.\-]+)['\"]"

def apply_scripts():
    base = os.path.join(root, "kubejs", "server_scripts", "src", "loot")
    # LootJS: each block adds to and takes from chest tables, and its comment is the pack's name for the structure
    text = open(os.path.join(base, "lootTable.js"), encoding="utf-8").read()
    starts = [m.start() for m in re.finditer(r"LootJS\.modifiers", text)] + [len(text)]
    for i in range(len(starts) - 1):
        blk = text[starts[i]:starts[i + 1]]
        head = blk.split("\n", 1)[0]
        c = re.search(r"//\s*(\S.*)$", head)
        name = c.group(1).strip() if c else None
        if not name:
            prev = text[:starts[i]].rstrip().split("\n")[-1].strip()
            name = prev[2:].strip() if prev.startswith("//") else None
        tids = set(re.findall(r"addLootTableModifier\(\s*['\"]([^'\"]+)['\"]", blk))
        def array(var):
            m = re.search(r"let\s+" + var + r"\s*=\s*\[", blk)
            if not m:
                return set()
            depth, j = 1, m.end()
            while j < len(blk) and depth:
                depth += (blk[j] == "[") - (blk[j] == "]")
                j += 1
            return set(re.findall(r"\[\s*(?:Item\.of\()?\(?" + ID, blk[m.end():j]))
        added = array("weightLootItem") | array("lootItem")
        removed = array("removeLoot")
        for tid in tids:
            if name:
                chest_names.setdefault(tid, name)
            t = tables.setdefault(("chest", tid), {"items": set(), "src": "pack"})
            t["items"] |= added
            t["items"] -= removed
    # entity and block drops: addEntity / modifyEntity / addBlock; clearPools throws the old drops away
    for fname, call, kind in (("drop.js", r"event\.(?:addEntity|modifyEntity)", "mob"), ("blocklootTables.js", r"event\.addBlock", "harvest")):
        text = open(os.path.join(base, fname), encoding="utf-8").read()
        ms = list(re.finditer(call + r"\(\s*['\"]([^'\"]+)['\"]", text)) 
        for i, m in enumerate(ms):
            seg = text[m.end(): ms[i + 1].start() if i + 1 < len(ms) else len(text)]
            items = {norm(x) for x in re.findall(r"addItem\(\s*['\"]([^'\"]+)['\"]", seg)}
            key = (kind, m.group(1))
            if "clearPools" in seg:
                tables[key] = {"items": set(items), "src": "pack"}
            else:
                tables.setdefault(key, {"items": set(), "src": "pack"})["items"] |= items
    # forge loot modifiers that name a table and an item
    for f in glob.glob(os.path.join(root, "kubejs", "data", "*", "loot_modifiers", "*.json")):
        j = read_json(open(f, "rb").read())
        if not isinstance(j, dict):
            continue
        tid = re.findall(r'"loot_table_id":\s*"([^"]+)"', json.dumps(j.get("conditions", [])))
        items = set()
        if isinstance(j.get("item"), str):
            items.add(norm(j["item"]))
        items |= {norm(x) for x in re.findall(r"'id':\s*'([^']+)'", str(j.get("result", "")))}
        items.discard("minecraft:air")
        for t in tid:
            m = re.match(r"([^:]+):(entities|blocks)/(.+)$", t)
            if m:
                tables.setdefault(("mob" if m.group(2) == "entities" else "harvest", m.group(1) + ":" + m.group(3)), {"items": set(), "src": "pack"})["items"] |= items
            elif ":gameplay/fishing" in t:
                tables.setdefault(("fishing", ""), {"items": set(), "src": "pack"})["items"] |= items
apply_scripts()

def strings_in(node, acc):
    if isinstance(node, str):
        acc.add(node)
    elif isinstance(node, dict):
        for v in node.values():
            strings_in(v, acc)
    elif isinstance(node, list):
        for v in node:
            strings_in(v, acc)

for j in glm_list:
    tids = re.findall(r'"loot_table_id":\s*"([^"]+)"', json.dumps(j.get("conditions", [])))
    strs = set()
    strings_in({k: v for k, v in j.items() if k != "conditions"}, strs)
    items = set()
    for x in strs:
        if x in loot_by_id:
            items |= loot_by_id[x]
    if isinstance(j.get("item"), str):
        items.add(norm(j["item"]))
    items.discard("minecraft:air")
    for t in tids:
        m = re.match(r"([^:]+):(entities|blocks)/(.+)$", t)
        if m and items:
            key = ("mob" if m.group(2) == "entities" else "harvest", m.group(1) + ":" + m.group(3))
            tables.setdefault(key, {"items": set(), "src": "jar"})["items"] |= items
        elif ":gameplay/fishing" in t and items:
            tables.setdefault(("fishing", ""), {"items": set(), "src": "jar"})["items"] |= items

# every item's sources, from the tables
loot = collections.defaultdict(lambda: collections.defaultdict(set))
for (kind, arg), t in tables.items():
    for it in t["items"]:
        if kind == "harvest" and it == arg:
            continue                       # a block that drops itself is not a source
        loot[it][{"chest": "loot_chest"}.get(kind, kind)].add(arg)

# the game's structures, by the names the Chinese game uses
VANILLA_CHESTS = {
    "abandoned_mineshaft": "废弃矿井", "ancient_city": "远古城市", "ancient_city_ice_box": "远古城市", "bastion_bridge": "堡垒遗迹",
    "bastion_hoglin_stable": "堡垒遗迹", "bastion_other": "堡垒遗迹", "bastion_treasure": "堡垒遗迹", "buried_treasure": "埋藏的宝藏",
    "desert_pyramid": "沙漠神殿", "end_city_treasure": "末地城", "igloo_chest": "雪屋", "jungle_temple": "丛林神庙",
    "jungle_temple_dispenser": "丛林神庙", "nether_bridge": "下界要塞", "pillager_outpost": "掠夺者前哨站", "ruined_portal": "废弃传送门",
    "shipwreck_map": "沉船", "shipwreck_supply": "沉船", "shipwreck_treasure": "沉船", "simple_dungeon": "地牢",
    "spawn_bonus_chest": "出生奖励箱", "stronghold_corridor": "要塞", "stronghold_crossing": "要塞", "stronghold_library": "要塞",
    "underwater_ruin_big": "水下废墟", "underwater_ruin_small": "水下废墟", "woodland_mansion": "林地府邸",
}

def chest_label(tid):
    """The structure a chest table belongs to, in words; None if nobody gave it a name."""
    ns, path = tid.split(":", 1) if ":" in tid else ("minecraft", tid)
    if ns == "minecraft":
        key = path.split("/", 1)[1] if "/" in path else path
        if key.startswith("village/"):
            return "村庄"
        return VANILLA_CHESTS.get(key)
    return chest_names.get(tid)

def chest_entry(tids):
    names = []
    # the game's own structures first, then the ones the pack or a mod adds
    for t in sorted(tids, key=lambda t: (not t.startswith("minecraft:"), t)):
        n = chest_label(t)
        if n and n not in names:
            names.append(n)
    return ("chest:" + "、".join(names[:8]) + ("等" if len(names) > 8 else "")) if names else "loot_chest"
def expand_tag(t, seen=None):
    seen = seen or set()
    if t in seen:
        return []
    seen.add(t)
    items = []
    for v in tags.get(t, []):
        v = v["id"] if isinstance(v, dict) else v
        if v.startswith("#"):
            items += expand_tag(norm(v[1:]), seen)
        else:
            items.append(norm(v))
    return items

def ingredients_of(node, acc):
    """Every item or tag named in the ingredient parts of a recipe."""
    if isinstance(node, dict):
        if "item" in node and isinstance(node["item"], str):
            acc.add(norm(node["item"]))
        elif "tag" in node and isinstance(node["tag"], str):
            acc.update(expand_tag(norm(node["tag"])))
        else:
            for v in node.values():
                ingredients_of(v, acc)
    elif isinstance(node, list):
        for n in node:
            ingredients_of(n, acc)

ING_KEYS = ("ingredients", "ingredient", "input", "inputs", "carcass", "latiao", "mainsp", "extrasp", "key")

def recipe_ingredients(j):
    acc = set()
    for k in ING_KEYS:
        if k in j:
            ingredients_of(j[k], acc)
    return acc

def recipe_results(j):
    r = set()
    for key in ("result", "results", "item", "output"):
        v = j.get(key)
        if isinstance(v, str) and ":" in v and key != "item" or (key == "item" and isinstance(v, str)):
            r.add(norm(v))
        elif isinstance(v, dict) and isinstance(v.get("item"), str):
            r.add(norm(v["item"]))
        elif isinstance(v, list):
            for e in v:
                if isinstance(e, dict) and isinstance(e.get("item"), str):
                    r.add(norm(e["item"]))
    return r

by_result = collections.defaultdict(list)
for t, j, ns in recipes:
    if t == "crockpot:crock_pot_cooking":
        continue
    for res in recipe_results(j):
        by_result[res].append((t, j))

# the ingredients that matter: those of the food recipes, then of whatever makes them, a few steps down
frontier = set()
for t, j, ns in recipes:
    results = recipe_results(j)
    is_food = t in FOOD_TYPES or any(r.split(":")[0] in food_ns or (r.startswith("minecraft:") and r[10:] in VANILLA_FOODS) for r in results)
    if is_food:
        frontier |= recipe_ingredients(j)
relevant = set(frontier)
for _ in range(4):
    nxt = set()
    for it in frontier:
        for t, j in by_result.get(it, []):
            nxt |= recipe_ingredients(j)
    frontier = nxt - relevant
    relevant |= nxt

# ---------------------------------------------------------------- where wild plants generate, from the mods' biome modifiers
ALL_BIOMES = set(biome_json)
def resolve_tag(tid, kind, seen=None):
    seen = seen or set()
    if tid in seen:
        return set()
    seen.add(tid)
    out = set()
    for v in (biome_tags if kind == "biome" else placed_tags).get(tid, []):
        v = v["id"] if isinstance(v, dict) else v
        if v.startswith("#"):
            out |= resolve_tag(v[1:], kind, seen)
        else:
            out.add(v)
    return out

def resolve_biomes(sel):
    if sel is None:
        return set()
    if isinstance(sel, str):
        return resolve_tag(sel[1:], "biome") if sel.startswith("#") else {sel}
    if isinstance(sel, list):
        out = set()
        for x in sel:
            out |= resolve_biomes(x)
        return out
    if isinstance(sel, dict):
        t = sel.get("type", "")
        if t.endswith("any"):
            return set(ALL_BIOMES)
        if t.endswith("and"):
            parts = [resolve_biomes(x) for x in sel.get("biomes", [])]
            return set.intersection(*parts) if parts else set()
        if t.endswith("or"):
            return resolve_biomes(sel.get("biomes", []))
        if t.endswith("not"):
            return ALL_BIOMES - resolve_biomes(sel.get("biomes"))
    return set()

REF_KEYS = ("feature", "default", "feature_true", "feature_false")
def feature_blocks(fid, seen, out):
    if fid in seen:
        return
    seen.add(fid)
    def walk(node):
        if isinstance(node, dict):
            if isinstance(node.get("Name"), str):
                out.add(node["Name"])
            for k, v in node.items():
                if k in REF_KEYS and isinstance(v, str):
                    feature_blocks(v, seen, out)
                elif k == "features" and isinstance(v, list):
                    for e in v:
                        feature_blocks(e, seen, out) if isinstance(e, str) else walk(e)
                elif k not in ("blocks", "replaceable_blocks", "base_blocks", "can_place_on"):
                    walk(v)
        elif isinstance(node, list):
            for v in node:
                walk(v)
    for src in (placed_f.get(fid), configured_f.get(fid)):
        if src is not None:
            walk(src)

block_biomes = collections.defaultdict(set)
for mod in modifiers:
    t = mod.get("type", "")
    if t.endswith("add_features_by_filter"):
        allowed = resolve_biomes(mod.get("allowed_biomes")) or set(ALL_BIOMES)
        denied = resolve_biomes(mod.get("denied_biomes"))
        biomes_here = set()
        for b in allowed - denied:
            temp = biome_json.get(b, {}).get("temperature")
            if temp is not None and ((mod.get("min_temperature") is not None and temp < mod["min_temperature"]) or
                                     (mod.get("max_temperature") is not None and temp > mod["max_temperature"])):
                continue
            biomes_here.add(b)
    elif "features" in mod and "biomes" in mod:
        biomes_here = resolve_biomes(mod["biomes"])
    else:
        continue
    feats = mod.get("features")
    feats = [feats] if isinstance(feats, str) else (feats or [])
    fids = set()
    for f in feats:
        fids |= resolve_tag(f[1:], "placed_feature") if isinstance(f, str) and f.startswith("#") else ({f} if isinstance(f, str) else set())
    for fid in fids:
        blocks = set()
        feature_blocks(fid, set(), blocks)
        for b in blocks:
            block_biomes[b] |= biomes_here
print("worldgen: modifiers", len(modifiers), "| blocks with a known biome set:", len(block_biomes))

BIOME_ORDER = ["plains", "sunflower_plains", "meadow", "forest", "flower_forest", "birch_forest", "old_growth_birch_forest", "dark_forest", "cherry_grove", "taiga",
               "old_growth_pine_taiga", "old_growth_spruce_taiga", "snowy_taiga", "snowy_plains", "savanna", "savanna_plateau", "windswept_hills", "windswept_forest",
               "jungle", "bamboo_jungle", "sparse_jungle", "swamp", "mangrove_swamp", "desert", "badlands", "eroded_badlands", "wooded_badlands"]
def biome_rank(b):
    pure = b.split(":")[1] if b.startswith("minecraft:") else None
    return (BIOME_ORDER.index(pure) if pure in BIOME_ORDER else len(BIOME_ORDER) + 1, b)

def biome_entry(item):
    blocks = loot.get(item, {}).get("harvest", set())
    bs = set()
    for b in blocks:
        bs |= block_biomes.get(b, set())
    bs = {b for b in bs if b in ALL_BIOMES}
    if not bs or len(bs) > 36:
        return None                       # unknown, or so widespread that a list says nothing
    ordered = sorted(bs, key=biome_rank)
    return "biomes:" + ",".join(b[10:] if b.startswith("minecraft:") else b for b in ordered)

ORDER = ["mob", "harvest", "fishing", "loot_chest"]
table = {}
# items that have been researched by hand or from their mod's own data are not repeated by the automatic ones
HAND = set()
for hand_file in ("mods_notes.json", "starcatcher.json"):
    hp = os.path.join(os.path.dirname(__file__), "..", "src/pack/resources/assets/cookbook/cookbook_sources", hand_file)
    if os.path.exists(hp):
        HAND |= set(json.load(open(hp, encoding="utf-8")))
for it in sorted(relevant):
    if it.startswith("minecraft:") or it in HAND:
        continue                       # vanilla items have their own table; researched items have their own entries
    kinds = loot.get(it)
    if not kinds:
        continue
    entries = []
    for k in ORDER:
        if k == "loot_chest" and entries:
            continue                   # a chest only if nothing better is known: nearly everything is in some chest
        if k == "loot_chest":
            if kinds.get(k):
                entries.append(chest_entry(kinds[k]))
            continue
        for arg in sorted(kinds.get(k, ())):
            if len([e for e in entries if e.startswith(k)]) >= (2 if k in ("mob", "harvest") else 1):
                break
            entries.append(k + (":" + arg if arg else ""))
    if entries:
        be = biome_entry(it)
        if be and any(e.startswith("harvest") for e in entries):
            entries.append(be)
        table[it] = entries

# ---------------------------------------------------------------- Crock Pot dishes
def first_items(ing):
    if "item" in ing:
        return [norm(ing["item"])]
    if "tag" in ing:
        return list(dict.fromkeys(expand_tag(norm(ing["tag"]))))[:3]
    return []

def rules(reqs):
    lines = []
    for r in reqs:
        t = r["type"]
        if t == "MUST_CONTAIN_INGREDIENT":
            names = first_items(r.get("ingredient", {}))
            lines.append("cp:need:%s:%s" % (r.get("quantity", 1), ",".join(names) if names else "?"))
        elif t == "MUST_CONTAIN_INGREDIENT_LESS_THAN":
            names = first_items(r.get("ingredient", {}))
            lines.append("cp:lt:%s:%s" % (r.get("quantity", 1), ",".join(names) if names else "?"))
        elif t in ("CATEGORY_MIN", "CATEGORY_MIN_EXCLUSIVE"):
            lines.append("cp:%s:%s:%s" % ("min" if t == "CATEGORY_MIN" else "minx", r["category"], r.get("min")))
        elif t in ("CATEGORY_MAX", "CATEGORY_MAX_EXCLUSIVE"):
            v = r.get("max")
            if v == 0 or v == 0.0:
                lines.append("cp:none:%s" % r["category"])
            else:
                lines.append("cp:%s:%s:%s" % ("max" if t == "CATEGORY_MAX" else "maxx", r["category"], v))
        else:
            lines.append("cp:hard")
    seen = []
    for l in lines:
        if l not in seen:
            seen.append(l)
    return seen

dishes = 0
for t, j, ns in recipes:
    if t == "crockpot:crock_pot_cooking":
        res = j.get("result")
        res = res.get("item") if isinstance(res, dict) else res
        if isinstance(res, str):
            table[norm(res)] = ["craft_crockpot"] + rules(j.get("requirements", []))
            dishes += 1


# ---------------------------------------------------------------- recipes the game cannot list the ingredients of
# (the station -> where the ingredients and the result are in its JSON). The station is the recipe type the game reports.
def slot_of(node):
    """One slot: a list of item ids that will do."""
    if isinstance(node, dict):
        if "item" in node and isinstance(node["item"], str) and node["item"]:
            return [norm(node["item"])]
        if "tag" in node and isinstance(node["tag"], str):
            return list(dict.fromkeys(expand_tag(norm(node["tag"]))))[:6]
        return []
    if isinstance(node, list):
        alts = []
        for n in node:
            alts += slot_of(n)
        return list(dict.fromkeys(alts))
    if isinstance(node, str) and node:
        return [norm(node)]
    return []

def slots_of(node):
    """A list of slots, or one slot."""
    if isinstance(node, list) and node and all(isinstance(n, (dict, list, str)) for n in node):
        return [x for x in (slot_of(n) for n in node) if x]
    x = slot_of(node)
    return [x] if x else []

def dig(j, path):
    for part in path.split("."):
        if not isinstance(j, dict) or part not in j:
            return None
        j = j[part]
    return j

def results_at(j, path):
    v = dig(j, path)
    out = []
    for e in (v if isinstance(v, list) else [v]):
        if isinstance(e, dict) and isinstance(e.get("item"), str):
            out.append((norm(e["item"]), e.get("count", 1)))
        elif isinstance(e, str) and ":" in e:
            out.append((norm(e), 1))
    return out

CUSTOM = {   # json type: (station, [paths of ingredient fields], path of the result, field that repeats the ingredient)
    "barbequesdelight:grilling": ("barbequesdelight:grilling", ["ingredient"], "output", None),
    "kitchenkarrot:air_compressing": ("kitchenkarrot:air_compressing", ["ingredient", "container"], "result", None),
    "kitchenkarrot:brewing_barrel": ("kitchenkarrot:brewing_barrel", ["content.recipe"], "result", None),
    "kitchenkarrot:plate": ("kitchenkarrot:plate", ["input"], "result", None),
    "butchercraft:grinder": ("butchercraft:grinder", ["ingredient"], "result", "ingredientCount"),
    "butchercraft:butcher_block": ("butchercraft:butcher_block", ["carcass"], "jei", None),
    "cataclysm:amethyst_bless": ("cataclysm:amethyst_bless", ["ingredients"], "result", None),
    "minecraft:smithing_transform": ("minecraft:smithing", ["template", "base", "addition"], "result", None),
    # Youkai's Homecoming: its cuisine board, pot and fermentation tank keep their ingredients in fields the game does not list
    "youkaishomecoming:cuisine_ordered": ("youkaishomecoming:cuisine", ["base", "input"], "result", None),
    "youkaishomecoming:cuisine_mixed": ("youkaishomecoming:cuisine", ["base", "first", "second"], "result", None),
    "youkaishomecoming:cuisine_fixed": ("youkaishomecoming:cuisine", ["base"], "result", None),
    "youkaishomecoming:unordered_cooking": ("youkaishomecoming:pot_cooking", ["input"], "result", None),
    "youkaishomecoming:simple_fermentation": ("youkaishomecoming:fermentation", ["ingredients"], "results", None),
}
extra_recipes = []
for t, j, ns in recipes:
    if t not in CUSTOM:
        continue
    station, fields, rpath, rep_field = CUSTOM[t]
    slots = []
    for f in fields:
        v = dig(j, f)
        if v is None:
            continue
        got = slots_of(v) if (isinstance(v, list) or f in ("content.recipe", "ingredient", "ingredients")) else ([slot_of(v)] if slot_of(v) else [])
        if rep_field and rep_field in j and isinstance(j[rep_field], int):
            got = got * max(1, j[rep_field])
        slots += got
    if not slots:
        continue
    for res, count in results_at(j, rpath):
        extra_recipes.append({"result": res, "count": count if isinstance(count, int) else 1, "station": station, "ingredients": slots})

recipes_path = os.path.join(os.path.dirname(__file__), "..", "src/pack/resources/assets/cookbook/cookbook_recipes/pack.json")
os.makedirs(os.path.dirname(recipes_path), exist_ok=True)
json.dump(extra_recipes, open(recipes_path, "w"), indent=0, ensure_ascii=False)
print("extra recipes:", len(extra_recipes), dict(collections.Counter(e["station"] for e in extra_recipes)))

hand = json.load(open(os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/cookbook/cookbook_sources/vanilla.json")))
vanilla_chests = {}
for it, ents in hand.items():
    if "loot_chest" in ents or it in ("minecraft:enchanted_golden_apple",):
        tids = loot.get(it, {}).get("loot_chest", set())
        if tids:
            vanilla_chests[it] = [chest_entry(tids)]
json.dump(vanilla_chests, open(os.path.join(os.path.dirname(__file__), "..", "src/pack/resources/assets/cookbook/cookbook_sources/vanilla_chests.json"), "w"), indent=0, ensure_ascii=False)
print("vanilla chest items:", vanilla_chests)

os.makedirs(os.path.dirname(out_path), exist_ok=True)
json.dump(table, open(out_path, "w"), indent=0, ensure_ascii=False, sort_keys=True)
kinds = collections.Counter(e.split(":")[0] for v in table.values() for e in v)
print("food namespaces:", len(food_ns), "| recipes read:", len(recipes), "| relevant items:", len(relevant))
print("items with a source:", len(table) - dishes, "| crock pot dishes:", dishes, "| entries by kind:", dict(kinds))
print("file:", os.path.getsize(out_path) // 1024, "KB")
