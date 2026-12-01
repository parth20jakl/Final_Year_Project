"""Augmented boxes must stay on the plate, and no crop may cut a plate."""
import sys
from pathlib import Path

import pytest

cv2 = pytest.importorskip("cv2")
np = pytest.importorskip("numpy")

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts" / "dataset"))
import augment as A  # noqa: E402

BOXES = [[60.0, 300.0, 180.0, 340.0], [430.0, 120.0, 530.0, 160.0]]


def scene():
    """Grey picture with two striped 'plates'."""
    img = np.full((480, 640, 3), 110, np.uint8)
    for x1, y1, x2, y2 in BOXES:
        x1, y1, x2, y2 = int(x1), int(y1), int(x2), int(y2)
        img[y1:y2, x1:x2] = 235
        for x in range(x1 + 8, x2 - 8, 16):
            img[y1 + 6:y2 - 6, x:x + 6] = 20
    return img


def plate_contrast(img, box):
    x1, y1, x2, y2 = (int(round(v)) for v in box)
    return float(cv2.cvtColor(img[y1:y2, x1:x2], cv2.COLOR_BGR2GRAY).std())


def test_flip_mirrors_boxes_and_pixels():
    img = scene()
    out, boxes = A.hflip(img, BOXES)
    assert boxes[0] == [640 - 180, 300, 640 - 60, 340]
    assert np.array_equal(out[300:340, 460:580], img[300:340, 60:180][:, ::-1])


def test_crop_keeps_plates_whole_or_drops_them():
    img = scene()
    made = 0
    for seed in range(300):
        res = A.safe_crop(img, BOXES, np.random.default_rng(seed))
        if res is None:
            continue
        made += 1
        out, boxes = res
        assert boxes
        for b in boxes:
            assert 0 <= b[0] < b[2] <= out.shape[1] and 0 <= b[1] < b[3] <= out.shape[0]
            assert (b[2] - b[0], b[3] - b[1]) in [(120, 40), (100, 40)]  # never trimmed
        bright = (cv2.cvtColor(out, cv2.COLOR_BGR2GRAY) > 200)
        for b in boxes:
            bright[int(b[1]):int(b[3]), int(b[0]):int(b[2])] = False
        assert not bright.any()  # no piece of an unlabelled plate left in the picture
    assert made > 250


def test_crop_refused_when_plate_fills_the_image():
    assert A.safe_crop(scene(), [[0.0, 0.0, 640.0, 480.0]], np.random.default_rng(0)) is None


@pytest.mark.parametrize("recipe", A.RECIPES)
def test_variants_keep_boxes_on_readable_plates(recipe):
    img = scene()
    for seed in range(150):
        out, boxes, ops = A.make_variant(img, BOXES, recipe, np.random.default_rng(seed))
        assert ops and boxes and out.dtype == np.uint8
        assert not (out.shape == img.shape and np.array_equal(out, img))
        for b in boxes:
            assert -0.5 <= b[0] < b[2] <= out.shape[1] + 0.5 and -0.5 <= b[1] < b[3] <= out.shape[0] + 0.5
            assert plate_contrast(out, b) > 10, (seed, ops)


def test_stacked_changes_do_not_wash_out_a_faint_plate():
    img = scene()
    faint = (110 + (img.astype(np.float32) - 110) * 0.2).astype(np.uint8)
    before = plate_contrast(faint, BOXES[0])
    for seed in range(300):
        out, boxes, ops = A.make_variant(faint, BOXES, "quality", np.random.default_rng(seed))
        for b in boxes:
            assert plate_contrast(out, b) >= min(0.5 * before, 12) - 1.5, (seed, ops)


def test_small_plates_are_never_blurred():
    img = scene()
    tiny = [[100.0, 100.0, 120.0, 108.0]]
    for seed in range(200):
        _, text = A.degrade(img, tiny, np.random.default_rng(seed))
        assert text.startswith("jpeg")


def test_same_seed_same_result():
    a = A.make_variant(scene(), BOXES, "quality", A.seeded(42, "x", "quality"))
    b = A.make_variant(scene(), BOXES, "quality", A.seeded(42, "x", "quality"))
    assert np.array_equal(a[0], b[0]) and a[1] == b[1] and a[2] == b[2]


def test_fewer_copies_for_repeated_scenes():
    assert [A.copies_for(n) for n in (1, 4, 5, 14, 15, 90)] == [3, 3, 2, 2, 1, 1]


def test_label_text_is_normalised():
    cls, x, y, w, h = A.label_text([[0.0, 0.0, 320.0, 240.0]], 640, 480).split()
    assert (cls, float(x), float(y), float(w), float(h)) == ("0", 0.25, 0.25, 0.5, 0.5)
