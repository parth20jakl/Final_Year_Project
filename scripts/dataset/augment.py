"""Offline augmentation of the TRAIN split of a frozen export (v6 -> v7).

val, test and test_gate are copied byte for byte: augmenting them would make the scores meaningless.

Each original keeps its place and gets up to three variants:
  flip     horizontal flip + contrast or gamma
  crop     random crop that never cuts a plate (zoom-out when the image cannot be cropped) + hue/saturation/value
  quality  gamma + contrast + one of median blur / motion blur / noise / JPEG compression, flipped half the time
Images from large look-alike groups (video frames, repeated scenes) get fewer variants, see copies_for().

Safety: blur and noise are limited by plate size; changes that would wash out a plate are redrawn.
Mirrored plate TEXT is not a real plate: use flipped variants for detection only, never for OCR.
Everything is seeded per (image, recipe), so a rerun gives the same dataset.

  python scripts/dataset/augment.py --base v6 --tag v7
  python scripts/dataset/qc.py --root dataset/processed/yolo_v7
  python scripts/dataset/freeze.py --tag v7 --name dataset_v7
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
import shutil
import sys
import zipfile
from pathlib import Path

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
from common import PROCESSED, ROOT, imread, read_jsonl  # noqa: E402

RECIPES = ("flip", "crop", "quality")
SPLIT_NAMES = ("train", "val", "test", "test_gate")


def copies_for(group_size: int) -> int:
    """Variants per original: repeated scenes already appear many times."""
    return 3 if group_size <= 4 else 2 if group_size <= 14 else 1


def plate_height_640(boxes: list[list[float]], w: int, h: int) -> float:
    """Height in pixels of the smallest plate once the image is resized to the 640 training size."""
    return min((b[3] - b[1]) * 640 / max(w, h) for b in boxes)


# ---- geometry -----------------------------------------------------------------------------------------------

def hflip(img: np.ndarray, boxes: list[list[float]]):
    w = img.shape[1]
    return img[:, ::-1].copy(), [[w - b[2], b[1], w - b[0], b[3]] for b in boxes]


def safe_crop(img: np.ndarray, boxes: list[list[float]], rng: np.random.Generator, min_side: int = 160):
    """Crop 60-90 % of each side. Every plate ends up wholly inside or wholly outside; at least one stays."""
    h, w = img.shape[:2]
    for _ in range(80):
        s = rng.uniform(0.6, 0.9)
        cw, ch = int(w * s), int(h * min(0.95, s * rng.uniform(0.9, 1.1)))
        if min(cw, ch) < min_side:
            continue
        t = boxes[int(rng.integers(len(boxes)))]
        lo_x, hi_x = max(0, int(np.ceil(t[2])) - cw), min(w - cw, int(np.floor(t[0])))
        lo_y, hi_y = max(0, int(np.ceil(t[3])) - ch), min(h - ch, int(np.floor(t[1])))
        if lo_x > hi_x or lo_y > hi_y:
            continue
        x0, y0 = int(rng.integers(lo_x, hi_x + 1)), int(rng.integers(lo_y, hi_y + 1))
        kept, cut = [], False
        for b in boxes:
            inside = b[0] >= x0 and b[1] >= y0 and b[2] <= x0 + cw and b[3] <= y0 + ch
            outside = b[2] <= x0 or b[3] <= y0 or b[0] >= x0 + cw or b[1] >= y0 + ch
            if inside:
                kept.append([b[0] - x0, b[1] - y0, b[2] - x0, b[3] - y0])
            elif not outside:
                cut = True
                break
        if not cut and kept:
            return img[y0:y0 + ch, x0:x0 + cw].copy(), kept
    return None


def zoom_out(img: np.ndarray, boxes: list[list[float]], rng: np.random.Generator, min_plate: float = 7.0):
    """Shrink the picture inside a plain border (a more distant vehicle). None if a plate would get too small."""
    h, w = img.shape[:2]
    smallest = plate_height_640(boxes, w, h)
    lowest = max(0.55, min_plate / max(smallest, 1e-6))
    if lowest > 0.9:
        return None
    s = rng.uniform(lowest, 0.9)
    nw, nh = int(w * s), int(h * s)
    x0, y0 = int(rng.integers(0, w - nw + 1)), int(rng.integers(0, h - nh + 1))
    canvas = np.full_like(img, np.median(img.reshape(-1, 3), axis=0).astype(np.uint8))
    canvas[y0:y0 + nh, x0:x0 + nw] = cv2.resize(img, (nw, nh), interpolation=cv2.INTER_AREA)
    fx, fy = nw / w, nh / h
    return canvas, [[b[0] * fx + x0, b[1] * fy + y0, b[2] * fx + x0, b[3] * fy + y0] for b in boxes]


# ---- colour and quality ---------------------------------------------------------------------------------------

def gamma(img: np.ndarray, g: float) -> np.ndarray:
    lut = (np.linspace(0, 1, 256) ** g * 255).round().astype(np.uint8)
    return cv2.LUT(img, lut)


def contrast(img: np.ndarray, a: float) -> np.ndarray:
    mean = float(img.mean())
    lut = np.clip((np.arange(256) - mean) * a + mean, 0, 255).round().astype(np.uint8)
    return cv2.LUT(img, lut)


def hsv(img: np.ndarray, dh: int, sat: float, val: float) -> np.ndarray:
    x = cv2.cvtColor(img, cv2.COLOR_BGR2HSV)
    i = np.arange(256)
    x[..., 0] = cv2.LUT(x[..., 0], ((i + dh) % 180).astype(np.uint8))
    x[..., 1] = cv2.LUT(x[..., 1], np.clip(i * sat, 0, 255).astype(np.uint8))
    x[..., 2] = cv2.LUT(x[..., 2], np.clip(i * val, 0, 255).astype(np.uint8))
    return cv2.cvtColor(x, cv2.COLOR_HSV2BGR)


def readable(before: np.ndarray, after: np.ndarray, boxes: list[list[float]]) -> bool:
    """False if the change made the picture nearly black/white or flattened the detail inside a plate."""
    mean = float(after.mean())
    if (mean < 30 and mean < before.mean()) or (mean > 228 and mean > before.mean()):
        return False
    for b in boxes:
        x1, y1, x2, y2 = int(b[0]), int(b[1]), int(np.ceil(b[2])), int(np.ceil(b[3]))
        s0 = float(cv2.cvtColor(before[y1:y2, x1:x2], cv2.COLOR_BGR2GRAY).std())
        s1 = float(cv2.cvtColor(after[y1:y2, x1:x2], cv2.COLOR_BGR2GRAY).std())
        if s1 < min(0.5 * s0, 12.0):
            return False
    return True


def pick(rng: np.random.Generator, low: tuple[float, float], high: tuple[float, float]) -> float:
    """A value that is clearly below or clearly above 'unchanged'."""
    a, b = low if rng.random() < 0.5 else high
    return round(float(rng.uniform(a, b)), 3)


def colour(img, boxes, rng, kind: str):
    """Apply one colour change if it keeps the plates readable; returns (image, description or None)."""
    for _ in range(6):
        if kind == "gamma":
            g = pick(rng, (0.6, 0.85), (1.2, 1.65))
            out, text = gamma(img, g), f"gamma {g}"
        elif kind == "contrast":
            a = pick(rng, (0.65, 0.85), (1.15, 1.4))
            out, text = contrast(img, a), f"contrast {a}"
        else:
            dh, s, v = int(rng.integers(-6, 7)), round(float(rng.uniform(0.7, 1.3)), 3), pick(rng, (0.72, 0.9), (1.1, 1.28))
            out, text = hsv(img, dh, s, v), f"hsv {dh} {s} {v}"
        if readable(img, out, boxes):
            return out, text
    return img, None


def degrade(img, boxes, rng):
    """One of median blur, motion blur, sensor noise, JPEG compression, as strong as the smallest plate allows."""
    h, w = img.shape[:2]
    p = plate_height_640(boxes, w, h)
    options = ["jpeg"] + (["noise"] if p >= 10 else []) + (["median", "motion"] if p >= 14 else [])
    kind = options[int(rng.integers(len(options)))]
    if kind == "median":
        k = int(rng.choice([3, 5])) if p >= 24 else 3
        return cv2.medianBlur(img, k), f"median {k}"
    if kind == "motion":
        k = int(rng.choice([3, 5])) if p >= 32 else 3
        kernel = np.zeros((k, k), np.float32)
        angle = float(rng.uniform(-25, 25))  # mostly sideways, as for a passing vehicle
        kernel[k // 2, :] = 1.0
        kernel = cv2.warpAffine(kernel, cv2.getRotationMatrix2D((k / 2 - 0.5, k / 2 - 0.5), angle, 1.0), (k, k))
        return cv2.filter2D(img, -1, kernel / kernel.sum()), f"motion {k} {angle:.0f}deg"
    if kind == "noise":
        sigma = float(rng.uniform(3, 9 if p >= 24 else 5))
        noisy = img.astype(np.float32) + rng.normal(0, sigma, img.shape).astype(np.float32)
        return np.clip(noisy, 0, 255).astype(np.uint8), f"noise {sigma:.1f}"
    q = int(rng.integers(45 if p >= 14 else 65, 81))
    ok, buf = cv2.imencode(".jpg", img, [cv2.IMWRITE_JPEG_QUALITY, q])
    return cv2.imdecode(buf, cv2.IMREAD_COLOR), f"jpeg {q}"


def make_variant(img: np.ndarray, boxes: list[list[float]], recipe: str, rng: np.random.Generator):
    """(image, boxes, list of operations)."""
    ops: list[str] = []
    if recipe == "flip":
        img, boxes = hflip(img, boxes)
        ops.append("hflip")
        img, text = colour(img, boxes, rng, "contrast" if rng.random() < 0.5 else "gamma")
        ops += [text] if text else []
    elif recipe == "crop":
        res = safe_crop(img, boxes, rng)
        name = "crop"
        if res is None:
            res, name = zoom_out(img, boxes, rng), "zoom_out"
        if res is None:
            res, name = hflip(img, boxes), "hflip"
        img, boxes = res
        ops.append(name)
        img, text = colour(img, boxes, rng, "hsv")
        ops += [text] if text else []
    elif recipe == "quality":
        if rng.random() < 0.5:
            img, boxes = hflip(img, boxes)
            ops.append("hflip")
        ref, geometry = img, list(ops)
        for _ in range(8):  # the changes stack, so the end result is checked against the unchanged picture
            img, ops = ref, list(geometry)
            for kind in ("gamma", "contrast"):
                img, text = colour(img, boxes, rng, kind)
                ops += [text] if text else []
            img, text = degrade(img, boxes, rng)
            ops.append(text)
            if readable(ref, img, boxes):
                break
        else:
            ok, buf = cv2.imencode(".jpg", ref, [cv2.IMWRITE_JPEG_QUALITY, 75])
            img, ops = cv2.imdecode(buf, cv2.IMREAD_COLOR), geometry + ["jpeg 75"]
    else:
        raise ValueError(recipe)
    return img, boxes, ops


def seeded(seed: int, *parts: str) -> np.random.Generator:
    digest = hashlib.sha256(":".join((str(seed), *parts)).encode()).digest()
    return np.random.default_rng(int.from_bytes(digest[:8], "little"))


# ---- build ------------------------------------------------------------------------------------------------------

def read_boxes(path: Path, w: int, h: int) -> list[list[float]]:
    out = []
    for line in path.read_text().splitlines():
        if line.strip():
            _, x, y, bw, bh = map(float, line.split())
            out.append([(x - bw / 2) * w, (y - bh / 2) * h, (x + bw / 2) * w, (y + bh / 2) * h])
    return out


def label_text(boxes: list[list[float]], w: int, h: int) -> str:
    lines = []
    for b in boxes:
        x1, y1, x2, y2 = max(0.0, b[0] / w), max(0.0, b[1] / h), min(1.0, b[2] / w), min(1.0, b[3] / h)
        lines.append(f"0 {(x1 + x2) / 2:.6f} {(y1 + y2) / 2:.6f} {x2 - x1:.6f} {y2 - y1:.6f}")
    return "\n".join(lines) + "\n"


def check_base(base: Path, name: str) -> None:
    """The folder being augmented must be exactly the frozen dataset."""
    zp = ROOT / "dataset" / "frozen" / f"{name}.zip"
    with zipfile.ZipFile(zp) as z:
        inzip = {n.split("/", 1)[1]: n for n in z.namelist() if n.endswith((".jpg", ".txt"))}
        here = {p.relative_to(base).as_posix(): p for p in base.rglob("*") if p.suffix in (".jpg", ".txt")}
        if set(inzip) != set(here):
            sys.exit(f"{base} does not have the same files as {zp.name}")
        bad = [k for k, p in here.items() if z.read(inzip[k]) != p.read_bytes()]
    if bad:
        sys.exit(f"{len(bad)} files differ from {zp.name}, e.g. {bad[:3]}")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="v6")
    ap.add_argument("--tag", default="v7")
    ap.add_argument("--seed", type=int, default=42)
    a = ap.parse_args()
    base, out = PROCESSED / f"yolo_{a.base}", PROCESSED / f"yolo_{a.tag}"
    if out.exists():
        sys.exit(f"{out} already exists; remove it first")
    check_base(base, f"dataset_{a.base}")

    groups = {}
    for name in ("records_labeled.jsonl", "records_auto.jsonl"):
        for r in read_jsonl(PROCESSED / name):
            groups[r["id"]] = r["group"] or r["id"]
    train = sorted((base / "images" / "train").glob("*.jpg"))
    size = collections.Counter(groups[p.stem] for p in train)

    counts: dict[str, dict[str, int]] = {}
    for split in SPLIT_NAMES:
        (out / "images" / split).mkdir(parents=True)
        (out / "labels" / split).mkdir(parents=True)
        for img in sorted((base / "images" / split).glob("*.jpg")):
            label = base / "labels" / split / f"{img.stem}.txt"
            shutil.copyfile(img, out / "images" / split / img.name)
            shutil.copyfile(label, out / "labels" / split / label.name)
            c = counts.setdefault(split, {"images": 0, "plates": 0})
            c["images"] += 1
            c["plates"] += sum(bool(x.strip()) for x in label.read_text().splitlines())

    log: dict[str, dict] = {}
    for n, path in enumerate(train, 1):
        img = imread(path)
        h, w = img.shape[:2]
        boxes = read_boxes(base / "labels" / "train" / f"{path.stem}.txt", w, h)
        k = copies_for(size[groups[path.stem]])
        start = int(hashlib.sha1(path.stem.encode()).hexdigest(), 16) % 3  # spreads recipes when k < 3
        for recipe in sorted((RECIPES[(start + i) % 3] for i in range(k)), key=RECIPES.index):
            new, nb, ops = make_variant(img, boxes, recipe, seeded(a.seed, path.stem, recipe))
            nh, nw = new.shape[:2]
            name = f"{path.stem}__{recipe}"
            ok, buf = cv2.imencode(".jpg", new, [cv2.IMWRITE_JPEG_QUALITY, 92])
            if not ok:
                sys.exit(f"could not encode {name}")
            (out / "images" / "train" / f"{name}.jpg").write_bytes(buf.tobytes())
            (out / "labels" / "train" / f"{name}.txt").write_text(label_text(nb, nw, nh))
            log[name] = {"source": path.stem, "ops": ops, "plates": len(nb)}
            counts["train"]["images"] += 1
            counts["train"]["plates"] += len(nb)
        if n % 500 == 0:
            print(f"{n}/{len(train)}", flush=True)

    for name in ("anpr_detect.yaml", "anpr_gate_test.yaml"):
        shutil.copyfile(base / name, out / name)
    used = collections.Counter(o.split()[0] for v in log.values() for o in v["ops"])
    h = hashlib.sha256()
    for p in sorted(out.rglob("*")):
        if p.suffix in (".jpg", ".txt"):
            h.update(p.relative_to(out).as_posix().encode())
            h.update(hashlib.sha256(p.read_bytes()).digest())
    (out / "augment_log.json").write_text(json.dumps(log))
    manifest = {
        "split_version": a.base, "derived_from": f"dataset_{a.base}", "max_side": 1280, "include_auto": True,
        "counts": counts, "unwritable": [], "content_hash": h.hexdigest()[:16],
        "augmentation": {"seed": a.seed, "applied_to": "train only", "originals_in_train": len(train),
                         "augmented_in_train": len(log), "per_recipe": dict(collections.Counter(n.rsplit("__", 1)[1] for n in log)),
                         "operations": dict(used.most_common()),
                         "copies_rule": "3 per original; 2 if its group has 5-14 images; 1 if 15 or more"},
    }
    (out / "manifest.json").write_text(json.dumps(manifest, indent=1))
    print(json.dumps(manifest, indent=1))


if __name__ == "__main__":
    main()
