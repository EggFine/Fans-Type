#pragma once

// Adds the translator of data/fanstype_stroke.schema.yaml to librime: characters by their strokes, from strokes.txt in the
// shared directory, which strokes.sh writes. May be called again.
void RegisterStrokes();
