# Speaker model

`wespeaker_en_voxceleb_resnet34_LM.onnx` turns a stretch of speech into 256 numbers that describe the voice, for the
candidates' voice profiles (`speech/SpeakerMatcher`). It runs in the backend with ONNX Runtime; no audio leaves it.

- Model: WeSpeaker ResNet34 with large-margin fine-tuning, trained on VoxCeleb (https://github.com/wenet-e2e/wespeaker)
- Licence: Creative Commons Attribution 4.0 (WeSpeaker's docs/pretrained.md: VoxCeleb models follow the dataset's licence)
- From: https://github.com/k2-fsa/sherpa-onnx/releases/tag/speaker-recongition-models (unchanged)
- SHA-256: ce2c5db3fb2c438f1d58de35577c951bc27ea0d41ef74968de4a480a1a59e39b
- Input: 80 mel filterbank features per 10 ms (`speech/MelFilterbank`), mean removed; output: a 256-value embedding
