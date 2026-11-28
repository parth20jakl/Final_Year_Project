"""Propose tighter boxes: run the out-of-fold audit detector on an enlarged crop around each labelled box.

  python scripts/dataset/refine_boxes.py rows.json items.json out.json

rows.json: [{"n": int, "type": "U"|"L"|..., "id": str, "box": [x1,y1,x2,y2 normalised]}]
Output: {"<n>": [x1,y1,x2,y2,confidence]} for rows where a detection lies inside the label and is smaller.
Proposals only: every replacement is accepted or rejected by visual review.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from auto_annotate import iou  # noqa: E402
from common import ROOT, imread  # noqa: E402


def main() -> None:
    from ultralytics import YOLO

    rows = json.loads(Path(sys.argv[1]).read_text())
    items = {i["id"]: i for i in json.loads(Path(sys.argv[2]).read_text())}
    models = [YOLO(str(ROOT / f"runs/audit/m{k}/weights/best.pt")) for k in (0, 1)]
    fold_of = json.loads((ROOT / "runs/audit/fold_of.json").read_text())
    out = {}
    cache: dict[str, object] = {}
    for r in rows:
        if r["type"] == "E":
            continue
        path = items[r["id"]]["path"]
        if path not in cache:
            cache = {path: imread(ROOT / path)}
        img = cache[path]
        h, w = img.shape[:2]
        x1, y1, x2, y2 = r["box"][0] * w, r["box"][1] * h, r["box"][2] * w, r["box"][3] * h
        bw, bh = x2 - x1, y2 - y1
        k = fold_of.get(r["id"])
        use = models if k is None else [models[1 - k]]
        best = None
        for scale in (1.6, 3.0, 5.0):
            half_w, half_h = bw * scale / 2, max(bh * scale / 2, bw * scale / 4)
            cx, cy = (x1 + x2) / 2, (y1 + y2) / 2
            ox, oy = int(max(0, cx - half_w)), int(max(0, cy - half_h))
            crop = img[oy:int(min(h, cy + half_h)) + 1, ox:int(min(w, cx + half_w)) + 1]
            for m in use:
                for b in m.predict(crop, imgsz=320, conf=0.1, device="cpu", verbose=False)[0].boxes:
                    d = [v + (ox if i % 2 == 0 else oy) for i, v in enumerate(b.xyxy[0].tolist())]
                    inside = (max(0, min(d[2], x2) - max(d[0], x1)) * max(0, min(d[3], y2) - max(d[1], y1))
                              / max((d[2] - d[0]) * (d[3] - d[1]), 1))
                    ratio = (d[2] - d[0]) * (d[3] - d[1]) / max(bw * bh, 1)
                    if inside >= 0.8 and 0.3 <= ratio <= 1.05 and iou(d, [x1, y1, x2, y2]) >= 0.3:
                        c = float(b.conf[0])
                        if best is None or c > best[4]:
                            best = [d[0] / w, d[1] / h, d[2] / w, d[3] / h, c]
        if best:
            out[str(r["n"])] = [round(v, 5) for v in best]
    Path(sys.argv[3]).write_text(json.dumps(out))
    n = sum(r["type"] != "E" for r in rows)
    print(f"refinements proposed for {len(out)} of {n} boxes")


if __name__ == "__main__":
    main()
