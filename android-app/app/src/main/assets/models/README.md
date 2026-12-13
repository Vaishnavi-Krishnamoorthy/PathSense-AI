# Member 1 ONNX Model Integration Folder

Place Member 1's exported Ultralytics YOLO ONNX model here as:

    best.onnx

Expected model contract (from `ai-engine/docs/ANDROID.md` & `ai-engine/configs/classes.yaml`):
- Input tensor: `[1, 3, 640, 640]` float32 RGB normalized `[0, 1]`, letterboxed with fill value `114`
- Output tensor: `[1, 4 + num_classes, N]` (or `[1, N, 4 + num_classes]`)
- Default 7-class index order (`classes.yaml`):
  0: open_manhole
  1: pothole
  2: broken_pavement
  3: parked_motorcycle
  4: construction_barrier
  5: stairs
  6: other_sidewalk_obstacle

If `best.onnx` is not bundled at build time, you can also import any `.onnx` file
at runtime inside the app via **Accessibility & Settings -> Import ONNX Model**.
The app NEVER generates fake predictions when no ONNX model is loaded.
