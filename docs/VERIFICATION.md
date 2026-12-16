# Verification

## v4.3.0 (X Enhanced v4.2.0 — master Auto-translate everywhere switch, fullscreen photo gallery & bio caption translation — 2026-12-17)

- **Summary of changes**:
  - **Master translation switch (`PostTranslator`, `QuotedPostTranslator`, `VideoCaptionTranslator`, `ArticleTranslator`, `DmTranslator`, `TranslatorPatch`, `strings.xml`)**: Added `Auto-translate everywhere` (`newx.translation.auto_all`, `order = 340`, default `false`) via `PostTranslator.autoTranslateAllEnabled()`, OR'd across timeline, quoted/nested posts, photo/video captions, bios, notifications, DMs, Community Notes, and X Articles while preserving per-article `Original` overrides, plus `AutoTranslateEverywhereTest`.
  - **Fullscreen photo gallery & Compose bio card hooks (`VideoCaptionTranslationHooks`, `VideoCaptionTranslator`, `strings.xml`)**: Extended flat-entity text hooks to `com.x.media` fullscreen photo captions (`translateVideoCaption`, `1` site) alongside `com.x.video.tab` (`4` sites) and hooked Compose bio cards across `com.x.profile.miniprofile`, `com.x.profile`, and `com.x.article.content` (`translateBioCaption`, `4` sites) using `expandRegistersOnOwner(..., numberOfParameterRegisters + 3)` and `ifEqz` range guards. Updated caption setting copy to **Auto-translate photo & video captions**.
- **Verification (Colab `xe-media-all`, stopped cleanly after verification; `BUILD SUCCESSFUL in 2m 3s`)**:
  - `:extensions:newx:testDebugUnitTest`: **661 / 661 passed** (`80` classes, incl. `AutoTranslateEverywhereTest` `4/4`, `0` failures, `0` errors, `0` skipped).
  - `:extensions:shared:library:testDebugUnitTest`: **0 / 0** (`0` failures, `0` errors, `0` skipped).
  - `:patches:test`: **152 / 152 passed** (`18` classes, `0` failures, `0` errors, `0` skipped).
  - `:patches:checkStringResources`: **Verified `13,510` strings**, no issues found (`1,096` `values/newx/strings.xml`).
  - `:extensions:newx:lintRelease`, `:patches:animalsnifferMain`, `:patches:checkExtensionDescriptors` (**166** refs / **5,286** classes / **33,665** methods), `:patches:lintNewxResolvers`: **all passed**.
  - **Release & downstream pipelines (`mjyoke-morphe-patches` `v4.3.0`)**: `patches-4.3.0.mpp` (`11,193,495` bytes, `101` patches = `79` X Enhanced + `22` G Photos Ultimate); downstream `Sync NewX updates to x-enhanced` (`#49881127094`) and `Build Prebuilt X Enhanced to Cloudflare R2` (`#49881127055`) completed with `success`.
  - **Real Morphe Patcher (`validate = true`) against stock X `12.51.0-prod.01` (`stock-base.apk`) across all 4 modes (`VERIFY_4_MODES_ALL_GREEN`)**:
    - `main`: **73 / 73 applied**, `failed = 0`, `regErrors = 0`, `reachableUnpatched = 0`, **`1,096 / 1,096`** ARSC strings, `mediaCaptionCalls = 1`, `videoTabCalls = 4`, `bioCaptionCalls = 4`, `wvBound = 1`, `wvState = 1`, `wvRelease = 1`, `wvPageFinished = 1`.
    - `clone-xenhanced`: **75 / 75 applied**, `failed = 0`, `regErrors = 0`, `reachableUnpatched = 0`, **`1,096 / 1,096`** ARSC strings, `mediaCaptionCalls = 1`, `videoTabCalls = 4`, `bioCaptionCalls = 4`, `wvBound = 1`, `wvState = 1`, `wvRelease = 1`, `wvPageFinished = 1`.
    - `alt` (`NewX: Restore Twitter branding` + `NewX: Clone`): **2 / 2 applied**, `failed = 0`, `regErrors = 0`, `reachableUnpatched = 0`, **`1,096 / 1,096`** ARSC strings.
    - `mount`: **72 / 72 applied**, `failed = 0`, `regErrors = 0`, `reachableUnpatched = 0`, **`1,096 / 1,096`** ARSC strings, `mediaCaptionCalls = 1`, `videoTabCalls = 4`, `bioCaptionCalls = 4`, `wvBound = 1`, `wvState = 1`, `wvRelease = 1`, `wvPageFinished = 1`.

## X Enhanced v4.1.0 instant scroll-ahead translation, mixed-language batching, zero-flash post detail & pre-translate hold (2026-12-17)

