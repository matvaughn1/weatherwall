#!/usr/bin/env python3
"""Holiday props placed into a photo, the way people really decorate:

  halloween     pumpkins and carved jack-o'-lanterns on the ground and steps,
                sheet ghosts hanging in nearby trees
  thanksgiving  pumpkins, hay bales and corn-stalk bundles
  christmas     little lit trees in yards, wreaths on walls, glass baubles
                hanging in the photo's own trees
  july4         flags on poles, red-white-blue bunting along rooflines
  oktoberfest   blue-and-white pennant bunting, barrels by the walls
  valentine     red/pink heart bunting
  stpatrick     green/white/orange pennant bunting, shamrock bunting
  easter        big painted eggs scattered on the grass

For each photo folder and holiday this writes
  props_<holiday>.png   RGBA: the props (and their soft contact shadows), at up
                        to 1920 px wide, aligned with photo.jpg
  glow_<holiday>.png    RGB: light the props give off at night (lit faces, bulbs)

Props are sized by distance, sit on real ground / walls / rooflines from the
photo's maps, and are hidden wherever something nearer is in front of them.
The wallpaper shader lights them like the rest of the photo (night, rain, fog).

usage: props.py PHOTO_DIR [...]
"""
import os
import sys

import numpy as np
from PIL import Image, ImageFilter

W_MAX = 1920
HOLIDAYS = ["halloween", "thanksgiving", "christmas", "july4", "oktoberfest", "valentine", "stpatrick", "easter"]
SS = 3                                    # supersampling for clean edges
LIGHT = np.array([-0.45, -0.65, 0.62])    # from the upper left, toward the viewer
LIGHT /= np.linalg.norm(LIGHT)


# ── small helpers ────────────────────────────────────────────────────────────
def grid(w, h):
    y, x = np.mgrid[0:h * SS, 0:w * SS].astype(np.float32)
    return (x + 0.5) / SS, (y + 0.5) / SS


def down(a):
    """Average SSxSS blocks (anti-aliasing)."""
    h, w = a.shape[0] // SS, a.shape[1] // SS
    return a[:h * SS, :w * SS].reshape(h, SS, w, SS, *a.shape[2:]).mean((1, 3))


def shade(n, base, amb=0.38, spec=0.0, shin=24):
    lam = np.clip((n * LIGHT).sum(-1), 0, 1)
    col = base * (amb + (1 - amb) * lam)[..., None]
    if spec:
        h = LIGHT + np.array([0, 0, 1.0]); h /= np.linalg.norm(h)
        col += spec * np.clip((n * h).sum(-1), 0, 1)[..., None] ** shin
    return col


def sphere_normal(u, v):
    z = np.sqrt(np.clip(1 - u * u - v * v, 0, 1))
    return np.dstack([u, v, z])


class Sprite:
    """rgba (straight alpha) + glow, both float, plus the anchor (bottom centre)."""
    def __init__(self, rgb, a, glow=None):
        self.rgb, self.a = rgb, a
        self.glow = glow if glow is not None else np.zeros_like(rgb)


# ── the props ────────────────────────────────────────────────────────────────
def pumpkin(h, rng, carved=False):
    w = int(h * (1.25 + rng.uniform(-0.1, 0.15)))
    X, Y = grid(w, h)
    bodyH = h * 0.86
    cx, cy = w / 2, h - bodyH / 2
    u = (X - cx) / (w / 2)
    v = (Y - cy) / (bodyH / 2)
    # ribbed outline: a bit wider at each rib
    ribs = 7 + rng.integers(0, 3)
    r = 1 - 0.035 * np.abs(np.cos(u * np.pi * ribs / 2.3))
    inside = (u * u + v * v) < r * r
    n = sphere_normal(np.clip(u, -1, 1) * 0.98, np.clip(v, -1, 1) * 0.98)
    # rib grooves bend the normal sideways
    groove = np.sin(u * np.pi * ribs / 2.0 + rng.uniform(0, 1))
    n[..., 0] += groove * 0.35 * (1 - np.abs(u))
    n /= np.linalg.norm(n, axis=-1, keepdims=True)
    hue = rng.uniform(-0.06, 0.06)
    base = np.array([0.86 + hue, 0.40 + hue * 1.5, 0.05]) * rng.uniform(0.8, 1.05)
    rgb = shade(n, base[None, None, :], amb=0.32, spec=0.18, shin=18)
    rgb *= (0.82 + 0.18 * (np.abs(groove) ** 0.5))[..., None]        # darker in the grooves
    a = inside.astype(np.float32)
    # stem
    sx = cx + rng.uniform(-0.06, 0.06) * w
    stem = (np.abs(X - sx - (Y - (h - bodyH)) * 0.25) < h * 0.055) & (Y > h - bodyH - h * 0.12) & (Y < h - bodyH + h * 0.12)
    rgb[stem] = np.array([0.30, 0.25, 0.10]) * (0.7 + 0.3 * ((X[stem] - sx) < 0))[:, None]
    a[stem] = 1
    glow = np.zeros_like(rgb)
    if carved:
        # two triangle eyes, a nose and a jagged grin; the candle inside lights them
        fu, fv = u, v
        eye = lambda ex: (fv > -0.42) & (fv < -0.08) & (np.abs(fu - ex) < (fv + 0.42) * 0.55)
        nose = (fv > -0.05) & (fv < 0.12) & (np.abs(fu) < (fv + 0.05) * 0.6)
        mouth = (fv > 0.2) & (fv < 0.5 + 0.08 * np.sign(np.sin(fu * 18))) & (np.abs(fu) < 0.55 - (fv - 0.2) * 0.5)
        mouth &= ~((fv < 0.32) & (np.abs(np.sin(fu * 9)) < 0.3))      # teeth
        face = (eye(-0.33) | eye(0.33) | nose | mouth) & inside
        rgb[face] = np.array([0.95, 0.62, 0.18]) * 0.9
        glow[face] = np.array([1.0, 0.55, 0.12]) * 1.6
    return Sprite(down(rgb), down(a), down(glow))


def egg(h, rng):
    w = int(h * 0.74)
    X, Y = grid(w, h)
    u = (X - w / 2) / (w / 2)
    v = (Y - h / 2) / (h / 2)
    # egg: narrower toward the top
    k = 1 + 0.18 * v
    uu = u / k
    inside = uu * uu + v * v < 1
    n = sphere_normal(np.clip(uu, -1, 1), np.clip(v, -1, 1))
    pastel = [(0.95, 0.55, 0.70), (0.55, 0.75, 0.98), (0.98, 0.90, 0.45), (0.60, 0.90, 0.60),
              (0.80, 0.62, 0.95), (1.0, 0.70, 0.45)]
    c1, c2 = (np.array(pastel[i]) for i in rng.choice(len(pastel), 2, replace=False))
    style = rng.integers(0, 3)
    if style == 0:          # bands
        pat = (np.sin(v * np.pi * 3.5) > 0.55)
    elif style == 1:        # zigzag
        pat = np.abs(v - 0.12 * np.sign(np.sin(u * 10))) < 0.14
    else:                   # dots
        pat = (np.sin(u * 9) * np.sin(v * 9)) > 0.6
    base = np.where(pat[..., None], c2, c1)
    rgb = shade(n, base, amb=0.42, spec=0.35, shin=30)
    return Sprite(down(rgb), down(inside.astype(np.float32)))


