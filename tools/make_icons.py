"""NoorCraft launcher icon generator.

Three concepts, all on the same teal tile with the bottom-right corner squared off
(the corner of a canvas):

  A  cream stems, amber bar for the diagonal. Clean and cold.
  B  layered paper: three offset N silhouettes.
  C  cream stems, the diagonal is a single amber brush stroke - flat entry cut flush
     with the letter's top line, a slight bow, the body swelling to full width, and a
     rounded landing sitting exactly on the baseline.

    python3 tools/make_icons.py --android C     # write res/ for concept C
    python3 tools/make_icons.py                 # render the review sheets

C is wired in the app. A and B stay in the tree: point mipmap-anydpi-v26/ic_launcher.xml
at @drawable/ic_launcher_foreground_a / _b (and the matching monochrome) to swap.
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

TEAL   = (0x0F,0x76,0x6E)
TEAL_D = (0x0B,0x5F,0x59)
TEAL_L = (0x16,0x8C,0x81)
CREAM  = (0xF5,0xEF,0xE6)
AMBER  = (0xF5,0x9E,0x0B)
RED    = (0xDC,0x26,0x26)

STEM, DIAG = 19.0, 17.5
LX, RX = 29.0, 71.0
TOP, BOT = 17.0, 81.0
PAD = 0.16

# concept C: the brush stroke, in the same 100-unit letter space
C_SWEEP   = -1.5   # perpendicular bow of the spine
C_WIDTH   = 16.5   # widest point of the stroke
C_TOP     = 0.70   # width at the entry cut
C_BOTTOM  = 0.90   # width where it lands (the round cap's diameter)
C_SS      = 8      # supersample factor for the rasters


def polys(stem=STEM, diag=DIAG, lx=LX, rx=RX, top=TOP, bot=BOT):
    h, dh = stem/2.0, diag/2.0
    return [
        [(lx-h,top),(lx+h,top),(lx+h,bot),(lx-h,bot)],
        [(rx-h,top),(rx+h,top),(rx+h,bot),(rx-h,bot)],
        [(lx+h-dh,top),(lx+h+dh,top),(rx-h+dh,bot),(rx-h-dh,bot)],
    ]


def put(d, box, poly, colour, scale=1.0):
    x0,y0,x1,y1 = box
    w,h = x1-x0, y1-y0
    s = min(w,h)/100.0
    ox, oy = x0+(w-100*s)/2, y0+(h-100*s)/2
    d.polygon([(ox+x*s, oy+y*s) for x,y in poly], fill=colour)


def tile(size, square_corner=True):
    im = Image.new('RGBA',(size,size),(0,0,0,0))
    d = ImageDraw.Draw(im)
    r = int(size*0.22)
    d.rounded_rectangle([0,0,size-1,size-1], radius=r, fill=TEAL)
    if square_corner:
        # the bottom-right corner squared off: the corner of a canvas
        d.rectangle([size-1-r, size-1-r, size-1, size-1], fill=TEAL)
    return im


# ---------------------------------------------------------------- concept C maths

def _bez(t, p0, p1, p2):
    u = 1-t
    return (u*u*p0[0]+2*u*t*p1[0]+t*t*p2[0], u*u*p0[1]+2*u*t*p1[1]+t*t*p2[1])


def _bez_tan(t, p0, p1, p2):
    dx = 2*(1-t)*(p1[0]-p0[0])+2*t*(p2[0]-p1[0])
    dy = 2*(1-t)*(p1[1]-p0[1])+2*t*(p2[1]-p1[1])
    l = math.hypot(dx,dy) or 1.0
    return dx/l, dy/l


def _profile(t, a, b):
    # width multiplier along the stroke: a at the entry, full through the middle, b at the landing
    if t < 0.34:
        k = t/0.34
        return a+(1-a)*(0.5-0.5*math.cos(k*math.pi))
    if t > 0.66:
        k = (t-0.66)/0.34
        return 1+(b-1)*(0.5-0.5*math.cos(k*math.pi))
    return 1.0


def c_spine():
    """Spine of the brush stroke in 100-unit letter space: entry above the top edge
    (so the flat cut clamps flush with the stems' top line), landing on the baseline."""
    w0 = C_WIDTH*C_TOP
    p0 = (38.5, TOP-w0*0.5)
    rbot = C_WIDTH*C_BOTTOM*0.5
    p2 = (61.5-(BOT-(BOT-rbot))*0.36, BOT-rbot)
    mid = ((p0[0]+p2[0])/2, (p0[1]+p2[1])/2)
    dx, dy = p2[0]-p0[0], p2[1]-p0[1]
    l = math.hypot(dx, dy)
    nx, ny = -dy/l, dx/l
    p1 = (mid[0]+nx*C_SWEEP, mid[1]+ny*C_SWEEP)
    return p0, p1, p2


def c_stroke_points(n=160, eps=None):
    """Closed outline of the brush stroke in 100-unit letter space, plus the landing cap.

    Returns (polygon, (cx, cy, r)). The polygon is clamped to the letter box so the
    entry cut sits flush with the stems' top line and nothing breaks the silhouette.
    """
    p0, p1, p2 = c_spine()
    x0, y0, x1, y1 = LX-STEM/2.0, TOP, RX+STEM/2.0, BOT
    left, right = [], []
    for i in range(n+1):
        t = i/n
        px, py = _bez(t, p0, p1, p2)
        tx, ty = _bez_tan(t, p0, p1, p2)
        nx, ny = -ty, tx
        w = C_WIDTH*_profile(t, C_TOP, C_BOTTOM)*0.5
        for side, out in ((1, left), (-1, right)):
            ax = min(max(px+side*nx*w, x0), x1)
            ay = min(max(py+side*ny*w, y0), y1)
            out.append((ax, ay))
    poly = left+right[::-1]
    if eps:
        poly = simplify_closed(poly, eps)
    r = C_WIDTH*C_BOTTOM*0.5
    return poly, (p2[0], p2[1], r)


def _dp(pts, eps):
    if len(pts) < 3:
        return pts
    (x1,y1),(x2,y2) = pts[0], pts[-1]
    dx, dy = x2-x1, y2-y1
    L = math.hypot(dx, dy) or 1e-9
    dmax, idx = -1.0, 0
    for i in range(1, len(pts)-1):
        px, py = pts[i]
        d = abs(dy*(px-x1)-dx*(py-y1))/L
        if d > dmax:
            dmax, idx = d, i
    if dmax > eps:
        return _dp(pts[:idx+1], eps)[:-1]+_dp(pts[idx:], eps)
    return [pts[0], pts[-1]]


def simplify_closed(pts, eps):
    n = len(pts)
    i = max(range(n), key=lambda k: (pts[k][0]-pts[0][0])**2+(pts[k][1]-pts[0][1])**2)
    a = _dp(pts[:i+1], eps)
    b = _dp(pts[i:]+[pts[0]], eps)
    return a[:-1]+b[:-1]


def draw_c_stroke(d, box, colour, n=160, eps=None):
    poly, (cx, cy, r) = c_stroke_points(n, eps)
    put(d, box, poly, colour)
    x0,y0,x1,y1 = box
    w,h = x1-x0, y1-y0
    s = min(w,h)/100.0
    ox, oy = x0+(w-100*s)/2, y0+(h-100*s)/2
    d.ellipse([ox+(cx-r)*s, oy+(cy-r)*s, ox+(cx+r)*s, oy+(cy+r)*s], fill=colour)


# ---------------------------------------------------------------- concepts

def _letter_box(size):
    p = size*PAD
    return (p,p,size-p,size-p)


def concept_a(size, bg=TEAL):
    im = tile(size)
    d = ImageDraw.Draw(im)
    box = _letter_box(size)
    stems, right, diag = polys()
    put(d, box, stems, CREAM); put(d, box, right, CREAM); put(d, box, diag, AMBER)
    return im


def concept_b(size):
    im = tile(size)
    d = ImageDraw.Draw(im)
    box = _letter_box(size)
    x0,y0,x1,y1 = box
    w,h = x1-x0, y1-y0
    s = min(w,h)/100.0
    # three sheets, back to front, each a whole N silhouette
    for off,col in ((-7.0, TEAL_D), (-3.5, TEAL_L), (0.0, CREAM)):
        shifted = (x0+off*s, y0+off*s, x1+off*s, y1+off*s)
        for poly in polys():
            put(d, shifted, poly, col)
    return im


def concept_c(size):
    S = size*C_SS
    im = tile(S)
    d = ImageDraw.Draw(im)
    box = _letter_box(S)
    stems, right, _ = polys()
    put(d, box, stems, CREAM); put(d, box, right, CREAM)
    draw_c_stroke(d, box, AMBER)
    return im.resize((size,size), Image.LANCZOS)


CONCEPTS = {'A': concept_a, 'B': concept_b, 'C': concept_c}


def mono(size, concept):
    if concept == 'C':
        S = size*C_SS
        im = Image.new('RGBA',(S,S),(0,0,0,0))
        d = ImageDraw.Draw(im)
        box = _letter_box(S)
        stems, right, _ = polys()
        put(d, box, stems, (255,255,255,255)); put(d, box, right, (255,255,255,255))
        draw_c_stroke(d, box, (255,255,255,255))
        return im.resize((size,size), Image.LANCZOS)
    im = Image.new('RGBA',(size,size),(0,0,0,0))
    d = ImageDraw.Draw(im)
    box = _letter_box(size)
    if concept == 'A':
        for poly in polys():
            put(d, box, poly, (255,255,255,255))
    else:
        x0,y0,x1,y1 = box; w,h = x1-x0, y1-y0; s = min(w,h)/100.0
        for off in (-7.0,-3.5,0.0):
            shifted = (x0+off*s, y0+off*s, x1+off*s, y1+off*s)
            for poly in polys():
                put(d, shifted, poly, (255,255,255,255))
    return im


# ---------------------------------------------------------------- review sheets

def sheet(concept, path):
    F = '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
    font = ImageFont.truetype(F,20); small = ImageFont.truetype(F,15)
    sizes = [512,96,48,24]; pad = 30; top = 70; rowH = 512+80
    W = pad+sum(sizes)+pad*len(sizes); H = top+rowH*2+30
    im = Image.new('RGB',(W,H),(252,252,252)); d = ImageDraw.Draw(im)
    d.text((pad,16), f"NoorCraft icon, concept {concept}", fill=(25,25,25), font=font)
    fn = CONCEPTS[concept]
    for row,(bgname,bg) in enumerate((('light',(255,255,255)),('dark',(18,18,18)))):
        y = top+row*rowH
        d.text((pad,y-30), f"launcher background: {bgname}", fill=(25,25,25), font=small)
        x = pad
        for s in sizes:
            ic = fn(s)
            out = Image.new('RGBA',(s,s),bg); out.alpha_composite(ic.resize((s,s), Image.LANCZOS))
            im.paste(out.convert('RGB'),(x,y))
            d.text((x,y+s+10), f"{s} px", fill=(25,25,25), font=small)
            x += s+pad
    im.save(path)


def mono_strip(path):
    im = Image.new('RGB',(560,140),(255,255,255)); d = ImageDraw.Draw(im)
    x = 10
    for concept in ('A','B'):
        for s in (48,24):
            m = mono(s,concept)
            out = Image.new('RGBA',(s,s),(30,30,30,255)); out.alpha_composite(m)
            im.paste(out.convert('RGB'),(x,20)); x += s+16
    im.save(path)


# ---------------------------------------------------------------- android resources

def _vec_path(poly):
    pts = ''.join(f"L{x:.2f},{y:.2f} " for x,y in poly[1:])
    return f"M{poly[0][0]:.2f},{poly[0][1]:.2f} {pts}Z"


def _circle_path(cx, cy, r):
    return (f"M{cx-r:.2f},{cy:.2f} "
            f"a{r:.2f},{r:.2f} 0 1,0 {2*r:.2f},0 "
            f"a{r:.2f},{r:.2f} 0 1,0 {-2*r:.2f},0 Z")


VECTOR_HEAD = '''<?xml version="1.0" encoding="utf-8"?>
<!-- Concept {c}: {note}
     Generated by tools/make_icons.py (android mode, concept {c}). The letter lives in a
     100-unit space, so the group maps it into the adaptive icon's 72dp safe zone inside a
     108dp canvas. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
  android:width="108dp" android:height="108dp"
  android:viewportWidth="108" android:viewportHeight="108">
  <group android:translateX="11" android:translateY="11"
         android:scaleX="0.86" android:scaleY="0.86">
'''

GROUP_TAIL = '''  </group>
</vector>
'''


def c_vector_xml(colour_stems, colour_stroke, note):
    poly, (cx, cy, r) = c_stroke_points(eps=0.04)
    stems, right, _ = polys()
    def rect(p):
        return (f"M{p[0][0]:.2f},{p[0][1]:.2f} L{p[1][0]:.2f},{p[1][1]:.2f} "
                f"L{p[2][0]:.2f},{p[2][1]:.2f} L{p[3][0]:.2f},{p[3][1]:.2f} Z")
    out = VECTOR_HEAD.format(c='C', note=note)
    out += f'    <path android:fillColor="{colour_stems}"\n      android:pathData="{rect(stems)}" />\n'
    out += f'    <path android:fillColor="{colour_stems}"\n      android:pathData="{rect(right)}" />\n'
    out += f'    <path android:fillColor="{colour_stroke}"\n      android:pathData="{_vec_path(poly)}" />\n'
    out += f'    <path android:fillColor="{colour_stroke}"\n      android:pathData="{_circle_path(cx, cy, r)}" />\n'
    out += GROUP_TAIL
    return out


def write_android(concept='C'):
    """Write the launcher resources for the chosen concept into app/src/main/res."""
    RES = os.path.expanduser('~/noorcut/app/src/main/res')
    fn = CONCEPTS[concept]
    for dpi, px in (('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144),('xxxhdpi',192)):
        folder = os.path.join(RES,'mipmap-'+dpi)
        fn(px).save(os.path.join(folder,'ic_launcher.png'))
        # round variant: same mark, circular tile
        ss = C_SS if concept == 'C' else 1
        im = Image.new('RGBA',(px*ss,px*ss),(0,0,0,0))
        d = ImageDraw.Draw(im)
        d.ellipse([0,0,px*ss-1,px*ss-1], fill=TEAL)
        box = _letter_box(px*ss)
        if concept == 'C':
            stems, right, _ = polys()
            put(d, box, stems, CREAM); put(d, box, right, CREAM)
            draw_c_stroke(d, box, AMBER)
            im = im.resize((px,px), Image.LANCZOS)
        elif concept == 'A':
            put(d, box, polys()[0], CREAM); put(d, box, polys()[1], CREAM); put(d, box, polys()[2], AMBER)
        else:
            x0,y0,x1,y1 = box; w,h = x1-x0, y1-y0; sc = min(w,h)/100.0
            for off,col in ((-7.0,TEAL_D),(-3.5,TEAL_L),(0.0,CREAM)):
                shifted = (x0+off*sc, y0+off*sc, x1+off*sc, y1+off*sc)
                for poly in polys():
                    put(d, shifted, poly, col)
        im.save(os.path.join(folder,'ic_launcher_round.png'))
    if concept == 'C':
        draw = os.path.join(RES,'drawable')
        with open(os.path.join(draw,'ic_launcher_foreground.xml'),'w') as f:
            f.write(c_vector_xml('#F5EFE6', '#F59E0B',
                "cream stems, the diagonal is a single amber brush stroke"))
        with open(os.path.join(draw,'ic_launcher_monochrome.xml'),'w') as f:
            f.write(c_vector_xml('#FFFFFF', '#FFFFFF',
                "same mark, flat white: themed icons and the status bar"))
    print('android resources written for concept', concept)


if __name__ == '__main__':
    if '--android' in sys.argv:
        arg = sys.argv[-1] if sys.argv[-1] in ('A','B','C') else 'C'
        write_android(arg)
    else:
        for c in ('A','B','C'):
            sheet(c, f'/downloads/icon-concept-{c}.png')
        mono_strip('/tmp/mono_strip.png')
        for c in ('A','B','C'):
            CONCEPTS[c](512).save(f'/downloads/icon-{c}-512.png')
        print('written')
