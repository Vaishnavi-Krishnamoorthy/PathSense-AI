# Dataset selection and preparation

## Candidate sources

| Dataset | Useful labels | Fit and cautions |
| --- | --- | --- |
| [ROD Dataset](https://github.com/Real-time-Obstacle-Detector/ROD-Dataset) | Manhole, stairs, motorcycle, traffic cone, guard rail, street obstacles | 24,326 pedestrian-level images, 40,195 instances and YOLO split format are reported in its repository. Its README says MIT; upstream constituent image licenses and the meaning of its `Manhole` label still need review before redistribution or using it as `open_manhole`. |
| [Urban Community Issues (Zenodo)](https://zenodo.org/records/18871460) | Open manhole, pothole, cracks | CC BY 4.0 metadata. Reported 300 pothole, 166 crack, and 152 open-manhole images; substantial imbalance. Derived from additional sources, so check attribution/source conditions. |
| [RDD2022 paper and data record](https://arxiv.org/abs/2209.08538) | Pothole, longitudinal/transverse/alligator cracks | 47,420 road images from six countries. Useful for damage pretraining, but vehicle viewpoint differs from sidewalk cameras. Verify terms at the official [Figshare record](https://doi.org/10.6084/m9.figshare.21431547) before use. |
| [VIDVIP paper](https://www.jstage.jst.go.jp/article/jrobomech/33/5/33_1135/_pdf) | Sidewalk mobility objects | 32,036 images and 39 labels reported in the paper. The paper is open access, but that does not itself establish dataset-image redistribution rights; inspect the [project page](https://tetsuakibaba.jp/project/vidvip) and terms before obtaining data. |
| [COCO](https://cocodataset.org/) | Motorcycle and common objects | Useful for motorcycle initialization and general object pretraining; it does not provide the required sidewalk damage classes. Follow COCO's dataset terms. |

The strongest fit is ROD for pedestrian-view street furniture plus a separately
licensed road-damage source for potholes/cracks/open manholes. No candidate above
is sufficient for all seven target classes. Add images and carefully reviewed
annotations for broken sidewalk pavement, true construction barriers, and the
deployment's local obstacles. Preserve a source manifest and attribution.

## Expected source layout

The preparation script accepts YOLO detection datasets with `data.yaml` and
paired image/label paths. A source can use split directories or a flat images
directory, for example:

```
data/raw/rod/
  data.yaml
  images/train/*.jpg
  images/val/*.jpg
  labels/train/*.txt
  labels/val/*.txt
```

It scans configured train/val/test image roots, uses corresponding YOLO label
files, merges them, and creates a deterministic 70/15/15 train/val/test split by
image (seed 17 by default). It validates normalized YOLO boxes, remaps supported
source names to `configs/classes.yaml`, skips unsupported labels, and writes
`preparation_report.json`. This is image-level shuffling: do not use it where
near-duplicate video frames cross splits. Deduplicate/group by capture session
before preparation for such datasets. Inspect the split and labels manually.

Example:

```bash
python scripts/prepare_dataset.py \
  --source data/raw/rod \
  --source data/raw/urban-issues \
  --output data/processed/hazards
```

The built-in aliases map `crack(s)` to `broken_pavement`, `motorcycle` to
`parked_motorcycle`, and `traffic cone` to `construction_barrier` as pragmatic
proxies. Those proxies have label noise and should be replaced with explicit
target annotations for a release-quality model. The tool does not fabricate
missing labels or synthesize images.

Before training, check per-class counts, image-source composition, annotation
quality, class balance, and train/validation/test overlap. Keep the test split
untouched until model selection is complete.
