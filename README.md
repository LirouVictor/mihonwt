<div align="center">

<img src="./.github/assets/logo.png" alt="MihonWT logo" title="MihonWT logo" width="80"/>

# MihonWT

### Read manga and comics in your language, right in the bubbles

[![Latest release](https://img.shields.io/github/v/release/LirouVictor/mihonwt?labelColor=27303D&color=043b69)](https://github.com/LirouVictor/mihonwt/releases/latest)
[![License: Apache-2.0](https://img.shields.io/github/license/LirouVictor/mihonwt?labelColor=27303D&color=0877d2)](/LICENSE)

</div>

**[Official website](https://lirouvictor.github.io/mihonwt/?lang=en)** · [Português (Brasil)](README.pt-BR.md) · [Translation guide (PT-BR)](docs/TRADUCAO.md) · [Documentation (PT-BR)](docs/INDEX.md)

**MihonWT** is a manga reader for Android that translates the text **right inside the speech bubbles**. It reads
**English** comics, manga and webtoons and **Japanese raws**, and writes the translation in English, Brazilian
Portuguese, Spanish (Latin America or Spain), French, Italian or German. Prefer the artwork untouched? Tap a line to
see just its translation.

It works without an account, with the offline translator on your phone, or with DeepL, Gemini and other services.
MihonWT is an unofficial fork of [Mihon](https://github.com/mihonapp/mihon), independent of the Mihon project. Please
report MihonWT issues in this repository.

### Examples

Real screenshots from the app, with the original page on the left.

| Japanese raw | English | Portuguese |
| :---: | :---: | :---: |
| <img src="./.github/assets/samples/jjk-ja.jpg" alt="A Jujutsu Kaisen page with Japanese bubbles" width="260"/> | <img src="./.github/assets/samples/jjk-en.jpg" alt="The same page translated into English" width="260"/> | <img src="./.github/assets/samples/jjk-pt.jpg" alt="The same page translated into Portuguese" width="260"/> |

| English original | Spanish | Portuguese |
| :---: | :---: | :---: |
| <img src="./.github/assets/samples/dandadan-en.jpg" alt="A Dandadan page with English bubbles" width="260"/> | <img src="./.github/assets/samples/dandadan-es.jpg" alt="The same page translated into Spanish" width="260"/> | <img src="./.github/assets/samples/dandadan-pt.jpg" alt="The same page translated into Portuguese" width="260"/> |

<sub>Dandadan © Yukinobu Tatsu, Jujutsu Kaisen © Gege Akutami, Shueisha. Excerpts shown only to demonstrate the
translation. Drag to compare them on the [website](https://lirouvictor.github.io/mihonwt/?lang=en).</sub>

## Download

Get `MihonWT-vX.Y.Z.apk` from the [latest release](https://github.com/LirouVictor/mihonwt/releases/latest). Once
installed, use MihonWT's built-in updater to install new versions while keeping your library and settings.

MihonWT installs beside Mihon (its package is `app.mihonwt`), so you can keep both. It is built for arm64 phones and
requires Android 8.0 or higher.

## Translation

### Translate your first chapter

Open **Settings › Translation › Quick setup** and tap one of **English manga, offline**, **English manga, Gemini**,
**Japanese raws, offline** or **Japanese raws, Gemini**. They translate into the app's language; pick another under
**Translation language**. All of them turn off both automatic translation options. The Japanese ones select the
charspot reader, which downloads about 78 MB on first use. Gemini still needs your key and a compatible model.

For manual setup, follow these steps.

1. Open **Settings › Translation**. Pick **Translation language** and leave **ML Kit** and **Detector on this
   device** selected for your first try.
2. Choose **Translation service**. For a first test without an account, select **On this device (offline)**,
   leave text correction off and connect to Wi-Fi for the first language download. For Gemini, follow the
   key setup below.
3. To control usage, turn off **Translate the next chapter while reading** (the next chapter can start halfway through the current one)
   and leave translation on download off. Try one short chapter from an online source.
4. Tap the translation icon beside the chapter or in the reader’s bottom bar. Open the chapter menu for progress,
   errors and timings. Changing the language or OCR does not update saved chapters. Translating again replaces
   the previous result.

### Choose a service

| Service | What to set up | What the translator receives |
| --- | --- | --- |
| Gemini (default) | [Google AI Studio](https://aistudio.google.com/apikey) key and a model that accepts images | Text and page images |
| DeepL | [DeepL API](https://www.deepl.com/pro-api) key | Text |
| [Groq](https://console.groq.com/keys), [OpenRouter](https://openrouter.ai/settings/keys), [Cerebras](https://cloud.cerebras.ai/) | Provider key and a chat model | Text |
| OpenAI-compatible API | Trusted API base address, key and chat model | Text |
| On this device | No key or account | ML Kit translates locally after downloading language models |

For a listed provider, tap **Get an API key** when the key is missing. Sign in or register on the provider’s
site, check availability, pricing and quotas, then create and copy an API key. For Gemini, select or create
a project in AI Studio if prompted. Return to **Settings › Translation**, paste it under **API key** and
confirm. Under **Model**, choose a model available to your account if needed. DeepL has no model picker.

Each service keeps its own key and model. Keys are encrypted using Android Keystore and excluded from backups.
Re-enter them after reinstalling. Never include a key in a screenshot or issue.

**Network use.** Optional review sends text to Groq or Gemini and can send page images to Gemini even with
local translation. For an empty glossary, the app may look up the series title on AniList, Jikan and a
configured language model. Download pages and models beforehand and disconnect if you need no network traffic.

### Improve recognition

* **Wrong words** — Try ML Kit + PP-OCRv6 (about 31 MB on first use), which rereads only the bubbles that seem
  misread, or PP-OCRv6 alone, more accurate but slower. Both work best with the local detector. For manga lettering,
  ML Kit + Baberu rereads detected bubbles after a first download of about 158 MB. It requires the local detector.
* **Japanese raws** — Choose **Japanese** under **Manga language**. The charspot reader reads each bubble whole, in
  reading order and without furigana. On a test chapter, a larger Gemini model (flash rather than flash-lite)
  translated Japanese much better.
* **Phone storage** — **Settings › Translation** lists the downloaded models with their sizes and lets you delete them.
* **Missing captions** — Compare the local detector with OCR only, which may include sound effects. Gemini
  can also find bubbles when it translates. Check placement against the original.
* **Good text, poor fit** — Try tap mode to see the translation without covering the artwork.

### Features

* Translate English chapters or Japanese raws.
* Choose the language to translate into: Brazilian Portuguese, Latin American Spanish, Spanish from Spain, French,
  Italian, German or English. Every service supports all of them.
* Translate a chapter directly from the chapter list or the reader. The reader's translation button can start a
  translation, show translated pages or return to the original lettering.
* Translate chapters automatically after they download, with a queue and progress notifications.
* With translation ahead enabled, the next chapter is translated once you're halfway through a translated one.
* Choose Kalam Bold, Shantell Sans Bold, Bangers or Comic Neue Bold for translations.
* A tap mode that keeps the original lettering and shows the translation of the tapped bubble in a popup.
* Optional text review by Gemini (with or without images) or Groq (text only) before a text-only translator.
* Optional bubble finding by Gemini from the page images instead of the on-device detector, when Gemini translates.
* A starting glossary of each series' characters from [AniList](https://anilist.co/), filled before its first chapter.
* The chapter's translation menu shows progress, a ready-to-read status and errors with retry. Its timing report
  separates elapsed time from the sum of parallel batches and reports Gemini review separately from translation.

Open **Settings › Translation** to see your current OCR, review service, translator and target language together.
The individual settings are available below the summary.

### Chapter releases and translation groups

The chapter list distinguishes numbered chapters from releases when several groups publish the same chapter. Open
the chapter filter and choose **Choose chapter groups** to see how many distinct chapter numbers each group covers
out of those returned by the source. Choose **Only this group** and confirm to select one of the known groups.
Releases without a group label remain visible. With one group selected, the reader skips repeated numbered chapters
as you advance. The filter uses the chapter list already fetched from the source.

### Current limits

* Source text must be English or Japanese.
* Stylized text and numbers set sideways in vertical Japanese text can be harder to recognize.
* Local chapters can't be translated yet.

## Building

MihonWT builds like Mihon: `./gradlew assembleRelease` with JDK 21 and the Android SDK. Releases are built by the
`Release` workflow in GitHub Actions.

## Credits

[View contributors on GitHub](https://github.com/LirouVictor/mihonwt/graphs/contributors)

* [Mihon](https://github.com/mihonapp/mihon), the app this fork is built on, by Javier Tomás and the Mihon Open Source
  Project.
* [TachiyomiAT](https://github.com/mannu691/TachiyomiAT), where the translation module started.
* [ascon-bubble](https://huggingface.co/drmzero/ascon-bubble) by drmzero (Apache-2.0), the bundled bubble detector,
  taught from [comic-text-and-bubble-detector](https://huggingface.co/ogkalu/comic-text-and-bubble-detector) by ogkalu
  (Apache-2.0), run with [ONNX Runtime](https://onnxruntime.ai/).
* [Comic Neue](https://github.com/crozynski/comicneue) (SIL Open Font License), the font of the translations.
* [SCOWL](http://wordlist.aspell.net/) word lists, used to fix OCR mistakes.
* [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) and [RapidOCR](https://github.com/RapidAI/RapidOCR) for PP-OCRv6 recognition.
* [Baberu OCR](https://huggingface.co/genshiai-daichi/baberu-ocr) for rereading manga lettering.
* [manga-ocr-charspot](https://huggingface.co/muscgab/manga-ocr-charspot-small) by muscgab for reading Japanese
  bubbles (code Apache-2.0; weights CC BY-NC-SA 4.0, non-commercial use only), with ogkalu's detector downloaded to
  find Japanese captions, [AnimeText](https://huggingface.co/deepghs/AnimeText_yolo) by deepghs (GPL-3.0) to find
  lettering outside bubbles and [PP-OCRv6_manga](https://huggingface.co/Kellenok/PP-OCRv6_manga) by Kellenok to read
  their numbers again.
* [Hayai OCR](https://huggingface.co/JustANormalTinkerer/hayai-ocr-v2.7-supernova) by JustANormalTinkerer, an optional
  Japanese reader.
* The optional models that outline bubbles to fill them:
  [MangaLens](https://huggingface.co/huyvux3005/manga109-segmentation-bubble) by huyvux3005 (CC BY-NC 4.0,
  non-commercial use only), [yolov8m_seg-speech-bubble](https://huggingface.co/kitsumed/yolov8m_seg-speech-bubble)
  by kitsumed (GPL-3.0) and [MobileSAM](https://github.com/ChaoningZhang/MobileSAM) (Apache-2.0).
* [ML Kit](https://developers.google.com/ml-kit) text recognition and translation.

Their licences are in the app under **More › About › Open source licenses**.

### Disclaimer

The developer(s) of this application does not have any affiliation with the content providers available, and this
application hosts zero content.

### License

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>