- **Summary of changes**:
  - **Providers, TLS pre-warm & expanded cache (`TranslationProvider`, `GoogleProvider`, `BingProvider`, `TranslationHttp`, `TranslationCache`)**: Added `supportsMixedLanguageBatch()` (`true` on Google & Bing), `TranslationHttp.prewarmConnection()` keep-alive socket pre-warm (`clients5.google.com/generate_204`, `edge.microsoft.com/`), and doubled cache capacities (`4,096` in-memory LRU, `2,048` disk entries, `2 MiB` disk cap).
  - **Tail-sliced timeline entry extraction (`NewXTimelineFilter`)**: Added `PrefetchPostEntry` (`canonicalPost`, `quotedPost`, `nestedQuotedPost`) and tail-sliced `extractTimelineEntriesForPrefetch(..., maxEntries)` so scroll-ahead continues past the first 48 posts and extracts nested quoted posts when `QuotedPostTranslator.isNestedEnabled()` is active.
  - **Scroll-ahead prefetch, mixed-language batching, dedup & pre-translate hold (`PostTranslator`, `TranslatorPatch`, `strings.xml`)**: Added 512-entry tracked snapshots with `+30 / -4` scroll-ahead window, `BoundedPrefetchPriorityQueue(64)` priority executor, mixed-language batching across timeline/quoted/video (`ACTIVE_PREFETCH_TEXT_KEYS` dedup), optional `newx.translation.pretranslate_hold` (`order = 360`, default `true`, up to `450 ms` on background feed loads, non-blocking on main thread), `initOnAppCreate(Context)` disk-cache + TLS pre-warm hook on `Application.onCreate`, and synchronous cached `resolveDetailInitialTranslation` + `formatTimelineSourceLabel` hooks in `grok/r;<init>`.
  - **Quoted & video caption translators + regression tests (`QuotedPostTranslator`, `VideoCaptionTranslator`, `TimelinePrefetchTest`, `QuotedPostTranslatorTest`, `VideoCaptionTranslatorTest`, `TranslationCacheTest`)**: Added frame-boundary quoted-post batch coalescing (`QUOTED_ON_SCREEN_BATCH_SIZE = 12`), shared active-prefetch deduplication + failure recovery hooks (`onPrefetchedTranslation`, `onPrefetchedFailure`), and comprehensive unit tests.
