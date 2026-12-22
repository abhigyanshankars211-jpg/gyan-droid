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

**Important:** model download is not model inference. This branch now contains a pinned llama.cpp CMake FetchContent integration, a JNI bridge, a Kotlin runtime wrapper, and a LocalLlmProvider placed between cloud AI and the deterministic phrase interpreter. The native runtime is configured for CPU inference and the existing Android ABI set is preserved. The code has not yet passed an Android NDK/Gradle build or on-device test, so do not advertise generative offline chat as verified/working until those checks pass.

## Runtime integration plan

The upstream llama.cpp Android sample is in examples/llama.android. It uses an Android library with CMake/JNI and exposes an InferenceEngine API (loadModel, setSystemPrompt, sendUserPrompt, cleanUp, destroy). The current upstream sample specifies compileSdk 36, minSdk 33, NDK 29 and CMake 3.31.6. Gyan Droid currently targets compileSdk 34 and minSdk 26, so importing that module unchanged would silently raise the minimum Android version and should not be done.

The next validation step is a clean Android Gradle build with the configured NDK/CMake toolchain, followed by a real-device smoke test. Keep the model in private storage and use the configured 2K context initially. Add generation cancellation, memory-pressure handling, and device-specific benchmarks before treating automatic cloud-to-local fallback as production-ready.

## References

- llama.cpp Android guide: https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md
- llama.cpp Android sample: https://github.com/ggml-org/llama.cpp/tree/master/examples/llama.android
- Qwen3-1.7B model card: https://huggingface.co/Qwen/Qwen3-1.7B-GGUF
- Q4_K_M conversion and checksum record: https://huggingface.co/tauqir02/Qwen3-1.7B-GGUF
