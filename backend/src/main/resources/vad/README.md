# Silero VAD

`silero_vad.onnx` is the [Silero VAD](https://github.com/snakers4/silero-vad) v5 model (MIT License, Copyright (c)
2020-present Silero Team), from `src/silero_vad/data/silero_vad.onnx` in that repository. `speech/VoiceActivityDetector`
runs it on each phrase before Whisper sees it, so silence and noise are never transcribed (Whisper invents words for
them).
