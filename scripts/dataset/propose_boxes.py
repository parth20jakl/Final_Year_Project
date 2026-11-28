"""Second opinions on every label: plate boxes proposed by the out-of-fold audit detectors and by YOLO-World.

  python scripts/dataset/propose_boxes.py items.json out.json --stage audit
  python scripts/dataset/propose_boxes.py items.json out.json --stage world

items.json: [{"id": ..., "path": "<repo-relative image>", ...}]. Boxes are stored as normalised
[x1, y1, x2, y2, confidence] in the EXIF-oriented frame. Re-running skips finished images. Needs the GPU
environment, runs/audit (audit_detector.py) and runs the two stages separately to fit a 4 GB card.
"""
from __future__ import annotations

import argparse
import json
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from auto_annotate import iou  # noqa: E402
from common import ANNOT, ROOT, imread  # noqa: E402


def normalise(dets: list[list[float]], w: int, h: int) -> list[list[float]]:
    return [[round(d[0] / w, 5), round(d[1] / h, 5), round(d[2] / w, 5), round(d[3] / h, 5), round(d[4], 4)] for d in dets]


def merge(dets: list[list[float]]) -> list[list[float]]:
    out: list[list[float]] = []
    for d in sorted(dets, key=lambda d: -d[4]):
        if all(iou(d[:4], q[:4]) < 0.5 for q in out):
            out.append(d)
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("items")
    ap.add_argument("out")
    ap.add_argument("--stage", choices=["audit", "world"], required=True)
    a = ap.parse_args()
    items = json.loads(Path(a.items).read_text(encoding="utf-8"))
    out = Path(a.out)
    res: dict[str, dict] = json.loads(out.read_text()) if out.exists() else {}

    if a.stage == "audit":
        from ultralytics import YOLO

        models = [YOLO(str(ROOT / f"runs/audit/m{k}/weights/best.pt")) for k in (0, 1)]
        fold_of = json.loads((ROOT / "runs/audit/fold_of.json").read_text())
    else:
        from yoloworld_annotate import Finder, select

        best = json.loads((ANNOT / "yoloworld" / "tuning_val.json").read_text())["best"]
        finder = Finder(best["weights"], "0")

    t0, done = time.time(), 0
    for it in items:
        if a.stage in res.get(it["id"], {}):
            continue
        img = imread(ROOT / it["path"])
        h, w = img.shape[:2]
        if a.stage == "audit":
            k = fold_of.get(it["id"])
            use = models if k is None else [models[1 - k]]  # never the model that trained on this image
            sizes = (640, 1280) if k is None and max(h, w) > 900 else (640,)
            dets = []
            for m in use:
                for size in sizes:
                    r = m.predict(img, imgsz=size, conf=0.1, iou=0.5, device="0", verbose=False)[0]
                    dets += [[*b.xyxy[0].tolist(), float(b.conf[0])] for b in r.boxes]
            dets = merge(dets)
        else:
            dets = select(finder.candidates(img, best["imgsz"]), best["conf"], best["topk"])
        res.setdefault(it["id"], {})[a.stage] = normalise(dets, w, h)
        done += 1
        if done % 250 == 0:
            out.write_text(json.dumps(res))
            print(f"{done} done, {(time.time() - t0) / 60:.1f} min", flush=True)
    out.write_text(json.dumps(res))
    print(f"stage {a.stage}: {done} new, {len(res)} total")


if __name__ == "__main__":
    main()
