# Phase 1, Step 9 - Extra data, deduplication, label review, preprocessing, final dataset_v6 (2026-11-29, Local)

## Owner instructions
Check every image (including the new `dataset_extra` and `ThirdPass_Candidate_Annotations` folders) with YOLO-World, remove duplicates, preprocess every image, delete unneeded files after checking dependencies, and produce a final dataset that needs no further change before training. Later: delete the duplicate images.

## Inputs
- `dataset_v5` (4,848 images), `dataset_extra` (296 images with labels), 76 owner photos with unverified Haar-cascade candidate labels (per their README).

## Steps followed
1. Duplicate search over 5,220 images: decoded-pixel hash, perceptual and difference hash, pixel difference, CLIP similarity, ORB alignment (a copy must differ only by scale and shift). First cropped-copy rule matched different shots of the same car; tightened before deleting. Deleted 1,898 (`remove_duplicates.py --apply`).
2. Trained two YOLO11n audit detectors on two group-disjoint halves (16 epochs) so no model judged its own training images (`audit_detector.py`).
3. Ran the audit detectors and YOLO-World on all 3,322 remaining images (`propose_boxes.py`).
4. Reviewed every disagreement by eye (587 rows), the remaining `archive (3)` video boxes, and all gate photos; recorded in `annotations/review_v6.json`.
5. Built records and split (`build_final.py`), rotated 5 sideways images in `dataset_extra` upright.
6. Viewed all 191 new images with final boxes. Compared YOLO-World with the final labels and added 28 plates it found.
7. `export_yolo.py --split v6 --include-auto --tag v6`; `qc.py`; `freeze.py --tag v6 --name dataset_v6`.
8. Checks: cross-split look-alike search; unzip and 1-epoch training plus evaluation of both test sets; fresh export compared byte for byte with the zip.
9. Cleanup (`cleanup_superseded.py --apply`, log in `reports/cleanup_v6_log.json`); settings and Colab notebook pointed to v6.

## Results
- train 2,679 (2,907) / val 250 (250) / test 314 (375) / test_gate 76 (89). sha256 `7dad4abd3e893f9ff5bbbb7f32c9150fa961914317538fa66efee102884dfd34`.
- Review counts: 225 boxes tightened, 39 redrawn, 151 checked and kept, 42 + 28 plates added, 6 non-plate boxes removed.
- YOLO-World vs final labels: all 73.2% recall / 81.9% precision; gate photos 89.9% / 84.2%; extra folder 92.8% / 77.3%.
- Extra folder: 115 of 296 used (181 duplicates).
- Cleanup: about 2.35 GB removed (v4/v5 exports and zips, record backups, audit models, YOLO-World and CLIP weights, old YOLO-World output, 778 downloaded images never used, candidate labels and previews of the gate photos).
- Tests: 16 passed.

## Problems and deviations
- The first audit training run failed: PC out of memory while another job ran.
- The first full YOLO-World run failed because the GPU became briefly unavailable; rerun succeeded.
- The original candidate label files for the gate photos were deleted as unverified and replaced.
- Not every box was viewed: boxes confirmed by both detectors were accepted.
- Kept on purpose: `archive_dataset/` (copy requested earlier, not used for training), source images not used by v6 (537 listed in records, 6 unlisted in archive 4), finished one-off scripts, reports and logs.
- The audit scripts need `runs/audit` and the annotation weights, which are rebuilt or downloaded if run again.
- Committed and pushed on the owner's instruction after this step (see `repo_push_to_github.md`). `dataset/` is not in the repository, so the v6 zip and the label review record stay local.
