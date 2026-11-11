"""Original static style fixtures (repository license); requires fonttools."""
from pathlib import Path
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen


def build(bold, italic):
    pen = TTGlyphPen(None)
    # The italic deliberately has a different design, including an overhang.
    points = [(40, 0), (40, 700), (540, 700), (540, 0)]
    if italic:
        points = [(40, 0), (40, 700), (740, 700), (740, 550), (220, 550), (220, 0)]
    if bold:
        points = [(x + (30 if x > 200 else 0), y) for x, y in points]
    pen.moveTo(points[0])
    for point in points[1:]:
        pen.lineTo(point)
    pen.closePath()
    glyph = pen.glyph()
    empty = TTGlyphPen(None).glyph()
    font = FontBuilder(1000, isTTF=True)
    font.setupGlyphOrder(['.notdef', 'space', 'A', 'X'])
    font.setupCharacterMap({32: 'space', 65: 'A', 88: 'X'})
    font.setupGlyf({'.notdef': glyph, 'space': empty, 'A': glyph, 'X': glyph})
    font.setupHorizontalMetrics({name: (600, 0 if name == 'space' else 40)
                                for name in ['.notdef', 'space', 'A', 'X']})
    font.setupHorizontalHeader(ascent=800, descent=-200)
    style = ('Bold' if bold else '') + ('Italic' if italic else '') or 'Regular'
    font.setupNameTable({'familyName': 'VTM Style Fixture', 'styleName': style,
                        'typographicFamily': 'VTM Style Fixture', 'typographicSubfamily': style,
                        'uniqueFontIdentifier': 'VTMStyleFixture-' + style,
                        'fullName': 'VTM Style Fixture ' + style,
                        'psName': 'VTMStyleFixture-' + style})
    font.setupOS2(sTypoAscender=800, sTypoDescender=-200, usWinAscent=800,
                 usWinDescent=200, usWeightClass=700 if bold else 400,
                 fsSelection=(1 if italic else 0) | (32 if bold else 0) |
                 (64 if not bold and not italic else 0))
    font.setupPost(italicAngle=-12 if italic else 0)
    font.setupMaxp()
    font.font['head'].macStyle = (1 if bold else 0) | (2 if italic else 0)
    font.font['head'].created = font.font['head'].modified = 3786912000
    font.save(Path(__file__).resolve().parents[1] /
              f'app/src/androidTest/assets/style-{style.lower()}.ttf')


if __name__ == '__main__':
    for bold in (False, True):
        for italic in (False, True):
            build(bold, italic)
