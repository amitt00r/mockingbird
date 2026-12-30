# Test voices

Short recordings from [LibriSpeech](https://www.openslr.org/31/) (dev-clean-2; V. Panayotov et al., CC BY 4.0), levelled
and saved as 16 kHz mono WAV: `candidate-1` to `-5` are speaker 1272 (1272-135031-0003 to -0007), `other-1` is speaker 2035
(2035-147960-0001).

The recordings are not in the repository: `*.wav` is ignored, and the tests that need them are skipped when they are
missing. To run those tests, download `dev-clean-2` from the page above, convert the six files named here from FLAC to
16 kHz mono 16-bit WAV with a plain 44-byte header, level them to an RMS of about 0.07 (-23 dBFS), and save them in this folder.