def flag(h, rng):
    """A small US flag on a pole, waving."""
    w = int(h * 0.75)
    X, Y = grid(w, h)
    rgb = np.zeros(X.shape + (3,), np.float32)
    a = np.zeros(X.shape, np.float32)
    pole = np.abs(X - w * 0.08) < max(0.6, h * 0.012)
    rgb[pole] = (0.75, 0.72, 0.65); a[pole] = 1
    fx0, fy0, fw, fh = w * 0.09, h * 0.04, w * 0.88, h * 0.42
    s = (X - fx0) / fw
    wave = np.sin(s * 7 + rng.uniform(0, 6)) * 0.04 * s
    t = (Y - fy0) / fh - wave
    on = (s >= 0) & (s <= 1) & (t >= 0) & (t <= 1)
    stripe = (np.floor(t * 13) % 2 == 0)
    col = np.where(stripe[..., None], np.array([0.70, 0.08, 0.12]), np.array([0.93, 0.93, 0.90]))
    canton = (s < 0.4) & (t < 7 / 13)
    col = np.where(canton[..., None], np.array([0.10, 0.14, 0.40]), col)
    stars = canton & ((np.sin(s * 70) * np.sin(t * 60)) > 0.75)
    col = np.where(stars[..., None], np.array([0.95, 0.95, 0.95]), col)
    light = 0.78 + 0.22 * np.cos(s * 7 + 1.0)                          # folds catch light
    rgb[on] = (col * light[..., None])[on]
    a[on] = 1
    return Sprite(down(rgb), down(a))


def hay_bale(h, rng):
    """A square straw bale seen a little from above: lit top, rounded edges,
    loose straw and two strings."""
    w = int(h * 1.7)
    X, Y = grid(w, h)
    u = (X - w / 2) / (w / 2); v = Y / h                       # v: 0 top .. 1 bottom
    top = 0.28                                                 # top face share of the height
    edge = 0.06
    inside = (np.abs(u) < 1 - edge * 0.5) & (v > 0.02) & (v < 0.99)
    # round the corners
    cx = np.clip(np.abs(u) - (1 - edge * 2), 0, None) / (edge * 2)
    cy = np.clip(np.maximum(0.02 + edge - v, v - (0.99 - edge)), 0, None) / edge
    inside &= cx * cx + cy * cy < 1
    face_top = v < top
    n = np.dstack([u * 0.25, np.where(face_top, -0.9, 0.05), np.where(face_top, 0.45, 1.0)])
    n /= np.linalg.norm(n, axis=-1, keepdims=True)
    # straw: random short streaks, mostly along the bale
    tex = np.ones(X.shape, np.float32)
    nstr = int(w * h * 0.05 * SS)
    xs, ys = rng.uniform(0, w, nstr), rng.uniform(0, h, nstr)
    lens, ang, val = rng.uniform(3, 12, nstr), rng.normal(0, 0.25, nstr), rng.uniform(0.5, 1.3, nstr)
    for x0, y0, L, an, vv in zip(xs, ys, lens, ang, val):
        for t in np.linspace(0, L, int(L * SS * 2)):
            xi, yi = int((x0 + np.cos(an) * t) * SS), int((y0 + np.sin(an) * t) * SS)
            if 0 <= xi < X.shape[1] and 0 <= yi < X.shape[0]:
                tex[yi, xi] = vv
    base = np.array([0.80, 0.68, 0.38])[None, None, :] * tex[..., None]
    base = np.where(face_top[..., None], base * 1.08, base)
    rgb = shade(n, base, amb=0.5)
    rgb *= (1 - 0.25 * np.clip((v - 0.85) / 0.15, 0, 1))[..., None]   # darker at the bottom
    twine = (np.abs(np.abs(u) - 0.5) < 0.025) & inside
    rgb[twine] *= 0.5
    # a few stray straws sticking out of the outline
    a = inside.astype(np.float32)
    return Sprite(down(rgb), down(a))


def corn_stalks(h, rng):
    w = int(h * 0.55)
    X, Y = grid(w, h)
    a = np.zeros(X.shape, np.float32)
    rgb = np.zeros(X.shape + (3,), np.float32)
    for i in range(14):
        x0 = w / 2 + rng.uniform(-0.12, 0.12) * w
        lean = rng.uniform(-0.25, 0.25)
        top = rng.uniform(0.0, 0.15) * h
        line = (np.abs(X - x0 - (h - Y) * lean) < max(0.7, h * 0.012)) & (Y > top)
        c = np.array([0.72, 0.60, 0.36]) * rng.uniform(0.75, 1.1)
        rgb[line] = c; a[line] = 1
        for _ in range(3):                                            # dry leaves
            ly = rng.uniform(0.15, 0.7) * h
            d = rng.choice([-1, 1])
            leaf = (np.abs((Y - ly) - (X - x0 - (h - ly) * lean) * 0.5 * d) < h * 0.012) & \
                   ((X - x0 - (h - ly) * lean) * d > 0) & ((X - x0 - (h - ly) * lean) * d < h * 0.18)
            rgb[leaf] = c * 0.9; a[leaf] = 1
    band = (np.abs(Y - h * 0.55) < h * 0.02) & (a > 0)
    rgb[band] = (0.55, 0.42, 0.22)
    return Sprite(down(rgb), down(a))


def xmas_tree(h, rng, pal):
    w = int(h * 0.62)
    X, Y = grid(w, h)
    u = (X - w / 2) / (w / 2); t = Y / h
    rgb = np.zeros(X.shape + (3,), np.float32)
    a = np.zeros(X.shape, np.float32)
    glow = np.zeros_like(rgb)
    # tiers of branches
    tiers = 4
    inside = np.zeros(X.shape, bool)
    for k in range(tiers):
        t0 = 0.05 + k * 0.2
        t1 = t0 + 0.32
        tt = (t - t0) / (t1 - t0)
        inside |= (tt > 0) & (tt < 1) & (np.abs(u) < tt * (0.45 + 0.55 * (k + 1) / tiers))
    inside &= t < 0.9
    needles = 0.7 + 0.3 * np.sin(X * 2.3 + Y * 1.7) * np.sin(X * 1.1 - Y * 2.9)
    base = np.array([0.08, 0.26, 0.12])[None, None, :] * needles[..., None]
    rgb = base * (0.55 + 0.45 * (1 - u))[..., None]
    a = inside.astype(np.float32)
    trunk = (np.abs(u) < 0.08) & (t >= 0.88)
    rgb[trunk] = (0.25, 0.16, 0.08); a[trunk] = 1
    # bulbs
    ys, xs = np.nonzero(inside)
    if len(xs):
        for i in rng.choice(len(xs), size=min(len(xs), int(16 + h * 0.6)), replace=False):
            c = np.array(pal[rng.integers(0, len(pal))])
            r = max(1.0, h * 0.018)
            d = (X - X[ys[i], xs[i]]) ** 2 + (Y - Y[ys[i], xs[i]]) ** 2
            m = d < r * r
            rgb[m] = c * 0.8 + 0.2; glow[m] = c * 2.0
        # glass baubles between the bulbs
        for i in rng.choice(len(xs), size=min(len(xs), int(3 + h * 0.05)), replace=False):
            bx, by = X[ys[i], xs[i]], Y[ys[i], xs[i]]
            r = max(1.5, h * 0.035)
            uu, vv = (X - bx) / r, (Y - by) / r
            m = uu * uu + vv * vv < 1
            if not m.any():
                continue
            c = np.array(ORNAMENT_COLOURS[rng.integers(0, len(ORNAMENT_COLOURS))])
            nb = sphere_normal(np.clip(uu, -1, 1), np.clip(vv, -1, 1))
            rgb[m] = shade(nb, c[None, None, :], amb=0.3, spec=0.9, shin=50)[m]
            g = m & ((uu + 0.35) ** 2 + (vv + 0.35) ** 2 < 0.06)
            rgb[g] = 0.95; glow[g] = 0.8
    return Sprite(down(rgb), down(a), down(glow))


