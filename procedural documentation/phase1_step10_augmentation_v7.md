# Phase 1, Step 10 - Offline augmentation, annotation check, dataset_v7 (2026-12-01, Local)

## Owner instructions
1. Augment frozen v6 (flip, crop, median blur, contrast, hue/saturation/value, gamma and similar) to get enough training images, and make v7.
2. Make sure every image is annotated, including the data used by the smoke test.

## Steps followed
1. Wrote `scripts/dataset/augment.py` (train only) and `tests/test_augment.py`.
2. First v7 build: 6 variants had a washed-out plate and motion blur of 7 px smeared one; added a final readability check, limited motion blur, rebuilt.
3. Wrote `scripts/dataset/check_annotations.py`; viewed sample sheets of originals and variants and of the smoke-test images.
4. The visual check found a clipped box. Searched all images for labels the out-of-fold detector extends well beyond (119 candidates), reviewed all: 6 widened, 1 "NON STOP" sign removed (train only), recorded in `review_v6.json`.
5. Rebuilt v6 and v7:
```
python scripts/dataset/build_final.py
python scripts/dataset/export_yolo.py --split v6 --include-auto --tag v6
python scripts/dataset/qc.py --root dataset/processed/yolo_v6
python scripts/dataset/freeze.py --tag v6 --name dataset_v6
python scripts/dataset/augment.py --base v6 --tag v7
python scripts/dataset/qc.py --root dataset/processed/yolo_v7
python scripts/dataset/freeze.py --tag v7 --name dataset_v7
python scripts/dataset/check_annotations.py dataset/frozen/dataset_v7.zip
pytest tests
```
6. Unzipped v7, scanned all labels with Ultralytics, trained 1 epoch on 5 % of train, ran both evaluations.
7. Pointed the config, setup guide and Colab notebook to v7.

## Results
- v7: train 9,984 (10,750 plates) / val 250 / test 314 / test_gate 76. sha256 `f4289cd0993a7a0f124d5ce3fdeaafdea220fa88952342ccf09e785e8d4db666`.
- v6 (rebuilt): train 2,679 (2,906 plates). sha256 `a4518381c41233918b8d5aca911e6b71de47988d56abfe75ff379185c541ad5e`.
- Annotation check: 10,624 images, 11,464 plates, 7,305 augmented labels recomputed, no problems. v6: 3,319 images, no problems.
- Ultralytics scan: 0 missing, 0 empty, 0 corrupt. Smoke test ran. Tests: 27 passed.

## Problems and deviations
- The automated checks prove labels exist, are well formed and follow the augmentations; they cannot prove every box is precise. The clipped-box search only covers boxes the detector disagreed with.
- Augmented images are variants of 2,679 originals, not new data.
- Code and records pushed to GitHub (`master`) on 2026-12-01; the dataset archives stay local.
