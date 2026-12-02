# Speech models

Large STT models are NOT stored in git. Place them here before building (or let the app download them on first run):

    models/streaming_zipformer_bilingual/   sherpa-onnx streaming Zipformer (encoder/decoder/joiner .onnx + tokens.txt)
    models/silero_vad.onnx                  Silero VAD (16 kHz)
    models/vosk-model-small-hi-en/          Optional Vosk fallback model

Sources:
- sherpa-onnx pre-trained models: https://github.com/k2-fsa/sherpa-onnx/releases
- Silero VAD: https://github.com/snakers4/silero-vad
- Vosk models: https://alphacephei.com/vosk/models

The sherpa-onnx Android library is consumed as an AAR: put it in app/libs/ (for example sherpa-onnx-1.10.x.aar).
Paths are configured in config/global.json under "stt".