ORNAMENT_COLOURS = [(0.78, 0.05, 0.08), (0.85, 0.62, 0.15), (0.75, 0.78, 0.82), (0.06, 0.40, 0.16),
                    (0.10, 0.22, 0.62), (0.55, 0.10, 0.45)]


def ornament(h, rng, colour=None):
    """A glass bauble hanging on a thread: the sprite's bottom is the bauble,
    the top is where the thread is tied to the branch."""
    w = max(3, int(h * 0.62))
    X, Y = grid(w, h)
    ball = w * 0.98                                      # diameter
    cx, cy = w / 2, h - ball / 2
    u = (X - cx) / (ball / 2); v = (Y - cy) / (ball / 2)
    inside = u * u + v * v < 1
    n = sphere_normal(np.clip(u, -1, 1), np.clip(v, -1, 1))
    c = np.array(colour if colour is not None else ORNAMENT_COLOURS[rng.integers(0, len(ORNAMENT_COLOURS))])
    c = c * rng.uniform(0.85, 1.1)
    rgb = shade(n, c[None, None, :], amb=0.30, spec=0.9, shin=60)
    # glass: a bright window reflection and a darker rim
    rim = np.sqrt(np.clip(u * u + v * v, 0, 1))
    rgb *= (1 - 0.35 * rim ** 4)[..., None]
    glint = ((u + 0.32) ** 2 + (v + 0.36) ** 2) < 0.03
    rgb[glint] = 0.95
    if rng.random() < 0.35:                              # a glitter band round the middle
        band = (np.abs(v) < 0.12) & inside
        rgb[band] = np.clip(rgb[band] * 0.6 + 0.4 * np.array([0.95, 0.85, 0.55]), 0, 1)
    a = inside.astype(np.float32)
    # metal cap and thread
    capH = ball * 0.16
    cap = (np.abs(X - cx) < ball * 0.17) & (Y > h - ball - capH * 0.6) & (Y < h - ball + capH * 0.5)
    rgb[cap] = (0.80, 0.72, 0.45); a[cap] = 1
    thread = (np.abs(X - cx) < max(0.45, w * 0.03)) & (Y < h - ball - capH * 0.5)
    rgb[thread] = (0.55, 0.50, 0.40); a[thread] = np.maximum(a[thread], 0.8)
    # at night the glass picks up the string lights: the glint and a faint sheen
    glow = np.zeros_like(rgb)
    glow[glint] = 0.9
    glow[inside & ~glint] = c * 0.18
    return Sprite(down(rgb), down(a), down(glow))


def hang_spots(trees, dist, rng, n, H, scale):
    """Branches to hang ornaments from, with foliage behind the whole bauble
    so none float in the air over roofs or sky."""
    out = []
    for x, y, h in spots(trees, dist, rng, n * 3, 2.2, H, scale, min_px=6):
        yb = int(y + h)
        if yb < trees.shape[0] and trees[yb, x] and trees[int(y + h * 0.6), x]:
            out.append((x, y, h))
            if len(out) >= n:
                break
    return out


def wreath(h, rng):
    """A full evergreen wreath with a red bow and a few berries and cones."""
    w = h
    X, Y = grid(w, h)
    u = (X - w / 2) / (w / 2); v = (Y - h / 2) / (h / 2)
    r = np.sqrt(u * u + v * v)
    ang = np.arctan2(v, u)
    # ragged edges: needles poke out
    rag = 0.05 * np.sin(ang * 37 + 1.3) * np.sin(ang * 23)
    ring = (r > 0.42 - rag) & (r < 0.92 + rag)
    # a rounded ring: lit from the upper left, darker inside and out
    tube = np.clip(1 - ((r - 0.67) / 0.27) ** 2, 0, 1)
    nx, ny = (r - 0.67) / 0.27 * u / np.maximum(r, 1e-3), (r - 0.67) / 0.27 * v / np.maximum(r, 1e-3)
    n = np.dstack([nx, ny, np.sqrt(tube) + 0.05])
    n /= np.linalg.norm(n, axis=-1, keepdims=True)
    tex = 0.55 + 0.45 * np.abs(np.sin(ang * 61 + r * 40) * np.sin(ang * 29 - r * 23))
    base = np.array([0.10, 0.33, 0.14])[None, None, :] * tex[..., None]
    rgb = shade(n, base, amb=0.40)
    a = ring.astype(np.float32)
    glow = np.zeros_like(rgb)
    # berries and pine cones tucked in
    for _ in range(int(rng.integers(7, 12))):
        t = rng.uniform(0, 2 * np.pi); rr = rng.uniform(0.55, 0.8)
        if np.sin(t) > 0.55:
            continue                                     # leave room for the bow
        bx, by = np.cos(t) * rr, np.sin(t) * rr
        if rng.random() < 0.65:
            m = (u - bx) ** 2 + (v - by) ** 2 < 0.004
            rgb[m] = (0.75, 0.04, 0.06); a[m] = 1
        else:
            m = ((u - bx) / 0.07) ** 2 + ((v - by) / 0.10) ** 2 < 1
            rgb[m] = np.array([0.36, 0.22, 0.10]) * (0.7 + 0.3 * np.sin((v[m] - by) * 90)[:, None] ** 2)
            a[m] = 1
    # bow at the bottom: two loops, a knot and two tails
    bu, bv = u, v - 0.78
    loops = ((np.abs(bu) - 0.22) ** 2 / 0.035 + bv ** 2 / 0.012 < 1)
    knot = (np.abs(bu) < 0.07) & (np.abs(bv) < 0.08)
    tails = (bv > 0.02) & (bv < 0.32) & (np.abs(np.abs(bu) - 0.06 - bv * 0.45) < 0.05)
    bow = loops | knot | tails
    bn = sphere_normal(np.clip((np.abs(bu) - 0.22) / 0.2, -1, 1), np.clip(bv / 0.12, -1, 1))
    rgb[bow] = shade(bn, np.array([0.80, 0.06, 0.09])[None, None, :], amb=0.45, spec=0.35, shin=20)[bow]
    rgb[knot] *= 0.8
    a[bow] = 1
    return Sprite(down(rgb), down(a), down(glow))


