# Dataset plan and build record

Everything here is reproducible with the scripts in `scripts/dataset/` (run from the repo root, in this order).

| Step | Command | Output |
|---|---|---|
| 1 ingest | `python scripts/dataset/ingest.py` | `dataset/processed/records_{labeled,unlabeled}.jsonl`, `dataset/annotations/recognition_manual.jsonl`, `dataset/reports/ingest_log.json` |
| 2 split | `python scripts/dataset/split.py` | `dataset/splits/split_v1.json` |
| 3 export (manual) | `python scripts/dataset/export_yolo.py --tag manual` | `dataset/processed/yolo_manual/` |
| 4 train annotator | `python scripts/dataset/train_annotator.py` | `runs/annotator/weights/best.pt` |
| 5 auto-annotate | `python scripts/dataset/auto_annotate.py` | `records_auto.jsonl`, `reports/auto_annotation_report.json`, `reports/review_queue.html` |
| 6 (human) review | write `dataset/annotations/review_decisions.json`, then `auto_annotate.py --apply-review` | reviewed labels |
| 7 export (final) | `python scripts/dataset/export_yolo.py --include-auto --tag final` | `dataset/processed/yolo_final/` |
| 8 QC | `python scripts/dataset/qc.py --root dataset/processed/yolo_final` | `dataset/reports/yolo_final/dataset_{statistics.json,report.html}` |

## Sources
See `docs/licensing.md`. Domain tags: `indian` (archives 2-6, Datacluster sample) and `external` (keremberke, mixed countries).

## Split policy (leakage-safe)
- Images are connected if they share a group (plate text / video sequence / Roboflow source stem) or are near-duplicates (64-bit dHash, Hamming <= 4), including across sources. Each connected component lives in exactly one split. `split.py` asserts this; `qc.py` re-verifies on the exported files.
- Indian manual data: 70/15/15 train/val/test. External data: train only. Auto-labelled pool: train only. **Val and test are 100% human-labelled Indian images.**
- Seed 42, version `v1` (`dataset/splits/split_v1.json`).

## Labels
- Detection: one class `license_plate` (id 0), YOLO txt `0 xc yc w h` normalised. Images exported with max side 1280 (boxes unaffected).
- Recognition (separate file): `image_id, bbox, plate_text, label_source, text_suspect`. Only archive 4 has plate text (1,692 rows). Rows where the text does not look like an Indian plate are flagged `text_suspect` (grouped by file, not by text) and should be corrected before OCR training/evaluation.
- Provenance per image: `label_source` = `manual` | `auto_accepted` | `auto_reviewed`.

## Preparing for knowledge distillation (FGD)
- Teacher and student train on the **same** YOLO dataset and the same augmentation pipeline; no separate KD data is needed.
- FGD's focal term needs ground-truth boxes to build foreground/background masks, so every KD training image must have >= 1 box: the exported train split contains only images with plates (auto-labelled images are included only when accepted/reviewed). Images with no detected plate are deliberately left out rather than used as unverified negatives.
- Teachers should be trained on this dataset first (same split) so their features are plate-aware; evaluate teacher and student on the same val/test.

## Known limitations (do not hide in the paper)
- Independent Indian images are few (~1.9k manual); the majority of train images are external (non-Indian) data. Report results on the Indian-only test set and ablate with/without external data.
- Archive 4 images are web photos / low resolution; archive 3 has only 3 video sequences.
- No night / heavy-motion / gate-camera coverage yet: collect the original permitted gate set and use it as the final test set.
- Auto labels carry estimated error (see `auto_annotation_report.json`); they never touch val/test.

## Update 2026-10-14: split v2
- `split_v2.json` = v1 assignments unchanged + 2,704 Roboflow Indian images (domain `indian_external`) in **train only**. 552 Roboflow images that were near-duplicates (dHash <= 4) of val/test images were dropped. Val/test remain 281/281, 100% manual.
- Built with `scripts/dataset/ingest_roboflow.py` (incremental; do not re-run `ingest.py`, the source archives are no longer on disk - see `procedural documentation/`).
- Export: `python scripts/dataset/export_yolo.py --split v2 --include-auto --tag v2` -> `dataset/processed/yolo_v2`.
- Pending human work: 407 images in `dataset/reports/review_queue.html` still need accept/reject decisions; ~300-500 own-gate test images still to be collected.

