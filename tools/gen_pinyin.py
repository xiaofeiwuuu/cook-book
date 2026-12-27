#!/usr/bin/env python3
"""Writes assets/cookbook/pinyin.json: for each Chinese character, its readings without tones, "ü" written as "v" (so that "lv" finds 绿),
and a character with several readings lists them all, the commonest first. Needs pypinyin (pip install pypinyin).
The characters: the 6763 of GB2312, and any others in a file of names given as the first argument (one JSON list of strings)."""
import json, os, sys
from pypinyin import pinyin, Style

chars = set()
for hi in range(0xB0, 0xF8):
    for lo in range(0xA1, 0xFF):
        try:
            chars.add(bytes([hi, lo]).decode("gb2312"))
        except UnicodeDecodeError:
            pass
if len(sys.argv) > 1:
    for name in json.load(open(sys.argv[1], encoding="utf-8")):
        chars |= {c for c in name if "一" <= c <= "鿿"}
table = {}
for c in sorted(chars):
    readings = pinyin(c, style=Style.NORMAL, heteronym=True)[0]
    readings = [r.replace("ü", "v") for r in dict.fromkeys(readings) if r and r.isascii() or "ü" in r]
    readings = [r.replace("ü", "v") for r in readings]
    if readings and readings[0] != c:
        table[c] = ",".join(dict.fromkeys(readings))
out = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/cookbook/pinyin.json")
json.dump(table, open(out, "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"), sort_keys=True)
print(len(table), "characters,", os.path.getsize(out) // 1024, "KB")
for c in "面包行乐糖绿重长卷蛋":
    print(c, table.get(c))
