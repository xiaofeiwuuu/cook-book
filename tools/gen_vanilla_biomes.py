#!/usr/bin/env python3
"""Builds assets/cookbook/cookbook_sources/vanilla_biomes.json: for each natural vanilla plant or block, the biomes it really
generates in, read from the game's own worldgen data (see vanilla_data.py), with the biomes that only have the feature on
paper (the sea floor, caves under the surface) left out."""
import json, os, re, sys
sys.argv = ["x"]
exec(open(os.path.join(os.path.dirname(__file__), "vanilla_data.py")).read().split("if __name__")[0])

# features that are not placed by naming a block: what they put in the world
EXTRA = {
    "minecraft:vines": ["minecraft:vine"],
    "minecraft:twisting_vines": ["minecraft:twisting_vines"], "minecraft:weeping_vines": ["minecraft:weeping_vines"],
    "minecraft:chorus_plant": ["minecraft:chorus_flower", "minecraft:chorus_plant"],
}
PREFIX_EXTRA = {
    "minecraft:bamboo": ["minecraft:bamboo"],
    "minecraft:kelp": ["minecraft:kelp"],
    "minecraft:sea_pickle": ["minecraft:sea_pickle"],
    "minecraft:sculk_patch": ["minecraft:sculk", "minecraft:sculk_vein", "minecraft:sculk_catalyst", "minecraft:sculk_shrieker"],
    "minecraft:pointed_dripstone": ["minecraft:pointed_dripstone", "minecraft:dripstone_block"],
    "minecraft:large_dripstone": ["minecraft:pointed_dripstone", "minecraft:dripstone_block"],
    "minecraft:dripstone_cluster": ["minecraft:pointed_dripstone", "minecraft:dripstone_block"],
}
DECORATORS = {"minecraft:trunk_vine": "minecraft:vine", "minecraft:leave_vine": "minecraft:vine", "minecraft:cocoa": "minecraft:cocoa"}

def walk_decorators(node, out):
    if isinstance(node, dict):
        if node.get("type") in DECORATORS:
            out.add(DECORATORS[node["type"]])
        for v in node.values():
            walk_decorators(v, out)
    elif isinstance(node, list):
        for v in node:
            walk_decorators(v, out)

blocks = {b: set(v) for b, v in biome_blocks.items()}
for bid, b in biomes.items():
    feats = set()
    def collect(fid, seen):
        if fid in seen: return
        seen.add(fid)
        for src in (placed.get(fid), configured.get(fid)):
            if src is not None:
                walk_decorators(src, blocks[bid])
                def sub(node):
                    if isinstance(node, dict):
                        for k, v in node.items():
                            if k in REF_KEYS and isinstance(v, str):
                                collect(v, seen)
                            elif k == "features" and isinstance(v, list):
                                for e in v:
                                    if isinstance(e, str): collect(e, seen)
                                    else: sub(e)
                            elif k not in ("blocks", "replaceable_blocks", "base_blocks", "can_place_on"):
                                sub(v)
                    elif isinstance(node, list):
                        for v in node: sub(v)
                sub(src)
    seen = set()
    for step in b.get("features", []):
        for f in step:
            collect(f, seen)
    for f in seen:
        blocks[bid].update(EXTRA.get(f, []))
        for pre, add in PREFIX_EXTRA.items():
            if f.startswith(pre):
                blocks[bid].update(add)
blocks["minecraft:beach"].add("minecraft:turtle_egg")   # turtles lay their eggs on beaches
for b in ("minecraft:badlands", "minecraft:eroded_badlands", "minecraft:wooded_badlands"):
    blocks[b].add("minecraft:red_sand")                 # a surface rule, not a feature

by_block = {}
for bid, bl in blocks.items():
    for blk in bl:
        by_block.setdefault(blk, []).append(bid.split(":")[1])

# places where a feature is on the list but a plant cannot really grow, and the very rare edge cases
NOT_REAL = lambda b: ("ocean" in b or b in ("deep_dark", "dripstone_caves", "beach", "snowy_beach", "stony_shore", "river", "frozen_river", "mushroom_fields")) 
CAVE_PLANTS = {"minecraft:big_dripleaf", "minecraft:small_dripleaf", "minecraft:spore_blossom", "minecraft:moss_block", "minecraft:glow_lichen", "minecraft:azalea_leaves",
               "minecraft:flowering_azalea_leaves", "minecraft:cave_vines", "minecraft:sculk", "minecraft:sculk_vein", "minecraft:sculk_sensor", "minecraft:sculk_catalyst",
               "minecraft:sculk_shrieker", "minecraft:pointed_dripstone", "minecraft:dripstone_block", "minecraft:turtle_egg", "minecraft:red_sand", "minecraft:basalt"}
