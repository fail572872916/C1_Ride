# Offline voice inputs

The Java application is GPL-3.0. The following unmodified third-party inputs are
redistributed with their upstream licenses. C1 Ride does not call a cloud voice API.

## Optional dev-tts input (included in the local 0.3.2 and 0.4.0 test packages)

The preferred-voice adapter targets SpeechBroadcastKit 1.0.0 from
https://gitee.com/Weli572872916/dev-tts at commit
`f7e0bb425b8693a0a6e5acca66923149f07126a7`.
Its separately supplied `speech-broadcast-1.0.0.aar` is not in Git or Git LFS;
provide it locally through `-PdevTtsAar` or the ignored `app/libs/` location.
See the project README for both build paths. This SDK is an in-process Android
library, with no separate TTS app or HTTP endpoint configured by C1 Ride.
It prefers system Chinese TTS, so this option does not guarantee an offline
system voice; the original offline choices below remain available as fallback.
The SDK's own voice assets and native libraries are separate from the Kokoro
inputs below. Their provider's notices remain applicable.

The local 0.3.2 and 0.4.0 deliveries include the user's original AAR in the application
source ZIP at `app/libs/speech-broadcast-1.0.0.aar`, so that snapshot builds with
the same SDK by default. It remains excluded from Git and public uploads.
Its SHA-256 is `3dcb889eaafb3d855e3907ee6c691b108a42f1e02f7ee4300295d3363958db88`.
The referenced integration repository does not supply the SDK's complete
internal source. The delivery includes complete C1 Ride application source and
the original SDK binary; it does not claim to contain that SDK's internal source.
The upstream ARM64 `libbd_ettf.so` still triggers a 16 KB page-alignment warning.

## Bundled offline inputs

| Input | Pinned source | SHA-256 |
| --- | --- | --- |
| `app/libs/sherpa-onnx-2.0.2.aar` | https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.2/sherpa-onnx-2.0.2.aar | `6420cfb86c2ef8462dadd77b2202b7430487bdfb2bc715e9ce2864871209a80e` |
| `sherpa-onnx-2.0.2-source.tar.gz` | https://codeload.github.com/k2-fsa/sherpa-onnx/tar.gz/refs/tags/v2.0.2 | `187627fa17a2a6d7024cd32f5bbcf8ff414151c14f739532940c24aa7cdc7d69` |
| `model.int8.onnx` | Model directory below | `05d793700b0b507f760c183c0e39bdd6a97b43d32fdc7bf7b54a5179f1b11222` |

The complete Kokoro-int8 asset directory was extracted unchanged from the
official engine APK linked by the sherpa Android engine documentation:

- Documentation: https://k2-fsa.github.io/sherpa/onnx/tts/apk-engine.html
- APK: https://huggingface.co/csukuangfj2/sherpa-onnx-apk/resolve/main/tts-engine-new/2.0.2/sherpa-onnx-2.0.2-arm64-v8a-eng-tts-engine-kokoro-int8-multi-lang-v1_1.apk
- Original model: https://huggingface.co/hexgrad/Kokoro-82M-v1.1-zh
- All 22 asset-file hashes: `voice-assets-manifest.json`.
- Presets: `zf_001` = speaker 3, `zf_002` = 4, `zf_003` = 5, as recorded
  in the model's `speaker2id` metadata. Preset names do not assert a human listening test.

The AAR supplies arm64-v8a, armeabi-v7a, x86, and x86_64 libraries. Its native
ONNX Runtime identifies as 1.28.2 and matches the corresponding binary in:
https://github.com/csukuangfj/onnxruntime-libs/releases/download/v1.28.2/onnxruntime-android-1.28.2.zip
The sherpa source archive includes the native build scripts and pinned dependency URLs/hashes.

The ONNX Runtime ZIP/AAR omits standalone notice files. The shared MIT license
and a conservative upstream third-party notice snapshot were preserved from
the official `onnxruntime` 1.32.0 PyPI wheel (`onnxruntime/LICENSE` and
`onnxruntime/ThirdPartyNotices.txt`): https://pypi.org/project/onnxruntime/1.32.0/
This notice snapshot does not change or upgrade the bundled runtime version.

To rebuild C1 Ride, use the included AAR and assets directly; no model conversion,
separate TTS app, system-engine replacement, or API key is needed.
To rebuild the SDK, unpack the matching source archive and use its official
Android build instructions. No changes were made to the SDK or model.

Only debug builds additionally write the fixed preview phrase to private cache as
`voice-preview.wav` for verification. Since 0.3.0, synthesized sentences (including
ride-summary sentences) may also be reused from an app-private PCM cache, bounded
to 32 MB. Keys include the model, voice, speed and exact sentence. This cache is
never uploaded or included in ride backups, and can be cleared by the OS.