## Update 2026-12-01: dataset_v7 (CURRENT, training dataset)
- `dataset/frozen/dataset_v7.zip`, sha256 `f4289cd0993a7a0f124d5ce3fdeaafdea220fa88952342ccf09e785e8d4db666`. v6 plus offline augmentation of **train only**; same split.

| Split | Images | Plates |
|---|---|---|
| train | 9,984 (2,679 originals + 7,305 augmented) | 10,750 |
| val | 250 | 250 |
| test | 314 | 375 |
| test_gate | 76 | 89 |

- Operations: horizontal flip, random crop that never cuts a plate (zoom-out fallback), hue/saturation/value, gamma, contrast, median blur, motion blur, noise, JPEG compression. Seed 42; per-image list in `augment_log.json` inside the zip.
- Variants per original: 3; 2 for look-alike groups of 5-14 images; 1 for groups of 15 or more.
- Safety: blur and noise limited by plate size; stacked changes that wash out a plate are redrawn.
- val, test and test_gate are byte-identical to v6.
- Augmentation adds variety, **not new independent data**: the independent count is still the v6 count.
- Mirrored plate text is not a real plate: do not use augmented images for OCR.
- Training: keep online augmentation modest (e.g. `hsv_s=0.35`, `hsv_v=0.2`), with identical settings for each baseline and its distilled student. Compare v6 against v7 at equal training steps for the ablation.
- Checks: QC no errors; `check_annotations.py` on all 10,624 images with every augmented box recomputed from its original; Ultralytics label scan with 0 missing or corrupt; 1-epoch smoke test and both evaluations run.
- Build: `augment.py --base v6 --tag v7`, `qc.py --root dataset/processed/yolo_v7`, `freeze.py --tag v7 --name dataset_v7`, `check_annotations.py dataset/frozen/dataset_v7.zip`.

## Update 2026-11-29: split v6 (base of v7; use for the no-augmentation ablation)
- `dataset/frozen/dataset_v6.zip`, sha256 `a4518381c41233918b8d5aca911e6b71de47988d56abfe75ff379185c541ad5e` (rebuilt 2026-12-01 after widening 6 clipped boxes and removing 1 sign box, all in train; split unchanged).

| Split | Images | Plates | Use |
|---|---|---|---|
| train | 2,679 | 2,906 | training |
| val | 250 | 250 | model selection |
| test | 314 | 375 | final accuracy (public / archive sources) |
| test_gate | 76 | 89 | owner's own photos, never trained or tuned on (`anpr_gate_test.yaml`) |

- 1,898 duplicate images removed (`reports/removed_duplicates_log.json`). `rf_nivu` and `rf_i5hub` and the extra "samarth"/"sonekar" sets were almost entirely copies.
- Labels (`annotations/review_v6.json`): cross-checked with two out-of-fold detectors and YOLO-World; 264 boxes tightened or redrawn, 70 missing plates added, non-plate boxes removed; gate photos labelled from scratch.
- Label policy: registration plates only (front, rear, mounted). Side-body repeats, fleet numbers, signboards and phone numbers are not plates.
- Preprocessing: upright, 8-bit colour JPEG quality 92, long side <= 1280, no metadata, boxes clipped, boxes under 3 px dropped. No offline augmentation, brightness change or letterboxing (done identically at train and inference time).
- Checks: QC no errors; no scene found in two splits (perceptual hash, CLIP + image alignment); zip loads and trains in Ultralytics 8.4.177 with 0 corrupt or missing labels; fresh export matches the zip byte for byte.
- YOLO-World on all images finds 73% of labelled plates (82% precision), so it is a cross-check, not the source of labels (`annotations/yoloworld/`).
- Build: `build_final.py`, `export_yolo.py --split v6 --include-auto --tag v6`, `qc.py --root dataset/processed/yolo_v6`, `freeze.py --tag v6 --name dataset_v6`.
- Limits: boxes that both detectors agreed with were not all viewed; validation has no video frames; gate photos are street photos from one area (mostly MP13 plates), not an institutional gate camera; the 6-10k independent image target is not met. Duplicates counted in earlier dataset versions inflated their size.