- **Verification (Colab `x-instant-trans`, stopped cleanly after verification)**:
  - `:extensions:newx:testDebugUnitTest`: **649 / 649 passed** (78 classes, 0 failures, 0 errors, 0 skipped).
  - `:extensions:gphotos:library:testDebugUnitTest`: **27 / 27 passed** (4 classes, 0 failures, 0 errors, 0 skipped).
  - `:extensions:shared:library:testDebugUnitTest`: **0 / 0** (0 failures, 0 errors, 0 skipped).
  - `:patches:test`: **154 / 154 passed** (19 classes, 0 failures, 0 errors, 0 skipped).
  - `:extensions:newx:lintRelease`, `:patches:animalsnifferMain`, `:patches:checkExtensionDescriptors` (**235** references validated against **6,813** classes / **39,803** methods in `4` `.mpe` files), `:patches:lintNewxResolvers`, `:patches:build`, `:patches:buildAndroid`, `:patches:generatePatchesList`: **all passed** (`101` patches = `79` NewX + `22` Google Photos; `.mpp` = `11,161,019` bytes; `1,094` `values/newx/strings.xml`, `3` shared, `782` `twitter-bring-back`).
  - **Real Morphe Patcher (`validate = true`) against stock X `12.51.0-prod.01` (`stock-base.apk`) across all 4 modes**:
    - `main`: **73 / 73 applied**, `failed = 0`, 21 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,094 / 1,094` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true`, `bakedUrl = false`, `readAllEntities = true`, `videoCalls = 4`, `nestedCalls = 1`, `nestedGet = true`, `appInit = 1`, `detailInitial = 2`, `detailLabel = 1` (`17s`).
    - `clone-xenhanced`: **75 / 75 applied**, `failed = 0`, 21 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,094 / 1,094` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true`, `bakedUrl = true`, `readAllEntities = true`, `videoCalls = 4`, `nestedCalls = 1`, `nestedGet = true`, `appInit = 1`, `detailInitial = 2`, `detailLabel = 1` (`12s`).
    - `alt` (`NewX: Restore Twitter branding` + `NewX: Clone`): **2 / 2 applied**, `failed = 0`, 5 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,094 / 1,094` ARSC strings (`4s`).
    - `mount`: **72 / 72 applied**, `failed = 0`, 20 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,094 / 1,094` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true`, `bakedUrl = false`, `readAllEntities = true`, `videoCalls = 4`, `nestedCalls = 1`, `nestedGet = true`, `appInit = 1`, `detailInitial = 2`, `detailLabel = 1` (`11s`).

## X Enhanced v4.0.0 legacy removal, slimming, Google anti-429 & video/sub-quote translation (2026-12-16)

- **Summary of changes**:
  - **Legacy Twitter removal & whole-project slimming (`patches`, `extensions`, `shared`)**: Removed legacy pre-NewX `Twitter` patches, extensions, and Twitter resource packs while keeping **X Enhanced (`NewX`, 79 patches)** and **G Photos Ultimate (`Google Photos`, 22 patches)** — **101 patches total** — at full feature parity (`twitter/bringbacktwitter` icons & strings preserved for `NewX: Restore Twitter branding`). Added single-pass `DexScanHelper`, shared `NewXBytecodeHelpers`, `ReflectionCache` (`minSdk=23`), `DiagnosticRedactor` fast-paths, `ToolkitUiBuilder`, modernized Morphe APIs across patches, and consolidated bloated GPhotos/NewX monoliths (reducing `.mpp` bundle size from `15,986,830` bytes to **`11,143,438` bytes**, **`-30.3%`**).
  - **Google anti-429 (`clients5`) & provider hardening (`GoogleProvider`, `LingvaProvider`, `PostTranslator`, `TranslationHttp`)**: Promoted `/translate_a/t?client=dict-chrome-ex` multi-host POST (`clients5.google.com`, `translate.googleapis.com`, `translate.google.com` with sticky `preferredHostIndex`, `Semaphore(4)`, `DICT_MAX_BATCH_ITEMS=12`, forced `sl=auto` on multi-`q` batches, and legacy `gtx` fallback) to avoid `translate.googleapis.com` mobile-IP `HTTP 429` throttling that triggered automatic Bing failover. Reduced cooldowns to `RATE_LIMIT_COOLDOWN_MS = 30_000L` / `TRANSIENT_ERROR_COOLDOWN_MS = 10_000L`, increased `ON_SCREEN_BATCH_SIZE` & `PREFETCH_BATCH_SIZE` to `12`, and added multi-mirror fallback + explicit self-host error guidance in `LingvaProvider`.
  - **Immersive video player captions auto-translation (`VideoCaptionTranslator`, `VideoCaptionTranslationHooks`, `TranslatorPatch`)**: Added toggle **`Auto-translate video captions`** (`newx.translation.video_auto`, `order = 399`) and hooked `com.x.video.tab` flat-entity text composable calls via `expandRegistersOnOwner` + high-register `/range` hooks with synchronized entity re-spanning (`PostEntitySpanner.readAllEntities`) and `DisplayTextRange` adjustment.
  - **Nested quote-of-a-quote ("sub-quote") auto-translation (`QuotedPostTranslator`, `QuotedPostTranslationHooks`, `TimelineTextModelAdapterPatch`, `NewXTimelineFilter`)**: Added toggle **`Auto-translate nested quoted posts`** (`newx.translation.nested_quoted_auto`, `order = 397`) plus `getNestedQuotedCanonicalPost` prefetch & inline preview translation inside `com.x.ui.common.post.quote.nested`.
  - **Helper bugfixes caught in verification**: Fixed `NewXBytecodeHelpers.writesRegisterSlot` / `writesWideRegisterRange` via `writtenRegisterOrNull()` so wide opcodes (`SGET_WIDE`, `MOVE_WIDE`) are recognized properly by `DynamicColorPatch` (fixing `NewX: Theme` XDS singleton resolution), and added `NewXBytecodeHelpersTest`.
- **Verification (Colab `x-mega-opt`, stopped cleanly after verification)**:
  - `:extensions:newx:testDebugUnitTest`: **640 / 640 passed** (78 classes, 0 failures, 0 errors, 0 skipped).
  - `:extensions:gphotos:library:testDebugUnitTest`: **27 / 27 passed** (4 classes, 0 failures, 0 errors, 0 skipped).
  - `:extensions:shared:library:testDebugUnitTest`: **0 / 0** (0 failures, 0 errors, 0 skipped).
  - `:patches:test`: **154 / 154 passed** (19 classes, 0 failed, 0 errors, 0 skipped, including `NewXBytecodeHelpersTest`).
  - `:extensions:newx:lintRelease` (`minSdk=29`), `:patches:animalsnifferMain`, `:patches:checkExtensionDescriptors` (**235/235** validated references against 6,791 classes / 39,676 methods in 4 `.mpe` files), `:patches:lintNewxResolvers` (**0 issues**), `:patches:build`, `:patches:buildAndroid`, `:patches:generatePatchesList`: **all passed** (`101` patches = `79` NewX + `22` Google Photos; `.mpp` = `11,143,438` bytes; `1,092` `values/newx/strings.xml`, `3` shared, `782` `twitter-bring-back`).
  - **`MegaBench` hot-path JVM microbenchmarks (Colab `x-mega-opt`)**:
    - `ReflectionCache` (`200,000` lookups): raw `121.73 ms` -> cached hit `15.38 ms` (**7.9x**), negative cached miss `11.79 ms` (**10.3x**).
    - `DiagnosticRedactor.sanitize` (`50,000` calls): naive sequential regexes `3,098.59 ms` -> pre-checked `83.87 ms` (**36.9x**).
  - **Real Morphe Patcher (`validate = true`) against stock X `12.51.0-prod.01` (`stock-base.apk`) across all 4 modes**:
    - `main`: **73 / 73 applied**, `failed = 0`, 21 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,092 / 1,092` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true`, `bakedUrl = false`, `readAllEntities = true`, `videoCalls = 4`, `nestedCalls = 1`, `nestedGet = true` (`27s`).
    - `clone-xenhanced`: **75 / 75 applied**, `failed = 0`, 21 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,092 / 1,092` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true`, `bakedUrl = true`, `readAllEntities = true`, `videoCalls = 4`, `nestedCalls = 1`, `nestedGet = true` (`20s`).
    - `alt` (`NewX: Restore Twitter branding` + `NewX: Clone`): **2 / 2 applied**, `failed = 0`, 5 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,092 / 1,092` ARSC strings (`7s`).
    - `mount`: **72 / 72 applied**, `failed = 0`, 20 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,092 / 1,092` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true`, `bakedUrl = false`, `readAllEntities = true`, `videoCalls = 4`, `nestedCalls = 1`, `nestedGet = true` (`17s`).
  - Live HTTP probes confirmed Google `clients5.google.com/translate_a/t?client=dict-chrome-ex` POST (`sl=auto`) returning `HTTP 200` (`5/5`, mixed script multi-`q` `1,134 ms`) on mobile IP where `translate.googleapis.com` `gtx` returned `HTTP 429`; `api.fxtwitter.com` returned `HTTP 200` (`945–1,934 ms`); public Lingva instances currently fail with Cloudflare `403`/5xx/expired certs unless self-hosted.

## NewX v3.9.0 instant timeline auto-translation, native batching & persistent cache (2026-12-16)