def ghost(h, rng):
    w = int(h * 0.62)
    X, Y = grid(w, h)
    u = (X - w / 2) / (w / 2); t = Y / h
    width = np.where(t < 0.3, np.sqrt(np.clip(1 - ((0.3 - t) / 0.3) ** 2, 0, 1)) * 0.55, 0.55 + (t - 0.3) * 0.7)
    hem = 0.92 + 0.05 * np.sin(u * 14)
    inside = (np.abs(u) < width) & (t < hem)
    rgb = np.ones(X.shape + (3,), np.float32) * 0.92
    rgb *= (0.75 + 0.25 * np.cos(u * 3.0 + np.sin(t * 9) * 0.5))[..., None]   # cloth folds
    eyes = ((u + 0.2) ** 2 + ((t - 0.22) * 1.6) ** 2 < 0.012) | ((u - 0.2) ** 2 + ((t - 0.22) * 1.6) ** 2 < 0.012)
    rgb[eyes] = 0.05
    a = inside.astype(np.float32) * 0.92
    string = (np.abs(u) < 0.02) & (t < 0.03)
    a[string] = 1; rgb[string] = 0.3
    return Sprite(down(rgb), down(a))


def barrel(h, rng):
    w = int(h * 0.72)
    X, Y = grid(w, h)
    u = (X - w / 2) / (w / 2); v = (Y - h / 2) / (h / 2)
    bulge = 1 - 0.12 * v * v
    inside = (np.abs(u) < bulge) & (np.abs(v) < 1)
    n = np.dstack([u / bulge, np.zeros_like(u), np.sqrt(np.clip(1 - (u / bulge) ** 2, 0, 1))])
    staves = 0.85 + 0.15 * np.cos(u * 22)
    base = np.array([0.42, 0.25, 0.12])[None, None, :] * staves[..., None]
    rgb = shade(n, base, amb=0.35, spec=0.1)
    hoops = (np.abs(np.abs(v) - 0.7) < 0.05)
    rgb[hoops] = shade(n, np.array([0.25, 0.25, 0.27])[None, None, :], amb=0.35, spec=0.4)[hoops]
    return Sprite(down(rgb), down(inside.astype(np.float32)))


# ── bunting: drawn straight onto the layer between two roofline points ───────
def draw_bunting(layer, alpha, p0, p1, colours, size, rng, kind="pennant"):
    (x0, y0), (x1, y1) = p0, p1
    L = np.hypot(x1 - x0, y1 - y0)
    sag = L * rng.uniform(0.08, 0.14)
    n = max(3, int(L / (size * 1.25)))
    H, Wd = alpha.shape
    pts = []
    for i in range(n + 1):
        t = i / n
        pts.append((x0 + (x1 - x0) * t, y0 + (y1 - y0) * t + 4 * sag * t * (1 - t)))
    # the cord
    for i in range(len(pts) - 1):
        for s in np.linspace(0, 1, 12):
            x = int(pts[i][0] + (pts[i + 1][0] - pts[i][0]) * s)
            y = int(pts[i][1] + (pts[i + 1][1] - pts[i][1]) * s)
            if 0 <= x < Wd and 0 <= y < H:
                layer[y, x] = (0.25, 0.24, 0.22); alpha[y, x] = 1
    yy, xx = np.mgrid[0:H, 0:Wd]
    for i in range(len(pts) - 1):
        cx = (pts[i][0] + pts[i + 1][0]) / 2
        cy = (pts[i][1] + pts[i + 1][1]) / 2
        half = size * 0.45
        x_lo, x_hi = int(cx - half - 2), int(cx + half + 2)
        y_lo, y_hi = int(cy - 2), int(cy + size * 1.1 + 2)
        if x_hi < 0 or x_lo >= Wd or y_hi < 0 or y_lo >= H:
            continue
        sl = (slice(max(0, y_lo), min(H, y_hi)), slice(max(0, x_lo), min(Wd, x_hi)))
        u = (xx[sl] - cx) / half
        v = (yy[sl] - cy) / size
        if kind == "heart":
            hx, hy = u * 1.2, -(v * 2.2 - 1.0)
            m = (hx * hx + hy * hy - 1) ** 3 - hx * hx * hy ** 3 < 0
        elif kind == "shamrock":
            m = np.zeros(u.shape, bool)
            for ang in (np.pi / 2, np.pi / 2 + 2.1, np.pi / 2 - 2.1):
                ox, oy = np.cos(ang) * 0.38, 0.45 - np.sin(ang) * 0.3
                m |= (u - ox) ** 2 + ((v - oy) * 1.8) ** 2 < 0.16
        else:
            m = (v > 0) & (v < 1) & (np.abs(u) < 1 - v)
        c = np.array(colours[i % len(colours)]) * (0.8 + 0.2 * np.cos(u * 2.0))[..., None]
        sub = layer[sl]; suba = alpha[sl]
        sub[m] = c[m]; suba[m] = 1


# ── placement ────────────────────────────────────────────────────────────────
def load_maps(folder, W, H):
    def L(name, ch):
        im = Image.open(os.path.join(folder, name)).convert("RGB").split()[ch]
        return np.asarray(im.resize((W, H), Image.BILINEAR), dtype=np.float32) / 255
    sky = np.asarray(Image.open(os.path.join(folder, "sky.png")).convert("L").resize((W, H), Image.BILINEAR), dtype=np.float32) / 255
    return dict(dist=L("maps.png", 0), ground=L("maps.png", 2), up=L("maps2.png", 0),
                water=L("maps3.png", 0), plants=L("maps3.png", 1), sky=sky)


def size_at(dist, H, scale):
    """Prop height in pixels for something standing at relative distance dist."""
    return H * scale * (1 - dist) ** 1.7


def spots(mask, dist, rng, n, spacing, H, scale, min_px=7, sky=None):
    ys, xs = np.nonzero(mask)
    out = []
    if not len(xs):
        return out
    for i in rng.permutation(len(xs))[:n * 60]:
        x, y = int(xs[i]), int(ys[i])
        h = size_at(dist[y, x], H, scale)
        if h < min_px:
            continue
        # not on roof peaks or ledges: something solid should be behind/above a prop
        if sky is not None and sky[max(0, int(y - h * 1.5)):y, max(0, x - 2):x + 3].max() > 0.5:
            continue
        if any((x - ox) ** 2 + (y - oy) ** 2 < (spacing * max(h, oh)) ** 2 for ox, oy, oh in out):
            continue
        out.append((x, y, h))
        if len(out) >= n:
            break
    return out


