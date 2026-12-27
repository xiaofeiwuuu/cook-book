#!/usr/bin/env python3
"""Reads the game's own data (worldgen and loot tables) from the vanilla jar: which biomes a block is placed in, and which
loot tables an item is in. Used to build the vanilla part of the source table without relying on anyone's memory."""
import zipfile, json, re, collections, os, glob

JAR = os.path.expanduser("~/.gradle/caches/forge_gradle/minecraft_repo/versions/1.20.1/client-extra.jar")
z = zipfile.ZipFile(JAR)

def load(prefix):
    out = {}
    for n in z.namelist():
        if n.startswith(prefix) and n.endswith(".json"):
            out["minecraft:" + n[len(prefix):-5]] = json.loads(z.read(n))
    return out

biomes = load("data/minecraft/worldgen/biome/")
placed = load("data/minecraft/worldgen/placed_feature/")
configured = load("data/minecraft/worldgen/configured_feature/")

REF_KEYS = ("feature", "default", "feature_true", "feature_false")

def blocks_in(node, seen, out):
    """Every block a feature can place: block state names, and what the features it points at place. Only the fields that are
    really references to another feature are followed: a list of blocks that may be replaced can name a block that happens to
    have the same id as a feature (spore_blossom, crimson_fungus), and that is not a reference."""
    if isinstance(node, dict):
        if isinstance(node.get("Name"), str):
            out.add(node["Name"])
        for k, v in node.items():
            if k in REF_KEYS and isinstance(v, str):
                follow(v, seen, out)
            elif k == "features" and isinstance(v, list):
                for e in v:
                    if isinstance(e, str):
                        follow(e, seen, out)
                    else:
                        blocks_in(e, seen, out)
            elif k not in ("blocks", "replaceable_blocks", "base_blocks", "can_place_on"):
                blocks_in(v, seen, out)
    elif isinstance(node, list):
        for v in node:
            blocks_in(v, seen, out)

def follow(fid, seen, out):
    if fid in seen:
        return
    seen.add(fid)
    if fid in placed:
        blocks_in(placed[fid], seen, out)
    if fid in configured:
        blocks_in(configured[fid], seen, out)

biome_blocks = {}
for bid, b in biomes.items():
    out = set()
    seen = set()
    for step in b.get("features", []):
        for f in step:
            follow(f, seen, out)
    biome_blocks[bid] = out

block_biomes = collections.defaultdict(list)
for bid, blocks in biome_blocks.items():
    for blk in blocks:
        block_biomes[blk].append(bid)

# loot tables: item -> list of (kind, name)
loot = collections.defaultdict(list)
def loot_items(node, acc):
    if isinstance(node, dict):
        if node.get("type") == "minecraft:item" and isinstance(node.get("name"), str):
            acc.add(node["name"])
        for k in ("entries", "children", "pools"):
            if k in node:
                loot_items(node[k], acc)
    elif isinstance(node, list):
        for n in node:
            loot_items(n, acc)
for n in z.namelist():
    m = re.match(r"data/minecraft/loot_tables/(blocks|entities|chests|gameplay|archaeology)/(.+)\.json$", n)
    if m:
        acc = set()
        loot_items(json.loads(z.read(n)).get("pools", []), acc)
        for it in acc:
            loot[it].append((m.group(1), m.group(2)))

if __name__ == "__main__":
    import sys
    print(len(biomes), "biomes,", len(placed), "placed,", len(configured), "configured features")
    for name in sys.argv[1:]:
        b = "minecraft:" + name
        print(name, "->", sorted(x.split(":")[1] for x in block_biomes.get(b, [])), "| loot:", loot.get(b, [])[:6])
