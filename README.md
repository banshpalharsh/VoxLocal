# VoxLocal

Type something, get a voice note. Everything runs on the phone.

I wanted a simple way to turn text into voice notes I could drop into WhatsApp without pasting my text into some online TTS site. Most of the good ones want an account, a subscription, or both, and all of them see what you type. VoxLocal does the whole thing on-device. Once a voice is downloaded you can put the phone in airplane mode and it still works.

## What it does

- **My Voice (beta):** record about 10 seconds of yourself once, then type anything and hear it in your own voice. The cloning model (Kyutai Pocket TTS) runs on the phone and the recording never leaves it. English text only.
- Turns text into a voice note (`.m4a` for chat apps, `.wav` if you want to edit it)
- Two kinds of voices:
  - **Phone voices**: whatever TTS engine your phone already has (Google, Samsung, etc.). Only offline voices are shown. Good for Hindi, Marathi and other Indian languages.
  - **Neural voices**: Kokoro, Kitten and Piper models running locally with ONNX Runtime. These sound a lot more natural. One-time download, then fully offline.
- Speed control for every voice, pitch for phone voices
- Word count and spoken-length estimate while you type
- Calm low-contrast colours that follow your phone's light / dark mode
- **Preview** button: hear the selected voice say a short line before you generate anything (Hindi voices preview in Hindi)
- Male / Female filter for speakers, with names and accents (US, UK, Hindi, Chinese)
- Voice packs can be filtered by gender and language, and show size, quality and how many male/female voices are inside
- Phone voices can be filtered by language (only voices that work offline are listed)
- Share straight to WhatsApp/Telegram/anything, or save to `Music/VoxLocal`
- Library of everything you generated, with playback
- Share text from any app (Chrome, Notes, WhatsApp...) into VoxLocal and it's ready to generate
- Import a voice pack from local storage, so you never need internet on the phone at all
- Search everywhere: voice packs, phone voices (hundreds of them), speakers and your saved notes

## Install

**Google Play:** coming soon. That's the version to use day to day.

**Test builds:** every commit is built and posted on the [Releases](../../releases) page as `VoxLocal-test.apk`. These show Google's sample ads and install as a separate app called *VoxLocal Test*, so they never clash with the Play version.

1. Open the [Releases](../../releases) page on your phone and download the latest `VoxLocal-test.apk`.
2. Android will ask to allow installs from your browser / file manager. Allow it once.
3. Open VoxLocal Test.

Needs Android 10 or newer and a 64-bit phone (basically anything from the last 6 years).

## How to use it

**Quick start (no download):**
1. Type or paste your text on the **Create** tab.
2. Leave the engine on **Phone voices** and pick a voice.
3. Tap **Generate voice note**. It plays automatically when it's done.
4. Tap the share icon and send it.

**Better voices:**
1. Go to the **Voices** tab. Use the chips at the top to show only Female or Male voices, or only Hindi / English packs.
2. Download **Kitten Nano** first (25 MB). It's small and fast, good for testing your phone.
3. If your phone handles it well, grab **Kokoro** (98 MB). It's the most natural one but heavier.
4. Back on **Create**, switch the engine to the voice you downloaded.
5. Tap **Female** or **Male** to narrow the speaker list, pick one, and hit **Preview this voice** to hear it.

**Picking a voice quickly:**

| Want | Pack | Speakers |
|---|---|---|
| Fast, small download | Kitten Nano | 4 female, 4 male |
| Most natural English | Kokoro | 7 female, 4 male (US + UK) |
| Hindi | Piper Pratham / Priyamvada | 1 male / 1 female |
| Lots of variety | Piper LibriTTS-R | 904 (not labelled, use the slider + Preview) |

**Hindi / other Indian languages:**
Download **Piper Pratham** (male) or **Piper Priyamvada** (female) from the Voices tab, and type in Devanagari. For other languages use phone voices: tap *Add phone voices* on the Create tab, install the language in your phone's TTS settings, come back, hit refresh and pick it from the **Language** filter. Android doesn't expose whether a phone voice is male or female, so use Preview to check.

**No internet on the phone at all:**
Download a sherpa-onnx TTS pack (`.tar.bz2`) on a computer, copy it to the phone, then use **Voices → Import voice pack from storage**.

**From another app:**
Select text anywhere → Share → VoxLocal. The text lands in the editor.

**My Voice:**
1. Voices tab → **My Voice** card → **Get voice cloning** (93 MB, one time).
2. Tap **Record my voice**, confirm it's your voice, and read the short text on screen.
3. The app checks the take: length, clipping, loudness and background noise, with a plain-English tip for anything that needs fixing. Listen, retake if needed, name it, save.
4. On Create, the voice source switches to My Voice. Type English text and generate.

