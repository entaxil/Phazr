"""Draws the Phazr mark from its geometry and writes every icon the apps use: python3 packaging/logo/icons.py
Needs shapely, cairosvg, pillow and fonttools."""
import io, math, os
import cairosvg
from PIL import Image
from shapely.affinity import affine_transform, translate
from shapely.geometry import LineString, Polygon
from shapely.ops import unary_union

P = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../')
SIDE = 682
TILE = ('M162.00,0.00 L520.00,0.00 C605.86,0.00 682.00,76.14 682.00,162.00 L682.00,520.00 C682.00,605.86 605.86,682.00 520.00,682.00 '
        'L162.00,682.00 C76.14,682.00 0.00,605.86 0.00,520.00 L0.00,162.00 C0.00,76.14 76.14,0.00 162.00,0.00 Z')
STOPS = [(0, 'FFF3C9'), (.3, 'F2CB6C'), (.62, 'D79A35'), (1, '9A6118')]
GX = (170, 120, 500, 560)
OBSIDIAN = [(0, '26222E'), (.55, '0E0D12'), (1, '050507')]

def mark(small=False):
    """Headphones with a piece of sound between them. Where the mark is tiny, fewer and thicker parts."""
    k = SIDE / 512; pill = lambda x, y0, y1, w: LineString([(x * k, (y0 + w / 2) * k), (x * k, (y1 - w / 2) * k)]).buffer(w / 2 * k, quad_segs=24)
    arc = [(256 - 130 * math.cos(i * math.pi / 90), 262 - 130 * math.sin(i * math.pi / 90)) for i in range(91)]
    band = LineString([(x * k, y * k) for x, y in [(126, 300)] + arc + [(386, 300)]]).buffer((36 if small else 26) / 2 * k, quad_segs=24)
    cup = 70 if small else 58; cups = [pill(x, 266, 384, cup) for x in (134, 378)]
    bars = [(214, 62, 24), (256, 116, 24), (298, 62, 24)] if small else [(211, 50, 17), (241, 104, 17), (271, 72, 17), (301, 40, 17)]
    u = unary_union([band, *cups] + [pill(x, 304 - h / 2, 304 + h / 2, w) for x, h, w in bars]); x0, y0, x1, y1 = u.bounds
    return translate(u, SIDE / 2 - (x0 + x1) / 2, SIDE / 2 - (y0 + y1) / 2)

def path(g, digits=2):
    d = []
    for p in getattr(g, 'geoms', [g]):
        for r in (p.exterior, *p.interiors):
            c = list(r.simplify(.12 if digits == 2 else .008).coords)[:-1]
            d.append('M' + ' L'.join(f'{x:.{digits}f},{y:.{digits}f}' for x, y in c) + ' Z')
    return ' '.join(d)

def stops(l, tag='<stop offset="%s" stop-color="#%s"/>'): return ''.join(tag % s for s in l)
M = mark(); T = mark(True)
DEFS = ('<linearGradient id="g" gradientUnits="userSpaceOnUse" x1="%s" y1="%s" x2="%s" y2="%s">' % GX + stops(STOPS) + '</linearGradient>'
        '<radialGradient id="b" cx=".3" cy=".2" r="1">' + stops(OBSIDIAN) + '</radialGradient>'
        '<linearGradient id="r" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#6B5A34"/><stop offset="1" stop-color="#211C14"/></linearGradient>')

def art(grow=1.0, rim=True, m=None):
    k = f'translate({341 * (1 - grow):.2f} {341 * (1 - grow):.2f}) scale({grow})'
    edge = ' stroke="url(#r)" stroke-width="5"' if rim else ''
    return f'<path d="{TILE}" fill="url(#b)"{edge}/><path d="{path(m or M)}" fill="url(#g)" transform="{k}"/>'
def svg(grow=1.0, rim=True, box='-3 -3 688 688', m=None): return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{box}"><defs>{DEFS}</defs>{art(grow, rim, m)}</svg>\n'
def icon(n):
    s = svg(1.3 if n <= 24 else 1.2 if n <= 48 else 1.08, n > 48, m=T if n <= 48 else M)
    return Image.open(io.BytesIO(cairosvg.svg2png(s.encode(), output_width=n * 4, output_height=n * 4))).convert('RGBA').resize((n, n), Image.LANCZOS)

