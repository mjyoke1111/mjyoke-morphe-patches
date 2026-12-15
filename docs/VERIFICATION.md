# Verification

## Startup investigation (2026-12-15)

Startup after the repair remains **unverified on Android**. Two device crash reports now confirm the previous startup failure: `SettingsRegistry.load()` throws `Resources$NotFoundException` for `piko_newx_settings_title` while creating `XApplication`.

The complete latest APK contained the NewX code and activity but no `piko_newx_*` strings. The resource finalizer added shared defaults, then stopped at the absent translation `values-af-rZA/shared/strings.xml` before adding NewX defaults. This bundle has partial translations; the collector had assumed a full 78-locale catalog.

The repair requires default strings but skips missing translations and unavailable built-in target locale folders, allowing Android to use default strings. Existing non-built-in locale creation is preserved. The crash handler now installs at shared `Utils.setContext(Context)` entry, ahead of shared initialization and application feature hooks.

Verification:

- The original collector reproduced the exact missing-file exception using Morphe's real resource context and stock X base APK; shared defaults were present and NewX defaults were absent.
- The repaired collector completed using the same backend, compiled `resources.apk`, and the compiled resource table contained `piko_newx_settings_title`.
- The unified JVM suite passed **131 tests**, with zero failures, errors, or skips. Android extension resource generation was excluded on this ARM host; the published unchanged extension supplied the runtime fixture.
- Emitted-Dalvik regression tests cover early handler ordering and low/high register calls. Locale policy tests cover required defaults, optional translations, unavailable built-in locales, and non-built-in locale creation.

The saved older `X-12.51.0-prod.01-patched.apk` had SHA-256 `52830d698cc8873a5b49278c954104c4b27082d700f003ef8a3f95309cf07d06` and a separate packaging defect: no native libraries and retained required splits. The latest inspected APK included all 19 ARM64 libraries and had a valid signature; that older packaging defect does not explain the confirmed missing-resource crash.

Repatch the complete stock APKM with the updated bundle and launch on Android to verify end-to-end startup. Build, signing, resource compilation, and JVM tests do not establish launch success.

### Comprehensive NewX translation, GIF export, and settings batch

- **Timeline & stacked comment-list auto-translate**: Removed the ineffective `FeatureSwitchesRepository.getBoolean` interface hook from v3.2.6/v3.3.0 and replaced it with a direct provider-backed hook in X's timeline/reply Grok presenter (`grok/c::a`). When Auto-translate is enabled and X omits a server-side `Available` (`l3`) payload, `PostTranslator.resolveTimelineTranslation` subscribes Compose via a semantically resolved `MutableState` (`androidx.compose.runtime.x1`), translates via the user's selected provider, and synthesizes `Available` (`l3`) so native display and "Show original"/"Show translation" work without poisoning Compose `remember`.
- **X Articles auto-translate (`newx.translation.article_auto`)**: Added R8-reorder-safe semantic resolution for X's native article models (`ArticleContent`, `ArticleSummary`, `Text`, `Markdown`, `Media`) and hooked the article reader composable (`v5::b`) right after `startRestartGroup`. `ArticleTranslator` batches paragraphs progressively, probes target language to skip already-matching articles, and restores originals cleanly when toggled off.
- **Shared translation cache & language handling**: Upgraded `TranslationCache` to a 512-entry LRU backed by standard `LinkedHashMap` with concurrent in-flight deduplication across text and post-ID (`FxTwitter`) keys, removed `GoogleProvider`'s redundant private cache, propagated X's detected source language into the post-menu Translate sheet, and filtered X's non-linguistic language codes (`und`, `zxx`, `qme`, `qam`, `qht`, `qct`, `qst`, `art`).
- **Opt-in animated `.gif` export (`newx.content.inline_download.gif_format`)**: Defaults to MP4 remux (`mp4`) and optionally converts X GIF MP4 streams into looping GIF89a `.gif` files (480px max, 15fps capped at 120 frames, rotation-aware) using pure-Java `MediaMetadataRetriever` + `NeuQuant` + `AnimatedGifEncoder`.
- **Settings UI polish, localization & DSL hygiene**: Standardized accessible section headers (`Theme.sectionHeader`), theme-aware error colors, padded pill search bar with clear button in Feature Switches, explicit Edit/Remove controls with confirmation dialogs in Translator and Verified Account Whitelist, live BCP-47 language preview, folder/filename hints in Download Options, full localization across all NewX extension UI strings, and resolved all DSL `order` collisions across categories.
- **Native text selection Web search**: Hardened query normalization, whitespace/duplicate guards, and intent creation in `NativeTextSelectionMenu`.

Verification:

