"""Regenerates the on-image fixtures: the sign-in carousel's paintings and the
masks of their words, at two pixels per dp, for test-text-over-image_test.go.

Run from the repository root with Pillow installed:
    python3 tests/fixtures/on-image/generate.py

painting-<n>.jpg  the painting, drawn at 256 dp (512 px square)
notch.png         where the painting shows: white, except the stepped
                  corners connect_mask.xml paints in the page's color
words-<n>.png     the slide's words, white on black, on a 360 dp wide (720 px)
                  canvas 256 dp (512 px) tall with the painting centered: the
                  headline's lines in Gravity at 32 sp, 36 sp apart, then
                  "with URnetwork" in the condensed face at 32 sp, 32 sp
                  apart, centered both ways, as the slide lays them out
"""
import os
import re
from PIL import Image, ImageDraw, ImageFont

D = 2
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..", "..", "..")
MAIN = os.path.join(ROOT, "app", "app", "src", "main")
RES = os.path.join(MAIN, "res")


def strings():
    xml = open(os.path.join(RES, "values", "strings.xml"), encoding="utf-8").read()
    out = {}
    for name in ("see_world_content", "stay_private", "build_right", "with_urnetwork"):
        m = re.search(r'<string name="%s">(.*?)</string>' % name, xml)
        out[name] = m.group(1).replace("\\n", "\n").replace("\\'", "'")
    return out


def path_points(data, steps=16):
    tokens = re.findall(r"[MCLHVZmclhvz]|-?\d*\.?\d+", data)
    shapes, current, i, cmd = [], [], 0, None
    x = y = 0.0
    while i < len(tokens):
        t = tokens[i]
        if t.isalpha():
            cmd = t
            i += 1
            if cmd in "Zz":
                if current:
                    shapes.append(current)
                current = []
            continue
        if cmd == "M":
            if current:
                shapes.append(current)
            x, y = float(tokens[i]), float(tokens[i + 1])
            current = [(x, y)]
            i += 2
            cmd = "L"
        elif cmd == "L":
            x, y = float(tokens[i]), float(tokens[i + 1])
            current.append((x, y))
            i += 2
        elif cmd == "H":
            x = float(tokens[i])
            current.append((x, y))
            i += 1
        elif cmd == "V":
            y = float(tokens[i])
            current.append((x, y))
            i += 1
        elif cmd == "C":
            x1, y1, x2, y2, x3, y3 = (float(v) for v in tokens[i:i + 6])
            for s in range(1, steps + 1):
                u = s / steps
                a, b, c, d = (1 - u) ** 3, 3 * (1 - u) ** 2 * u, 3 * (1 - u) * u ** 2, u ** 3
                current.append((a * x + b * x1 + c * x2 + d * x3, a * y + b * y1 + c * y2 + d * y3))
            x, y = x3, y3
            i += 6
        else:
            raise ValueError("unsupported path command %s" % cmd)
    if current:
        shapes.append(current)
    return shapes


def notch():
    xml = open(os.path.join(RES, "drawable", "connect_mask.xml"), encoding="utf-8").read()
    data = re.search(r'android:pathData="([^"]+)"', xml).group(1)
    big = 256 * D * 4
    img = Image.new("L", (big, big), 255)
    draw = ImageDraw.Draw(img)
    for shape in path_points(data):
        draw.polygon([(px * D * 4, py * D * 4) for px, py in shape], fill=0)
    return img.resize((256 * D, 256 * D), Image.LANCZOS)


def words(lines, bottom):
    big = ImageFont.truetype(os.path.join(RES, "font", "abcgravity_extended.otf"), 32 * D)
    cond = ImageFont.truetype(os.path.join(RES, "font", "abcgravity_extra_condensed.otf"), 32 * D)
    width, height = 360 * D, 256 * D
    rows = [(t, big, 36 * D) for t in lines] + [(bottom, cond, 32 * D)]
    total = sum(r[2] for r in rows)
    img = Image.new("L", (width, height), 0)
    draw = ImageDraw.Draw(img)
    y = (height - total) / 2
    for text, font, line in rows:
        w = draw.textlength(text, font=font)
        ascent, descent = font.getmetrics()
        draw.text(((width - w) / 2, y + (line - (ascent + descent)) / 2), text, font=font, fill=255)
        y += line
    return img


def main():
    s = strings()
    notch().save(os.path.join(HERE, "notch.png"), optimize=True)
    for n, key in ((1, "see_world_content"), (2, "stay_private"), (3, "build_right")):
        painting = Image.open(os.path.join(RES, "drawable", "onboarding_carousel_%d.webp" % n)).convert("RGB")
        painting.resize((256 * D, 256 * D), Image.LANCZOS).save(os.path.join(HERE, "painting-%d.jpg" % n), quality=95)
        words(s[key].split("\n"), s["with_urnetwork"]).save(os.path.join(HERE, "words-%d.png" % n), optimize=True)


if __name__ == "__main__":
    main()
