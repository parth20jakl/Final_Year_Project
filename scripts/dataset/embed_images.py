"""CLIP image embeddings (L2-normalised) for a list of images, used to find cropped / recoloured duplicates
and the same vehicle appearing in two splits. Needs the GPU environment.

  python scripts/dataset/embed_images.py items.json out.npy
items.json: [{"path": "<repo-relative image path>", ...}, ...]
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps

sys.path.insert(0, str(Path(__file__).parent))
from common import ROOT, long_path  # noqa: E402


def main() -> None:
    import clip
    import torch

    items = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    device = "cuda" if torch.cuda.is_available() else "cpu"
    model, prep = clip.load("ViT-B/32", device=device, download_root=str(ROOT / "weights" / "clip"))
    out = []
    for i in range(0, len(items), 48):
        batch = []
        for it in items[i:i + 48]:
            with Image.open(long_path(ROOT / it["path"])) as im:
                batch.append(prep(ImageOps.exif_transpose(im).convert("RGB")))
        with torch.no_grad():
            e = model.encode_image(torch.stack(batch).to(device)).float()
        out.append((e / e.norm(dim=1, keepdim=True)).cpu().numpy())
    np.save(sys.argv[2], np.concatenate(out))
    print("embedded", len(items))


if __name__ == "__main__":
    main()