Only use your own voice, or someone's voice with their clear permission. Every note has *Report this audio* in its menu.

## Tips

- First generation with a neural voice takes a few extra seconds because the model loads into memory. After that it's quicker.
- Long text is fine. It gets split into sentences internally.
- If a neural voice skips words, it's usually characters that model doesn't support (emoji, other scripts). Try a phone voice for mixed-language text.
- Voice notes are kept inside the app until you delete them. Use *Save to Music* if you want them visible in your file manager.

## Privacy

- Your text and audio never leave the phone unless you share them.
- No accounts, no analytics, no servers of mine.
- The app is free and shows ads from Google AdMob. In regions that need it (EEA, UK, etc.) it asks for consent first, and you can change that later in *About → Privacy & ad settings*.
- Network is used only for voice-pack downloads (from GitHub) and ads.

Full policy: [VoxLocal Privacy Policy](https://banshpalharsh.github.io/voxlocal/privacy-policy.html)

### How ads are placed

I kept them out of the way:

| Ad | When |
|---|---|
| App open | When you open the app (never on your very first launch), or come back after 4+ hours |
| Video | After every 2nd voice note, never within a minute of another full-screen ad. The note plays right after |
| Rewarded video | Only if you choose it, to unlock a big voice pack (Kokoro). If no ad is available the download just starts |
| Banner | Bottom of the Library tab |

Ads never block a feature. Offline, the app works the same, just without ads.

## Building it yourself

You need JDK 17 and the Android SDK (Android Studio is easiest).

```bash
git clone https://github.com/banshpalharsh/VoxLocal.git
cd VoxLocal
bash scripts/fetch-sherpa.sh        # pulls sherpa-onnx native libs + Kotlin bindings
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows run the fetch script from Git Bash or WSL.

Every push to `main` also builds the APK through GitHub Actions and publishes it as a release, so you can just fork and push.

Change the sherpa-onnx version with `SHERPA_VERSION=x.y.z bash scripts/fetch-sherpa.sh`.

## How it works

```
text ─► engine ─► float PCM ─► 16-bit PCM ─► WAV + AAC (.m4a via MediaCodec)
          │
          ├── Phone voices: Android TextToSpeech.synthesizeToFile, chunked for long text
          └── Neural: sherpa-onnx OfflineTts (VITS / Kokoro / Kitten) on ONNX Runtime, CPU
```

Project layout:

| File | What's in it |
|---|---|
| `MainActivity.kt` | Compose UI: Create, Voices, Library tabs |
| `MainViewModel.kt` | State, generation flow, downloads, playback |
| `Engines.kt` | sherpa-onnx wrapper and the system TTS wrapper |
| `ModelManager.kt` | Voice pack download, safe tar extraction, model auto-detection |
| `ModelCatalog.kt` | List of downloadable voice packs |
| `AudioUtils.kt` | WAV read/write, AAC encoder |
| `Notes.kt` | Saved notes, sharing, export to Music |
| `Ads.kt` | Consent, ad loading and the frequency rules above |
| `MyVoice.kt` | Mic recorder, recording quality checks, saved voices |

Voice packs are unpacked with path-traversal and symlink checks, and downloads are HTTPS only, since the app pulls archives from the internet.

## Builds and signing

| Build | Ads | Signed with | Output |
|---|---|---|---|
| `debug` (test) | Google sample ad units | `app/voxlocal.keystore` (public, password `voxlocal`) | `VoxLocal-test.apk` on Releases |
| `release` (Play) | Real AdMob units | Private upload key from repo secrets | `VoxLocal-play.aab` in the workflow's Artifacts |

The upload key is never committed. CI reads it from four Actions secrets: `VOX_UPLOAD_KEYSTORE_BASE64`, `VOX_UPLOAD_STORE_PASSWORD`, `VOX_UPLOAD_KEY_ALIAS`, `VOX_UPLOAD_KEY_PASSWORD`. Without them the Play bundle is built unsigned.

Version code = workflow run number, so every Play upload is automatically higher than the last.

## Roadmap

- [ ] OGG/Opus export so WhatsApp shows it as a real voice message
- [ ] Background generation for very long text
- [ ] More Indian-language neural voices
- [ ] Favourite voices
- [ ] My Voice for Hindi once an on-device model supports it

## Credits

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) by k2-fsa for the on-device TTS runtime and converted models (Apache-2.0)
- Kokoro, KittenTTS and Piper voices, each under its own license
- Apache Commons Compress for unpacking voice packs
- [Pocket TTS](https://github.com/kyutai-labs/pocket-tts) by Kyutai for My Voice (weights CC BY 4.0)

## License

MIT. See [LICENSE](LICENSE).
