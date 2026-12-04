from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'app/src/main/res'
WEBP_OPTIONS = {'lossless': True, 'method': 6, 'exact': True}
source = Image.open(ROOT / 'artwork/gecko-approved.png').convert('RGB')

# Package the approved artwork without changing the mark itself.
def tile(size, artwork_fraction):
    canvas = Image.new('RGB', (size, size), 'white')
    edge = round(size * artwork_fraction)
    artwork = source.resize((edge, edge), Image.Resampling.LANCZOS)
    canvas.paste(artwork, ((size-edge)//2, (size-edge)//2))
    return canvas

nodpi = RES / 'drawable-nodpi'
nodpi.mkdir(exist_ok=True)
# Android's adaptive viewport is 72dp out of the full 108dp layer.
# This leaves the entire gecko inside the central safe area for every mask.
tile(432, 0.60).save(nodpi / 'gecko_launcher_foreground.webp', **WEBP_OPTIONS)
(RES / 'drawable/ic_launcher_foreground.xml').write_text('''<?xml version="1.0" encoding="utf-8"?>
<bitmap xmlns:android="http://schemas.android.com/apk/res/android"
    android:src="@drawable/gecko_launcher_foreground"
    android:gravity="fill" />
''', encoding='utf-8')
adaptive = RES / 'mipmap-anydpi-v26'
adaptive.mkdir(exist_ok=True)
for name in ('ic_launcher', 'ic_launcher_round'):
    (adaptive / f'{name}.xml').write_text('''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
''', encoding='utf-8')

for density, size in [('mdpi',48), ('hdpi',72), ('xhdpi',96), ('xxhdpi',144), ('xxxhdpi',192)]:
    scale = 4
    edge = size * scale
    artwork = tile(edge, 0.90).convert('RGBA')
    for name, circular in [('ic_launcher',False), ('ic_launcher_round',True)]:
        mask = Image.new('L', (edge,edge), 0)
        draw = ImageDraw.Draw(mask)
        if circular:
            draw.ellipse((0,0,edge-1,edge-1), fill=255)
        else:
            draw.rounded_rectangle((0,0,edge-1,edge-1), radius=edge*0.20, fill=255)
        icon = artwork.copy()
        icon.putalpha(mask)
        icon.resize((size,size),Image.Resampling.LANCZOS).save(
            RES / f'mipmap-{density}' / f'{name}.webp', **WEBP_OPTIONS,
        )
print('Packaged adaptive icons and 10 legacy launcher resources.')