- `:patches:compileKotlin`, `:patches:animalsnifferMain`, `:patches:test` (**131/131 passed**, including `SettingsAggregateValidationTest`), `:patches:checkExtensionDescriptors` (**255/255 references validated** against 6,640 classes / 38,453 methods across 5 `.mpe` files including freshly built `newx.mpe`), and `:patches:lintNewxResolvers` on `translation/` (**0 issues**).
- `:extensions:newx:compileReleaseJavaWithJavac` and `:extensions:newx:lintRelease` (`NewApi` minSdk 29 gate) passed.
- **246/246 pure-JVM NewX extension unit tests** passed across 28 test classes (including `TranslatorConfigTest`, `TranslationCacheTest`, `ArticleTranslatorTest`, `AnimatedGifEncoderTest`, `NativeTextSelectionMenuTest`, `NewXSettingsHostTest`, `InlineDownloadButtonTest`, `NewXDownloadFoldersTest`, and `NewXDownloaderTest`).
- `StringResourceSanitizer` verified **6,834 strings across 62 files** with 0 errors.
- **End-to-end real Morphe Patcher (`validate = true`) against stock X `12.51.0-prod.01` (`stock-base.apk`)**: **54 / 54 NewX patches applied**, 0 failures. Compiled `resources.arsc` verified to contain all 172/172 Java `StringRef` keys and 637/637 XML keys. Patched DEX bytecode was disassembled and verified for `grok/c::a`, `grok/r::c`, `v5::b`, `PostTranslator`, and `ArticleTranslator` with 0 register-bound errors.
- On-device Android UI rendering, live network translation across providers, and GIF playback still require repatching and launching on an Android device.

### Auto-translate on replies and detail views

X exposes two Grok translation presenter paths, and the native `grok_translations_post_auto_translation_is_enabled` switch only filled the translation UI state on the focused post/reply presenter; it did not start a request there. `grok_translations_post_auto_translation_is_enabled` and the presenter eligibility gate are still hooked, and the shared presenter compose path now also calls `PostTranslator.maybeAutoTranslate(presenter, state)`. When auto-translate is on, the post language differs from the target language, and the translation state is idle, the extension posts the same `RequestTranslation` event the translate button sends, so reply threads and post details use the selected provider automatically. Requests are guarded per post handler so recomposition does not repeat them.

The comment-card timeline presenter uses X's server-backed translation path rather than the focused presenter's client fetch. `FeatureSwitchesRepository.getBoolean` is therefore also wrapped so `grok_translations_post_auto_translation_is_enabled` returns true when the auto setting is enabled, letting the stacked reply list receive the same remote auto-translation treatment as the timeline.

Verification: patch/extension JVM compilation and the 131-test unified suite passed; the request still needs one Android launch to confirm translation in reply lists and post detail. No launch success was observed here.

### Translation and settings enhancements

- Auto-translate now compares language subtags correctly: en vs en-AU and pt vs pt-BR are treated as the same language, while Simplified and Traditional Chinese remain distinct.
- Translation results are cached in memory across providers and surfaces, with the cache cleared when provider/language settings change.
- The OpenAI-compatible prompt now includes the detected source language when available.
- Translator settings include a custom BCP-47 target-language entry (for example bn, fa or sv).
- Native text selection adds a Web search action using Android's ACTION_WEB_SEARCH.
- Settings polish: profile tab switches use the shared SwitchControl without double row padding and have an accessibility label; destructive/error text uses theme-aware accessible colors.

Verification: JVM tests and NewX Java compilation; on-device visual confirmation still required.

## Historical checks

The following records concern `v3.13.0-dev.3` and stock X `12.51.0-prod.01`.

## Build

- Command: `./gradlew buildAndroid generatePatchesList`
- Result: `BUILD SUCCESSFUL`
- Bundle: `patches-3.13.0-dev.3.mpp`
- Manifest: `Version: 3.13.0-dev.3`, `Patcher-Version: 2.8.2`

## Patch application

- Target: stock X `12.51.0-prod.01` (`versionCode 312510001`)
- Command: `morphe-cli patch --patches patches-3.13.0-dev.3.mpp X-12.51.0-prod.01.apk`
- Result: **55 / 55 NewX patches applied**, 0 failures, 84.2 seconds
- Patched APK: `X-12.51.0-prod.01-patched.apk`

## APK signature

```
apksigner verify --print-certs X-12.51.0-prod.01-patched.apk
Signer #1 certificate DN: CN=Morphe
Signer #1 certificate SHA-256 digest: 9c5a0219a3379de6081b1d2a68aee0bc517134f47dd81465041c182d5b1de929
```

## Bundle resolution

```
morphe-cli list-patches --patches https://github.com/mjyoke1111/mjyoke-morphe-patches
→ bundle (main) → v3.13.0-dev.3
→ Resolved patches (v3.13.0-dev.3)
```

## Checksums

See `SHA256SUMS` in the release assets.