## Update 2026-11-28: split v5 (superseded)
- `dataset/frozen/dataset_v5.zip`: train 4,287 (4,449 plates) / val 281 (315) / test 280 (305); QC no errors, 0 cross-split near-duplicates; sha256 `c274dea4453bd10e0664603a97b1a0ad54a7804cd825cc50810ea46b16fa08ba`.
- `split_v5` = v4 with 159 images re-labelled or excluded (`dataset/annotations/label_fixes_v5.json`) and deleted images removed.
- Build: `apply_label_fixes.py`, `export_yolo.py --split v5 --include-auto --tag v5`, `qc.py --root dataset/processed/yolo_v5`, `freeze.py --tag v5 --name dataset_v5`.
- Open-vocabulary cross-check: YOLO-World (two-step, `yoloworld_annotate.py`) on 1,414 archive 3/4 images reaches 80.3% recall and 79.7% precision against human boxes; its labels are not used for training.
- Limits: not every box was viewed (see `procedural documentation/phase1_step8_label_fixes_yoloworld_v5.md`); 6-10k independent images still not reached.

## Update 2026-11-27: split v4 (superseded)
- Visual audit of v3 and of the unused mixed-country folders. 345 non-Indian images listed in `dataset/annotations/foreign_ids.json`; 6 of them were in v3 train (German and UK plates).
- `split_v4.json` = v3 with the listed images excluded. `dataset/frozen/dataset_v4.zip`: train 4,314 (4,599 plates) / val 281 (315) / test 281 (306); QC no errors, no cross-split near-duplicates; sha256 `82b2b91a94898ff4829c7fc83078cf8e2f64a6be72626e3f9e7af40b9c092c8e`.
- Commands: `purge_foreign.py --split-only`, `export_yolo.py --split v4 --include-auto --tag v4`, `qc.py --root dataset/processed/yolo_v4`, `freeze.py --tag v4 --name dataset_v4`.
- **Done 2026-11-28** (see `procedural documentation/phase1_step7_deletion_and_archive_dataset.md`; v4 still holds 1 foreign train image). Original note: review `dataset/reports/foreign_review.html`, then `python scripts/dataset/purge_foreign.py --apply` deletes those files, the keremberke download and the old exports holding it. After that, `export_yolo.py --split v1/v2` and `train_annotator.py` (uses `yolo_manual`) can no longer be re-run.
- **Known label defects in v4** (`dataset/annotations/label_defects.json`): 93 boxes around a whole vehicle in 92 images that also have a correct plate box, 17 more vehicle-sized boxes with no plate box (all `rf_ilpd_khhkb`, train), and at least 13 boxes on things that are not plates, one of them in **test** (a CRETA badge). QC does not catch these. Fix them, then freeze v5, before any reported training run.

## Update 2026-10-14 (later): split v3 - Indian plates only (superseded)
- User decision: only Indian number plates. `split_v3.json` excludes keremberke (8,823 mixed-country images) and every auto-labelled image that is multi-box, human-rejected, or not verified Indian (IVDB `cars_*` contains US plates). Details: `procedural documentation/phase1_step4_human_review_and_indian_only_v3.md`.
- Current dataset: `dataset/frozen/dataset_v3.zip` - train 4,320 / val 281 / test 281 images; QC clean, 0 leakage. v2 is superseded (kept as history).
- Caveat: nationality/box checks are single-reviewer visual judgements; independent Indian images are fewer than 4.3k (2,254 within-train near-duplicate pairs).
