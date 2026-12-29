# ASM Chat: Private AI on Your Phone, From Intent to Silicon

*Computational minimalism · Distributed intelligence*

**ASM Chat (v0.1)** · Javed Alam · Developed with GrokBot

[Download Android APK](https://github.com/Jalam1001/llm-asm-android/releases/latest/download/asm-chat-arm64-v8a-release.apk) · [Browser app](https://jalam1001.github.io/llm-asm-android/app/) · [Project website](https://jalam1001.github.io/llm-asm-android/) · [Source code](https://github.com/Jalam1001/llm-asm-android) · [Releases](https://github.com/Jalam1001/llm-asm-android/releases) · Intent to Silicon: [project site](https://jalam1001.github.io/intent-to-silicon/) · [repository](https://github.com/Jalam1001/intent-to-silicon)

![ASM Chat poster: Private AI on Your Phone, From Intent to Silicon. A minimal, open architecture for personal and distributed AI, with the ASM Chat and Intent to Silicon projects, key ideas, and preliminary measured performance on a Samsung Galaxy S26.](site/assets/asm-chat-poster.png)

What happens when we remove unnecessary software layers between human intent and the silicon that executes it? ASM Chat is an early, practical exploration of that question: a language model running locally on an ordinary smartphone through an assembly-language inference engine.

ASM Chat is an Android application and browser-based web application built around two distinct inference implementations. The native Android application uses jpr5’s *llm.asm* engine [1], while the browser application uses llama.cpp compiled to WebAssembly [3, 4]. Both run a small Qwen3 language model on the device. The project reports offline operation after an initial model download, without requiring a remote inference service.

- [Download Android APK](https://github.com/Jalam1001/llm-asm-android/releases/latest/download/asm-chat-arm64-v8a-release.apk)
- [Open browser app](https://jalam1001.github.io/llm-asm-android/app/)
- [Explore project](https://jalam1001.github.io/llm-asm-android/)

## Who did what

**The inference engine — jpr5.** The Trusted Inference Engine, also known as llm.asm, builds on alesha-pro’s earlier x86-64 assembly implementation. ASM Chat originated as a fork of this MIT-licensed project and uses the upstream engine as its native inference foundation [1].

**The application — Javed Alam with GrokBot.** The Android integration, browser application, project website, releases and architectural direction constitute the new application-level work. GrokBot implemented the software using Cursor coding agents under Javed Alam’s direction.

**The companion project — Intent to Silicon.** This separate project was developed from scratch by Anthropic Duet, an AI coding agent working under Javed Alam’s direction, rather than by forking or porting the llm.asm engine [5].

## Why computational minimalism matters

Modern computing depends on layers of firmware, operating systems, libraries, runtimes, frameworks and, increasingly, remote services. These layers provide valuable abstractions, portability and security mechanisms, but not every application requires all of them. Each additional dependency can introduce resource costs, maintenance obligations and potential failure modes.

The native llm.asm engine illustrates an alternative. Its reported executable size is approximately 95 KB, with inference implemented in ARM assembly without Python, a conventional machine-learning framework, a GPU compute stack or the standard C library. This figure describes the engine executable, not the model weights, complete APK or runtime memory footprint. The Android application still depends on the underlying operating system, kernel and device firmware.

### Explore the architectural differences

These are simplified architectural diagrams, not exhaustive dependency inventories. On the [project website](https://jalam1001.github.io/llm-asm-android/) they are interactive panels.

**Native ASM Chat — reduced inference stack** (the Android APK)

1. Android application
2. **ARM assembly inference engine + model weights**
3. Android / Linux kernel
4. Firmware and processor

**Browser ASM Chat — portable, zero-install access** (llama.cpp compiled to WebAssembly)

1. Web application
2. **llama.cpp / WebAssembly + model weights**
3. Browser runtime
4. Operating system and hardware

**Intent to Silicon — hardware-specific system**

1. Application
2. **Generated kernel and boot code**
3. Target hardware / firmware as required

The existing calculator demonstrations have been tested in emulators; a bare-metal AI inference system remains a future milestone.

## What local inference offers

- **Privacy:** Local inference removes the need to transmit prompts to a remote model provider. Absolute privacy claims require verification of application permissions, network activity and other dependencies.
- **Economic independence:** No per-token cloud inference charge is required for local execution, although hardware, electricity and storage still have costs.
- **Operational autonomy:** Once the necessary model and application assets are available locally, inference can operate without a network connection.
- **Auditability:** A compact inference engine can reduce the amount of code that must be examined. Small size alone does not establish correctness or security.
- **Resource efficiency:** Removing unnecessary dependencies may reduce overhead. Actual energy savings, memory consumption and thermal behavior require measurement.

## From intent to silicon

Intent to Silicon approaches computational minimalism from the hardware side. The objective is to translate a human specification into a complete, hardware-specific computational system: boot code, kernel and application, without a general-purpose operating system. Its reported v0.3 release implements a calculator for three target platforms: Raspberry Pi 3, the RISC-V Kendryte K230 and Orange Pi Zero 2. The generated system images are reported to be approximately 14–18 KB each and have so far been tested in emulators.

ASM Chat and Intent to Silicon approach the same architectural question from opposite directions. ASM Chat reduces the software dependencies required for AI inference. Intent to Silicon explores generating the underlying computational system directly from a specification of intent and target hardware.

Their convergence suggests a future workflow in which a person describes a task, identifies the hardware and an AI coding agent synthesizes the necessary application and runtime, including a local model when required. Such systems would be specialized rather than burdened by every capability of a general-purpose computing platform. The engineering challenge is to achieve this specialization without sacrificing required security, reliability or maintainability.

A concrete next milestone is to demonstrate a board costing under $100 that boots directly into a small language model without a general-purpose operating system. This is a proposed research objective, not a capability already demonstrated by either project.

## Preliminary results — ASM Chat v0.1

Both application variants reportedly use Qwen3-0.6B [2]. The following figures are preliminary measurements reported by the project on a Samsung Galaxy S26.

| Implementation | Speed | Reported initial response latency |
|---|---:|---:|
| Native Android (llm.asm assembly engine) | ~70 tokens/s | ~0.1 s |
| Browser (llama.cpp / WebAssembly, 4 threads) | 34.6 tokens/s | 0.3 s |

> These figures are not independently reproduced. Model quantization, context length, native thread count, prompt length, warm-up conditions, timing definitions and repeated-trial statistics were not supplied in the source manuscript. Tokens are model-specific text units, not words. The figures should not be interpreted as a controlled comparison of assembly and WebAssembly implementations.

The browser version offers convenient access without an APK installation. The native version explores a leaner inference path. ASM Chat has been tested on one phone according to the project report. The original fork is preserved as [v0.0](https://github.com/Jalam1001/llm-asm-android-00).

<details>
<summary>Next experimental validation</summary>

Record exact source revisions, model files and quantization, prompt and context lengths, thread counts, generation settings and device conditions. Measure prompt processing and generation separately, define time to first token, repeat trials, and report memory use, energy consumption and thermal behavior. Verify offline execution and inspect network activity. Publish the benchmark procedure and raw results for reproducibility.

</details>

## Beyond the computing pyramid

The broader significance of these projects lies in the architecture of distributed intelligence. As discussed in *Beyond the Computing Pyramid* [6], contemporary AI infrastructure concentrates substantial computational capacity in large data centers. Local inference offers a complementary architecture in which useful intelligence can reside on devices owned and controlled by individuals.

Three principles guide this research: computational minimalism, hardware-specific synthesis and distributed intelligence. The objective is not to eliminate all software abstractions or replace cloud computing universally, but to use only the computational infrastructure necessary for a particular task. Where local execution is sufficient, it can reduce dependence on centralized services and expand the range of environments in which AI is available.

ASM Chat is a modest working step toward that architecture. Intent to Silicon explores the foundations on which more specialized systems might eventually be built. Together they establish a research direction in which human intent, AI-assisted system synthesis and physical computing hardware become more closely connected.

## References

1. jpr5, *llm.asm / Trusted Inference Engine*. [Repository](https://github.com/jpr5/llm.asm); [Project website](https://trustedinference.ai). Based on [alesha-pro’s llm.asm](https://github.com/alesha-pro/llm.asm).
2. Qwen Team, *Qwen3-0.6B*. [Model card](https://huggingface.co/Qwen/Qwen3-0.6B); [GGUF weights](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF).
3. ggml-org, *llama.cpp*. [Repository](https://github.com/ggml-org/llama.cpp).
4. ngxson, *wllama*. [Repository](https://github.com/ngxson/wllama); gzuidhof, [coi-serviceworker](https://github.com/gzuidhof/coi-serviceworker).
5. Javed Alam, *Intent to Silicon*. [Repository](https://github.com/Jalam1001/intent-to-silicon); [Project site](https://jalam1001.github.io/intent-to-silicon/).
6. Javed Alam, *Beyond the Computing Pyramid: The Emerging Age of Distributed Intelligence*. [Article](https://jalam1001.github.io/bio/articles/beyond-the-computing-pyramid/).
7. Javed Alam, *ASM Chat source*. [Repository](https://github.com/Jalam1001/llm-asm-android).

*Open research · Preliminary project results · ASM Chat v0.1*

---

# Project documentation

The sections below keep the earlier README material for installing, building and understanding the repository. **This is v0.1, the current version of Asm Chat.** v0.0, the original fork of jpr5/llm.asm, is kept unchanged at [Jalam1001/llm-asm-android-00](https://github.com/Jalam1001/llm-asm-android-00).

## Two implementations, kept separate

- **Android app (APK): the native assembly engine.** A Kotlin app with a Material 3 chat screen that runs the pure-assembly AArch64 inference engine, llm.asm. The engine is one small static binary with no libc, no Python and no Termux. This is the leaner inference path.
- **Browser web app: llama.cpp in WebAssembly.** The same Qwen3 model running inside the phone's browser with llama.cpp compiled to WebAssembly through wllama. It cannot run the assembly binary, so it still carries the browser runtime. Nothing is installed.

## Direction

Asm Chat on the phone is the first step. The next steps are:

- **AI on cheap AIoT boards.** Run the same kind of local, assembly-level AI on small boards that cost under $100. The leading candidate is the Orange Pi 3B (Rockchip RK3566, ARM Cortex-A55). The plan is to test on that class of board under `qemu-aarch64` first.
- **Just-in-time software.** Give an AI the hardware specification and the user's intent in plain English, and have it write an AArch64 assembly application with no libc, check it under `qemu-aarch64 -cpu cortex-a55`, and repair it until it works. This proof of concept is planned and in progress in the companion project [Intent to Silicon](https://github.com/Jalam1001/intent-to-silicon) ([project site](https://jalam1001.github.io/intent-to-silicon/)).
- **Faster browser chat.** Done. The web app now uses several CPU cores on the phone, with a check that falls back to one core if a reply comes out garbled. In preliminary measurements on the Galaxy S26 it runs at 34.6 tokens/s with a first token in 0.3 s on 4 threads, up from about 14 to 18 tokens/s in the earlier single-thread build. That is about half the Android app's speed of about 70 tokens/s (see [Measured performance](#measured-performance)).

Compared with running llama.cpp in Termux, the Android app's main advantage is simplicity and auditability: one small engine binary with no runtime dependencies, inside a normal Android app. It is not mainly a speed advantage.

## Try it

### Android app

1. On the phone, open the [latest APK download](https://github.com/Jalam1001/llm-asm-android/releases/latest/download/asm-chat-arm64-v8a-release.apk) in Chrome or Samsung Internet. The file is `asm-chat-arm64-v8a-release.apk` (about 19 MB). The model is not inside it.
2. Tap the downloaded file.
3. If Android says the install is blocked, tap **Settings**, turn on **Allow from this source** (Install unknown apps) for that browser, go back, and tap the file again.
4. If Play Protect warns that the app is not from the Play Store, tap **More details**, then **Install anyway**.
5. Open **Asm Chat**. Leave **Qwen3 0.6B** selected (about 640 MB) and tap **Download and start**. Use Wi-Fi.
6. Type a message and tap **Send**.

No cable or adb is needed. **Qwen3 1.7B** (about 1.8 GB) can be chosen in Settings; it is slower and needs more free space. The app needs Android 10 or newer and an ARM64 phone. The model is stored in the app's private storage and is deleted if you uninstall the app.

### Browser web app

Open <https://jalam1001.github.io/llm-asm-android/app/> in the phone's browser and let the model download once. It is then kept in the browser. Nothing needs to be installed.

## Measured performance

Preliminary measurements on a real Galaxy S26 with Qwen3-0.6B Q8_0. They are not independently reproduced; see the qualifications under [Preliminary results](#preliminary-results--asm-chat-v01).

| | Speed | First token |
|---|---:|---:|
| Android app (v0.2.0), native assembly engine | about 70 tokens/s | about 0.1 s |
| Browser web app, WebAssembly, 4 threads, memory kept between turns (Dec 14, 2026) | 34.6 tokens/s | 0.3 s |
| Browser web app, earlier single-thread build | about 14 to 18 tokens/s | 14.8 s on one follow-up reply |

Both apps show tokens per second in the chat; the web app also shows how many threads it used. The web app uses up to 4 threads on a phone and drops to 1 by itself if a reply comes out garbled. Small models give weaker answers than large hosted models; they are fine for simple questions and short replies.

## How it works

**Android app.** Gradle builds the upstream AArch64 engine from source twice, `make inference-a64` and `make inference-a64 A64_PORTABLE=1`, and packs the two binaries as `lib/arm64-v8a/libasmllm.so` and `libasmllm_portable.so`. The app starts the fast binary as a process. If that binary exits because the CPU lacks the instructions it needs, the app starts the portable one. The app talks to the engine in its `--worker` mode, and replies stream back token by token.

**Browser web app.** A browser cannot run the assembly binary, so the web app uses [wllama](https://github.com/ngxson/wllama) (llama.cpp compiled to WebAssembly) with the same Qwen3-0.6B GGUF. On phones it runs on the CPU without WebGPU. The answers are still produced on the device.

### Repository layout

| Path | What it is |
|---|---|
| `android/` | The Kotlin Android app (package `com.jalam.asmllm`) |
| `site/` | The project webpage; `site/app/` is the browser chat; `site/assets/asm-chat-poster.png` is the poster |
| `.github/workflows/pages.yml` | Builds and deploys the site to GitHub Pages on pushes to `main` |
| `.github/workflows/android-apk.yml` | Builds the signed APK when a release is published and attaches it to the release |
| `aarch64/`, `x86/`, `01-qwen3-inference/`, `shared/`, `server/`, `docs/` and the other numbered folders | The upstream engine, server and images, kept so upstream changes can still be merged. Engine notes: [docs/ENGINE.md](docs/ENGINE.md) |

## Building from source

**Android APK.** You need GNU make, the AArch64 binutils, JDK 17 and the Android SDK (platform android-35, build-tools 35.0.0):

```bash
sudo apt install make binutils-aarch64-linux-gnu openjdk-17-jdk
export ANDROID_HOME=/path/to/android-sdk
cd android
cp keystore.properties.example keystore.properties   # fill in your keystore path and passwords
./gradlew :protocol:test :app:assembleRelease
```

The APK is `android/app/build/outputs/apk/release/asm-chat-arm64-v8a-release.apk`. Without `keystore.properties` the release APK is unsigned and will not install over a signed copy. The release keystore is not in the repository.

**Engine only**, on an ARM64 Linux host:

```bash
make inference-a64                  # fast build
make inference-a64 A64_PORTABLE=1   # portable build for older ARM cores
```

Engine flags, `--chat` and `--worker` are described in [docs/USAGE.md](docs/USAGE.md).

**Website.** `.github/workflows/pages.yml` runs `npm ci` and `node prepare.mjs` in `site/` to copy the wllama runtime into `site/app/vendor/`, then deploys `site/`.

## Project history

### v0.0: the original fork

v0.0 is the starting point: this repository as a fork of [jpr5/llm.asm](https://github.com/jpr5/llm.asm), with the upstream engine and its history. It is kept unchanged at [Jalam1001/llm-asm-android-00](https://github.com/Jalam1001/llm-asm-android-00).

### v0.1: our work

v0.1 is everything built on top of the fork: the Android app, the project webpage and the browser web app. It is released as [v0.1](https://github.com/Jalam1001/llm-asm-android/releases/tag/v0.1). Only this project's own commits are listed.

- **2026-12-12**: Added the on-device Android chat app around the AArch64 engine (`e8ddbed`).
- **2026-12-14**: Added the project site, the browser chat and the release workflows (`8da9365`).
- **2026-12-14**: Merged pull request #1 with the app, site and workflows into `main` (`9d62100`). Earlier APK releases v0.1.0 and v0.2.0 were published from the fork and remain on [llm-asm-android-00](https://github.com/Jalam1001/llm-asm-android-00/releases).
- **2026-12-14**: Made the chat UI match Material 3, added tokens per second to the chat, and kept the browser model on the CPU on phones (`9c1516f`).
- **2026-12-14**: Rewrote this README around Asm Chat and its direction, and moved the upstream engine front page to [docs/ENGINE.md](docs/ENGINE.md) (`4c66eaa`).
- **2026-12-14**: Moved the project to this new repository, which is not a fork, as v0.1.

## Credits and license

Asm Chat is by Javed Alam, developed with GrokBot. It is forked from [jpr5/llm.asm](https://github.com/jpr5/llm.asm), whose pure-assembly AArch64 engine the Android app runs; that engine grew from [alesha-pro/llm.asm](https://github.com/alesha-pro/llm.asm). The upstream front page is kept in [docs/ENGINE.md](docs/ENGINE.md). The browser chat uses [llama.cpp](https://github.com/ggerganov/llama.cpp) through [wllama](https://github.com/ngxson/wllama).

The code is under the [MIT License](LICENSE); copyright for the engine stays with Alexey Fateev and Jordan Ritter. The Qwen3 model weights are downloaded from Hugging Face under the Apache License 2.0 (Qwen team, Alibaba Cloud); see [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt).