def word(text, weight, size, x, y, fill):
    from fontTools.pens.svgPathPen import SVGPathPen
    from fontTools.pens.transformPen import TransformPen
    from fontTools.ttLib import TTFont
    f = TTFont(P + f'shared/res/font/figtree_{weight}.ttf'); g = f.getGlyphSet(); k = size / f['head'].unitsPerEm; pen = SVGPathPen(g)
    for c in text:
        n = f.getBestCmap()[ord(c)]; g[n].draw(TransformPen(pen, (k, 0, 0, -k, x, y))); x += g[n].width * k
    return f'<path d="{pen.getCommands()}" fill="{fill}"/>'

if __name__ == '__main__':
    icon(512).save(P + 'shared/res/raw/badge.webp', lossless=True, method=6)
    for n in (16, 24, 32, 48, 64, 128, 256, 512): icon(n).save(P + f'desktop/icons/{n}.png', optimize=True)
    sizes = (256, 128, 64, 48, 40, 32, 24, 20, 16); pics = [icon(n) for n in sizes]
    pics[0].save(P + 'desktop/icons/phazr.ico', sizes=[(n, n) for n in sizes], append_images=pics[1:])
    R = P + 'android/src/main/res/'; icon(288).save(R + 'drawable-nodpi/ic_badge.webp', lossless=True)
    # Android cuts the shape itself: 108 dp, of which the middle 66 always show.
    X = '<vector xmlns:android="http://schemas.android.com/apk/res/android"'
    def fit(size, k, g=None): m = size / 2; return affine_transform(g or M, [k, 0, 0, k, m - 341 * k, m - 341 * k])
    k = 50 / 442; at = lambda v: v * k + 54 - 341 * k
    grad = ('<aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="%.2f" android:startY="%.2f" android:endX="%.2f" android:endY="%.2f">' % tuple(map(at, GX))
            + stops(STOPS, '<item android:offset="%s" android:color="#FF%s"/>') + '</gradient></aapt:attr>')
    big = 'android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108"'
    open(R + 'drawable/ic_front.xml', 'w').write(f'{X} xmlns:aapt="http://schemas.android.com/aapt" {big}><path android:pathData="{path(fit(108, k), 3)}">{grad}</path></vector>\n')
    back = '<aapt:attr name="android:fillColor"><gradient android:type="radial" android:centerX="32" android:centerY="22" android:gradientRadius="108">' + stops(OBSIDIAN, '<item android:offset="%s" android:color="#FF%s"/>') + '</gradient></aapt:attr>'
    open(R + 'drawable/ic_back.xml', 'w').write(f'{X} xmlns:aapt="http://schemas.android.com/aapt" {big}><path android:pathData="M0,0 L108,0 L108,108 L0,108 Z">{back}</path></vector>\n')
    def one(size, k, g=None): return f'{X} android:width="{size}dp" android:height="{size}dp" android:viewportWidth="{size}" android:viewportHeight="{size}"><path android:fillColor="#FFFFFFFF" android:pathData="{path(fit(size, k, g), 3)}"/></vector>\n'
    open(R + 'drawable/ic_mono.xml', 'w').write(one(108, k)); open(R + 'drawable/ic_note.xml', 'w').write(one(24, 22 / 420, T))
    # The same outline for the app itself, which draws the logo anew at every size.
    open(P + 'shared/src/app/phazr/ui/LogoArt.kt', 'w').write('package app.phazr.ui\n\n/** Written by packaging/logo/icons.py: the mark on a square of 682 points. */\ninternal object LogoArt {\n'
        f'    const val TILE = "{TILE}"\n    const val MARK = "{path(M)}"\n    const val X0 = {GX[0]}f; const val Y0 = {GX[1]}f; const val X1 = {GX[2]}f; const val Y1 = {GX[3]}f\n'
        f'    val stops = arrayOf({", ".join(f"{q}f to 0xFF{c}" for q, c in STOPS)})\n    val ground = arrayOf({", ".join(f"{q}f to 0xFF{c}" for q, c in OBSIDIAN)})\n}}\n')
    O = P + 'packaging/logo/'
    open(O + 'phazr.svg', 'w').write(svg())
    banner = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1280 720"><defs>{DEFS}<radialGradient id="a" cx=".25" cy=".5" r=".6"><stop offset="0" stop-color="#3A2C12"/><stop offset="1" stop-color="#08070A"/></radialGradient></defs>'
              f'<rect width="1280" height="720" fill="url(#a)"/><g transform="translate(120 150) scale({420 / SIDE:.5f})">{art()}</g>{word("Phazr", 800, 190, 610, 425, "#FFF6DC")}</svg>\n')
    open(O + 'banner.svg', 'w').write(banner)
    Image.open(io.BytesIO(cairosvg.svg2png(banner.encode(), output_width=1280, output_height=720))).convert('RGB').save(R + 'drawable-nodpi/tv_banner.webp', quality=92)