def stamp(layer, alpha, glow, sp, x, y, d, maps, shadow=True):
    """Paste a sprite with its bottom centre at (x, y), standing at distance d.
    Hidden wherever the photo has something nearer in front."""
    H, W = alpha.shape
    h, w = sp.a.shape
    x0, y0 = int(x - w / 2), int(y - h)
    xs, ys = slice(max(0, x0), min(W, x0 + w)), slice(max(0, y0), min(H, y0 + h))
    if xs.start >= xs.stop or ys.start >= ys.stop:
        return
    sx = slice(xs.start - x0, xs.stop - x0); sy = slice(ys.start - y0, ys.stop - y0)
    a = sp.a[sy, sx].copy()
    front = maps["dist"][ys, xs] < d - 0.06                      # something nearer
    a[front & (maps["sky"][ys, xs] < 0.5)] = 0
    if shadow:                                                    # soft contact shadow
        sw, sh = int(w * 1.2), max(2, int(h * 0.18))
        yy, xx = np.mgrid[0:sh, 0:sw]
        e = np.clip(1 - (((xx - sw / 2) / (sw / 2)) ** 2 + ((yy - sh / 2) / (sh / 2)) ** 2), 0, 1) * 0.45
        X0, Y0 = int(x - sw / 2 + w * 0.08), int(y - sh / 2)
        for j in range(sh):
            for i in range(0, sw):
                X, Y = X0 + i, Y0 + j
                if 0 <= X < W and 0 <= Y < H and alpha[Y, X] < e[j, i]:
                    layer[Y, X] = 0; alpha[Y, X] = e[j, i]
    m = a[..., None]
    layer[ys, xs] = layer[ys, xs] * (1 - m) + sp.rgb[sy, sx] * m
    alpha[ys, xs] = alpha[ys, xs] * (1 - a) + a
    glow[ys, xs] = np.maximum(glow[ys, xs], sp.glow[sy, sx] * m)


def rooflines(folder, W, H):
    """Roofline points from the holiday-lights layer (bulbs along rooflines)."""
    p = os.path.join(folder, "decor.png")
    if not os.path.exists(p):
        return []
    r = np.asarray(Image.open(p).convert("RGB").split()[0].resize((W, H), Image.BILINEAR)) > 128
    ys, xs = np.nonzero(r)
    return list(zip(xs, ys))


# ── where things go ──────────────────────────────────────────────────────────
# Real decorating follows the house: a wreath on the door and on the front
# windows, little trees or pumpkins either side of the door and on the steps,
# garland along the porch railing, baubles on the low branches of a tree you
# can reach. Nothing on roofs, nothing in the road, and no pumpkins in the
# middle of a forest. Doors/windows/steps/railings come from detect.py
# (OWLv2), ground/road/trees from labels.py (SegFormer).
GROUND = ("grass", "earth", "field", "land", "flower", "floor", "path", "sidewalk", "stairs", "step",
          "stairway", "sand", "rug")
LAWN = ("grass", "earth", "field", "land", "flower")
FACADE = ("wall", "building", "house", "hovel", "skyscraper", "tower", "door", "screen door", "windowpane",
          "fence", "column", "railing", "bannister", "awning")
NOGO = ("road", "dirt track", "runway", "car", "bus", "truck", "van", "water", "sea", "river", "lake",
        "swimming pool", "person", "bicycle", "minibike", "boat", "sky")
METRE_K = 0.19            # px per metre per photo height at distance 0, before calibration


class Scene:
    def __init__(self, folder, W, H, maps, built):
        from labels import labels_for, is_
        from detect import detections_for
        self.W, self.H, self.maps, self.built = W, H, maps, built
        lab = Image.fromarray(labels_for(folder)).resize((W, H), Image.NEAREST)
        self.L = np.asarray(lab)
        self.ground = is_(self.L, *GROUND) & (maps["sky"] < 0.4)
        self.lawn = is_(self.L, *LAWN) & (maps["sky"] < 0.4)
        self.facade = is_(self.L, *FACADE)
        self.nogo = is_(self.L, *NOGO) | (maps["water"] > 0.5)
        self.trees = is_(self.L, "tree", "palm") & (maps["sky"] < 0.5)
        pw = Image.open(os.path.join(folder, "photo.jpg")).width
        s = W / pw
        self.dets = []
        if built:
            for d in detections_for(folder):
                x0, y0, x1, y1 = [v * s for v in d["box"]]
                self.dets.append(dict(d, box=(x0, y0, x1, y1)))
        self.k = self.calibrate()
        self.taken = []                      # boxes already used, so props don't pile up

    def of(self, what, min_score=0.22):
        return [d for d in self.dets if d["what"] == what and d["score"] >= min_score]

    def dist_in(self, box):
        x0, y0, x1, y1 = [int(v) for v in box]
        return float(np.median(self.maps["dist"][max(0, y0):max(y0 + 1, y1), max(0, x0):max(x0 + 1, x1)]))

    def calibrate(self):
        """Pixels per metre from the doors (about 2.1 m tall) in the photo."""
        est = []
        for d in self.of("door", 0.25):
            x0, y0, x1, y1 = d["box"]
            if y1 - y0 > 1.3 * (x1 - x0):
                est.append((y1 - y0) / (2.1 * self.H * (1 - self.dist_in(d["box"])) ** 1.7))
        return float(np.clip(np.median(est), METRE_K * 0.5, METRE_K * 2)) if est else METRE_K

    def px(self, d, metres):
        return self.H * self.k * metres * (1 - d) ** 1.7

    def at(self, mask, x, y):
        x, y = int(np.clip(x, 0, self.W - 1)), int(np.clip(y, 0, self.H - 1))
        return bool(mask[y, x])

    def free(self, box, pad=0.0):
        x0, y0, x1, y1 = box
        for a0, b0, a1, b1 in self.taken:
            if x0 < a1 + pad and a0 - pad < x1 and y0 < b1 and b0 < y1:
                return False
        return True

    def visible(self, sp, x, y, d):
        """How much of a sprite standing at (x, y) the photo would leave visible."""
        h, w = sp.a.shape
        x0, y0 = int(x - w / 2), int(y - h)
        xs, ys = slice(max(0, x0), min(self.W, x0 + w)), slice(max(0, y0), min(self.H, y0 + h))
        if xs.start >= xs.stop or ys.start >= ys.stop:
            return 0.0
        a = sp.a[ys.start - y0:ys.stop - y0, xs.start - x0:xs.stop - x0]
        front = (self.maps["dist"][ys, xs] < d - 0.06) & (self.maps["sky"][ys, xs] < 0.5)
        return float((a * ~front).sum() / max(1e-6, sp.a.sum()))

    def standing_ok(self, x, y):
        """A spot something can stand on: real ground (or a porch / step), not road."""
        if not (0 <= x < self.W and 0 <= y < self.H):
            return False
        y2 = min(self.H - 1, int(y) + 2)
        if self.at(self.nogo, x, y2):
            return False
        return self.at(self.ground, x, y2) or self.at(self.facade, x, y2)

    def foot(self):
        """Ground right at the bottom of a house front, fence or wall."""
        F, G, dist = self.facade, self.ground & ~self.nogo, self.maps["dist"]
        m = np.zeros_like(G)
        for k in range(1, 7):
            above = np.zeros_like(F); above[k:] = F[:-k]
            same = np.zeros_like(G); same[k:] = np.abs(dist[k:] - dist[:-k]) < 0.05
            m |= G & above & same
        return m & (dist < 0.75)


