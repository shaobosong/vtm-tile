"""Generate an original test font; requires fonttools (not used by the app build)."""
from pathlib import Path
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen


def rectangles(boxes):
    pen = TTGlyphPen(None)
    for x, y, w, h in boxes:
        pen.moveTo((x, y))
        pen.lineTo((x, y + h))
        pen.lineTo((x + w, y + h))
        pen.lineTo((x + w, y))
        pen.closePath()
    return pen.glyph()


def build():
    glyphs = {'.notdef': rectangles([(50, 0, 400, 700)]),
              'space': rectangles([]), 'X': rectangles([(50, 0, 500, 700)]),
              'A': rectangles([(50, 0, 500, 700)])}
    cmap = {32: 'space', 65: 'A', 88: 'X'}
    # Unicode bit order: left rows 1,2,3; right rows 1,2,3; left/right row 4.
    dots = [(190, 590), (190, 340), (190, 90),
            (390, 590), (390, 340), (390, 90), (190, -160), (390, -160)]
    for mask in range(256):
        name = f'braille{mask:02x}'
        cmap[0x2800 + mask] = name
        glyphs[name] = rectangles([(x, y, 120, 120) for bit, (x, y) in enumerate(dots)
                                   if mask & (1 << bit)])
    font = FontBuilder(1000, isTTF=True)
    font.setupGlyphOrder(list(glyphs))
    font.setupCharacterMap(cmap)
    font.setupGlyf(glyphs)
    font.setupHorizontalMetrics({name: (700 if name.startswith('braille') else 600,
                                       getattr(glyph, 'xMin', 0))
                                for name, glyph in glyphs.items()})
    font.setupHorizontalHeader(ascent=800, descent=-200)
    font.setupNameTable({'familyName': 'VTM Braille Fixture', 'styleName': 'Regular',
                        'uniqueFontIdentifier': 'VTM-Braille-Fixture-1',
                        'fullName': 'VTM Braille Fixture', 'psName': 'VTMBrailleFixture',
                        'version': 'Version 1.0'})
    font.setupOS2(sTypoAscender=800, sTypoDescender=-200,
                 usWinAscent=800, usWinDescent=200)
    font.setupPost()
    font.setupMaxp()
    font.font['head'].created = font.font['head'].modified = 3786912000
    destination = Path(__file__).resolve().parents[1] / 'app/src/androidTest/assets/braille-fit.ttf'
    destination.parent.mkdir(parents=True, exist_ok=True)
    font.save(destination)


if __name__ == '__main__':
    build()
