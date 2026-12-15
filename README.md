# DevForge AI 1.1 — offline coding assistant for Android

A private AI pair-programmer that runs **100% on your phone** (llama.cpp, CPU, no internet needed to chat).
Modes for **Android/Kotlin, PHP, ASP.NET/C#, React/TypeScript, Node.js, SQL, DevOps**.
Dark "IDE" UI, syntax-highlighted code blocks with Copy, streaming replies, chat history, model manager.

## Get the APK (GitHub)
1. Create a **private** GitHub repository and upload everything in this folder
   (make sure the hidden `.github` folder is included; if not, create
   `.github/workflows/build-apk.yml` in the GitHub web editor and paste the file from this project).
2. Open the repo → **Actions** → *Build DevForge AI APK* → **Run workflow** (it also runs on every push).
3. After ~15–25 min download `DevForgeAI.apk` from **Releases → latest** (or the run's *Artifacts*).
4. Install on your phone (allow "install unknown apps").

If the build fails, open the failed step and send me the last ~40 lines of the log.

## What is new in 1.1
- **CI fixed**: the workflow no longer uses `android-actions/setup-android` (it requested the obsolete `tools` package).
  It uses the Android SDK already installed on GitHub runners.
- **Crash fixes**: native-engine start-up errors are now caught and shown instead of killing the app, the Compose
  libraries were updated to a matching version set, and a crash report dialog appears after any crash.
  If the app dies while loading a model (usually out of memory), the next start skips auto-load and lowers memory use by itself.
- **Big models on small phones**: memory profiles (Auto / Quality / Balanced / Low memory / Extreme) control context size,
  8-bit attention cache, batch size and weight memory-mapping. Compressed 7B models (Q3_K_M, IQ2_M) are in the catalog.
  Honest limit: a model larger than free RAM streams from storage, so it works but gets slower.
- **Project builder**: tap *🛠 Build project → ZIP*, describe the app, pick a stack (Android, PHP, ASP.NET, React,
  Node.js, plain website). The AI plans the files, writes them one by one, and packs them with ready-made build files and a
  README into a ZIP you can save to Downloads or share. For Android projects the ZIP includes a GitHub workflow that builds the APK.

## First run
1. Menu → **Models** → download *Qwen2.5-Coder 3B abliterated* (1.9 GB) — or import any `.gguf` you already have.
2. Tap **Load**, pick a stack mode, and ask.

| Phone RAM | Recommended model |
|---|---|
| 6–8 GB | 3B, Q4_K_M |
| 12 GB+ | 7B, Q4_K_M |

## "Uncensored"
The app has **no content filter and no hidden prompt**. Behaviour comes entirely from the model you load.
Use an *abliterated / uncensored* GGUF (the two in the catalog are). Note: Qwen2.5-Coder 3B is under the
Qwen research licence; check each model's licence before commercial use.

## Tuning
Settings → temperature (0.1–0.3 is best for code), top-p, top-k, max reply length, custom instructions.
Context is 8192 tokens; chat history is trimmed automatically.

## Project layout
- `app/` — Jetpack Compose UI + ViewModel (`com.devforge.ai`)
- `lib/` — llama.cpp engine (JNI). Pinned release `b13264` is downloaded automatically at build time.
  Extra native functions added: `restoreHistory` (resume old chats) and `setSampling`.
- `keystore/devforge.jks` — fixed signing key so new builds install **over** old ones and keep your models.
  Keep the repo **private**; generate your own key before publishing anywhere.

Build locally: Android Studio (JDK 17+), NDK `29.0.13113456`, CMake `3.31.6`, then `./gradlew :app:assembleRelease`.
