"""Build the final records and the leakage-safe split (v6) from the reviewed annotations. Safe to run again.

Inputs: records_labeled.jsonl, records_auto.jsonl, split_v5.json, dataset/annotations/review_v6.json,
dataset/dataset_extra (images, YOLO labels, manifest_synced.csv),
dataset/ThirdPass_Candidate_Annotations/images (owner gate photos).

Preprocessing done here: sideways images rotated upright; every image decoded and checked; boxes clipped to the
image, boxes under 3 px dropped, doubled boxes (IoU > 0.8) merged. export_yolo.py then writes upright 8-bit JPEGs
without metadata, long side <= 1280.

Split rules
  * gate photos -> test_gate (never used for training or model selection).
  * downloaded / auto-labelled sources -> train only.
  * a group (same plate text, video, duplicate or look-alike) is never divided between splits; a group holding any
    train-only image goes to train.

  python scripts/dataset/build_final.py
then
  python scripts/dataset/export_yolo.py --split v6 --include-auto --tag v6
  python scripts/dataset/qc.py --root dataset/processed/yolo_v6
  python scripts/dataset/freeze.py --tag v6 --name dataset_v6
"""
from __future__ import annotations

import collections
import csv
import hashlib
import json
import random
import shutil
import sys
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).parent))
from auto_annotate import iou  # noqa: E402
from common import ANNOT, PROCESSED, REPORTS, ROOT, SPLITS, Record, dhash, imread, oriented_size, read_jsonl, write_jsonl  # noqa: E402
from dataclasses import asdict  # noqa: E402
from split import popcount64  # noqa: E402

EXTRA = ROOT / "dataset" / "dataset_extra"
GATE = ROOT / "dataset" / "ThirdPass_Candidate_Annotations" / "images"
EVAL_SOURCES = {"archive3_video_frames", "archive4_google_images", "archive4_video_images", "archive4_statewise_olx",
                "datacluster_indian_sample"}
GATE_SOURCE = "owner_gate_photos"
SEED = 42


def backup(path: Path) -> None:
    b = path.with_suffix(path.suffix + ".bak_pre_v6")
    if not b.exists():
        shutil.copy2(path, b)


def rotate_sideways(ids: list[str]) -> int:
    """Rotate the listed extra images 90 degrees clockwise (only while they are still wider than tall)."""
    manifest = EXTRA / "manifest_synced.csv"
    rows = list(csv.DictReader(manifest.open(encoding="utf-8", newline="")))
    n = 0
    for r in rows:
        if r["id"] not in ids:
            continue
        path = EXTRA / "images" / "train" / f"{r['id']}.jpg"
        with Image.open(path) as im:
            if im.width <= im.height:
                continue
            turned = im.convert("RGB").transpose(Image.Transpose.ROTATE_270)
        turned.save(path, quality=95)
        r["sha256"] = hashlib.sha256(path.read_bytes()).hexdigest()
        r["dhash"] = dhash(imread(path))
        n += 1
    if n:
        with manifest.open("w", encoding="utf-8", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(rows[0]))
            w.writeheader()
            w.writerows(rows)
    return n


def make_record(i: str, path: Path, source: str, licence: str, boxes: list[list[float]] | None = None) -> dict:
    w, h, _ = oriented_size(path)
    if boxes is None:  # YOLO label file next to the extra image
        boxes = []
        for line in (EXTRA / "labels" / "train" / f"{i}.txt").read_text().splitlines():
            if line.strip():
                _, xc, yc, bw, bh = map(float, line.split())
                boxes.append([(xc - bw / 2) * w, (yc - bh / 2) * h, (xc + bw / 2) * w, (yc + bh / 2) * h])
    return asdict(Record(id=i, path=path.relative_to(ROOT).as_posix(), source=source, license=licence, width=w,
                         height=h, boxes=boxes, plate_texts=[""] * len(boxes), group=i, dhash=dhash(imread(path))))


def clean_boxes(r: dict, stats: collections.Counter) -> None:
    w, h = r["width"], r["height"]
    texts = (r["plate_texts"] + [""] * len(r["boxes"]))[: len(r["boxes"])]
    out: list[tuple[list[float], str]] = []
    scale = min(1.0, 1280 / max(w, h))
    for b, t in zip(r["boxes"], texts):
        c = [max(0.0, min(b[0], w)), max(0.0, min(b[1], h)), max(0.0, min(b[2], w)), max(0.0, min(b[3], h))]
        if any(abs(x - y) > 0.5 for x, y in zip(b, c)):
            stats["boxes_clipped_to_image"] += 1
        if (c[2] - c[0]) * scale < 3 or (c[3] - c[1]) * scale < 3:
            stats["boxes_dropped_under_3px"] += 1
            continue
        if any(iou(c, q) > 0.8 for q, _ in out):
            stats["doubled_boxes_merged"] += 1
            continue
        out.append(([round(v, 2) for v in c], t))
    r["boxes"] = [b for b, _ in out]
    r["plate_texts"] = [t for _, t in out]