- **Summary of changes**:
  - **Timeline prefetch & frame-boundary coalescing (`NewXTimelineFilter`, `PostTranslator`, `QuotedPostTranslator`, `TranslatorPatch`)**: Hooks `NewXTimelineFilter.filterTimelineItems` to prefetch eligible posts (priority batch of top 5 in scroll order, then `sourceHint`-grouped chunks of up to 8, plus quoted-post visible text) on a dedicated background `PREFETCH_EXECUTOR` (3 threads) alongside a 6-thread `TIMELINE_EXECUTOR` and 4-thread `QUOTED_EXECUTOR`. Coalesces rapid Compose timeline renders on the same looper frame into single multi-post batch calls (`enqueueOnScreenBatchItem` / `flushPendingOnScreenBatch`), and patches `PostTranslator.isPatchEnabled()` via `TranslatorPatch`.
  - **Native batching & script-bucketed Google auto-detect (`GoogleProvider`, `BingProvider`)**: Implemented `GoogleProvider.translateBatch` (up to 8 items / 1,200 code points via collision-safe `<<<901xxx>>>` sentinels, `sl=auto` `dominantScriptBucket` separation so mixed-script batches never poison Google's auto-detector, per-piece untranslated foreign-script repair, and parallel line repair capped at 4) and `BingProvider.translateBatch` (keyless Edge batching chunked at 15 items / 4,000 chars).
  - **HTTP keep-alive, gzip & circuit breaker (`TranslationHttp`, `PostTranslator`)**: Enabled persistent HTTP keep-alive (`http.keepAlive=true`, `http.maxConnections=12`, reusing 2xx connections), gzip request/response decoding, tightened 6s/8s timeouts, and added a per-provider cooldown circuit breaker (`60s` on HTTP 429, `15s` on transient/5xx with `runWithFastFail`) that routes subsequent items directly to Bing.
  - **2048-entry LRU + binary disk cache (`TranslationCache`, `PostTranslator`, `QuotedPostTranslator`)**: Expanded in-memory LRU from 512 to 2048 entries, added `AUTO_INDEX` so `source=null` lookups hit hinted cache entries in memory and on disk reload, added crash-safe binary disk LRU (`piko_translation_cache_v1.bin`, up to 1024 entries / 1 MiB, 3s debounced atomic `.tmp` swap), and switched `PostTranslator.translate()` / `QuotedPostTranslator` to check cache synchronously before spinner creation or `TextClassifier` IPC.
- **Verification (Colab `x-trans-fast`, stopped after verification)**:
  - `:extensions:newx:testDebugUnitTest`: **618 / 618 passed** (76 classes, 0 failed, 0 errors, 0 skipped, including new `TimelinePrefetchTest` and expanded `TranslationHttpTest`, `TranslationCacheTest`, `ProviderHelpersTest`, `BingProviderTest`, `PostTranslatorTest`, `QuotedPostTranslatorTest`).
  - `:patches:test`: **152 / 152 passed** (18 classes, 0 failed, 0 errors, 0 skipped).
  - `:extensions:newx:lintRelease` (`minSdk=29`), `:patches:animalsnifferMain`, `:patches:checkExtensionDescriptors` (**301/301** validated references across 7,234 classes / 41,523 methods in 5 `.mpe` files), `:patches:lintNewxResolvers` (**0 issues**), `:patches:build`, `:patches:buildAndroid`, `:patches:generatePatchesList`: **all passed** (`.mpp` = 15,986,830 bytes; **1,088** parsed `values/newx/strings.xml` entries, 0 duplicates).
  - **Live Colab HTTP batch verification**: Google `sl=auto` gzip batch preserved **18 / 18** per-script and **6 / 6** mixed sentinel tokens (`558.8–1172.2 ms` initial cold latency, **`44.4 ms`** warm keep-alive repeat); keyless Bing Edge endpoint returned HTTP `200` with **10 / 10** aligned translations on a 10-language mixed batch in **`346.5 ms`** (cold) / **`195.2 ms`** (warm).
  - **Real Morphe Patcher (`validate = true`)** against stock X `12.51.0-prod.01` (`stock-base.apk`):
    - `main` (default NewX patches): **73 / 73 applied**, `failed = 0`, 21 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,088 / 1,088` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true`, `bakedUrl = false` (`19s`).
    - `clone-xenhanced`: **75 / 75 applied**, `failed = 0`, 21 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,088 / 1,088` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true`, `bakedUrl = true` (`13s`).
    - `alt` (`NewX: Restore Twitter branding` + `NewX: Clone`): **2 / 2 applied**, `failed = 0`, 5 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,088 / 1,088` ARSC strings, `updatePatchEnabled = false`, `translatorPatchEnabled = false` (`4s`).
    - `mount`: **72 / 72 applied**, `failed = 0`, 20 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,088 / 1,088` ARSC strings, `updatePatchEnabled = true`, `translatorPatchEnabled = true` (`11s`).

## NewX v3.8.0 in-app auto-updater, Clone rebrand & R2 auto-builder (2026-12-16)

- **Summary of changes**:
  - **Clone defaults rebranded**: Updated `NewX: Clone` (`ClonePatch.kt`) defaults from `com.twitter.android.piko` / `X Piko` to `com.twitter.android.xenhanced` / `X Enhanced`.
  - **In-app updater extension (`app.morphe.extension.newx.updates`)**: Added `UpdateManifest` (R2 schema v1 + GitHub Releases fallback, HTTPS-only URL filtering, SemVer/X-version comparator, ABI + signing-cert + versionCode matcher), `AppUpdateConfig` (`isPatchEnabled` / `getBakedFeedUrl` patch hooks + 24h auto-check throttle & custom feed override), `ApkInstallerHelper` (HTTPS redirect guard, streaming SHA-256 verification, archive cert inspection, `PackageInstaller.Session` single-APK + split-bundle install), `AppUpdateInstallReceiver`, `AppUpdateManager` (6s delayed background check + Android/in-app notifications), and `AppUpdatesFragment` (`X Enhanced → Advanced → App updates`) plus notification deep-link in `NewXSettingsActivity`.
  - **`NewX: App updates` patch (`AppUpdatesPatch.kt`)**: Default-enabled patch adding `REQUEST_INSTALL_PACKAGES`, registering `AppUpdateInstallReceiver`, exposing `defaultUpdateFeedUrl` patch option, registering `AppUpdatesFragment` (`order = 50`), and patching `AppUpdateConfig`.
  - **Workflows & setup docs**: Added `.github/workflows/build_prebuilt_r2.yml` (patches-free GitHub repo, optional off-GitHub R2 prebuilt APK + `update.json` publisher), `.github/workflows/check_x_updates.yml`, `.github/workflows/sync_x_enhanced.yml`, and `docs/r2_updater_setup.md`.
- **Verification (Colab `morphe-x5`, stopped after verification)**:
  - `:extensions:newx:testDebugUnitTest`: **587 / 587 passed** (75 classes, 0 failed, 0 skipped, including new `UpdateManifestTest`, `AppUpdateConfigTest`, and `ApkInstallerHelperTest`).
  - `:patches:test`: **152 / 152 passed** (18 classes, 0 failed, 0 skipped, including new `AppUpdatesAndClonePatchTest`).
  - `:extensions:newx:lintRelease` (`NewApi` minSdk 29), `:patches:animalsnifferMain`, `:patches:checkExtensionDescriptors` (**301/301** references across 7,182 classes / 41,282 methods in 5 `.mpe` files), `:patches:lintNewxResolvers` (**0 issues**), `:patches:build`, `:patches:buildAndroid`, `:patches:generatePatchesList`: **all passed** (`.mpp` = 15,965,077 bytes; **1,088** parsed `values/newx/strings.xml` entries).
  - **Real Morphe Patcher (`validate = true`)** against stock X `12.51.0-prod.01` (`stock-base.apk`):
    - `main` (default NewX patches including `NewX: App updates`): passed all assertions (`failed = 0`, `regErrors = 0`, `reachableUnpatched = 0`, `isPatchEnabled = true`, `REQUEST_INSTALL_PACKAGES` + `AppUpdateInstallReceiver` verified in `AndroidManifest.xml`, `1,088 / 1,088` compiled ARSC strings).
    - `clone-xenhanced` (`X Enhanced branding` + `NewX: Clone` defaults + `NewX: App updates` with baked feed URL): **75 / 75 applied**, `failed = 0`, 21 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,088 / 1,088` compiled ARSC strings, `isPatchEnabled = true`, `bakedUrl = true`, `aapt2 dump badging` confirmed `com.twitter.android.xenhanced` / `X Enhanced`, `REQUEST_INSTALL_PACKAGES` + `AppUpdateInstallReceiver` verified in manifest.
    - `alt` (`NewX: Restore Twitter branding` + `NewX: Clone`): **2 / 2 applied**, `failed = 0`, 5 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,088 / 1,088` ARSC strings.
    - `mount` (Mount-compatible NewX patches, `NewX: Clone` excluded): **72 / 72 applied**, `failed = 0`, 20 DEX files, `regErrors = 0`, `reachableUnpatched = 0`, `1,088 / 1,088` ARSC strings.
  - Note: `:patches:checkStringResources` targets `values/instagram/strings.xml` from `x-enhanced`; `values/newx/strings.xml` was verified by XML parsing plus full `aapt2` / `ArsclibResourceCoder` compilation above. Live on-device install flow and Cloudflare R2 uploads remain to be exercised after setting R2 + keystore secrets.

## NewX v3.7.0 expanded languages, partial-translation repair & auto-translate coverage (2026-12-16)

- **Summary of changes**:
  - **113+ target & excluded languages with searchable trays**: Expanded `TranslatorConfig.TARGET_LANGUAGES` from 22 to 114 entries (Device language + 113 alphabetically sorted world languages with full Unicode script mappings) and added live search filtering by language name or BCP-47 tag in both the `Translate to` and `Never auto-translate` trays (`TranslatorFragment`, `strings.xml`).
  - **Google partial-translation repair & code normalization**: Added `GoogleProvider.googleLanguage()` normalization (Chinese script variants, Norwegian `nb`/`nn`→`no`, Filipino `fil`→`tl`, Serbian, regional variants), dropped legacy `&source=popup5`, and implemented verbatim missed-line detection & affix-peeled repair (one batched call + bounded per-line fallback) so emoji/bullet-prefixed and mixed-script lines (`✅ ...`, `① ...`, headers) are no longer left untranslated.
  - **Bing Edge keyless endpoint & multi-provider failover**: Migrated `BingProvider` off the retired `edge.microsoft.com/translate/auth` (HTTP 404) onto the live keyless `https://edge.microsoft.com/translate/translatetext` JSON batch endpoint with expanded BCP-47 mappings (`ku`→`kmr`, `ckb`→`ku`, `mn`→`mn-Cyrl`, `yue`), and upgraded `PostTranslator` fallback chaining (`Google → Bing`, `Bing → Google`, `other → Google → Bing`) to recover from Google HTTP 429 rate limits.
  - **Same-script, mixed-script & mis-tag auto-translate coverage**: Added `LanguageDetector` (Simplified/Traditional Chinese, Arabic/Persian/Urdu, Cyrillic variants, 15 Latin-script languages, pure-Han mis-tagged as `ja` override, and background API 29+ `TextClassifier.detectLanguage()` check), weighted CJK scripts `3×` in `TranslatorConfig.hasDistinctForeignScript()` + added symmetric `ja`/pure-Han exclusion guard, wired `LanguageDetector` across `PostTranslator`, `QuotedPostTranslator`, `DmTranslator`, and mixed-language `ArticleTranslator` preview cards, added timeline state text-hash keying, single delayed auto-retry on failed cards, source-label mis-tag repair, and DM Compose epoch invalidation.
- **Verification**:
  - `:extensions:newx:testDebugUnitTest`: **578 / 578 passed** (72 classes, 0 failed, 0 skipped, including new `LanguageDetectorTest` and Google partial-translation / Bing keyless / fallback-chain regression suites).
  - `:patches:test`: **150 / 150 passed** (17 classes, 0 failed, 0 skipped).
  - `:extensions:newx:lintRelease` (API 29 `NewApi` clean), `:patches:animalsnifferMain`, `:patches:checkExtensionDescriptors`, `:patches:lintNewxResolvers`, `:patches:build`, `:patches:buildAndroid`, `:patches:generatePatchesList`: **BUILD SUCCESSFUL** (176 patches total, 76 `NewX:*`, `.mpp` = 15,933,132 bytes).
  - **Real Morphe Patcher (`validate = true`)** against stock X `12.51.0-prod.01` (`stock-base.apk`):
    - `main`: **74 / 74 applied**, `failed = 0`, 18 DEX files (155,276 classes, 216 translation classes), `regErrors = 0`, `reachableUnpatched = 0`, **1,035 / 1,035** compiled ARSC strings.
    - `alt`: **2 / 2 applied**, `failed = 0`, 5 DEX files (42,172 classes), `regErrors = 0`, `reachableUnpatched = 0`, **1,035 / 1,035** compiled ARSC strings.
    - `mount`: **74 / 74 applied**, `failed = 0`, 18 DEX files (155,276 classes, 216 translation classes), `regErrors = 0`, `reachableUnpatched = 0`, **1,035 / 1,035** compiled ARSC strings.
  - On-device Android UI rendering of the searchable language trays and live network translation behavior on-device remain to be exercised after updating the patch bundle and reinstalling on Android.

## NewX v3.6.1 startup `VerifyError` hotfix & full ART type-flow verification (2026-12-16)

- **Root causes fixed**:
  1. `TimelineTextModelAdapterPatch` (`NewXTimelineFilter.getPostText`): `if-eqz` after `move-object work, p0` jumped directly to `return-object` without resetting `work` to `const/4 0`, causing ART to join `Reference: java.lang.Object` with `Reference: java.lang.String` on a `String`-returning method. Fixed via a dedicated `POST_TEXT_NULL_LABEL` emitting `const/4 work, 0; return-object work`.
  2. `TimelineAdModelAdapterPatch` (`isTimelinePrompt`, `getPromptEntryId`, `getPromptClientEventInfo`): `patchBridge` called `scratchRegister()` on 1-register static stubs (`p0 = v0`), aliasing `check` onto `v0` so `instance-of v0, v0` clobbered the `Object` parameter before subsequent `instance-of`/`check-cast` instructions. Fixed via `preparePromptBridge` reserving dedicated local `v0` below `p0 >= 1`.
  3. Rebranded remaining user-facing `"Piko crash..."` toast/notification/filename/clipboard strings (`NewXCrashHandler`, `NewXCrashCopyReceiver`, `BookmarkFoldersScreen`, `ServerLogExportAction`, `strings.xml`) to `"X Enhanced ..."`.
- **Verification**:
  - `:extensions:newx:testDebugUnitTest`: **569 / 569 passed** (71 classes, 0 failed).
  - `:patches:test`: **150 / 150 passed** (17 classes, 0 failed, including new `TimelinePromptBridgeVerifierTest` regression suite).
  - `:extensions:newx:lintRelease`, `:patches:animalsnifferMain`, `:patches:checkExtensionDescriptors` (301/301), `:patches:lintNewxResolvers` (0 findings), `buildAndroid`, `generatePatchesList`: **BUILD SUCCESSFUL**.
  - **Real Morphe Patcher (`validate = true`) + ART-faithful Dalvik type-flow verifier** against stock X `12.51.0-prod.01` + `android.jar` (6,227 classes, 1,110 interfaces):
    - `main`: **74 / 74 applied**, `failed = 0`, 18 DEX files, **1,175 modified + extension classes type-verified**, `regErrors = 0`, `artTypeErrors = 0`, `reachableUnpatched = 0`, **1,033 / 1,033** ARSC strings.
    - `alt`: **2 / 2 applied**, `failed = 0`, 5 DEX files, `regErrors = 0`, `artTypeErrors = 0`, **1,033 / 1,033** ARSC strings.
    - `mount`: **74 / 74 applied**, `failed = 0`, 18 DEX files, **1,175 classes type-verified**, `regErrors = 0`, `artTypeErrors = 0`, `reachableUnpatched = 0`, **1,033 / 1,033** ARSC strings.

## NewX v3.6.0 full-suite & 3-mode APK verification (2026-12-16)

All compilation, static analysis, unit tests, bundle builds, and end-to-end real Morphe Patcher (`validate = true`) APK patching were executed on an x86_64 Linux build host (JDK 21, Android SDK 36, `aapt2` 36.0.0) against stock X `12.51.0-prod.01` (`stock-base.apk`, `versionCode 312510001`).

### Summary of v3.6.0 changes verified

- **Comments/replies auto-translation & Translation v3**:
  - Fixed short mixed-script reply auto-translation (`hasDistinctForeignScript` ratio/accounting overhaul + `shouldAutoTranslate` mis-tagged server language override + `effectiveSourceHint` auto-detect clearing + `shouldCreateTimelineTranslator` notifications fast-path + Compose invalidation epoch + higher thread/queue/LRU capacity).
  - Added 5 translation providers: **Bing** (Edge JWT with 8-min cache & native batching), **Lingva** (free default + self-hosted), **Anthropic Claude** (Messages API), **Google Gemini** (REST API with `x-goog-api-key` header), and **DeepLX** (self-hosted), plus hardened `TranslationHttp` credential redaction.
  - Added `PostEntitySpanner` (code-point-accurate clickable `@mentions`, `#hashtags`, `$cashtags`, and URLs on translated posts), per-article floating `Translate` / `Original` pill bound to Essenty `Lifecycle`, Article preview-card auto-translate (timeline & chat cards), inline Quoted-post auto-translate (`newx.translation.quoted_auto`), and standalone **`NewX: DM translator`** (`newx.translation.dm_auto`).
- **Root Mount support & Bypass Withheld**:
  - Added `MountComponentProxy` / `MountComponentProxyPatch` and `requiresPackageChange` availability gating (`NewX: Clone` unavailable on `InstallerType.MOUNT`, all other 74 NewX patches mount-compatible).
  - Added opt-in **`NewX: Bypass withheld restrictions`** (`defaultValue = false`, empty default relay URL, OkHttp relay/proxy interceptor, setup guide + worker templates).
- **Downloads, Video Player & Media**:
  - Added gallery-viewer Save redirect (handling R8-outlined `SuspendLambda` helpers), Live/HLS replay downloads (`"wt"`→`"w"` SAF hardening), **`NewX: Native player for video website cards`**, and pure-Java **Animated WebP** export (`AnimatedWebpEncoder`, `gif_format=webp`).
  - Added Video Player overlay auto-hide timer (`1s`/`2s`/`3s`/`5s`/`10s`/`never`), disable double-tap-to-like (primary gesture lambda + `instance-of` guard), and Force PiP (direct & outlined `setAutoEnterEnabled` + API 31+ `onUserLeaveHint` SDK cap).
- **Navigation, Privacy, Filtering & Settings**:
  - Added cold-start NavBar replacement dispatch before drawer opens (`c0.<init>` capture + `c0->l` singleton dispatch), Search tabs hiding (`Top`/`Latest`/`People`/`Media`/`Lists` with initial hidden-tab resolution), and `ScribesWorker.doWork` + periodic-flush bytecode telemetry blocking.
  - Upgraded Post Filter v3 (7 media modes, hashtags, language filter, timeline scopes, rule expiration), added `NewXSettingsSearchEnhancer` (sub-screen keyword indexing), and added **`NewX: Per-category settings reset`**.

### Verification evidence

- `:extensions:newx:testDebugUnitTest`: **569 / 569 passed** (71 test classes, 0 failures, 0 errors, 0 skipped).
- `:patches:test`: **148 / 148 passed** (16 test classes, 0 failures, 0 errors, including `SettingsAggregateValidationTest`).
- `:extensions:newx:lintRelease`: **PASSED** (0 errors, `NewApi` minSdk 29 gate).
- `:patches:animalsnifferMain`: **PASSED**.
- `:patches:checkExtensionDescriptors`: **PASSED** (**301 / 301 references validated** against 7,134 classes / 41,010 methods across 5 `.mpe` files).
- `:patches:lintNewxResolvers`: **PASSED** (**0 gating findings, 0 advisory findings** across all of `patches/src/main/kotlin/app/crimera/patches/newx`).
- `:patches:build`, `buildAndroid`, and `generatePatchesList`: **BUILD SUCCESSFUL** (176 total patches loaded: 76 `NewX:*` + 2 shared/branding + 76 legacy Twitter + 22 Google Photos; `.mpp` = 15,909,737 bytes).
- **Real Morphe Patcher (`validate = true`) against stock X `12.51.0-prod.01` (`stock-base.apk`) in 3 modes**:
  - **Main mode**: **74 / 74 NewX patches applied**, `failed = 0`, 18 DEX files written, **`regErrors = 0`**, **`reachableUnpatched = 0`**, all 17/17 v3.6.0 bytecode hook signals confirmed present.
  - **Alt mode (`NewX: Restore Twitter branding` + `NewX: Clone`)**: **2 / 2 applied**, `failed = 0`, 5 DEX files written, **`regErrors = 0`**, **`reachableUnpatched = 0`**, package renamed to `com.twitter.android.piko`.
  - **Mount mode (`InstallerType.MOUNT`, `NewX: Clone` unavailable)**: **74 / 74 applied**, `failed = 0`, 18 DEX files written, **`regErrors = 0`**, **`reachableUnpatched = 0`**.
  - **Compiled `resources.arsc` & Manifest audit**: **1,033 / 1,033** NewX string keys present (`missing = 0`) across all 3 modes; `CustomDeepLinksPatch` intent filters verified in `main` & `mount`.
- On-device Android UI rendering, live external translation provider calls, video playback/PiP, and animated WebP/GIF playback remain to be exercised after updating the patch source and reinstalling on Android.

## NewX mega-upgrade & X `12.51.0-prod.01` full-suite verification (2026-12-16)

All compilation, static analysis, unit tests, bundle builds, and end-to-end real Morphe Patcher APK patching were executed on an x86_64 Linux build host (JDK 21, Android SDK 36, `aapt2` 36.0.0) against stock X `12.51.0-prod.01` (`stock-base.apk`, `versionCode 312510001`).

### Summary of changes verified

- **Critical bug fixes across existing NewX patches**:
  - **Translation**: Fixed X `12.51` off-composition fast-path (`i6::s`) skipping timeline auto-translate, `zh-CN`/`zh-TW` equivalence, API 29–34 legacy ISO-639 codes (`in`→`id`, `iw`→`he`, `ji`→`yi`), DeepL `no`→`NB` + `source_lang` retry, `ArticleTranslator` body-block language probing + draft skip + partial progress retention + 30s retry TTL + `ArticleContent.toString()` register-reuse tracking, `PostTranslator` detail `shouldShowButton`/`useOriginalSettings`/server-`Available` override/identity-tracked labels/repost resolution, split manual + bounded LIFO timeline executors, and `TranslationCache` clear-epoch race prevention.
  - **Media & Downloads**: Fixed `NativeDownloadRouter` GIF export + off-UI-thread routing + `?format=` query parsing, fixed `image/gif` misclassification in `MediaPickerDialog`/`MediaMerger`/`InlineDownloadButton`/`ResolutionChooserDialog`, overhauled `Mp4ToGifConverter`/`AnimatedGifEncoder`/`NeuQuant` (API 28+ batched frame extraction, delta compression, buffer reuse, quality presets, drift-free delays), fixed `DownloadRemuxer`/`NewXDownloadTransfer` concurrency/OOM/staging/`"wt"` writes/cancel leaks, fixed `DownloadFileName` multi-media suffix placement & Unicode byte-length limits, fixed `MediaMerger` OOM/bitmap recycling, fixed `CoilThumbnailCachePatch` concurrent key snapshotting, and fixed `ProfilePhotosGallery` viewport windowing.
  - **Timeline, Ads & Privacy**: Fixed `DisableTimelineRefreshPatch` global `AUTO_REFRESH` over-suppression + `TimelineRefreshGate` scoping + `twitter://status`, fixed `TimelineScrollPositionStore` cold-start account ID + closest-`sortIndex` fallback, fixed `HideAiGeneratedPostsPatch` label-based lookup + repost/quoted checks, fixed `TimelineTextModelAdapterPatch` repost effective post + full NotePost + display-name/URL/followed bridges, extended `TimelineAdModelAdapterPatch` to promoted users/prompts, fixed `CanonicalUrlsPatch` + `ToStringParser` delimiter/repost bugs, fixed `BookmarkFolderStore` wipe trap + SAF JSON/Markdown export/import, hardened `PostFilterRuleStore`/`FeatureSwitchStore`, and replaced 4 dead X `12.51` flags in `QualityOfLifeFeatureFlagsPatch`.
  - **Settings, Theme, Nav & Diagnostics**: Fixed `NewXSettingsHost.loadStoresForBackup()` (added `NavBarConfig`, `ProfileTabsConfig`, `VerifiedAccountWhitelistStore`) + post-restore setup notices, fixed `NavBarEditor`/`ProfileTabsEditor`/`DrawerEditor` guards/accessibility/leaks, fixed `RestoreTwitterBrandingPatch` (`mipmap-anydpi-v21`) & `XEnhancedBrandingPatch` (`.png`/`.webp`), fixed `ClonePatch` permission renaming, fixed `NewXCrashHandler` sanitization/async pruning/8 KB share cap + added `BugReportExporter`, fixed `UpdateFont`/`CustomFontPatch` atomic validation & skin-tone/flag emojis, and fixed `NativeTextSelectionMenu` browser fallback.
- **Upgrades & 17 new NewX patches** (total **74 NewX patches**, **172** across the bundle):
  - `NewX: App lock`, `NewX: Video player enhancements`, `NewX: Handle custom Twitter links`, `NewX: External browser & link hygiene`, `NewX: Disable count abbreviations`, `NewX: Hide post metrics`, `NewX: Confirm before like, repost, or follow`, `NewX: Hide system bars in fullscreen video`, `NewX: Customize Explore & Notification tabs`, `NewX: Import & export login token`, `NewX: Quick copy post actions`, `NewX: Disable RTL layout`, `NewX: Hide Grok & AI UI`, `NewX: Hide recommendation modules`, `NewX: Timeline post-type filters`, `NewX: Privacy & telemetry controls`, and `NewX: Clean UI feature flags`.
  - Plus Bilingual translation mode, Excluded languages, Custom AI system prompts & keyless local LLM support, DeepL native JSON batching, Google form-encoded POST + CJK splitting, Community Notes / Profile Bio / Notifications auto-translate hooks, Lossless PNG/WebP downloads, Audio-only `.m4a` extraction, Direct share without saving, Quoted-post media extraction, Author subfolders, External downloader routing, AMOLED black theme & 7 custom accent presets, Glass bottom nav & persistent DM bottom bar, Configurable text-selection search engines & Translate, Granular verified filtering (Blue/Business/Government + allow followed), Regex/whole-word/display-name/URL post filtering, and Default Following tab / disable For You snapback.

### Verification evidence

- `:extensions:newx:testDebugUnitTest`: **446 / 446 passed** (51 test classes, 0 failures, 0 errors, 0 skipped).
- `:patches:test`: **131 / 131 passed** (11 test classes, 0 failures, 0 errors, including `SettingsAggregateValidationTest` and `NewXSettingsHostTest`).
- `:extensions:newx:lintRelease`: **PASSED** (0 errors, `NewApi` minSdk 29 gate).
- `:patches:animalsnifferMain`: **PASSED**.
- `:patches:checkExtensionDescriptors`: **PASSED** (**283 / 283 references validated** against 6,941 classes / 39,972 methods across 5 `.mpe` files).
- `:patches:lintNewxResolvers`: **0 findings** across all new and modified patch files (only 5 untouched upstream baseline findings remain).
- `:patches:build`, `buildAndroid`, and `generatePatchesList`: **BUILD SUCCESSFUL** (`patches-3.4.0.mpp` = 15,517,537 bytes; 172 total patches: 74 NewX, 77 Twitter, 22 Google Photos).
- **Real Morphe Patcher (`validate = true`) against stock X `12.51.0-prod.01` (`stock-base.apk`)**:
  - Main suite: **71 / 71 NewX patches applied**, `failed = 0`, 20 DEX files written, **`regErrors = 0`**.
  - Mutually exclusive suite (`NewX: Restore Twitter branding` + `NewX: Clone`): **2 / 2 applied**, `failed = 0`, 5 DEX files written, **`regErrors = 0`**.
  - **Bridge bytecode audit across all 22 output DEX files**: **52 / 52** bridge methods containing original stub strings verified as dead tail code strictly after `RETURN*` (**`REACHABLE_UNPATCHED = 0`**).
  - **Compiled `resources.arsc` & XML audit**: **938 / 938** NewX string keys present (`missing = 0`); **62 / 62** NewX + shared XML localization files valid (`0` duplicates/errors).
  - **Manifest verification**: `CustomDeepLinksPatch` intent filters (`fxtwitter.com`, `xcancel.com`, etc.) confirmed in patched `AndroidManifest.xml`; `ClonePatch` package/permission renaming verified in `alt` run.
- On-device Android UI rendering, biometric prompt interaction, live network translation across external providers, and playback/GIF export still require repatching and launching on an Android device.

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
