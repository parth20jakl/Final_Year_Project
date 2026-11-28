"""Remove files that the final dataset (v6) no longer needs.

  python scripts/dataset/cleanup_superseded.py            # dry run: list and size
  python scripts/dataset/cleanup_superseded.py --apply    # delete (not reversible)

Refuses to run unless the v6 zip matches its checksum and every v6 source image exists.
Never deletes: source images used by any record, the v6 export and zip, training weights, or logs.
Log: dataset/reports/cleanup_v6_log.json
"""
from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from common import ANNOT, PROCESSED, REPORTS, ROOT, SPLITS, long_path, read_jsonl, write_jsonl  # noqa: E402

DATA = ROOT / "dataset"
SUPERSEDED = [
    "dataset/processed/yolo_v4", "dataset/processed/yolo_v5",
    "dataset/frozen/dataset_v4.zip", "dataset/frozen/dataset_v5.zip",
    # unverified Haar-cascade candidates that came with the gate photos (replaced by review_v6.json)
    "dataset/ThirdPass_Candidate_Annotations/labels", "dataset/ThirdPass_Candidate_Annotations/previews",
    "dataset/ThirdPass_Candidate_Annotations/contact_sheet.jpg",
    "dataset/ThirdPass_Candidate_Annotations/annotation_report.csv",
    "dataset/ThirdPass_Candidate_Annotations/README.txt",
    # superseded by manifest_synced.csv / unused
    "dataset/dataset_extra/manifest.csv", "dataset/dataset_extra/data.yaml", "dataset/dataset_extra/labels/train.cache",
    # YOLO-World output of the earlier, pre-deduplication run (replaced by v6_detections.json)
    "dataset/annotations/yoloworld/detections.jsonl", "dataset/annotations/yoloworld/labels",
    # review-only models and downloadable annotation weights (fetched again automatically if needed)
    "runs/audit", "weights/yolov8l-worldv2.pt", "weights/yolov8x-worldv2.pt", "weights/clip",
    "scripts/dataset/__pycache__", "tests/__pycache__",
]


def exists(p: Path) -> bool:
    return Path(long_path(p)).exists()


def size(p: Path) -> int:
    if p.is_file():
        return p.stat().st_size
    return sum(Path(long_path(f)).stat().st_size for f in p.rglob("*") if f.is_file())


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apply", action="store_true")
    a = ap.parse_args()

    zp = DATA / "frozen" / "dataset_v6.zip"
    want = (DATA / "frozen" / "dataset_v6.sha256").read_text().split()[0]
    h = hashlib.sha256()
    with zp.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    if h.hexdigest() != want:
        sys.exit("dataset_v6.zip does not match its checksum")
    tables = {n: read_jsonl(PROCESSED / f"records_{n}.jsonl") for n in ("labeled", "auto", "unlabeled")}
    split = json.loads((SPLITS / "split_v6.json").read_text())["split"]
    used = {r["path"] for rows in tables.values() for r in rows if split.get(r["id"]) in ("train", "val", "test", "test_gate")}
    gone = [p for p in used if not exists(ROOT / p)]
    if gone:
        sys.exit(f"v6 source images missing: {gone[:5]}")

    targets = [ROOT / t for t in SUPERSEDED if exists(ROOT / t)]
    for folder in (PROCESSED, ANNOT, SPLITS):
        targets += sorted(folder.glob("*.bak_*"))

    # downloaded images that never entered any record (dropped at ingest as duplicates or without a plate box)
    referenced = {str((ROOT / r["path"]).resolve()).lower() for rows in tables.values() for r in rows}
    orphans: list[Path] = []
    for img in (DATA / "raw" / "external" / "roboflow").rglob("*"):
        if img.suffix.lower() in (".jpg", ".jpeg", ".png") and str(img.resolve()).lower() not in referenced:
            orphans.append(img)
            label = img.parent.parent / "labels" / f"{img.stem}.txt"
            if exists(label):
                orphans.append(label)

    stale = {r["id"] for r in tables["unlabeled"] if not exists(ROOT / r["path"])}
    protected = {str((ROOT / p).resolve()).lower() for p in used}
    for t in targets + orphans:
        r = t.resolve()
        if not r.is_relative_to(ROOT) or r == ROOT or r == DATA:
            sys.exit(f"refusing to delete: {t}")
        if str(r).lower() in protected or (t.is_dir() and any(p.startswith(str(r).lower() + "\\") for p in protected)):
            sys.exit(f"refusing to delete, holds a v6 source image: {t}")

    listing = {t.relative_to(ROOT).as_posix(): round(size(t) / 1e6, 2) for t in targets}
    summary = {"applied": a.apply, "items": listing, "items_mb": round(sum(listing.values()), 1),
               "unused_downloaded_files": len(orphans), "unused_downloaded_mb": round(sum(map(size, orphans)) / 1e6, 1),
               "records_without_a_file_removed": len(stale)}
    print(json.dumps(summary, indent=1))
    if not a.apply:
        return
    for t in targets:
        if t.is_dir():
            shutil.rmtree(long_path(t))
        else:
            Path(long_path(t)).unlink()
    for f in orphans:
        Path(long_path(f)).unlink()
    write_jsonl(PROCESSED / "records_unlabeled.jsonl", [r for r in tables["unlabeled"] if r["id"] not in stale])
    summary["unused_downloaded_list"] = [f.relative_to(ROOT).as_posix() for f in orphans]
    summary["records_removed_ids"] = sorted(stale)
    (REPORTS / "cleanup_v6_log.json").write_text(json.dumps(summary, indent=1))
    print("still present:", sum(exists(t) for t in targets + orphans),
          "| v6 source images missing:", sum(not exists(ROOT / p) for p in used))


if __name__ == "__main__":
    main()