def main() -> None:
    review = json.loads((ANNOT / "review_v6.json").read_text(encoding="utf-8"))
    v5 = json.loads((SPLITS / "split_v5.json").read_text())["split"]
    stats: collections.Counter = collections.Counter()
    rotate_sideways(review["rotate_cw_90"])
    stats["sideways_images_stored_upright"] = len(review["rotate_cw_90"])

    paths = {n: PROCESSED / f"records_{n}.jsonl" for n in ("labeled", "auto")}
    tables = {n: read_jsonl(p) for n, p in paths.items()}
    for p in paths.values():
        backup(p)

    # owner's extra folder and gate photos
    new: list[dict] = []
    with (EXTRA / "manifest_synced.csv").open(encoding="utf-8", newline="") as f:
        manifest = {r["id"]: r for r in csv.DictReader(f)}
    for img in sorted((EXTRA / "images" / "train").glob("*.jpg")):
        m = manifest[img.stem]
        new.append(make_record(img.stem, img, m["source_set"], m["licence"]))
    for key, g in sorted(review["gate"].items()):
        path = ROOT / g["path"]
        i = "gate_" + hashlib.sha1(key.encode()).hexdigest()[:10]
        rec = make_record(i, path, GATE_SOURCE, "owner-collected; not for redistribution", [list(b) for b in g["boxes"]])
        rec["extra"] = {"original_name": path.name}
        new.append(rec)
        review["groups"][i] = i
    new_ids = {r["id"] for r in new}
    tables["labeled"] = [r for r in tables["labeled"] if r["id"] not in new_ids] + new

    # reviewed boxes
    rec_path = ANNOT / "recognition_manual.jsonl"
    recognition = read_jsonl(rec_path)
    backup(rec_path)
    changed: dict[str, list] = {}
    for rows in tables.values():
        for r in rows:
            fix = review["boxes"].get(r["id"])
            if fix:
                w, h = r["width"], r["height"]
                boxes = [[b[0] * w, b[1] * h, b[2] * w, b[3] * h] for b in fix["boxes"]]
                texts = []
                for b in boxes:
                    best = max(zip(r["boxes"], r["plate_texts"]), key=lambda p: iou(b, p[0]), default=(None, ""))
                    texts.append(best[1] if best[0] is not None and iou(b, best[0]) >= 0.3 else "")
                r["boxes"], r["plate_texts"] = boxes, texts
                r["extra"]["review_v6"] = True
                if r.get("label_source") in ("auto_accepted", "review_pending"):
                    r["label_source"] = "auto_reviewed"
                changed[r["id"]] = boxes
            clean_boxes(r, stats)
    kept_rows = []
    for x in recognition:
        if x["image_id"] in changed:
            best = max(changed[x["image_id"]], key=lambda b: iou(b, x["bbox"]), default=None)
            if best is None or iou(best, x["bbox"]) < 0.3:
                stats["recognition_rows_removed"] += 1
                continue
            x["bbox"] = [round(v, 2) for v in best]
        kept_rows.append(x)

    # which images are in v6
    use: dict[str, dict] = {}
    for name, rows in tables.items():
        for r in rows:
            i = r["id"]
            if r["extra"].get("excluded") or not r["boxes"]:
                continue
            if name == "auto" and r["label_source"] not in ("auto_accepted", "auto_reviewed"):
                continue
            if i in new_ids or v5.get(i) in ("train", "val", "test", "pool"):
                use[i] = r
    unreadable = [i for i, r in use.items() if imread(ROOT / r["path"]) is None]
    if unreadable:
        sys.exit(f"unreadable images: {unreadable[:5]}")

    # groups: reviewed look-alike groups plus a final perceptual-hash pass on the pixels as exported
    ids = sorted(use)
    parent: dict[str, str] = {}

    def find(a: str) -> str:
        parent.setdefault(a, a)
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a

    for i in ids:
        parent[find(i)] = find(review["groups"].get(i, i))
    hashes = []
    for i in ids:
        img = imread(ROOT / use[i]["path"])
        s = min(1.0, 1280 / max(img.shape[:2]))
        if s < 1.0:
            img = cv2.resize(img, (round(img.shape[1] * s), round(img.shape[0] * s)), interpolation=cv2.INTER_AREA)
        ok, buf = cv2.imencode(".jpg", img, [cv2.IMWRITE_JPEG_QUALITY, 92])
        hashes.append(int(dhash(cv2.imdecode(buf, cv2.IMREAD_COLOR)), 16))
    h = np.array(hashes, dtype=np.uint64)
    for a in range(len(ids) - 1):
        for k in np.nonzero(popcount64(h[a + 1:] ^ h[a]) <= 4)[0]:
            parent[find(ids[a])] = find(ids[a + 1 + int(k)])
    groups: dict[str, list[str]] = collections.defaultdict(list)
    for i in ids:
        groups[find(i)].append(i)

    split: dict[str, str] = {}
    eval_groups: list[list[str]] = []
    for g, members in sorted(groups.items()):
        gate = [i for i in members if use[i]["source"] == GATE_SOURCE]
        rest = [i for i in members if i not in gate]
        for i in gate:
            split[i] = "test_gate"
        if gate and rest:  # a look-alike of a gate photo must not be trained on
            for i in rest:
                split[i] = "excluded"
            stats["excluded_as_lookalike_of_gate_photo"] += len(rest)
            continue
        if not rest:
            continue
        if any(use[i]["source"] not in EVAL_SOURCES for i in rest):
            for i in rest:
                split[i] = "train"
            continue
        votes = collections.Counter(v5.get(i, "train") for i in rest)
        # keep earlier test material in test (it includes a whole gate-style video), else follow the majority
        top = "test" if votes["test"] >= 0.4 * len(rest) else max(("test", "val", "train"), key=lambda s: votes[s])
        for i in rest:
            split[i] = top
        eval_groups.append(rest)

    # keep val and test at about 15 % each of the evaluation-eligible images
    total = sum(len(g) for g in eval_groups)
    rng = random.Random(SEED)
    movable = [g for g in eval_groups if split[g[0]] == "train" and len(g) <= 4]
    rng.shuffle(movable)
    for name in ("test", "val"):
        while movable and sum(split[i] == name for g in eval_groups for i in g) < round(0.15 * total):
            for i in movable.pop():
                split[i] = name
                stats[f"moved_train_to_{name}"] += 1

    for r_name, rows in tables.items():
        for r in rows:
            if r["id"] in use:
                r["group"] = find(r["id"])
        write_jsonl(paths[r_name], rows)
    write_jsonl(rec_path, kept_rows)
    crossing = [g for g, m in groups.items() if len({split[i] for i in m} - {"excluded", "test_gate"}) > 1]
    assert not crossing, f"groups divided between splits: {crossing[:5]}"
    full = {i: "excluded" for i in v5}
    full.update(split)
    counts = collections.Counter(split.values())
    by_source = {s: dict(collections.Counter(use[i]["source"] for i in split if split[i] == s)) for s in sorted(counts)}
    (SPLITS / "split_v6.json").write_text(json.dumps(
        {"version": "v6", "parent": "v5", "seed": SEED, "split": full,
         "stats": {"by_split": dict(counts), "by_source": by_source, "groups": len(groups), "leaky_groups": 0},
         "note": "final: duplicates removed, labels reviewed, extra data and gate photos added (2026-11-29)"}, indent=1))

    gray = [cv2.cvtColor(imread(ROOT / use[i]["path"]), cv2.COLOR_BGR2GRAY) for i in ids if split[i] != "excluded"]
    bright = [float(g.mean()) for g in gray]
    report = {"images": len(gray), "boxes": sum(len(use[i]["boxes"]) for i in ids if split[i] != "excluded"),
              "changes": dict(stats), "brightness_mean_p5_p50_p95": [round(float(v), 1) for v in np.percentile(bright, (5, 50, 95))],
              "dark_images_mean_below_60": int(sum(b < 60 for b in bright)),
              "export": "upright 8-bit BGR JPEG, quality 92, long side <= 1280, no metadata; no offline augmentation, "
                        "colour change or letterboxing (done identically at train and inference time)"}
    (REPORTS / "preprocessing_v6.json").write_text(json.dumps(report, indent=1))
    print(json.dumps({"split": dict(counts), "by_source": by_source, **report}, indent=1))


if __name__ == "__main__":
    main()
