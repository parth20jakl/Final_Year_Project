# Share the project on GitHub (2026-11-27, Local)

## Owner instruction
Push the project (docs, procedural documentation, design, scripts and other files the team needs to view) to https://github.com/parth20jakl/Final_Year_Project.

## Steps followed
1. Checked the branch and remote: `master` was 7 commits ahead of `origin/master`, 0 behind.
2. Checked visibility: an anonymous API request returned 404; SSH access (`git@github-personal`) works.
3. Searched the commits to be pushed and the new files for keys, tokens and passwords: only mentions of "API key", no values. Largest file to push: a 385 KB UI mockup.
4. Committed the 2026-11-27 work and ran `git push origin master`.

## What is in the repository
`docs/`, `procedural documentation/`, `design/`, `scripts/`, `configs/`, `colab/`, `tests/`, requirement files, `.gitignore`.

## Not in the repository (ignored by `.gitignore`)
| Item | Reason |
|---|---|
| `dataset/`, `archive (2..6)/` | large; some data may not be redistributed (see `docs/licensing.md`) |
| `weights/`, `runs/` | generated model files |
| `.venv-train/` | local environment; rebuild from `requirements-local-train.txt` |
| `.claude/` | existing ignore rule for assistant files; several documents refer to it |

## Notes for the team
- Dataset links in the documents do not work from a clone; the data has to be shared separately.
- The notebook and one procedural record contain the ID of the Drive folder used for the dataset. Keep that folder shared only with named accounts.

## Update 2026-11-28: second push
Owner instruction: commit and push the day's changes.
1. `git fetch`; `master` was level with `origin/master`.
2. Searched the changed and new files for keys and tokens: none found. Largest file: 11 KB.
3. Ran the tests, committed on `master` and ran `git push origin master`.

Contents: Phase 1 steps 7 and 8 (foreign and unused file removal, `archive_dataset` extraction, label fixes, YOLO-World annotation script, dataset_v5 records), `docs/setup_android_colab.md`, `requirements-local-gpu.txt`, the updated Colab notebook (dataset_v5, token from Colab Secrets), and removal of `requirements.txt` and five one-off scripts (still in git history).

`.venv-gpu/` was added to `.gitignore`.

## Update 2026-11-29: third push
Owner instruction: push to Git.
1. `git fetch`; `master` was level with `origin/master`.
2. Searched the changed and new files for keys, tokens, email addresses and local user paths: none found. Largest file: 13 KB.
3. Tests passed, scripts parse, the notebook has no saved outputs. Committed on `master` and ran `git push origin master`.

Contents: Phase 1 step 9 (dataset_v6 records, build, duplicate removal, review-tool and cleanup scripts), gate test split support in `export_yolo.py` and `qc.py`, settings, setup guide and Colab notebook pointed to dataset_v6.
