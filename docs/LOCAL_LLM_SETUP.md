# Gyan Droid: On-device LLM

## Selected runtime and model

- Runtime: [llama.cpp](https://github.com/ggml-org/llama.cpp), using its Android NDK / Kotlin integration.
- Model: Qwen3-1.7B GGUF, Q4_K_M quantization.
- Model download: https://huggingface.co/tauqir02/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf
- Expected file size: 1,282,439,552 bytes (about 1.19 GiB).
- SHA-256: b7a7dfc98e59b4ceb2abaa822c683ec9c2471ff4c54db7536eaa5008c38432af
- Model license: Apache-2.0 (upstream Qwen3).

## Current implementation

LocalModelManager downloads the GGUF to the app-private files/models directory. It writes to a .part file, checks the exact expected byte count and SHA-256, and only then renames the file into place. The Gyan AI screen exposes a download button and progress status.

The model is optional and is not bundled into the APK. Plan for at least 1.5 GiB of free storage before downloading; runtime memory and KV cache are additional.

**Important:** model download is not model inference. This branch currently has the verified model downloader, but does not yet contain the llama.cpp native shared libraries/JNI bridge. Until that runtime is built and connected to AgentProvider, Gyan Droid continues using cloud AI and its limited deterministic offline phrase interpreter. Do not advertise generative offline chat as available yet.

## Runtime integration plan

The upstream llama.cpp Android sample is in examples/llama.android. It uses an Android library with CMake/JNI and exposes an InferenceEngine API (loadModel, setSystemPrompt, sendUserPrompt, cleanUp, destroy). The current upstream sample specifies compileSdk 36, minSdk 33, NDK 29 and CMake 3.31.6. Gyan Droid currently targets compileSdk 34 and minSdk 26, so importing that module unchanged would silently raise the minimum Android version and should not be done.

Next implementation should pin a llama.cpp commit, vendor or fetch its source reproducibly in the Android build, build arm64-v8a first with NDK/CMake, then add a thin Kotlin AgentProvider adapter. Keep the model in private storage and use a modest 2K–4K context initially. Add cancellation, memory-pressure handling, model unload, and device-specific benchmarks before enabling automatic cloud-to-local fallback.

## References

- llama.cpp Android guide: https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md
- llama.cpp Android sample: https://github.com/ggml-org/llama.cpp/tree/master/examples/llama.android
- Qwen3-1.7B model card: https://huggingface.co/Qwen/Qwen3-1.7B-GGUF
- Q4_K_M conversion and checksum record: https://huggingface.co/tauqir02/Qwen3-1.7B-GGUF
