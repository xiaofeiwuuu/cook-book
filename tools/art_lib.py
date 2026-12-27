"""Small helpers for the pixel art of the rewards (see gen_rewards_art.py). Everything is drawn with hard edges on a
small canvas; an object gets its dark outline from its own shape, the way pixel art is inked."""
from PIL import Image, ImageDraw
import random


def rgb(h):
    h = h.lstrip('#')
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3)) + (255,)


def dark(c, t=0.35):
    return mix(c, (0, 0, 0, 255), t)


def light(c, t=0.35):
    return mix(c, (255, 255, 255, 255), t)


class Canvas:
    def __init__(self, w, h, seed=1):
        self.w, self.h = w, h
        self.img = Image.new('RGBA', (w, h), (0, 0, 0, 0))
        self.rnd = random.Random(seed)

    # ---- backgrounds
    def vgrad(self, y0, y1, top, bottom, dither=True):
        """A vertical gradient in a few flat bands, the bands broken up by a checker so that they do not read as stripes."""
        px = self.img.load()
        steps = 5
        for y in range(y0, y1):
            t = (y - y0) / max(1, y1 - y0 - 1) * (steps - 1)
            for x in range(self.w):
                k = int(t)
                if dither and (t - k) > 0.5 and (x + y) % 2 == 0:
                    k += 1
                px[x, y] = mix(top, bottom, min(k, steps - 1) / (steps - 1))

    def vignette(self, strength=0.35):
        px = self.img.load()
        cx, cy = self.w / 2, self.h / 2
        for y in range(self.h):
            for x in range(self.w):
                d = ((x - cx) / cx) ** 2 + ((y - cy) / cy) ** 2
                if d > 0.75:
                    t = min(1.0, (d - 0.75) / 1.1) * strength
                    if t > 0.12 or (x + y) % 2 == 0:
                        px[x, y] = mix(px[x, y], (20, 12, 8, 255), t)

    def speckle(self, y0, y1, color, amount=0.04):
        px = self.img.load()
        for y in range(y0, y1):
            for x in range(self.w):
                if self.rnd.random() < amount:
                    px[x, y] = mix(px[x, y], color, 0.5)

    # ---- objects
    def obj(self, draw, outline=None, shadow=None):
        """Draws an object on a layer of its own, inks its edge, optionally drops a shadow under it, and lays it down."""
        layer = Image.new('RGBA', (self.w, self.h), (0, 0, 0, 0))
        draw(ImageDraw.Draw(layer), layer)
        if outline is not None:
            src = layer.load()
            edge = []
            for y in range(self.h):
                for x in range(self.w):
                    if src[x, y][3] == 0:
                        continue
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                        nx, ny = x + dx, y + dy
                        if nx < 0 or ny < 0 or nx >= self.w or ny >= self.h or src[nx, ny][3] == 0:
                            edge.append((x, y))
                            break
            for x, y in edge:
                src[x, y] = outline
        if shadow is not None:
            sx, sy, col = shadow
            sh = Image.new('RGBA', (self.w, self.h), (0, 0, 0, 0))
            lp, sp = layer.load(), sh.load()
            for y in range(self.h):
                for x in range(self.w):
                    if lp[x, y][3] and 0 <= x + sx < self.w and 0 <= y + sy < self.h:
                        sp[x + sx, y + sy] = col
            self.img.alpha_composite(sh)
        self.img.alpha_composite(layer)

    def frame(self, outer, inner, hi):
        """A thin wooden frame painted into the picture, as the game's own paintings have."""
        d = ImageDraw.Draw(self.img)
        w, h = self.w, self.h
        d.rectangle([0, 0, w - 1, h - 1], outline=outer)
        d.rectangle([1, 1, w - 2, h - 2], outline=inner)
        d.line([1, 1, w - 2, 1], fill=hi)
        d.line([1, 1, 1, h - 2], fill=hi)
        d.rectangle([2, 2, w - 3, h - 3], outline=dark(inner, 0.45))

    def save(self, path):
        self.img.save(path)


def ball(d, box, base, hi_shift=(-0.18, -0.2)):
    """A shaded round thing: base, a darker crescent below right, a lighter patch above left and a glint."""
    x0, y0, x1, y1 = box
    w, h = x1 - x0, y1 - y0
    d.ellipse(box, fill=dark(base, 0.28))
    d.ellipse([x0, y0, x1 - max(1, w // 7), y1 - max(1, h // 7)], fill=base)
    hx, hy = x0 + w * (0.5 + hi_shift[0]) - w * 0.22, y0 + h * (0.5 + hi_shift[1]) - h * 0.2
    d.ellipse([hx, hy, hx + w * 0.38, hy + h * 0.32], fill=light(base, 0.3))
    d.point((int(hx + w * 0.1), int(hy + h * 0.08)), fill=light(base, 0.75))


def steam(d, x, y, height, color):
    """A wisp of steam rising from x, y."""
    for i in range(height):
        off = (0, 1, 1, 0, -1, -1)[i % 6]
        if i % 5 != 4:
            d.point((x + off, y - i), fill=color)