def place(sc, layer, alpha, glow, sp, x, y, d, shadow=True, need=0.6, pad=0.15, group=False):
    h, w = sp.a.shape
    box = (x - w / 2, y - h, x + w / 2, y)
    if h < 5 or (not group and not sc.free(box, pad * w)) or sc.visible(sp, x, y, d) < need:
        return False
    stamp(layer, alpha, glow, sp, int(x), int(y), d, sc.maps, shadow=shadow)
    sc.taken.append(box)
    return True


def standing_doors(sc):
    """Doors whose threshold is visible and on something you can stand on."""
    out = []
    for dr in sc.of("door"):
        x0, y0, x1, y1 = dr["box"]
        dw, dh = x1 - x0, y1 - y0
        if dh < 25 or dh < 1.2 * dw or y1 > sc.H - 3:
            continue
        xs = np.linspace(x0, x1, 7)
        if sum(sc.standing_ok(x, y1) for x in xs) >= 3:
            out.append(dr)
    return out


def flank(sc, dr, make_sprite, metres, layer, alpha, glow, rng, sides=(-1, 1)):
    """Props either side of a door, sized against the door itself."""
    x0, y0, x1, y1 = dr["box"]
    dw, dh = x1 - x0, y1 - y0
    d = sc.dist_in(dr["box"])
    h = dh * metres / 2.1
    n = 0
    for side in sides:
        sp = make_sprite(int(h), rng)
        x = (x0 - sp.a.shape[1] * 0.55 - dw * 0.08) if side < 0 else (x1 + sp.a.shape[1] * 0.55 + dw * 0.08)
        if sc.standing_ok(x, y1 - 1):
            n += place(sc, layer, alpha, glow, sp, x, y1, d, pad=0)
    return n


def along_foot(sc, make_sprite, metres, n, spacing_m, layer, alpha, glow, rng, cluster=1):
    """Props along the bottom of the house fronts (in small groups if cluster > 1)."""
    m = sc.foot()
    ys, xs = np.nonzero(m)
    if not len(xs) or n <= 0:
        return 0
    made, spots = 0, []
    for i in rng.permutation(len(xs))[:n * 200]:
        x, y = int(xs[i]), int(ys[i])
        d = sc.maps["dist"][y, x]
        h = sc.px(d, metres)
        if h < 7 or any(abs(x - ox) < spacing_m * sc.px(d, 1) and abs(y - oy) < h for ox, oy in spots):
            continue
        group = 0
        for j in range(cluster):
            hh = h * (rng.uniform(0.75, 1.1) if j else 1)
            sp = make_sprite(int(hh), rng)
            gx = x + (j and rng.uniform(0.5, 0.9) * sp.a.shape[1] * rng.choice([-1, 1]))
            gy = y + (j and rng.uniform(0, 0.15) * hh)
            if sc.standing_ok(gx, gy - 1):
                group += place(sc, layer, alpha, glow, sp, gx, gy, d + (0.004 if gy < y else -0.004), group=j > 0)
        if group:
            spots.append((x, y))
            made += 1
            if made >= n:
                break
    return made


def on_steps(sc, make_sprite, metres, layer, alpha, glow, rng, per_side=3):
    """Up each side of detected outdoor steps, the classic pumpkin stair."""
    made = 0
    for st in sc.of("steps", 0.25):
        x0, y0, x1, y1 = st["box"]
        sw, shh = x1 - x0, y1 - y0
        if sw < 20 or not sc.standing_ok((x0 + x1) / 2, y1 - 2):
            continue
        d = sc.dist_in(st["box"])
        h = sc.px(d, metres)
        for side in (0.14, 0.86):
            for i in range(per_side):
                t = (i + 0.6) / per_side
                x = x0 + sw * side
                y = y1 - shh * t * 0.85
                sp = make_sprite(int(h * (1 - 0.15 * t)), rng)
                if sc.at(sc.nogo, x, y):
                    continue
                made += place(sc, layer, alpha, glow, sp, x, y, d - 0.01 * t, pad=0)
    return made


def front_windows(sc, max_n=8):
    """Windows on the nearest house front, big enough to see a wreath on."""
    doors = sc.of("door")
    wins = []
    for wn in sc.of("window", 0.25):
        x0, y0, x1, y1 = wn["box"]
        ww, wh = x1 - x0, y1 - y0
        if ww < 18 or wh < 22 or not (0.35 < ww / wh < 1.6):
            continue
        if any(min(x1, b[2]) - max(x0, b[0]) > 0.5 * ww and min(y1, b[3]) - max(y0, b[1]) > 0.5 * wh
               for b in (dr["box"] for dr in doors)):
            continue                                 # glass panes of a door
        wins.append((sc.dist_in(wn["box"]), wn))
    if not wins:
        return []
    near = min(d for d, _ in wins)
    wins = sorted([w for w in wins if w[0] < near + 0.08], key=lambda w: -(w[1]["box"][2] - w[1]["box"][0]))
    return [w for _, w in wins[:max_n]]


def hang_on_box(sc, box, sp, layer, alpha, glow, frac=0.42):
    x0, y0, x1, y1 = box
    d = sc.dist_in(box) - 0.02
    cx, cy = (x0 + x1) / 2, y0 + (y1 - y0) * frac + sp.a.shape[0] / 2  # frac = wreath centre
    return place(sc, layer, alpha, glow, sp, cx, cy, d, shadow=False, need=0.8, pad=0)


def grounded_trees(sc, max_dist):
    """Real trees standing on visible ground nearby: (mask, base_y, dist).
    Leaves out canopies hanging into the picture from above (nobody can reach
    those) and trees whose foot isn't in view on ground."""
    from scipy import ndimage
    m = sc.trees & (sc.maps["dist"] < max_dist)
    lab, n = ndimage.label(m)
    out = []
    for i in range(1, n + 1):
        comp = lab == i
        if comp.sum() < 400:
            continue
        ys, xs = np.nonzero(comp)
        base = int(np.percentile(ys, 99))
        below = [(x, min(sc.H - 1, base + 4)) for x in xs[ys >= base - 2][::7]]
        on_ground = base >= sc.H - 6 or np.mean([sc.at(sc.ground | sc.facade, x, y) and not sc.at(sc.nogo, x, y)
                                                   for x, y in below]) > 0.35
        if on_ground:
            out.append((comp, base, float(np.median(sc.maps["dist"][comp]))))
    out.sort(key=lambda t: -t[0].sum())
    return out


def decorate_trees(sc, layer, alpha, glow, rng, n_trees, theme_prob=0.5):
    """Baubles on the branches a person could reach, spread over the tree."""
    made = 0
    for comp, base, d in grounded_trees(sc, 0.5 if sc.built else 0.35)[:n_trees]:
        reach = sc.px(d, 2.4)
        lo = sc.px(d, 0.5)
        band = comp.copy()
        band[:max(0, int(base - reach))] = False
        band[int(max(0, base - lo)):] = False
        size = max(6, sc.px(d, 0.22))
        if band.sum() < size * size * 4:
            continue
        theme = ORNAMENT_COLOURS[rng.integers(0, len(ORNAMENT_COLOURS))] if rng.random() < theme_prob else None
        n = int(np.clip(band.sum() / (size * size * 9), 4, 18))
        spots_ = hang_spots(band, sc.maps["dist"] * 0 + d, rng, n, sc.H, size / sc.H / (1 - d) ** 1.7)
        for x, y, h in spots_:
            sp = ornament(int(h), rng, theme if theme is not None and rng.random() < 0.8 else None)
            made += place(sc, layer, alpha, glow, sp, x, y + int(h), d - 0.03, shadow=False, need=0.85, pad=0)
    return made


