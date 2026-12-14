# Asm Chat (v0.1)

**This is v0.1, the current version of Asm Chat.** v0.0, the original fork of jpr5/llm.asm, is kept unchanged at [Jalam1001/llm-asm-android-00](https://github.com/Jalam1001/llm-asm-android-00).

**Asm Chat** is a private, offline AI chat for a Samsung Galaxy S26, made by Javed Alam (Professor Emeritus, Youngstown State University). A small Qwen3 model runs on the phone itself. Nothing you type is sent to a server, and after the model is downloaded once, it works with no internet connection.

There are two ways to use it:

- **Android app (APK).** A Kotlin app with a Material 3 chat screen that runs a pure-assembly AArch64 inference engine. The engine is one small static binary with no libc, no Python and no Termux.
- **Browser web app.** The same Qwen3 model running inside the phone's browser with llama.cpp compiled to WebAssembly. Nothing is installed.

Why it exists: to see how far a tiny, auditable, dependency-free engine can take local AI on an ordinary phone, and then on cheap small boards (see [Direction](#direction)).

- Project page: <https://jalam1001.github.io/llm-asm-android/>
- Browser chat: <https://jalam1001.github.io/llm-asm-android/app/>
- Android app: [latest APK](https://github.com/Jalam1001/llm-asm-android/releases/latest/download/asm-chat-arm64-v8a-release.apk)

## Direction

Asm Chat on the phone is the first step. The next steps are:

- **AI on cheap AIoT boards.** Run the same kind of local, assembly-level AI on small boards that cost under $100. The leading candidate is the Orange Pi 3B (Rockchip RK3566, ARM Cortex-A55). The plan is to test on that class of board under `qemu-aarch64` first.
- **Just-in-time software.** Give an AI the hardware specification and the user's intent in plain English, and have it write an AArch64 assembly application with no libc, check it under `qemu-aarch64 -cpu cortex-a55`, and repair it until it works. This proof of concept is planned and in progress in the companion repository [Jalam1001/intent-to-metal](https://github.com/Jalam1001/intent-to-metal).
- **Faster browser chat.** The web app is currently much slower than the Android app (see [Measured performance](#measured-performance)). Making it use several CPU cores on the phone, with a check that falls back to one core if a reply comes out garbled, is in progress.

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

On a real Galaxy S26 with Qwen3-0.6B Q8_0:

| | Speed | First word |
|---|---:|---:|
| Android app (v0.2.0) | about 70 tokens/s | about 0.1 s |
| Browser web app, 4 threads, memory kept between turns (Dec 14, 2026) | 34.6 tokens/s | 0.3 s |
| Browser web app, earlier single-thread build | about 14 to 18 tokens/s | 14.8 s on one follow-up reply |

Both apps show tokens per second in the chat; the web app also shows how many threads it used. The web app uses up to 4 threads on a phone and drops to 1 by itself if a reply comes out garbled. Small models give weaker answers than large hosted models; they are fine for simple questions and short replies.

## How it works

**Android app.** Gradle builds the upstream AArch64 engine from source twice, `make inference-a64` and `make inference-a64 A64_PORTABLE=1`, and packs the two binaries as `lib/arm64-v8a/libasmllm.so` and `libasmllm_portable.so`. The app starts the fast binary as a process. If that binary exits because the CPU lacks the instructions it needs, the app starts the portable one. The app talks to the engine in its `--worker` mode, and replies stream back token by token.

**Browser web app.** A browser cannot run the assembly binary, so the web app uses [wllama](https://github.com/ngxson/wllama) (llama.cpp compiled to WebAssembly) with the same Qwen3-0.6B GGUF. On phones it runs on the CPU without WebGPU. The answers are still produced on the device.

### Repository layout

| Path | What it is |
|---|---|
| `android/` | The Kotlin Android app (package `com.jalam.asmllm`) |
| `site/` | The project webpage; `site/app/` is the browser chat |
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

Asm Chat is by Javed Alam. It is forked from [jpr5/llm.asm](https://github.com/jpr5/llm.asm), whose pure-assembly AArch64 engine the Android app runs; that engine grew from [alesha-pro/llm.asm](https://github.com/alesha-pro/llm.asm). The upstream front page is kept in [docs/ENGINE.md](docs/ENGINE.md). The browser chat uses [llama.cpp](https://github.com/ggerganov/llama.cpp) through [wllama](https://github.com/ngxson/wllama).

The code is under the [MIT License](LICENSE); copyright for the engine stays with Alexey Fateev and Jordan Ritter. The Qwen3 model weights are downloaded from Hugging Face under the Apache License 2.0 (Qwen team, Alibaba Cloud); see [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt).