AQUATIC = {"minecraft:kelp", "minecraft:sea_pickle"}
ORDER = ["plains", "sunflower_plains", "meadow", "forest", "flower_forest", "birch_forest", "old_growth_birch_forest", "dark_forest", "cherry_grove", "taiga",
         "old_growth_pine_taiga", "old_growth_spruce_taiga", "snowy_taiga", "snowy_plains", "savanna", "savanna_plateau", "windswept_savanna", "windswept_hills",
         "windswept_forest", "windswept_gravelly_hills", "jungle", "bamboo_jungle", "sparse_jungle", "swamp", "mangrove_swamp", "desert", "badlands", "eroded_badlands",
         "wooded_badlands", "grove", "snowy_slopes", "ice_spikes"]
def rank(b): return ORDER.index(b) if b in ORDER else len(ORDER) + 1

def biomes_for(*blks):
    s = set()
    for b in blks:
        for x in by_block.get(b, []):
            s.add(x)
    if not any(b in CAVE_PLANTS or b in AQUATIC for b in blks):
        s = {x for x in s if not NOT_REAL(x)}
    return sorted(s, key=lambda x: (rank(x), x))

out = {}
def put(item, *blks):
    bl = biomes_for(*["minecraft:" + b for b in blks])
    if bl:
        out["minecraft:" + item] = ["biomes:" + ",".join(bl)]

for f in ["dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower",
          "lily_of_the_valley", "sunflower", "lilac", "rose_bush", "peony", "pink_petals", "lily_pad", "cactus", "sugar_cane", "bamboo", "pumpkin", "melon",
          "brown_mushroom", "red_mushroom", "sea_pickle", "kelp", "vine", "twisting_vines", "weeping_vines", "crimson_roots", "warped_roots", "nether_sprouts",
          "big_dripleaf", "small_dripleaf", "spore_blossom", "moss_block", "glow_lichen", "mangrove_propagule", "chorus_flower", "sculk", "sculk_vein",
          "sculk_sensor", "sculk_catalyst", "sculk_shrieker", "pointed_dripstone", "dripstone_block", "turtle_egg", "red_sand", "fern", "large_fern"]:
    put(f, f)
put("grass", "grass", "tall_grass"); put("tall_grass", "tall_grass"); put("sweet_berries", "sweet_berry_bush"); put("glow_berries", "cave_vines"); put("cocoa_beans", "cocoa")
put("sweet_berry_bush", "sweet_berry_bush")
for tree in ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry"]:
    put(tree + "_leaves", tree + "_leaves")
    put(tree + "_log", tree + "_log")
    put(tree + "_sapling" if tree != "mangrove" else "mangrove_propagule", tree + "_leaves")
put("azalea_leaves", "azalea_leaves"); put("flowering_azalea_leaves", "flowering_azalea_leaves")
p = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/cookbook/cookbook_sources/vanilla_biomes.json")
json.dump(out, open(p, "w"), indent=0, sort_keys=True)
print(len(out), "items with biomes")
for k in ["dandelion", "cornflower", "lily_of_the_valley", "sunflower", "pink_petals", "oak_leaves", "oak_sapling", "jungle_leaves", "vine", "sweet_berries", "cocoa_beans",
          "brown_mushroom", "cactus", "sugar_cane", "bamboo", "pumpkin", "kelp", "twisting_vines", "weeping_vines", "sculk", "pointed_dripstone", "red_sand", "turtle_egg",
          "chorus_flower", "big_dripleaf", "mangrove_propagule", "azalea_leaves", "fern", "grass", "melon", "sea_pickle", "glow_berries"]:
    v = out.get("minecraft:" + k)
    print(" ", k, "->", (v[0][7:].split(",") if v else None) if v is None or len(v[0]) < 160 else v[0][7:].split(",")[:10] + ["…%d" % len(v[0][7:].split(","))])