def ghosts_in_trees(sc, layer, alpha, glow, rng, n):
    """Sheet ghosts hanging under the low branches of a nearby tree."""
    made = 0
    for comp, base, d in grounded_trees(sc, 0.5):
        edge = comp.copy()
        edge[:-1] &= ~sc.trees[1:]                         # underside of the leaves
        edge[:max(0, int(base - sc.px(d, 3.6)))] = False
        edge[int(max(0, base - sc.px(d, 1.6))):] = False
        ys, xs = np.nonzero(edge)
        h = sc.px(d, 0.9)
        if h < 12:
            continue
        for i in rng.permutation(len(xs))[:400]:
            x, y = int(xs[i]), int(ys[i])
            if sc.at(sc.trees, x, y + h * 0.5):
                continue                                   # hanging into air, not into leaves
            made += place(sc, layer, alpha, glow, ghost(int(h), rng), x, y + h, d - 0.02,
                          shadow=False, need=0.85, pad=1.0)
            if made >= n:
                return made
    return made


def railings(sc, min_ratio=2.2):
    """Confident railing detections that really sit on a structure (the
    detector also calls hedges and long grass "railings")."""
    out = []
    for r in sc.of("railing", 0.3):
        x0, y0, x1, y1 = r["box"]
        if not (x1 - x0 > min_ratio * (y1 - y0) and x1 - x0 > 40 and sc.dist_in(r["box"]) < 0.7):
            continue
        sl = (slice(int(y0), max(int(y0) + 1, int(y1))), slice(int(x0), max(int(x0) + 1, int(x1))))
        if sc.facade[sl].mean() > 0.4 and (sc.trees[sl] | sc.lawn[sl]).mean() < 0.3:
            out.append(r)
    return out


def draw_garland(layer, alpha, glow, p0, p1, thick, rng, bulbs=True):
    """Evergreen garland swagged between posts, red bows where it's tied."""
    (x0, y0), (x1, y1) = p0, p1
    H, Wd = alpha.shape
    L = max(1.0, np.hypot(x1 - x0, y1 - y0))
    nsw = max(1, int(round(L / (thick * 9))))
    pal = [(1.0, 0.15, 0.1), (1.0, 0.75, 0.25), (0.2, 0.9, 0.3), (0.35, 0.5, 1.0)]
    for k in range(nsw):
        a, b = k / nsw, (k + 1) / nsw
        ax, ay = x0 + (x1 - x0) * a, y0 + (y1 - y0) * a
        bx, by = x0 + (x1 - x0) * b, y0 + (y1 - y0) * b
        sag = (bx - ax) * 0.18 + thick
        for s in np.linspace(0, 1, int(abs(bx - ax) * 2) + 8):
            cx, cy = ax + (bx - ax) * s, ay + (by - ay) * s + 4 * sag * s * (1 - s) * 0.6
            r = thick * (0.5 + rng.uniform(0, 0.25))
            for _ in range(3):                       # a fluffy rope of needles
                px_, py_ = cx + rng.normal(0, r * 0.4), cy + rng.normal(0, r * 0.35)
                xi, yi = int(px_), int(py_)
                rr = max(1, int(r * 0.55))
                ys_, xs_ = slice(max(0, yi - rr), min(H, yi + rr + 1)), slice(max(0, xi - rr), min(Wd, xi + rr + 1))
                if ys_.start >= ys_.stop or xs_.start >= xs_.stop:
                    continue
                g = rng.uniform(0.6, 1.0)
                layer[ys_, xs_] = np.array([0.07, 0.24, 0.10]) * g
                alpha[ys_, xs_] = 1
            if bulbs and rng.random() < 0.06:
                xi, yi = int(cx + rng.normal(0, r * 0.3)), int(cy + rng.normal(0, r * 0.3))
                if 0 <= xi < Wd and 0 <= yi < H:
                    c = np.array(pal[rng.integers(0, len(pal))])
                    rb = max(1, int(thick * 0.18))
                    layer[max(0, yi - rb):yi + rb + 1, max(0, xi - rb):xi + rb + 1] = c * 0.8 + 0.2
                    glow[max(0, yi - rb):yi + rb + 1, max(0, xi - rb):xi + rb + 1] = c * 2
        # bow at the tie point
        for bxp, byp in ((ax, ay),) + (((bx, by),) if k == nsw - 1 else ()):
            yy, xx = np.mgrid[-int(thick * 1.6):int(thick * 1.6) + 1, -int(thick * 1.6):int(thick * 1.6) + 1]
            u, v = xx / (thick * 1.3), yy / (thick * 1.3)
            m = ((np.abs(u) - 0.55) ** 2 + (v * 1.5) ** 2 < 0.2) | ((np.abs(u) < 0.18) & (np.abs(v) < 0.2)) \
                | ((v > 0.1) & (v < 1.1) & (np.abs(np.abs(u) - 0.15 - v * 0.25) < 0.12))
            X, Y = (xx + int(bxp)), (yy + int(byp))
            ok = m & (X >= 0) & (X < Wd) & (Y >= 0) & (Y < H)
            shade_ = 0.75 + 0.25 * np.cos(u * 2)
            layer[Y[ok], X[ok]] = np.array([0.78, 0.05, 0.08])[None, :] * shade_[ok][:, None]
            alpha[Y[ok], X[ok]] = 1


def railing_line(r):
    x0, y0, x1, y1 = r["box"]
    yt = y0 + (y1 - y0) * 0.06
    return (x0 + 2, yt), (x1 - 2, yt), (y1 - y0)


