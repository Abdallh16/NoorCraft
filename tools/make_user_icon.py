"""NoorCraft launcher icon, from the artwork Abdullah sent (1024x1024 JPEG).

The artwork is a rounded-square tile on a white surround. This script:

  1. crops to the tile itself (734px) and makes the corners outside the tile transparent,
  2. writes the legacy PNGs, mdpi..xxxhdpi, square and round, for API 24-25,
  3. writes the adaptive-icon background layer, the artwork at 108dp per density,
  4. derives a single-colour N for the monochrome layer from the artwork's own letterform,
  5. renders the review sheet: 512/96/48/24 on light and dark, under circle and squircle.

    python3 tools/make_user_icon.py
"""
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

SRC = '/downloads/image-31dd4820.jpg'
RES = os.path.expanduser('~/noorcut/app/src/main/res')
TILE = (147, 147, 730, 730)   # tile bounding box inside the 1024 source, 2px inside the white fringe
RADIUS = 142                  # tile corner radius in source pixels
NAVY = (0x1B, 0x1B, 0x3D)

DENSITIES = (('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192))
SAFE = 66.0 / 108.0           # safe circle diameter as a fraction of the 108dp canvas


def tile_master():
    """Crop to the tile and knock the corners outside it transparent."""
    src = Image.open(SRC).convert('RGB')
    x, y, s, _ = TILE
    crop = src.crop((x, y, x+s, y+s)).convert('RGBA')
    ss = 4
    mask = Image.new('L', (s*ss, s*ss), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, s*ss-1, s*ss-1], radius=RADIUS*ss, fill=255)
    mask = mask.resize((s, s), Image.LANCZOS)
    crop.putalpha(mask)
    return crop


def content_mask(master):
    """Pixels that belong to the artwork rather than to the flat navy ground."""
    a = np.asarray(master.convert('RGB')).astype(np.float32)
    lum = a.mean(axis=2)
    mx = a.max(axis=2); mn = a.min(axis=2)
    sat = (mx-mn)/np.maximum(mx, 1)
    return (lum > 105) | ((sat > 0.5) & (lum > 80))


def safe_circle_report(master, path):
    """How much of the artwork falls outside the 66dp safe circle when the art fills 108dp."""
    m = content_mask(master)
    s = m.shape[0]
    yy, xx = np.mgrid[0:s, 0:s]
    c = (s-1)/2.0
    d = np.hypot(xx-c, yy-c)
    r = SAFE*s/2.0
    outside = (d > r) & m
    stats = {
        'radius_px': r,
        'content_px': int(m.sum()),
        'outside_px': int(outside.sum()),
        'outside_pct': 100.0*outside.sum()/max(m.sum(), 1),
    }
    # quadrant split of what is outside
    quads = {}
    for name, sel in (('top-left', (xx < c) & (yy < c)), ('top-right', (xx >= c) & (yy < c)),
                      ('bottom-left', (xx < c) & (yy >= c)), ('bottom-right', (xx >= c) & (yy >= c))):
        quads[name] = round(100.0*(outside & sel).sum()/max(outside.sum(), 1), 1)
    stats['quadrants'] = quads
    # overlay: the art, the safe circle, and the part that a mask can cut, tinted
    vis = master.convert('RGB').copy()
    v = np.asarray(vis).astype(np.float32)
    cut = outside.copy()
    cut_img = Image.fromarray((cut*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2))
    ca = np.asarray(cut_img).astype(np.float32)/255.0
    v[..., 0] = v[..., 0]*(1-0.65*ca)+255*0.65*ca
    v[..., 1] = v[..., 1]*(1-0.65*ca)+40*0.65*ca
    v[..., 2] = v[..., 2]*(1-0.65*ca)+40*0.65*ca
    vis = Image.fromarray(v.clip(0, 255).astype(np.uint8))
    d2 = ImageDraw.Draw(vis)
    d2.ellipse([c-r, c-r, c+r, c+r], outline=(0, 255, 120), width=3)
    d2.ellipse([c-r*0.5, c-r*0.5, c+r*0.5, c+r*0.5], outline=(0, 200, 255), width=1)
    vis.save(path)
    return stats


def resized(master, px, resample=Image.LANCZOS):
    return master.resize((px, px), resample)


def circle_mask(px, ss=4):
    m = Image.new('L', (px*ss, px*ss), 0)
    ImageDraw.Draw(m).ellipse([0, 0, px*ss-1, px*ss-1], fill=255)
    return m.resize((px, px), Image.LANCZOS)


def write_legacy(master, resample=Image.LANCZOS):
    for dpi, px in DENSITIES:
        folder = os.path.join(RES, 'mipmap-'+dpi)
        sq = resized(master, px, resample)
        sq.save(os.path.join(folder, 'ic_launcher.png'))
        rd = resized(master, px, resample)
        rd.putalpha(Image.composite(rd.getchannel('A'), Image.new('L', (px, px), 0), circle_mask(px)))
        rd.save(os.path.join(folder, 'ic_launcher_round.png'))


def write_adaptive_background(master):
    for dpi, _ in DENSITIES:
        px = int(round(108*{'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}[dpi]))
        folder = os.path.join(RES, 'mipmap-'+dpi)
        resized(master, px).save(os.path.join(folder, 'ic_launcher_background.png'))


# ---------------------------------------------------------------- monochrome

def derive_n(master, path_png=None):
    """Single-colour N for the monochrome layer, taken from the artwork's own letterform.

    The letter is the only strongly saturated shape in the middle of the tile; the cards
    behind it are pale, the sparkles and the wheel are small and separate. So: saturated
    pixels, keep the component that holds the centre, clean it up, trace it, simplify it.
    """
    a = np.asarray(master.convert('RGB')).astype(np.float32)
    mx = a.max(axis=2); mn = a.min(axis=2)
    sat = (mx-mn)/np.maximum(mx, 1)
    v = mx/255.0
    m = (sat > 0.42) & (v > 0.30)
    # work at a coarse grid for the component pass
    small = Image.fromarray((m*255).astype(np.uint8)).resize((128, 128), Image.BOX)
    sa = np.asarray(small) > 110
    if not sa[64, 64]:
        # fall back to the nearest set pixel to the centre
        ys, xs = np.where(sa)
        i = np.argmin((ys-64)**2+(xs-64)**2)
        start = (int(xs[i]), int(ys[i]))
    else:
        start = (64, 64)
    # flood fill the component that holds the centre
    from collections import deque
    seen = np.zeros_like(sa)
    q = deque([start])
    seen[start[1], start[0]] = True
    while q:
        x, y = q.popleft()
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x+dx, y+dy
            if 0 <= nx < 128 and 0 <= ny < 128 and sa[ny, nx] and not seen[ny, nx]:
                seen[ny, nx] = True
                q.append((nx, ny))
    comp = Image.fromarray((seen*255).astype(np.uint8)).resize(master.size, Image.LANCZOS)
    comp = comp.point(lambda p: 255 if p > 110 else 0)
    # close small holes, then smooth
    comp = comp.filter(ImageFilter.MaxFilter(9)).filter(ImageFilter.MinFilter(9))
    comp = comp.filter(ImageFilter.GaussianBlur(6)).point(lambda p: 255 if p > 128 else 0)
    if path_png:
        comp.save(path_png)
    return comp


def trace_polygon(mask_img, eps=1.6):
    """Trace the outer contour of a binary mask and simplify it to a polygon."""
    m = np.asarray(mask_img) > 127
    s = m.shape[0]
    # start at the first set pixel scanning row by row
    ys, xs = np.where(m)
    if not len(ys):
        return []
    start = (int(xs[0]), int(ys[0]))
    # Moore neighbourhood tracing
    nbr = [(1, 0), (1, 1), (0, 1), (-1, 1), (-1, 0), (-1, -1), (0, -1), (1, -1)]
    def get(x, y):
        return 0 <= x < s and 0 <= y < s and m[y, x]
    contour = [start]
    prev_dir = 6
    cur = start
    for _ in range(400000):
        found = False
        for k in range(8):
            d = (prev_dir+5+k) % 8
            nx, ny = cur[0]+nbr[d][0], cur[1]+nbr[d][1]
            if get(nx, ny):
                contour.append((nx, ny))
                prev_dir = d
                cur = (nx, ny)
                found = True
                break
        if not found:
            break
        if cur == start and len(contour) > 8:
            break
    if len(contour) > 3:
        contour = contour[:-1]
    return simplify(contour, eps)


def simplify(pts, eps):
    if len(pts) < 3:
        return pts
    import math
    (x1, y1), (x2, y2) = pts[0], pts[-1]
    dx, dy = x2-x1, y2-y1
    L = math.hypot(dx, dy) or 1e-9
    dmax, idx = -1.0, 0
    for i in range(1, len(pts)-1):
        px, py = pts[i]
        d = abs(dy*(px-x1)-dx*(py-y1))/L
        if d > dmax:
            dmax, idx = d, i
    if dmax > eps:
        return simplify(pts[:idx+1], eps)[:-1]+simplify(pts[idx:], eps)
    return [pts[0], pts[-1]]


if __name__ == '__main__':
    master = tile_master()
    master.save('/downloads/icon-user-master.png')
    print('master', master.size)
    print('safe', safe_circle_report(master, '/downloads/icon-user-safecheck.png'))
    write_legacy(master)
    write_adaptive_background(master)
    print('resources written')


# ---------------------------------------------------------------- review renders

def _mask_circle(n, ss=4):
    m = Image.new('L', (n*ss, n*ss), 0)
    ImageDraw.Draw(m).ellipse([0, 0, n*ss-1, n*ss-1], fill=255)
    return np.asarray(m.resize((n, n), Image.LANCZOS)).astype(np.float32)/255.0


def _mask_squircle(n, power=4.0, ss=4):
    """Android's squircle mask, as a superellipse."""
    size = n*ss
    y, x = np.mgrid[0:size, 0:size]
    c = (size-1)/2.0
    a = size/2.0
    d = (np.abs((x-c)/a)**power + np.abs((y-c)/a)**power)
    m = (d <= 1.0).astype(np.uint8)*255
    return np.asarray(Image.fromarray(m).resize((n, n), Image.LANCZOS)).astype(np.float32)/255.0


def adaptive_render(master, px, shape):
    """What the launcher shows: the art fills 108dp, the mask keeps the central 72dp."""
    big = master.resize((int(round(px*1.5)), int(round(px*1.5))), Image.LANCZOS)
    off = (big.size[0]-px)//2
    vis = big.crop((off, off, off+px, off+px)).convert('RGBA')
    mask = _mask_circle(px) if shape == 'circle' else _mask_squircle(px)
    a = np.asarray(vis.getchannel('A')).astype(np.float32)/255.0
    vis.putalpha(Image.fromarray((a*mask*255).astype(np.uint8)))
    return vis


def legacy_render(master, px):
    return master.resize((px, px), Image.LANCZOS)


def on_bg(ic, bg):
    out = Image.new('RGBA', ic.size, bg)
    out.alpha_composite(ic)
    return out.convert('RGB')


def review_sheet(master, kind, path):
    F = '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
    font = ImageFont.truetype(F, 20); small = ImageFont.truetype(F, 14)
    sizes = [512, 96, 48, 24]
    pad = 30
    W = pad+sum(sizes)+pad*len(sizes)
    H = 60+(512+70)*2+190
    im = Image.new('RGB', (W, H), (250, 250, 250)); d = ImageDraw.Draw(im)
    d.text((pad, 14), f"NoorCraft launcher icon - {kind}", fill=(25, 25, 25), font=font)
    for row, (bgname, bg) in enumerate((('light', (255, 255, 255)), ('dark', (18, 18, 18)))):
        y = 60+row*(512+70)
        d.text((pad, y-22), f"launcher background: {bgname}", fill=(25, 25, 25), font=small)
        x = pad
        for s in sizes:
            if kind.startswith('adaptive'):
                ic = adaptive_render(master, s, 'circle' if 'circle' in kind else 'squircle')
            else:
                ic = legacy_render(master, s)
            im.paste(on_bg(ic, bg), (x, y))
            d.text((x, y+s+8), f"{s} px", fill=(25, 25, 25), font=small)
            x += s+pad
    # 24px zoom
    y = 60+2*(512+70)
    x = pad
    for bgname, bg in (('light', (255, 255, 255)), ('dark', (18, 18, 18))):
        if kind.startswith('adaptive'):
            ic = adaptive_render(master, 24, 'circle' if 'circle' in kind else 'squircle')
        else:
            ic = legacy_render(master, 24)
        im.paste(on_bg(ic, bg).resize((120, 120), Image.NEAREST), (x, y))
        d.text((x, y+124), f"24 px, {bgname}", fill=(25, 25, 25), font=small)
        x += 140
    im.save(path)
    return path


def write_reviews(master):
    out = []
    out.append(review_sheet(master, 'adaptive, circle mask', '/downloads/icon-user-adaptive-circle.png'))
    out.append(review_sheet(master, 'adaptive, squircle mask', '/downloads/icon-user-adaptive-squircle.png'))
    out.append(review_sheet(master, 'legacy API 24-25', '/downloads/icon-user-legacy.png'))
    for s in (512, 96, 48, 24):
        for shape in ('circle', 'squircle'):
            adaptive_render(master, s, shape).save(f'/downloads/icon-user-{s}-{shape}.png')
        legacy_render(master, s).save(f'/downloads/icon-user-{s}-legacy.png')
    return out
