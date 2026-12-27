"""Makes the textures, models and data files of the cups, the certificate, the pennant, the glass cover and the banner patterns that the book rewards
its goals with. Run from the repository root."""
import json
import os
import random
import sys

sys.path.insert(0, os.path.dirname(__file__))
from PIL import Image, ImageDraw
from art_lib import rgb, mix, dark, light

ASSETS = 'src/rewards/resources/assets/cookbook_rewards'
DATA = 'src/rewards/resources/data'


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write('\n')


def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


# ------------------------------------------------------------------ textures of the blocks

def metal(name, base, seed):
    """Polished metal: a bright streak left of the middle, a dark side on the right, a little grain."""
    rnd = random.Random(seed)
    b = rgb(base)
    img = Image.new('RGBA', (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            t = {0: -0.25, 1: -0.1, 3: 0.2, 4: 0.5, 5: 0.75, 6: 0.3, 11: -0.12, 12: -0.2, 13: -0.3, 14: -0.42, 15: -0.55}.get(x, 0.0)
            if y in (0, 8):
                t += 0.18                       # an edge that catches the light
            if y in (7, 15):
                t -= 0.22
            t += rnd.uniform(-0.05, 0.05)
            px[x, y] = light(b, t) if t >= 0 else dark(b, -t)
    save(img, f'{ASSETS}/textures/block/{name}.png')


def wood(name, base, seed, plaque=None):
    rnd = random.Random(seed)
    b = rgb(base)
    img = Image.new('RGBA', (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            t = 0.12 * ((y * 7 + (x // 5) * 3) % 4 == 0) - 0.14 * ((y + x // 6) % 5 == 0) + rnd.uniform(-0.04, 0.04)
            if y in (0, 14):
                t += 0.2
            if y in (13, 15) or x == 15:
                t -= 0.2
            px[x, y] = light(b, t) if t >= 0 else dark(b, -t)
    save(img, f'{ASSETS}/textures/block/{name}.png')


def cloth(name):
    img = Image.new('RGBA', (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            c = rgb('#f4f1e8')
            if x % 4 == 3:
                c = dark(c, 0.12)               # the pleats of the hat
            if x in (13, 14, 15):
                c = dark(c, 0.1)
            if y in (15,):
                c = dark(c, 0.2)
            px[x, y] = c
    save(img, f'{ASSETS}/textures/block/{name}.png')


def gem(name, base):
    b = rgb(base)
    img = Image.new('RGBA', (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            t = ((x + y) % 6) / 6 - 0.4
            if (x - y) % 8 == 0:
                t = 0.8
            px[x, y] = light(b, t) if t >= 0 else dark(b, -t)
    save(img, f'{ASSETS}/textures/block/{name}.png')


def glass():
    """The glass of the cover: all but clear, an edge that catches the light, two streaks of reflection."""
    img = Image.new('RGBA', (16, 16), (205, 232, 242, 34))
    px = img.load()
    for i in range(16):
        for x, y in ((i, 0), (i, 15), (0, i), (15, i)):
            px[x, y] = (228, 244, 250, 120)
    for x, y in ((3, 6), (4, 5), (5, 4), (6, 3), (3, 7), (4, 6), (5, 5), (6, 4), (7, 3)):
        px[x, y] = (255, 255, 255, 150)
    for x, y in ((10, 11), (11, 10), (12, 9)):
        px[x, y] = (255, 255, 255, 95)
    save(img, f'{ASSETS}/textures/block/cloche_glass.png')


def porcelain():
    img = Image.new('RGBA', (16, 16), rgb('#f3f6f8'))
    px = img.load()
    for i in range(16):
        px[i, 15] = px[15, i] = rgb('#c9d2da')
        px[i, 0] = px[0, i] = rgb('#ffffff')
    save(img, f'{ASSETS}/textures/block/porcelain.png')


def certificate_face():
    """The certificate, 64 x 50 in the top of a 64 x 64 sheet: cream paper in a red and gold border, a laurel with a
    star at the head, a red seal at the foot. The writing is put on by the game, in the player's language."""
    rnd = random.Random(11)
    img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    W, H = 64, 50
    paper, red, gold, gold_d = rgb('#f7edd2'), rgb('#b8261c'), rgb('#d9a62e'), rgb('#9a6f14')
    d.rectangle([0, 0, W - 1, H - 1], fill=paper)
    px = img.load()
    for y in range(H):                                  # the paper is a little darker towards its edges, and has a grain
        for x in range(W):
            edge = min(x, y, W - 1 - x, H - 1 - y)
            t = max(0.0, (9 - edge) / 9) * 0.10 + (0.03 if rnd.random() < 0.12 else 0)
            px[x, y] = mix(paper, rgb('#b89a5a'), t)
    d.rectangle([0, 0, W - 1, H - 1], outline=dark(red, 0.25))
    d.rectangle([1, 1, W - 2, H - 2], outline=red)
    d.rectangle([2, 2, W - 3, H - 3], outline=red)
    d.rectangle([4, 4, W - 5, H - 5], outline=gold)
    for cx, cy, sx, sy in ((4, 4, 1, 1), (W - 5, 4, -1, 1), (4, H - 5, 1, -1), (W - 5, H - 5, -1, -1)):   # a fret in each corner
        for i in range(5):
            px[cx + sx * i, cy + sy * 4] = gold
            px[cx + sx * 4, cy + sy * i] = gold
        px[cx + sx * 2, cy + sy * 2] = gold_d
        px[cx + sx * 1, cy + sy * 1] = red
    # the laurel and the star
    for side in (-1, 1):
        for dx, dy in ((3, 12), (5, 11), (7, 10), (8, 8), (9, 6)):
            x, y = 32 + side * dx - (1 if side < 0 else 0), dy
            px[x, y] = gold_d
            px[x + side, y - 1] = gold
            px[x, y - 1] = gold
    d.polygon([(31.5, 5), (33, 8.5), (36, 8.5), (33.6, 10.4), (34.6, 13.4), (31.5, 11.6), (28.4, 13.4), (29.4, 10.4), (27, 8.5), (30, 8.5)], fill=red)
    px[31, 9] = px[32, 9] = light(red, 0.45)
    d.line([22, 14, 41, 14], fill=gold)
    # the seal: a round stamp, not quite evenly inked
    cx, cy, r = 51, 38, 5
    for y in range(cy - r, cy + r + 1):
        for x in range(cx - r, cx + r + 1):
            dist = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
            if dist <= r + 0.3 and (dist >= r - 1.2 or (abs(x - cx) <= 2 and abs(y - cy) <= 2 and (x + y) % 2 == 0) or (y == cy and abs(x - cx) <= 3)):
                if rnd.random() > 0.08:
                    px[x, y] = mix(px[x, y], red, 0.85)
    d.line([8, 43, 26, 43], fill=mix(paper, gold_d, 0.5))          # the line the date stands on
    save(img, f'{ASSETS}/textures/block/certificate_face.png')


def pennant_face():
    """The pennant: red velvet with a gold edge, a point at the foot with a fringe, a tassel at each shoulder. It hangs
    from a rod that the model adds. The words are put on by the game. Clear outside its outline. It is two blocks wide
    and three tall, four pixels to a sixteenth: the picture fills the top left 128 x 192 of a square sheet."""
    rnd = random.Random(13)
    img = Image.new('RGBA', (256, 256), (0, 0, 0, 0))
    px = img.load()
    red, gold, gold_d = rgb('#b3161c'), rgb('#f0c23c'), rgb('#a8791a')
    left, right, top, straight, tip = 14, 113, 14, 150, 178
    for y in range(top, tip + 1):
        inset = 0 if y <= straight else int(round((y - straight) * (right - left) / 2 / (tip - straight)))
        for x in range(left + inset, right - inset + 1):
            side = min(x - left - inset, right - inset - x)
            edge = min(side, y - top)
            t = rnd.uniform(-0.05, 0.05) - (0.12 if (x + y) % 9 == 0 else 0) + (0.08 if (x - y) % 13 == 0 else 0)     # the nap of the velvet
            c = light(red, t) if t >= 0 else dark(red, -t)
            if y <= straight:
                if edge <= 3:
                    c = gold if edge <= 1 else gold_d
                elif edge in (7, 8):
                    c = gold_d if edge == 8 else gold
            elif side <= 5:
                c = gold if side <= 2 else gold_d
            elif side in (10, 11):
                c = gold_d if side == 11 else gold
            px[x, y] = c
    for y in range(straight + 1, tip + 1):                          # the fringe along the two edges of the point
        inset = int(round((y - straight) * (right - left) / 2 / (tip - straight)))
        for x in range(left + inset - 2, right - inset + 3):
            if (x < left + inset + 2 or x > right - inset - 2) and (x // 2) % 2 == 0:
                for k in range(1, 9):
                    if px[x, y + k][3] == 0:
                        px[x, y + k] = gold if k < 6 else gold_d
    for x0 in (3, 119):                                             # the tassels
        for y in range(12, 56):
            for x in range(x0, x0 + 6):
                knot = y < 22
                px[x, y] = (gold if (x - x0) in (1, 2, 3) else gold_d) if knot else gold if (x + y // 2) % 2 == 0 else gold_d
        for x in range(x0 - 1, x0 + 7):
            px[x, 22] = gold_d
            px[x, 23] = gold
    save(img, f'{ASSETS}/textures/block/pennant_face.png')


# ------------------------------------------------------------------ models

def el(frm, to, tex, rot=None, uv=None):
    face = {'texture': '#' + tex}
    if uv:
        face['uv'] = uv
    e = {'from': frm, 'to': to, 'faces': {f: dict(face) for f in ('north', 'south', 'east', 'west', 'up', 'down')}}
    if rot:
        e['rotation'] = rot
    return e


DISPLAY = {
    'gui': {'rotation': [22, 205, 0], 'translation': [0, 1.25, 0], 'scale': [0.95, 0.95, 0.95]},
    'ground': {'translation': [0, 3, 0], 'scale': [0.4, 0.4, 0.4]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 1, 0], 'scale': [0.9, 0.9, 0.9]},
    'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_righthand': {'rotation': [0, 205, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'firstperson_lefthand': {'rotation': [0, 25, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'translation': [0, 14, 0]},
}
# what hangs is looked at from the front: its face is the north side, the wall the south
FLAT = {
    'gui': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
    'ground': {'rotation': [0, 180, 0], 'translation': [0, 2, 3], 'scale': [0.5, 0.5, 0.5]},
    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, -7], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [0, 180, 0], 'translation': [0, 3, 4], 'scale': [0.5, 0.5, 0.5]},
    'firstperson_righthand': {'rotation': [0, 180, 0], 'translation': [0, 3, 6], 'scale': [0.6, 0.6, 0.6]},
    'firstperson_lefthand': {'rotation': [0, 180, 0], 'translation': [0, 3, 6], 'scale': [0.6, 0.6, 0.6]},
}

# the same for what is three blocks tall: made small enough to fit a slot and a hand
LARGE = {
    'gui': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.34, 0.34, 0.34]},
    'ground': {'rotation': [0, 180, 0], 'translation': [0, 2, 1], 'scale': [0.2, 0.2, 0.2]},
    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, -2.5], 'scale': [0.34, 0.34, 0.34]},
    'thirdperson_righthand': {'rotation': [0, 180, 0], 'translation': [0, 3, 4], 'scale': [0.2, 0.2, 0.2]},
    'firstperson_righthand': {'rotation': [0, 180, 0], 'translation': [0, 3, 6], 'scale': [0.2, 0.2, 0.2]},
    'firstperson_lefthand': {'rotation': [0, 180, 0], 'translation': [0, 3, 6], 'scale': [0.2, 0.2, 0.2]},
}


def model(name, elements, textures, layer=None, display=DISPLAY):
    m = {'parent': 'minecraft:block/block', 'textures': textures, 'elements': elements, 'display': display}
    if layer:
        m['render_type'] = 'minecraft:' + layer
    write(f'{ASSETS}/models/block/{name}.json', m)


FULL = [0, 0, 16, 16]


def cloche():
    """A glass cover on a golden stand, with a small dish under the glass for the showpiece, which the game puts there."""
    e = [el([3, 0, 3], [13, 1.5, 13], 'base'), el([3.5, 1.5, 3.5], [12.5, 2.5, 12.5], 'metal'),
         el([6, 0.35, 2.8], [10, 1.15, 3], 'metal'),                                   # the little plate for the name
         el([7.5, 1.6, 3.3], [8.5, 2.4, 3.5], 'gem'),
         el([5.5, 2.5, 5.5], [10.5, 3, 10.5], 'dish'),
         el([7, 11, 7], [9, 11.5, 9], 'metal'), el([7.5, 11.5, 7.5], [8.5, 12.25, 8.5], 'metal'), el([7.25, 12.25, 7.25], [8.75, 13.75, 8.75], 'gem')]
    for x, z in ((3, 3), (12, 3), (3, 12), (12, 12)):                                  # four small feet
        e.append(el([x, 0, z], [x + 1, 0.5, z + 1], 'metal'))
    # the glass last: it is drawn over what stands in it
    e += [el([4.5, 2.5, 4.5], [11.5, 9.5, 11.5], 'glass', uv=FULL), el([5.5, 9.5, 5.5], [10.5, 11, 10.5], 'glass', uv=FULL)]
    for g in e[-2:]:
        del g['faces']['down']
    return e


def cup(grand):
    """A prize cup: a stepped wooden foot with a name plate, a slender stem with a knot, a bowl that opens upwards in
    five steps, two ear-shaped handles and a star on the front. The grand prize has a lid with a chef's hat on it."""
    e = [el([4, 0, 4], [12, 1.5, 12], 'base'), el([5, 1.5, 5], [11, 2.5, 11], 'base'), el([6, 0.4, 3.8], [10, 1.2, 4], 'metal'),
         el([6, 2.5, 6], [10, 3.25, 10], 'metal'), el([7, 3.25, 7], [9, 4, 9], 'metal'), el([7.5, 4, 7.5], [8.5, 6, 8.5], 'metal'),
         el([7, 4.75, 7], [9, 5.25, 9], 'metal'),
         el([6.5, 6, 6.5], [9.5, 6.75, 9.5], 'metal'), el([5.75, 6.75, 5.75], [10.25, 7.75, 10.25], 'metal'),
         el([5.25, 7.75, 5.25], [10.75, 9.5, 10.75], 'metal'), el([5, 9.5, 5], [11, 12, 11], 'metal'), el([4.75, 12, 4.75], [11.25, 12.5, 11.25], 'metal'),
         el([7.25, 9.75, 4.8], [8.75, 11.25, 5], 'gem'), el([7.75, 9.25, 4.8], [8.25, 11.75, 5], 'gem'), el([6.75, 10.25, 4.8], [9.25, 10.75, 5], 'gem')]
    for side in (0, 1):
        f = (lambda a, b: [a, b]) if side == 0 else (lambda a, b: [16 - b, 16 - a])
        for (xa, xb), (ya, yb) in (((3.25, 5), (10.5, 11.25)), ((3.25, 4), (8.5, 10.5)), ((3.75, 5.25), (7.75, 8.5))):
            x = f(xa, xb)
            e.append(el([x[0], ya, 7.5], [x[1], yb, 8.5], 'metal'))
    if grand:
        e += [el([5.25, 12.5, 5.25], [10.75, 13.25, 10.75], 'metal'), el([6.25, 13.25, 6.25], [9.75, 13.75, 9.75], 'metal'),
              el([7, 13.75, 7], [9, 14.75, 9], 'cloth'), el([6.5, 14.75, 6.5], [9.5, 16, 9.5], 'cloth')]
    else:
        e.append(el([5.5, 12.3, 5.5], [10.5, 12.52, 10.5], 'hollow'))                  # the cup is open: its inside lies in shadow
    return e


def models():
    for name, tex, gem_tex in (('cup_copper', 'metal_copper', 'gem_ruby'), ('cup_silver', 'metal_silver', 'gem_sapphire'), ('cup_gold', 'metal_gold', 'gem_ruby')):
        model(name, cup(False), {'metal': f'cookbook_rewards:block/{tex}', 'hollow': f'cookbook_rewards:block/{tex}_dark', 'gem': f'cookbook_rewards:block/{gem_tex}',
                                 'base': 'cookbook_rewards:block/trophy_base', 'particle': f'cookbook_rewards:block/{tex}'})
    model('cup_chef', cup(True), {'metal': 'cookbook_rewards:block/metal_gold', 'gem': 'cookbook_rewards:block/gem_ruby', 'cloth': 'cookbook_rewards:block/toque',
                                  'base': 'cookbook_rewards:block/trophy_base', 'particle': 'cookbook_rewards:block/metal_gold'})
    model('cloche', cloche(), {'metal': 'cookbook_rewards:block/metal_gold', 'gem': 'cookbook_rewards:block/gem_ruby', 'base': 'cookbook_rewards:block/trophy_base',
                               'dish': 'cookbook_rewards:block/porcelain', 'glass': 'cookbook_rewards:block/cloche_glass', 'particle': 'cookbook_rewards:block/metal_gold'}, layer='translucent')
    # the certificate: paper in a narrow gilt frame, flat against the wall behind it
    paper = el([1, 2.5, 15], [15, 13.5, 16], 'edge')
    paper['faces']['north'] = {'texture': '#face', 'uv': [0, 0, 16, 12.5]}
    bars = [el([0.5, 13.5, 14.75], [15.5, 14, 16], 'edge'), el([0.5, 2, 14.75], [15.5, 2.5, 16], 'edge'),
            el([0.5, 2.5, 14.75], [1, 13.5, 16], 'edge'), el([15, 2.5, 14.75], [15.5, 13.5, 16], 'edge')]
    model('certificate', [paper] + bars, {'face': 'cookbook_rewards:block/certificate_face', 'edge': 'cookbook_rewards:block/metal_gold',
                                          'particle': 'cookbook_rewards:block/metal_gold'}, display=FLAT)
    # the pennant: cloth as thin as cloth, on a rod with a knob at each end
    # it is larger than its block: two wide and three tall, with the block it is placed in at the middle
    cloth_el = {'from': [-8, -16, 15.5], 'to': [24, 32, 15.5],
                'faces': {'north': {'texture': '#face', 'uv': [0, 0, 8, 12]}, 'south': {'texture': '#face', 'uv': [8, 0, 0, 12]}}}
    # outside its block a face has no texture of its own to fall on: each is told which part to take
    rod = [el([-7, 28, 15], [23, 29.5, 16], 'rod', uv=[0, 6, 16, 7.5]), el([-8.25, 27.6, 14.75], [-6.75, 29.9, 16], 'knob', uv=[6, 6, 8, 9]),
           el([22.75, 27.6, 14.75], [24.25, 29.9, 16], 'knob', uv=[6, 6, 8, 9])]
    model('pennant', [cloth_el] + rod, {'face': 'cookbook_rewards:block/pennant_face', 'rod': 'cookbook_rewards:block/trophy_base', 'knob': 'cookbook_rewards:block/metal_gold',
                                        'particle': 'cookbook_rewards:block/metal_gold'}, layer='cutout', display=LARGE)


BLOCKS = ['certificate', 'cup_copper', 'cup_silver', 'cup_gold', 'cup_chef', 'pennant', 'cloche']
HANGS = ('certificate', 'pennant')


def states_and_data():
    for b in BLOCKS:
        write(f'{ASSETS}/blockstates/{b}.json', {'variants': {
            f'facing={f}': ({'model': f'cookbook_rewards:block/{b}', 'y': y} if y else {'model': f'cookbook_rewards:block/{b}'})
            for f, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
        write(f'{ASSETS}/models/item/{b}.json', {'parent': f'cookbook_rewards:block/{b}'})
        # what is written on it and shown in it stays with it when it is picked up again
        write(f'{DATA}/cookbook_rewards/loot_tables/blocks/{b}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{
            'type': 'minecraft:item', 'name': f'cookbook_rewards:{b}', 'functions': [{
                'function': 'minecraft:copy_nbt', 'source': 'block_entity',
                'ops': [{'source': k, 'target': 'BlockEntityTag.' + k, 'op': 'replace'} for k in ('Title', 'Line', 'Owner', 'Date', 'Items')]}]}],
            'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
    write(f'{DATA}/minecraft/tags/blocks/mineable/pickaxe.json', {'replace': False, 'values': [f'cookbook_rewards:{b}' for b in BLOCKS if b not in HANGS]})
    write(f'{DATA}/minecraft/tags/blocks/mineable/axe.json', {'replace': False, 'values': [f'cookbook_rewards:{b}' for b in HANGS]})


# ------------------------------------------------------------------ banner patterns

def pattern(name, draw):
    """A banner pattern is a white shape on the 20 x 40 face of the flag; the game colours it. The same shape goes on
    the back of the flag, and smaller on a shield."""
    face = Image.new('RGBA', (20, 40), (0, 0, 0, 0))
    draw(ImageDraw.Draw(face))
    banner = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    banner.paste(face, (1, 1))
    banner.paste(face.transpose(Image.FLIP_LEFT_RIGHT), (22, 1))
    save(banner, f'{ASSETS}/textures/entity/banner/{name}.png')
    shield = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    shield.paste(face.resize((10, 20), Image.NEAREST), (2, 2))
    save(shield, f'{ASSETS}/textures/entity/shield/{name}.png')
    return face


W, G = (255, 255, 255, 255), (200, 200, 200, 255)


def p_cutlery(d):
    # a fork and a knife, crossed
    d.line([4, 34, 14, 12], fill=W, width=2)            # the fork's handle
    for dx in (-2, 0, 2):
        d.line([14 + dx, 12, 16 + dx, 5], fill=W)
    d.line([12, 12, 16, 12], fill=W)
    d.line([16, 34, 6, 12], fill=W, width=2)            # the knife
    d.polygon([(6, 12), (3, 5), (5, 4), (8, 11)], fill=W)
    d.line([4, 6, 7, 11], fill=G)
    d.ellipse([8, 20, 12, 24], fill=W)                  # where they cross


def p_bowl(d):
    d.pieslice([2, 12, 17, 32], 0, 180, fill=W)
    d.rectangle([2, 21, 17, 22], fill=W)
    d.line([3, 24, 16, 24], fill=G)
    d.rectangle([7, 31, 12, 33], fill=W)
    for x in (6, 10, 14):                               # the steam
        d.line([x, 17, x - 1, 14], fill=W)
        d.line([x - 1, 13, x, 10], fill=W)
        d.line([x, 9, x - 1, 6], fill=W)


def p_toque(d):
    d.ellipse([1, 8, 10, 18], fill=W)
    d.ellipse([9, 8, 18, 18], fill=W)
    d.ellipse([5, 4, 14, 15], fill=W)
    d.rectangle([4, 14, 15, 24], fill=W)
    d.rectangle([3, 24, 16, 29], fill=W)
    d.line([3, 24, 16, 24], fill=G)
    for x in (7, 10, 13):
        d.line([x, 16, x, 22], fill=G)


def p_laurel(d):
    # two branches that meet at the foot and open at the top
    for side in (-1, 1):
        cx = 9.5
        pts = [(cx + side * dx, y) for dx, y in ((1, 36), (4, 34), (6.5, 30), (8, 25), (8.5, 20), (8, 15), (6.5, 10), (4.5, 6))]
        d.line(pts, fill=W)
        for (x, y) in pts[1:]:
            d.ellipse([x - 1.5 + side * 1, y - 2.5, x + 1.5 + side * 1, y + 0.5], fill=W)
    d.rectangle([8, 36, 11, 37], fill=W)


def pattern_item(name, face, ink):
    """The item that teaches a loom the pattern: a sheet of paper with the emblem on it, small."""
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    paper, edge = rgb('#efe3c2'), rgb('#8a7448')
    d.polygon([(2, 1), (11, 1), (14, 4), (14, 15), (2, 15)], fill=paper, outline=edge)
    d.polygon([(11, 1), (11, 4), (14, 4)], fill=rgb('#cdbd92'), outline=edge)
    d.line([3, 14, 13, 14], fill=rgb('#d9caa0'))
    small = face.resize((10, 20), Image.BOX).crop((0, 2, 10, 13))
    px, sp = img.load(), small.load()
    for y in range(11):
        for x in range(10):
            if sp[x, y][3] > 90:
                px[3 + x, 3 + y] = rgb(ink)
    save(img, f'{ASSETS}/textures/item/{name}_banner_pattern.png')
    write(f'{ASSETS}/models/item/{name}_banner_pattern.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'cookbook_rewards:item/{name}_banner_pattern'}})
    write(f'{DATA}/cookbook_rewards/tags/banner_pattern/pattern_item/{name}.json', {'values': [f'cookbook_rewards:{name}']})


def patterns():
    faces = [pattern('cutlery', p_cutlery), pattern('bowl', p_bowl), pattern('toque', p_toque), pattern('laurel', p_laurel)]
    for name, face, ink in zip(('cutlery', 'bowl', 'toque', 'laurel'), faces, ('#a8322a', '#2f5fa8', '#3a3a3a', '#7a3aa0')):
        pattern_item(name, face, ink)
    sheet = Image.new('RGBA', (4 * 22, 42), (60, 40, 90, 255))
    for i, f in enumerate(faces):
        sheet.alpha_composite(f, (i * 22 + 1, 1))
    return sheet


if __name__ == '__main__':
    metal('metal_copper', '#c8703f', 1)
    metal('metal_silver', '#c2c8d0', 2)
    metal('metal_gold', '#f0c030', 3)
    metal('metal_copper_dark', '#6e3a20', 8)
    metal('metal_silver_dark', '#6a7078', 9)
    metal('metal_gold_dark', '#8a6410', 10)
    wood('trophy_base', '#4a2e1c', 6)
    cloth('toque')
    gem('gem_ruby', '#d8243a')
    gem('gem_sapphire', '#2f62d8')
    glass()
    porcelain()
    certificate_face()
    pennant_face()
    models()
    states_and_data()
    sheet = patterns()
    if len(sys.argv) > 1:
        sheet.resize((sheet.width * 8, sheet.height * 8), Image.NEAREST).save(sys.argv[1])
    print('rewards art written')
