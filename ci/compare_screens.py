"""Compares two folders of rendered screens: compare_screens.py BEFORE AFTER OUT

Writes a picture "before | after | difference" for every changed screen into OUT and a table to the job summary.
Changes are only reported, because most of them are wanted. A screen that is gone or empty fails the run.
"""
import os
import sys
from pathlib import Path

from PIL import Image, ImageChops

TOLERANCE = 24  # per colour channel, hides rounding of anti-aliased edges
CHANGED = 0.2   # % of the pixels, hides a clock time that moved on between the two runs


def load(path):
    return Image.open(path).convert("RGB")


def difference(a, b):
    """Share of changed pixels in % and a mask of them."""
    if a.size != b.size:
        return 100.0, Image.new("L", b.size, 255)
    r, g, b_ = ImageChops.difference(a, b).split()
    mask = ImageChops.lighter(ImageChops.lighter(r, g), b_).point(lambda v: 255 if v > TOLERANCE else 0)
    return mask.histogram()[255] * 100 / (a.width * a.height), mask


def main(before, after, out):
    before, after, out = Path(before), Path(after), Path(out)
    out.mkdir(parents=True, exist_ok=True)
    old = {p.name for p in before.glob("*.png")}
    new = {p.name for p in after.glob("*.png")}
    gone = sorted(old - new)
    empty = sorted(n for n in new if len(load(after / n).resize((64, 64)).getcolors(4096) or []) == 1)
    changed = []
    for name in sorted(old & new):
        a, b = load(before / name), load(after / name)
        share, mask = difference(a, b)
        if share < CHANGED:
            continue
        changed.append((name, share))
        marked = Image.composite(Image.new("RGB", mask.size, (255, 0, 80)), Image.new("RGB", mask.size, (24, 24, 28)), mask)
        sheet = Image.new("RGB", (a.width + b.width + marked.width + 40, max(a.height, b.height, marked.height)), "white")
        for x, picture in ((0, a), (a.width + 20, b), (a.width + b.width + 40, marked)):
            sheet.paste(picture, (x, 0))
        sheet.save(out / name)
    lines = ["### Bildvergleich", f"{len(old & new) - len(changed)} Seiten gleich, {len(changed)} geändert, {len(new - old)} neu, {len(gone)} fehlen", ""]
    if changed:
        lines += ["| Seite | geändert |", "|---|---|"] + [f"| {n} | {s:.1f} % |" for n, s in changed] + [""]
    if new - old:
        lines += ["Neu: " + ", ".join(sorted(new - old)), ""]
    if gone:
        lines += ["**Fehlen: " + ", ".join(gone) + "**", ""]
    if empty:
        lines += ["**Leer: " + ", ".join(empty) + "**", ""]
    text = "\n".join(lines)
    print(text)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as f:
            f.write(text + "\n")
    return 1 if gone or empty or not new else 0


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:4]))
