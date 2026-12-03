"""Generate Android symbol layers from Franca's original geometry and approved palette."""

from pathlib import Path
import xml.etree.ElementTree as ET

DRAWABLE = Path(__file__).resolve().parents[1] / "app/src/main/res/drawable"
ANDROID = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", ANDROID)

WHITE = "#FFFFFF"
INK = "#0A0A0C"
BLUE = "@color/franca_brand_blue"
FULL_VIEWPORT = "M0 0H120V120H0Z"

# Each knot has an inner disc and the transparent gap cut out of its cord.
TOP_KNOT = (60, 18, 8, 11)
FIRST_KNOTS = ((54, 42, 4.25, 6.75), (66, 42, 4.25, 6.75), (78, 42, 4.25, 6.75))
SECOND_KNOTS = ((54, 66, 4.25, 6.75), (66, 66, 4.25, 6.75))
STEM_KNOT = (40, 84, 4.25, 6.75)

ARCH = (
    "M17.5 108V56A42.5 42.5 0 0 1 102.5 56V108A4.5 4.5 0 0 1 93.5 108"
    "V56A33.5 33.5 0 0 0 26.5 56V108A4.5 4.5 0 0 1 17.5 108Z"
)


def element(tag, **attrs):
    return ET.Element(tag, {f"{{{ANDROID}}}{key}": str(value) for key, value in attrs.items()})


def circle(x, y, radius):
    return f"M{x - radius:g} {y:g}a{radius:g} {radius:g} 0 1 0 {2 * radius:g} 0a{radius:g} {radius:g} 0 1 0 {-2 * radius:g} 0Z"


def horizontal_cord(y, end):
    return f"M40 {y - 3}H{end}A3 3 0 0 1 {end} {y + 3}H40A3 3 0 0 1 40 {y - 3}Z"


def strokes(color):
    segments = (
        ("arch", ARCH, (TOP_KNOT,)),
        ("firstCord", horizontal_cord(42, 84), FIRST_KNOTS),
        ("stem", "M37 42A3 3 0 0 1 43 42V94A3 3 0 0 1 37 94Z", (STEM_KNOT,)),
        ("secondCord", horizontal_cord(66, 72), SECOND_KNOTS),
    )
    for name, outline, knots in segments:
        group = element("group", name=name)
        group.append(element("clip-path", pathData=outline))
        cutouts = "".join(circle(x, y, gap) for x, y, _, gap in knots)
        group.append(element("path", fillColor=color, fillType="evenOdd", pathData=FULL_VIEWPORT + cutouts))
        yield group


def dots(color):
    knots = (TOP_KNOT, *FIRST_KNOTS, *SECOND_KNOTS, STEM_KNOT)
    for index, (x, y, radius, _) in enumerate(knots):
        name = "topKnot" if index == 0 else f"knot{index}"
        yield element("path", name=name, fillColor=color, pathData=circle(x, y, radius))


def vector(name, size, transform, children):
    image = element("vector", width=f"{size}dp", height=f"{size}dp", viewportWidth=size, viewportHeight=size)
    group = element("group", **transform)
    group.extend(children)
    image.append(group)
    ET.indent(image)
    (DRAWABLE / f"{name}.xml").write_text(ET.tostring(image, encoding="unicode") + "\n", encoding="utf-8")


def main():
    centered = dict(translateY=-1)
    vector("franca_symbol_strokes", 120, centered, strokes(WHITE))
    vector("franca_symbol_knots", 120, centered, dots(BLUE))
    # The visible mark fits inside the 66dp safe zone, also under circular masks.
    adaptive = dict(scaleX=0.5, scaleY=0.5, translateX=24, translateY=23.375)
    vector("ic_franca_launcher", 108, adaptive, (*strokes(WHITE), *dots(INK)))
    vector("ic_franca_monochrome", 108, adaptive, (*strokes(WHITE), *dots(WHITE)))
    vector("ic_franca_notification", 120, centered, (*strokes(WHITE), *dots(WHITE)))


if __name__ == "__main__":
    main()