def make(folder, holiday, scene, seed):
    photo = Image.open(os.path.join(folder, "photo.jpg"))
    W = min(W_MAX, photo.width)
    H = round(photo.height * W / photo.width)
    maps = load_maps(folder, W, H)
    rng = np.random.default_rng(seed)
    layer = np.zeros((H, W, 3), np.float32)
    alpha = np.zeros((H, W), np.float32)
    glow = np.zeros((H, W, 3), np.float32)
    built = scene != "wild"
    sc = Scene(folder, W, H, maps, built)
    if not built:
        holiday = None          # wild places stay wild: no pumpkins in the forest
    doors = standing_doors(sc)
    args = (layer, alpha, glow)

    if holiday == "christmas":
        pal = [(1.0, 0.15, 0.1), (1.0, 0.75, 0.25), (0.2, 0.9, 0.3), (0.35, 0.5, 1.0)]
        tree = lambda h, r: xmas_tree(h, r, pal)
        if built:
            for dr in sc.of("door"):
                x0, y0, x1, y1 = dr["box"]
                if y1 - y0 > 1.2 * (x1 - x0):
                    hang_on_box(sc, dr["box"], wreath(int(min(0.5 * (x1 - x0), 0.25 * (y1 - y0))), rng), *args, frac=0.18)
            for wn in front_windows(sc):
                x0, y0, x1, y1 = wn["box"]
                hang_on_box(sc, wn["box"], wreath(int(min(0.5 * (x1 - x0), 0.36 * (y1 - y0))), rng), *args, frac=0.5)
            for dr in doors:
                flank(sc, dr, tree, 1.5, *args, rng)
            along_foot(sc, tree, 1.4, 2 - min(2, len(doors)), 4.0, *args, rng)
            for r in railings(sc):
                p0, p1, rh = railing_line(r)
                draw_garland(layer, alpha, glow, p0, p1, max(2.0, rh * 0.09), rng)
        decorate_trees(sc, layer, alpha, glow, rng, 2 if built else 1)
    elif built and holiday == "halloween":
        for dr in doors:
            flank(sc, dr, lambda h, r: pumpkin(h, r, carved=True), 0.42, *args, rng)
        on_steps(sc, lambda h, r: pumpkin(h, r, carved=rng.random() < 0.5), 0.38, *args, rng)
        along_foot(sc, lambda h, r: pumpkin(h, r, carved=rng.random() < 0.4), 0.36, 4, 3.0, *args, rng, cluster=3)
        ghosts_in_trees(sc, *args, rng, 3)
    elif built and holiday == "thanksgiving":
        for dr in doors:
            flank(sc, dr, pumpkin, 0.42, *args, rng)
        on_steps(sc, pumpkin, 0.36, *args, rng, per_side=2)
        along_foot(sc, hay_bale, 0.5, 2, 5.0, *args, rng)
        along_foot(sc, pumpkin, 0.34, 4, 2.5, *args, rng, cluster=3)
    elif built and holiday == "july4":
        for dr in doors:
            flank(sc, dr, flag, 1.6, *args, rng, sides=(rng.choice([-1, 1]),))
        along_foot(sc, flag, 1.3, 3, 4.0, *args, rng)
    elif built and holiday == "oktoberfest":
        for dr in doors:
            flank(sc, dr, barrel, 0.9, *args, rng, sides=(rng.choice([-1, 1]),))
        along_foot(sc, barrel, 0.9, 2, 4.0, *args, rng)
    elif holiday == "easter":
        # an egg hunt: eggs hidden on the lawn, nearer ones more likely
        eggs_mask = sc.lawn & ~sc.nogo & (maps["dist"] < (0.6 if built else 0.4))
        ys, xs = np.nonzero(eggs_mask)
        made = 0
        for i in rng.permutation(len(xs))[:6000]:
            x, y = int(xs[i]), int(ys[i])
            d = maps["dist"][y, x]
            h = sc.px(d, 0.22)
            if h < 6:
                continue
            made += place(sc, layer, alpha, glow, egg(int(h), rng), x, y, d, pad=1.5)
            if made >= (22 if built else 10):
                break

    bunting = {"july4": ([(0.72, 0.08, 0.12), (0.93, 0.93, 0.9), (0.12, 0.18, 0.5)], "pennant"),
               "oktoberfest": ([(0.15, 0.40, 0.80), (0.93, 0.93, 0.92)], "pennant"),
               "valentine": ([(0.80, 0.08, 0.18), (0.98, 0.55, 0.70), (0.95, 0.90, 0.92)], "heart"),
               "stpatrick": ([(0.10, 0.55, 0.20), (0.93, 0.93, 0.9), (0.95, 0.55, 0.12)], "shamrock")}
    if built and holiday in bunting:
        cols, kind = bunting[holiday]
        # porch and balcony railings first: that's where bunting really goes
        for r in railings(sc):
            p0, p1, rh = railing_line(r)
            d = sc.dist_in(r["box"])
            draw_bunting(layer, alpha, p0, p1, cols, max(5, min(rh * 0.45, sc.px(d, 0.3))), rng, kind)
        # decor.png also has the bulbs in shrubs: keep only real roof edges
        # (house just below, not foliage or lawn)
        pts = [(x, y) for x, y in rooflines(folder, W, H)
               if sc.at(sc.facade, x, y + 4) and not sc.at(sc.trees | sc.lawn | sc.nogo, x, y + 4)
               and not sc.at(sc.trees, x, y) and maps["sky"][max(0, y - 6), x] > 0.5]
        if len(pts) > 10:
            made = 0
            for i in rng.permutation(len(pts))[:400]:
                x0, y0 = pts[i]
                d0 = maps["dist"][min(H - 1, y0 + 3), x0]
                if d0 > 0.6:
                    continue                                   # only the nearer houses
                span = sc.px(d0, 6.0) * rng.uniform(0.7, 1.2)
                cands = [(x, y) for x, y in pts[::7] if span * 0.5 < abs(x - x0) < span and abs(y - y0) < span * 0.15]
                if not cands:
                    continue
                x1, y1 = cands[rng.integers(0, len(cands))]
                line = [(int(x0 + (x1 - x0) * t), int(y0 + 2 + (y1 - y0) * t)) for t in np.linspace(0, 1, 40)]
                if np.mean([sc.at(sc.trees, x, y) for x, y in line]) > 0.05:
                    continue                                   # would run through a tree
                draw_bunting(layer, alpha, (x0, y0 + 2), (x1, y1 + 2), cols, max(5, sc.px(d0, 0.35)), rng, kind)
                made += 1
                if made >= 2:
                    break

    out_a = (np.clip(alpha, 0, 1) * 255 + 0.5).astype(np.uint8)
    out_rgb = (np.clip(layer, 0, 1) * 255 + 0.5).astype(np.uint8)
    Image.fromarray(np.dstack([out_rgb, out_a]), "RGBA").save(os.path.join(folder, f"props_{holiday}.png"), optimize=True)
    g = Image.fromarray((np.clip(glow / 2, 0, 1) * 255 + 0.5).astype(np.uint8), "RGB")
    g = g.resize((W // 2, H // 2), Image.BILINEAR)
    halo = g.filter(ImageFilter.GaussianBlur(6))
    g = Image.fromarray(np.maximum(np.asarray(g), (np.asarray(halo) * 1.6).clip(0, 255).astype(np.uint8)))
    g.save(os.path.join(folder, f"glow_{holiday}.png"), optimize=True)
    return int((alpha > 0.5).sum())


if __name__ == "__main__":
    args = sys.argv[1:]
    only = None
    if args and args[0].startswith("--only="):
        only = args[0].split("=", 1)[1].split(",")
        args = args[1:]
    for d in args:
        d = d.rstrip("/")
        parts = os.path.basename(d).split("__")
        if len(parts) < 2 or not os.path.exists(os.path.join(d, "sky.png")):
            continue
        scene = parts[1] if len(parts) >= 3 else "wild"
        seed = sum(map(ord, os.path.basename(d)))
        done = {hol: make(d, hol, scene, seed + i) for i, hol in enumerate(HOLIDAYS) if not only or hol in only}
        print(os.path.basename(d), done, flush=True)

