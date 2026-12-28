#!/usr/bin/env python3
"""Validate an Android uiautomator dump XML for responsive layout rules.

Checks:
- No interactive node extends outside the screen or under top/bottom system bars.
- No two distinct clickable sibling nodes overlap significantly.
- Every clickable app node is at least 48 dp tall/wide (allow 2 px rounding tolerance).
"""
import re
import sys
import xml.etree.ElementTree as ET

BOUNDS_RE = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def parse_bounds(s: str):
    m = BOUNDS_RE.fullmatch(s or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    if x2 <= x1 or y2 <= y1:
        return None
    return (x1, y1, x2, y2)


def overlap_area(a, b):
    ix = min(a[2], b[2]) - max(a[0], b[0])
    iy = min(a[3], b[3]) - max(a[1], b[1])
    if ix <= 0 or iy <= 0:
        return 0
    return ix * iy


def clip_rect(a, b):
    x1, y1 = max(a[0], b[0]), max(a[1], b[1])
    x2, y2 = min(a[2], b[2]), min(a[3], b[3])
    if x2 <= x1 or y2 <= y1:
        return None
    return (x1, y1, x2, y2)


def main():
    args = sys.argv[1:]
    expect_landscape = False
    if "--expect-landscape" in args:
        expect_landscape = True
        args = [a for a in args if a != "--expect-landscape"]

    if len(args) < 4:
        print(
            "usage: check-dump.py [--expect-landscape] <dump.xml> <screen_w> <screen_h> <density_dpi> [top_inset_px] [bottom_inset_px]",
            file=sys.stderr,
        )
        return 2

    path = args[0]
    sw = int(args[1])
    sh = int(args[2])
    dpi = int(args[3])
    top_inset = int(args[4]) if len(args) > 4 else 0
    bottom_inset = int(args[5]) if len(args) > 5 else 0
    min_px = max(1, int(round(48.0 * dpi / 160.0)) - 2)

    if expect_landscape and sw <= sh:
        print(f"FAIL  NOT_LANDSCAPE: expected width > height, got {sw}x{sh}")
        return 1

    tree = ET.parse(path)
    root = tree.getroot()
    if expect_landscape:
        rot = root.attrib.get("rotation")
        if rot == "0" or rot == "2":
            print(f"FAIL  NOT_LANDSCAPE: hierarchy rotation={rot!r} ({sw}x{sh})")
            return 1
    errors = []
    clickables = []

    def walk(node, clip):
        bounds = parse_bounds(node.attrib.get("bounds", ""))
        pkg = node.attrib.get("package", "")
        in_app = (not pkg) or pkg.startswith("com.ks.jaiplayer")
        is_scrollable = node.attrib.get("scrollable") == "true"
        next_clip = clip
        if is_scrollable and bounds:
            next_clip = clip_rect(clip, bounds) if clip else bounds

        if in_app and node.attrib.get("clickable") == "true" and node.attrib.get("enabled") != "false" and bounds:
            # Check effective visible bounds inside any scrollable ancestor viewport.
            eff = clip_rect(bounds, clip) if clip else bounds
            if eff is not None:
                label = (
                    node.attrib.get("content-desc")
                    or node.attrib.get("text")
                    or node.attrib.get("resource-id")
                    or node.attrib.get("class", "node")
                )
                x1, y1, x2, y2 = eff
                w, h = x2 - x1, y2 - y1
                # Full (unclipped) target height/width is verified for touch target size unless clipped by screen edge.
                raw_w, raw_h = bounds[2] - bounds[0], bounds[3] - bounds[1]

                # Horizontal clipping inside a vertical scroller is still a real layout bug.
                if clip is not None and (bounds[0] < clip[0] - 2 or bounds[2] > clip[2] + 2):
                    errors.append(f"CLIPPED: {label!r} {bounds} horizontally outside scrollable viewport {clip}")
                elif clip is None and (x1 < -2 or y1 < -2 or x2 > sw + 2 or y2 > sh + 2):
                    errors.append(f"CLIPPED: {label!r} {eff} outside {sw}x{sh}")
                if x1 < -2 or x2 > sw + 2:
                    if not (clip is not None and (bounds[0] < clip[0] - 2 or bounds[2] > clip[2] + 2)):
                        errors.append(f"CLIPPED: {label!r} {eff} outside {sw}x{sh}")
                if top_inset > 0 and y1 < top_inset - 2 and y2 <= top_inset + 4:
                    errors.append(f"UNDER_TOP_BAR: {label!r} {eff} top_inset={top_inset}")
                if bottom_inset > 0 and y2 > sh - bottom_inset + 2 and y1 >= sh - bottom_inset - 4:
                    errors.append(f"UNDER_BOTTOM_BAR: {label!r} {eff} bottom_inset={bottom_inset}")

                clipped_vertically = clip is not None and (bounds[1] <= clip[1] + 2 or bounds[3] >= clip[3] - 2)
                if raw_w < min_px or (not clipped_vertically and raw_h < min_px):
                    errors.append(f"SMALL_TARGET: {label!r} {raw_w}x{raw_h}px < {min_px}px (48dp @ {dpi}dpi)")

                clickables.append((label, eff, w * h))

        for child in node:
            walk(child, next_clip)

    walk(root, None)

    # Pairwise overlap check (skip parent/child containment)
    for i in range(len(clickables)):
        la, a, area_a = clickables[i]
        for j in range(i + 1, len(clickables)):
            lb, b, area_b = clickables[j]
            ov = overlap_area(a, b)
            if ov <= 0:
                continue
            smallest = min(area_a, area_b)
            # Containment (e.g. inner icon inside clickable container) is allowed.
            if ov >= 0.85 * smallest:
                continue
            if ov >= 0.15 * smallest:
                errors.append(f"OVERLAP: {la!r} {a} overlaps {lb!r} {b} ({ov}px^2)")

    if errors:
        for e in errors:
            print(f"FAIL  {e}")
        return 1
    print(f"PASS  {len(clickables)} interactive nodes checked ({sw}x{sh} @ {dpi}dpi)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
