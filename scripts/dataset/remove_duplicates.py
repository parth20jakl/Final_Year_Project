"""Permanently delete images that duplicate another image which is kept.

Input: dataset/annotations/duplicates_v6.json  {"<removed id>": {"duplicate_of": "<kept id>", "why": "..."}}

Deletes, for every removed id: the source image and its VOC/YOLO annotation file, its copy in
dataset/archive_dataset and in dataset/processed/yolo_v5. Removes its records; a typed plate text moves to the kept
image when that image has one box and no text. Nothing is deleted unless the kept twin exists and no kept record
uses the same file.

  python scripts/dataset/remove_duplicates.py            # dry run
  python scripts/dataset/remove_duplicates.py --apply    # delete (not reversible)
  add --skip-export to leave the dataset/processed/yolo_v5 copies alone

Log: dataset/reports/removed_duplicates_log.json (paths, sha256, twin, boxes, texts).
"""
from __future__ import annotations

import argparse
import collections
import csv
import hashlib
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from common import ANNOT, PROCESSED, REPORTS, ROOT, long_path, read_jsonl, write_jsonl  # noqa: E402

RECORD_FILES = ("records_labeled.jsonl", "records_auto.jsonl", "records_unlabeled.jsonl")
EXTRA = ROOT / "dataset" / "dataset_extra"
EXPORT = PROCESSED / "yolo_v5"
CURATED = ROOT / "dataset" / "archive_dataset"


def exists(p: Path) -> bool:
    return Path(long_path(p)).exists()


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apply", action="store_true")
    ap.add_argument("--skip-export", action="store_true", help="leave the yolo_v5 copies (removed with that folder later)")
    a = ap.parse_args()
    dups: dict[str, dict] = json.loads((ANNOT / "duplicates_v6.json").read_text(encoding="utf-8"))
    tables = {n: read_jsonl(PROCESSED / n) for n in RECORD_FILES}
    by_id: dict[str, list[dict]] = collections.defaultdict(list)
    for rows in tables.values():
        for r in rows:
            by_id[r["id"]].append(r)

    def source_path(i: str) -> Path:
        if i in by_id:
            return ROOT / by_id[i][0]["path"]
        return EXTRA / "images" / "train" / f"{i}.jpg"

    chained = [i for i, d in dups.items() if d["duplicate_of"] in dups]
    if chained:
        sys.exit(f"a kept twin is itself listed for removal: {chained[:5]}")
    lost = [i for i, d in dups.items() if not exists(source_path(d["duplicate_of"]))]
    if lost:
        sys.exit(f"kept twin is missing for: {lost[:5]}")
    doomed_paths = {source_path(i).resolve() for i in dups}
    kept_paths = {(ROOT / r["path"]).resolve() for rows in tables.values() for r in rows if r["id"] not in dups}
    shared = doomed_paths & kept_paths
    if shared:
        sys.exit(f"a kept record uses a file marked for removal: {sorted(map(str, shared))[:5]}")

    curated: dict[str, list[str]] = {}
    manifest = CURATED / "manifest.csv"
    manifest_rows = list(csv.reader(manifest.open(encoding="utf-8", newline=""))) if manifest.exists() else []
    for row in manifest_rows[1:]:
        curated[row[0].lower()] = row[2:4]

    plan: dict[str, list[Path]] = {}
    for i in dups:
        img = source_path(i)
        files = [img]
        if i in by_id:
            files.append(img.with_suffix(".xml"))
            if by_id[i][0]["source"].startswith("rf_"):
                files.append(img.parent.parent / "labels" / f"{img.stem}.txt")
            elif img.parts[-3:-2] == ("archive (3)",) or "archive (3)" in img.parts:
                files.append(img.with_suffix(".txt"))
            for c in curated.get(by_id[i][0]["path"].lower(), []):
                if c:
                    files.append(ROOT / c)
        else:
            files.append(EXTRA / "labels" / "train" / f"{i}.txt")
        for split in () if a.skip_export else ("train", "val", "test"):
            files += [EXPORT / "images" / split / f"{i}.jpg", EXPORT / "labels" / split / f"{i}.txt"]
        plan[i] = [f for f in files if exists(f)]
        for f in plan[i]:
            if not f.resolve().is_relative_to(ROOT / "dataset") and not f.relative_to(ROOT).parts[0].startswith("archive ("):
                sys.exit(f"refusing to delete outside the data folders: {f}")

    rec_path = ANNOT / "recognition_manual.jsonl"
    rec = read_jsonl(rec_path)
    have_text = {x["image_id"] for x in rec}
    moved = 0
    for x in list(rec):
        i = x["image_id"]
        if i not in dups:
            continue
        twin = dups[i]["duplicate_of"]
        if twin in by_id and twin not in have_text and len(by_id[twin][0]["boxes"]) == 1:
            rec.append({**x, "image_id": twin, "bbox": by_id[twin][0]["boxes"][0], "label_source": "from_duplicate"})
            have_text.add(twin)
            moved += 1

    total = sum(len(v) for v in plan.values())
    mb = sum(Path(long_path(f)).stat().st_size for v in plan.values() for f in v) / 1e6
    print(json.dumps({"duplicate_images": len(dups), "files_to_delete": total, "mb": round(mb, 1),
                      "plate_texts_moved_to_twin": moved, "applied": a.apply,
                      "reasons": dict(collections.Counter(d["why"] for d in dups.values()))}, indent=1))
    if not a.apply:
        return

    log = {}
    for i, files in plan.items():
        entry = {**dups[i], "files": []}
        for f in files:
            data = Path(long_path(f)).read_bytes()
            entry["files"].append({"path": f.relative_to(ROOT).as_posix(), "sha256": hashlib.sha256(data).hexdigest()})
        lab = EXTRA / "labels" / "train" / f"{i}.txt"
        if i in by_id:
            r = max(by_id[i], key=lambda r: len(r["boxes"]))
            entry["boxes_xyxy"], entry["size"], entry["plate_texts"] = r["boxes"], [r["width"], r["height"]], r["plate_texts"]
        elif exists(lab):
            entry["boxes_yolo"] = lab.read_text().splitlines()
        log[i] = entry
    (REPORTS / "removed_duplicates_log.json").write_text(json.dumps(log, indent=1), encoding="utf-8")
    for files in plan.values():
        for f in files:
            if exists(f):
                Path(long_path(f)).unlink()
    for name, rows in tables.items():
        write_jsonl(PROCESSED / name, [r for r in rows if r["id"] not in dups])
    write_jsonl(rec_path, [x for x in rec if x["image_id"] not in dups])
    if manifest_rows:
        gone = {by_id[i][0]["path"].lower() for i in dups if i in by_id}
        with manifest.open("w", encoding="utf-8", newline="") as fh:
            csv.writer(fh).writerows([manifest_rows[0]] + [r for r in manifest_rows[1:] if r[0].lower() not in gone])
    left = [str(f) for v in plan.values() for f in v if exists(f)]
    print("done; files still present:", len(left))


if __name__ == "__main__":
    main()
