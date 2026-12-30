#!/usr/bin/env python3
"""Generates app/src/main/java/app/boltx/data/FlagPalettes.kt: the main colours of every flag in
app/src/main/assets/flags (median-cut, colours covering at least 8 percent of the flag, near-duplicates merged)."""
import os
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
FLAGS = os.path.join(ROOT, 'app/src/main/assets/flags')
OUT = os.path.join(ROOT, 'app/src/main/java/app/boltx/data/FlagPalettes.kt')

def palette(path):
    im = Image.open(path).convert('RGB').resize((90, 60))
    q = im.quantize(colors=8, method=Image.Quantize.MEDIANCUT)
    p = q.getpalette(); counts = sorted(q.getcolors(), reverse=True)
    total = sum(c for c, _ in counts); out = []
    for c, i in counts:
        if c / total < 0.08:
            continue
        rgb = tuple(p[i * 3:i * 3 + 3])
        if any(sum(abs(a - b) for a, b in zip(rgb, o)) < 90 for o in out):
            continue
        out.append(rgb)
    return out[:4]

rows = []
for f in sorted(os.listdir(FLAGS)):
    if f.endswith('.webp'):
        cols = palette(os.path.join(FLAGS, f))
        if cols:
            rows.append('        "%s" to longArrayOf(%s),' % (f[:-5].upper(), ', '.join('0xFF%02X%02X%02X' % c for c in cols)))
src = '''package app.boltx.data

/**
 * Flag colours of every flag BoltX ships (the webp files in assets/flags), measured from those images by
 * scripts/gen_flag_colors.py. Generated; do not edit.
 */
internal object FlagPalettes {
    val table: Map<String, LongArray> = mapOf(
ROWS
    )
}
'''.replace('ROWS', '\n'.join(rows))
open(OUT, 'w').write(src)
print(len(rows), 'flags')
