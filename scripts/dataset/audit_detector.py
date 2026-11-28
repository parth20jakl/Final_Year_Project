"""Out-of-fold audit detectors: two small plate detectors, each trained on one half of a YOLO export and run on
the other half (and on new images), so that a model never judges an image it was trained on.

  python scripts/dataset/audit_detector.py folds --root dataset/processed/yolo_v6
  python scripts/dataset/audit_detector.py train --fold 0
  python scripts/dataset/audit_detector.py train --fold 1

Writes runs/audit/fold_<k>.txt (training image lists), fold_of.json (image id -> fold) and weights under
runs/audit/m<k>/. Near-duplicate and same-group images always share a fold. Needs the GPU environment.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from common import PROCESSED, ROOT, read_jsonl  # noqa: E402

OUT = ROOT / "runs" / "audit"


def folds(root: str) -> None:
    base = ROOT / root
    groups = {}
    for name in ("records_labeled.jsonl", "records_auto.jsonl"):
        for r in read_jsonl(PROCESSED / name):
            groups[r["id"]] = r["group"] or r["id"]
    fold_of, lists = {}, {0: [], 1: []}
    for split in ("train", "val", "test"):
        for p in sorted((base / "images" / split).glob("*.jpg")):
            k = int(hashlib.sha1(groups.get(p.stem, p.stem).encode()).hexdigest(), 16) % 2
            fold_of[p.stem] = k
            lists[k].append(p.resolve().as_posix())
    OUT.mkdir(parents=True, exist_ok=True)
    for k, files in lists.items():
        (OUT / f"fold_{k}.txt").write_text("\n".join(files) + "\n", encoding="utf-8")
        monitor = lists[1 - k][::20]
        (OUT / f"monitor_{k}.txt").write_text("\n".join(monitor) + "\n", encoding="utf-8")
        (OUT / f"fold_{k}.yaml").write_text(
            f"train: {(OUT / f'fold_{k}.txt').as_posix()}\nval: {(OUT / f'monitor_{k}.txt').as_posix()}\n"
            "names:\n  0: license_plate\n", encoding="utf-8")
    (OUT / "fold_of.json").write_text(json.dumps(fold_of))
    print({k: len(v) for k, v in lists.items()})


def train(fold: int, epochs: int, batch: int) -> None:
    from ultralytics import YOLO

    model = YOLO(str(ROOT / "weights" / "yolo11n.pt"))
    model.train(data=str(OUT / f"fold_{fold}.yaml"), epochs=epochs, imgsz=640, batch=batch, workers=1, device=0,
                project=str(OUT), name=f"m{fold}", exist_ok=True, seed=42, cache=False, plots=False, patience=100,
                close_mosaic=3)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["folds", "train"])
    ap.add_argument("--root", default="dataset/processed/yolo_v6")
    ap.add_argument("--fold", type=int, default=0)
    ap.add_argument("--epochs", type=int, default=16)
    ap.add_argument("--batch", type=int, default=8)
    a = ap.parse_args()
    if a.cmd == "folds":
        folds(a.root)
    else:
        train(a.fold, a.epochs, a.batch)


if __name__ == "__main__":
    main()
