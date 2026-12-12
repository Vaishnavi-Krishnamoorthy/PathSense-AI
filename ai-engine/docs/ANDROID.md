# Android integration

## Model and preprocessing

Export with `scripts/export_onnx.py`, then validate the artifact using the
Python runtime before adding it to Android assets. Use ONNX Runtime Mobile with
the CPU execution provider first; NNAPI can be enabled after device-specific
parity and latency checks. Pin the ONNX Runtime version and export opset in the
app release record. Keep the model asset versioned with the seven class names
and their index order from `configs/classes.yaml`.

The exported model takes a square RGB float tensor `[1,3,640,640]`, scaled to
`[0,1]`, with letterboxing using fill value 114. Apply the same aspect-preserving
resize and padding used by training/export. The output needs YOLO decoding and
class-wise NMS; compare Android boxes and scores with Python on saved frames.
The current Python ONNX adapter is a reference, not a substitute for parity
testing on the exact exported artifact.

## Frame and result flow

1. CameraX supplies a frame; convert YUV to RGB/BGR and preserve its original
   width/height and rotation metadata.
2. Rate-limit inference to the tested device budget; avoid queueing stale frames.
3. Resize/letterbox, run ONNX Runtime, decode boxes, apply NMS, and map boxes
   back to original pixel coordinates.
4. Divide image width into thirds for `left`, `center`, and `right` direction.
5. Return the same schema as Python: `schema_version`, `frame_id`, `image`,
   `inference_ms`, and `objects[]` with `class_name`, `confidence`,
   `bbox_xyxy`, `direction`, `severity`, and `distance_m`.
6. Speak/haptic feedback should be rate-limited and use tracked detections to
   avoid repeating the same obstacle on every frame.

## Distance and severity limits

Monocular box-size distance is only an approximate cue. The optional Python
calibration uses `distance_m = known_object_height_m * focal_length_px /
observed_box_height_px`; focal length must be calibrated for the exact camera
resolution/crop, and each class's assumed real height must be appropriate. It
fails for partial occlusion, tilted objects, variable-size objects, and boxes
that do not tightly frame the object. Do not present this estimate as reliable
collision range. Prefer stereo/depth or a range sensor for safety-critical
distance.

Severity is a rule-based heuristic: central/large/near detections are raised in
priority, while peripheral detections are lower. It is not trained, calibrated
to injury risk, nor a guarantee of safe passage. Tune thresholds with user
research and real-world validation, and communicate uncertainty in the app.

## Release checks

Validate per-class recall on a geographically and temporally distinct held-out
set; test night, rain, glare, occlusion, camera motion, and phone mounting
angles. Measure end-to-end latency, thermals, battery use, and memory on target
phones. Compare Android and Python detections frame-by-frame. Maintain a fallback
for camera/model failures and do not make safety claims from unvalidated output.
