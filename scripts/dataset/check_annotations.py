"""Check the annotation of EVERY image in a dataset zip (what Colab and the smoke test actually load).

  python scripts/dataset/check_annotations.py dataset/frozen/dataset_v7.zip

For each image: it decodes, has a label file with at least one plate, every line is "0 xc yc w h" inside the image,
boxes are at least 2 px and not doubled. For augmented images ("<id>__<recipe>") the boxes are also recomputed
from the original image and the augmentation seed and must match what is stored. Exit code 1 on any problem.
"""
from __future__ import annotations

import collections
import json
import sys
import zipfile
from pathlib import Path

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
from augment import label_text, make_variant, seeded  # noqa: E402
from auto_annotate import iou  # noqa: E402
from common import REPORTS  # noqa: E402


def main() -> None:
    zp = Path(sys.argv[1])
    with zipfile.ZipFile(zp) as z:
        names = z.namelist()
        root = names[0].split("/")[0]
        images = {n.rsplit(".", 1)[0].replace(f"{root}/images/", ""): n for n in names if n.startswith(f"{root}/images/")
                  and n.endswith(".jpg")}
        labels = {n.rsplit(".", 1)[0].replace(f"{root}/labels/", ""): n for n in names if n.startswith(f"{root}/labels/")
                  and n.endswith(".txt")}
        manifest = json.loads(z.read(f"{root}/manifest.json"))
        seed = manifest.get("augmentation", {}).get("seed", 42)

        problems: dict[str, list[str]] = collections.defaultdict(list)
        for key in sorted(set(images) - set(labels)):
            problems["image_without_label_file"].append(key)
        for key in sorted(set(labels) - set(images)):
            problems["label_file_without_image"].append(key)

        def load(key: str):
            img = cv2.imdecode(np.frombuffer(z.read(images[key]), np.uint8), cv2.IMREAD_COLOR)
            return img, z.read(labels[key]).decode()

        stats: dict[str, collections.Counter] = collections.defaultdict(collections.Counter)
        rechecked = 0
        for n, key in enumerate(sorted(set(images) & set(labels)), 1):
            split, name = key.split("/")
            img, text = load(key)
            if img is None:
                problems["unreadable_image"].append(key)
                continue
            h, w = img.shape[:2]
            boxes = []
            for line in text.splitlines():
                if not line.strip():
                    continue
                parts = line.split()
                try:
                    cls, xc, yc, bw, bh = int(parts[0]), *map(float, parts[1:])
                except (ValueError, TypeError):
                    problems["malformed_line"].append(key)
                    continue
                if cls != 0:
                    problems["wrong_class"].append(key)
                b = [(xc - bw / 2) * w, (yc - bh / 2) * h, (xc + bw / 2) * w, (yc + bh / 2) * h]
                if b[0] < -0.5 or b[1] < -0.5 or b[2] > w + 0.5 or b[3] > h + 0.5 or bw <= 0 or bh <= 0:
                    problems["box_outside_image"].append(key)
                if b[2] - b[0] < 2 or b[3] - b[1] < 2:
                    problems["box_under_2px"].append(key)
                if any(iou(b, q) > 0.8 for q in boxes):
                    problems["doubled_box"].append(key)
                boxes.append(b)
            if not boxes:
                problems["image_without_plate_box"].append(key)
            stats[split].update(images=1, plates=len(boxes))
            if "__" in name:
                source, recipe = name.rsplit("__", 1)
                original, source_text = load(f"{split}/{source}")
                oh, ow = original.shape[:2]
                src = []
                for line in source_text.splitlines():
                    if line.strip():
                        _, xc, yc, bw, bh = map(float, line.split())
                        src.append([(xc - bw / 2) * ow, (yc - bh / 2) * oh, (xc + bw / 2) * ow, (yc + bh / 2) * oh])
                new, new_boxes, _ = make_variant(original, src, recipe, seeded(seed, source, recipe))
                if new.shape != img.shape or label_text(new_boxes, new.shape[1], new.shape[0]) != text.replace("\r", ""):
                    problems["augmented_label_does_not_match_transform"].append(key)
                rechecked += 1
            if n % 2000 == 0:
                print(f"{n} checked", flush=True)

    report = {
        "dataset": zp.name, "images_checked": sum(s["images"] for s in stats.values()),
        "plates": sum(s["plates"] for s in stats.values()), "by_split": {k: dict(v) for k, v in stats.items()},
        "augmented_labels_recomputed": rechecked,
        "problems": {k: len(v) for k, v in problems.items()}, "examples": {k: v[:10] for k, v in problems.items()},
    }
    (REPORTS / f"annotation_check_{zp.stem}.json").write_text(json.dumps(report, indent=1))
    print(json.dumps(report, indent=1))
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
