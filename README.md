<div align="center">

<img src="docs/brand/banner.png" alt="MJYOKE Morphe Patches — X Enhanced and G Photos Ultimate" width="100%" />

<br/>

<img src="docs/brand/source-icon.png" alt="MJYOKE Morphe Patches" width="96" height="96" />

# MJYOKE Morphe Patches

**One Morphe source, two patch sets: _X Enhanced_ for X (Twitter) and _G Photos Ultimate_ for Google Photos.**<br/>
Stock-first. Every extra is opt-in, live, and reversible.

<p>
  <a href="https://github.com/mjyoke1111/mjyoke-morphe-patches/releases/latest"><img src="https://img.shields.io/github/v/release/mjyoke1111/mjyoke-morphe-patches?style=for-the-badge&label=release&color=22D3EE" alt="Latest release" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke-morphe-patches/releases"><img src="https://img.shields.io/github/downloads/mjyoke1111/mjyoke-morphe-patches/total?style=for-the-badge&label=downloads&color=34D399" alt="Total downloads" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-A78BFA?style=for-the-badge" alt="GPL-3.0" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke-morphe-patches/stargazers"><img src="https://img.shields.io/github/stars/mjyoke1111/mjyoke-morphe-patches?style=for-the-badge&color=FBBF24" alt="Stars" /></a>
</p>

<p>
  <a href="https://morphe.software/add-source?github=mjyoke1111/mjyoke-morphe-patches&name=MJYOKE%20Morphe%20Patches">
    <img src="docs/brand/add-to-morphe.png" alt="Add MJYOKE Morphe Patches to Morphe Manager" height="56" />
  </a>
</p>

<p>
  <a href="https://buymeacoffee.com/mjyoke1111"><img src="https://img.shields.io/badge/Buy%20me%20a%20coffee-FFDD00?style=for-the-badge&logo=buymeacoffee&logoColor=black" alt="Buy me a coffee" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke-morphe-patches/issues"><img src="https://img.shields.io/badge/report%20a%20bug-ef4444?style=for-the-badge&logo=github&logoColor=white" alt="Report a bug" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke-morphe-patches/network/members"><img src="https://img.shields.io/github/forks/mjyoke1111/mjyoke-morphe-patches?style=for-the-badge&color=38BDF8&label=Forks" alt="GitHub Forks"></a>
</p>

</div>

## The two patch sets

| Patch set | App | Target | Patches |
| --- | --- | --- | --- |
| **[X Enhanced](https://github.com/mjyoke1111/x-enhanced)** | X `com.twitter.android` | `12.48.1` – `12.51.0-prod.01` | 79 |
| **[G Photos Ultimate](https://github.com/mjyoke1111/gphotos-ultimate)** | Google Photos `com.google.android.apps.photos` | `8.0.0` – `8.4.0` | 22 |

G Photos Ultimate also ships on its own with the same code. This source installs either set or both.

**X Enhanced** — 79 patches (including root Mount support, optional standalone side-by-side Clone `com.twitter.android.xenhanced`, and in-app updater via `Advanced → App updates`) covering timeline cleanup & ad/recommendation/Grok/AI filtering, post-type & granular verified-account filters, Post Filter v3 (regex, whole word, hashtags, 7 media modes, language filters, timeline scopes, rule expiration), media downloads (custom folders, author subfolders, gallery-viewer Save redirect, Live/HLS replay downloads, lossless PNG/WebP, audio `.m4a` extraction, direct share without saving, quoted-post media, external downloaders like Seal/YTDLnis/1DM, animated `.gif` & animated `.webp` export, and native player for video website cards), full-featured in-app translation (Google via `clients5.google.com/translate_a/t?client=dict-chrome-ex` multi-host POST + batching, Bing keyless Edge batching, Lingva self-hosted/mirror fallback, FxTwitter, DeepL, DeepLX, Anthropic Claude, Google Gemini, LibreTranslate, or OpenAI-compatible endpoints) with instant pre-fetched automatic translation across timelines, replies/comments, post details, quoted posts, nested quote-of-a-quote previews, fullscreen immersive video captions, Direct Messages, X Articles (with per-article Translate/Original toggle and article preview cards), Community Notes, profile bios, and notifications plus clickable entity re-spanning (`@mentions`, `#hashtags`, `$cashtags`, URLs), 113+ languages with live search, bilingual mode, and excluded languages, video player controls (overlay auto-hide timer, disable double-tap-to-like, Force PiP, immersive fullscreen system bars), app lock (biometric/PIN + `FLAG_SECURE`), bypass withheld restrictions (opt-in relay/proxy), ScribesWorker bytecode telemetry blocking, custom deep links & external browser hygiene, count exact-numbers, hide post metrics, confirm-before-like/repost/follow, quick copy post text/Markdown, AMOLED black & custom accent presets, cold-start NavBar replacement, Search/Explore/Notifications/Profile/Drawer editors, client-side bookmark folders with SAF JSON/Markdown export, login token import/export, sub-screen Settings search, per-category reset to defaults, and hardened backup/restore & sanitized crash/bug-report exports.

**G Photos Ultimate** — unlimited backup with Pixel spoofing, DCIM/folder backup control, timeline
filter, Phenotype flag manager with snapshots, USB media scanner, Full-Speed background network,
Backup Health, EXIF scrubbing, telemetry removal and AMOLED theming.

## Install

Tap **Add to Morphe** above on the phone, or paste this into **Morphe Manager → Sources → Add remote**:

```
github.com/mjyoke1111/mjyoke-morphe-patches
```

Pick the complete stock APKM, enable what you want, patch, install. Full steps in
[`docs/INSTALL.md`](docs/INSTALL.md).

## Credits

Built on **[Piko](https://github.com/crimera/piko)** by crimera and contributors, and on
**[Morphe Patcher / Morphe Patches](https://github.com/MorpheApp)** by MorpheApp. GPL-3.0 —
full provenance in [`CREDITS.md`](CREDITS.md) and [NOTICE](NOTICE).

## Stock-first, always

- Nothing changes until you switch it on.
- Every toggle reverts without reinstalling.
- Settings export and import as JSON from **Advanced → Backup and restore**.

## Documentation

[Install](docs/INSTALL.md) · [Patch catalog](PATCHES.md) · [Changelog](CHANGELOG.md) ·
[Verification](docs/VERIFICATION.md) · [Building](docs/BUILDING.md) · [Roadmap](docs/ROADMAP.md) ·
[Credits](CREDITS.md) · [Contributing](CONTRIBUTING.md)

## Patch catalog

Generated from [`patches-list.json`](patches-list.json) on every release.

<!-- PATCHES_START -->
> **[v3.9.0](https://github.com/mjyoke1111/mjyoke-morphe-patches/releases/tag/v3.9.0)**&nbsp;&nbsp;•&nbsp;&nbsp;`main`&nbsp;&nbsp;•&nbsp;&nbsp;178 patches total
<details>
<summary>📦 NewX&nbsp;&nbsp;•&nbsp;&nbsp;79 patches</summary>
<br>

**🎯 Supported versions:**

| 12.48.1-prod.01 | 12.49.0-prod.01 | 12.50.0-prod.01 | 12.51.0-prod.01 |
| :---: | :---: | :---: | :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Disable Play Store updates](#disable-play-store-updates) | Prevents the patched app from being listed in Play Store updates by setting the version code to the maximum allowed. This also allows downgrading an existing app install to an older app version. |  |
| [NewX: App lock](#newx-app-lock) | Protects X with biometric or device credential authentication, configurable lock timeout, and an option to hide app content in Android recents. |  |
| [NewX: App updates](#newx-app-updates) | Adds an in-app updater under X Enhanced > Advanced > App updates with automatic update notifications, SHA-256 verification, and 1-tap updates from a configurable HTTPS feed. | • Update feed URL (optional) |
| [NewX: Browse tweet object](#newx-browse-tweet-object) | Adds a debug option to browse the tweet object in NewX post menus. |  |
| [NewX: Bypass withheld restrictions](#newx-bypass-withheld-restrictions) | Opt-in bypass for country-withheld posts, replies, profiles, searches, media, and Spaces via fallback API, optional self-hosted serverless API relay, or per-app proxy without a system VPN. Setup guide: https://github.com/mjyoke1111/mjyoke-morphe-patches/blob/main/docs/withheld_bypass_relay.md | • API relay URL (optional)<br>• Selective on-demand relay |
| [NewX: Clean UI feature flags](#newx-clean-ui-feature-flags) | Adds toggles to hide Community Notes, sports/election clutter, and branded hashmojis/like effects, or enable Articles audio and nested quote previews. |  |
| [NewX: Client-side bookmark folders](#newx-client-side-bookmark-folders) | Organize posts into local bookmark folders by long-pressing the bookmark icon, without X Premium. |  |
| [NewX: Clone](#newx-clone) | Changes the package name and the app name. This allows you to install the patched X alongside the original X or other patched X. | • Package name<br>• App name |
| [NewX: Confirm before like, repost, or follow](#newx-confirm-before-like-repost-or-follow) | Shows a confirmation dialog before liking, reposting, or following. |  |
| [NewX: Crash logs](#newx-crash-logs) | Saves crash logs and shows a notification with share and copy actions. |  |
| [NewX: Custom font](#newx-custom-font) | Customise font style |  |
| [NewX: Custom sharing domain](#newx-custom-sharing-domain) | Allows for using domains like fxtwitter when sharing tweets/posts. |  |
| [NewX: Customize Explore & Notification tabs](#newx-customize-explore-notification-tabs) | Lets you hide selected tabs in Explore, Notifications, and Search while always keeping at least one tab. |  |
| [NewX: Customize drawer items](#newx-customize-drawer-items) | Lets you hide selected items from the NewX navigation drawer, and optionally add Messages and Grok shortcuts. |  |
| [NewX: Customize inline actions](#newx-customize-inline-actions) | Lets you hide selected actions from NewX post action bars. |  |
| [NewX: Customize media menu items](#newx-customize-media-menu-items) | Lets you hide selected items from the NewX photo and video long-press menu. |  |
| [NewX: Customize navigation bar](#newx-customize-navigation-bar) | Reorder, hide, and replace NewX bottom navigation bar items. |  |
| [NewX: Customize post menu items](#newx-customize-post-menu-items) | Lets you hide selected items from the NewX post menu. |  |
| [NewX: Customize profile tabs](#newx-customize-profile-tabs) | Reorder and hide the tabs shown on profile screens. |  |
| [NewX: Customize timeline tabs](#newx-customize-timeline-tabs) | Lets you hide the For You or Following tab from the NewX home timeline. |  |
| [NewX: DM translator](#newx-dm-translator) | Automatically translates incoming Direct Messages using the configured NewX translator. |  |
| [NewX: Disable RTL layout](#newx-disable-rtl-layout) | Forces left-to-right (LTR) layout direction on MainActivity for RTL system locales. |  |
| [NewX: Disable automatic timeline refresh](#newx-disable-automatic-timeline-refresh) | Prevents automatic timeline jumps on startup and foregrounding. |  |
| [NewX: Disable blur effects](#newx-disable-blur-effects) | Disables Haze blur in NewX Compose UI while preserving configured fallback tint and scrim effects. |  |
| [NewX: Disable count abbreviations](#newx-disable-count-abbreviations) | Shows exact grouped numbers instead of abbreviated counts like 1.2K or 3.4M. |  |
| [NewX: Disable video player scrolling](#newx-disable-video-player-scrolling) | Disables vertical swipes and optional auto-advance in the NewX video player while keeping playback controls and other gestures available. |  |
| [NewX: Enable quality-of-life feature flags](#newx-enable-quality-of-life-feature-flags) | Enables surviving X 12.51 quality-of-life flags (status injection opt-out, timeline snooze mode, prevent sleep while reading) and disables persistent bottom nav. |  |
| [NewX: External browser & link hygiene](#newx-external-browser-link-hygiene) | Adds options to always open web links in your default external browser, disable the in-app link bottom sheet, and disable WebView preloading and link attribution. |  |
| [NewX: Feature switch overrides](#newx-feature-switch-overrides) | Adds searchable, typed NewX feature switch overrides. |  |
| [NewX: Filter For You by topic](#newx-filter-for-you-by-topic) | Restricts the NewX For You timeline to selected topics. |  |
| [NewX: Filter posts by keyword](#newx-filter-posts-by-keyword) | Filters NewX posts using user-defined words and phrases. |  |
| [NewX: Gallery profile Photos tab](#newx-gallery-profile-photos-tab) | Replaces the profile Photos timeline with a three-column media gallery. |  |
| [NewX: Handle custom Twitter links](#newx-handle-custom-twitter-links) | Adds support for opening custom Twitter proxy links such as fxtwitter, vxtwitter, fixupx, and xcancel directly inside X. Enable the domains under "Open by default" in Android app info. |  |
| [NewX: Hide AI-generated posts](#newx-hide-ai-generated-posts) | Hides selected AI-generated posts from NewX timelines. |  |
| [NewX: Hide Discover more](#newx-hide-discover-more) | Removes the Discover more module from post-detail timelines. |  |
| [NewX: Hide Grok & AI UI](#newx-hide-grok-ai-ui) | Adds a unified toggle to disable Grok analysis, image editing, composer, chat, and tab UI feature switches. |  |
| [NewX: Hide Spaces bar](#newx-hide-spaces-bar) | Hides the Spaces bar above NewX timelines. |  |
| [NewX: Hide Videos for you](#newx-hide-videos-for-you) | Removes the Videos for you carousel from NewX timelines. |  |
| [NewX: Hide compose button](#newx-hide-compose-button) | Hides the floating compose button on NewX timelines. |  |
| [NewX: Hide new posts pill](#newx-hide-new-posts-pill) | Hides the new posts pill in NewX timelines. |  |
| [NewX: Hide post author actions](#newx-hide-post-author-actions) | Hides the Follow and Message buttons for post authors on post details. |  |
| [NewX: Hide post dividers](#newx-hide-post-dividers) | Removes post and reply dividers shown in NewX timelines. |  |
| [NewX: Hide post metrics](#newx-hide-post-metrics) | Hides selected engagement counts while keeping action buttons clickable. |  |
| [NewX: Hide post reply bar](#newx-hide-post-reply-bar) | Hides the persistent post-detail reply bar while keeping the compose button available. |  |
| [NewX: Hide posts by verified account type](#newx-hide-posts-by-verified-account-type) | Hides posts and replies authored by selected timeline-reported verification types. |  |
| [NewX: Hide premium upsell](#newx-hide-premium-upsell) | Hides the premium upsell chip from the NewX home top bar. |  |
| [NewX: Hide profile Grok button](#newx-hide-profile-grok-button) | Hides the Grok button from NewX profile headers. |  |
| [NewX: Hide recommendation modules](#newx-hide-recommendation-modules) | Hides selected URT recommendation modules (Today's news, communities, subscribe prompts, bookmarked revisits, pinned posts, message promos, and top search people). |  |
| [NewX: Hide system bars in fullscreen video](#newx-hide-system-bars-in-fullscreen-video) | Hides the status and navigation bars with transient swipe reveal in fullscreen video and media. |  |
| [NewX: Hide timeline tabs bar](#newx-hide-timeline-tabs-bar) | Removes the For You and Following tabs bar from NewX home timelines, with an option to hide the add-tab (+) button. |  |
| [NewX: Hide who to follow](#newx-hide-who-to-follow) | Hides recommended-user sections ("Who to follow") from NewX timelines and profile pages. |  |
| [NewX: Import & export login token](#newx-import-export-login-token) | Adds an Advanced settings action to export or import your NewX OAuth login token as JSON. |  |
| [NewX: Inline download button](#newx-inline-download-button) | Adds a Download button below NewX posts and saves media to a folder you choose, with a customizable filename template. |  |
| [NewX: Native player for video website cards](#newx-native-player-for-video-website-cards) | Treats single-video unified cards (e.g. video_website) as standard media tweets so they do not launch their linked URL and instead use normal embedded and fullscreen video controls. |  |
| [NewX: Native text selection menu](#newx-native-text-selection-menu) | Restores Android's native floating text selection menu with Share and standard PROCESS_TEXT actions. |  |
| [NewX: Open canonical URLs](#newx-open-canonical-urls) | Opens the expanded (canonical) URL directly when clicking links instead of the shortened t.co link. |  |
| [NewX: Per-category settings reset](#newx-per-category-settings-reset) | Adds a Reset to defaults action to every X Enhanced settings category and a category reset picker in Backup and restore. |  |
| [NewX: Permanent share links](#newx-permanent-share-links) | Uses stable account and post IDs in shared links when enabled. |  |
| [NewX: Privacy & telemetry controls](#newx-privacy-telemetry-controls) | Adds toggles to disable client telemetry/linger logging and scribe uploads, suppress notification permission nags, and expose native DM read-receipt and precise-location privacy settings. |  |
| [NewX: Quick copy post actions](#newx-quick-copy-post-actions) | Adds Copy post text and Copy as Markdown options to the post menu. |  |
| [NewX: Redirect downloads to chosen folder](#newx-redirect-downloads-to-chosen-folder) | Saves media downloaded with NewX's own download buttons and the gallery-viewer Save button into the folders chosen for the download feature, using the configured filename template. |  |
| [NewX: Remove ads](#newx-remove-ads) | Filters promoted posts and modules from NewX timelines. |  |
| [NewX: Remove share tracking parameters](#newx-remove-share-tracking-parameters) | Adds a Links setting to remove the a= and s= attribution parameters from shared X URLs. |  |
| [NewX: Restore Twitter branding](#newx-restore-twitter-branding) | Bring back old Twitter icons and name |  |
| [NewX: Restore pinned home tab](#newx-restore-pinned-home-tab) | Reopens the pinned list, topic or community tab you last viewed when the app starts. |  |
| [NewX: Restore timeline position](#newx-restore-timeline-position) | Persists supported timeline positions, then restores them after the app process restarts. |  |
| [NewX: Server error logging](#newx-server-error-logging) | Captures parsed NewX server errors in memory and exports them on demand. |  |
| [NewX: Set default media tab](#newx-set-default-media-tab) | Lets you choose the default sub-tab (Photos or Videos) for the NewX profile media tab. |  |
| [NewX: Set default profile post sorting](#newx-set-default-profile-post-sorting) | Lets you choose whether profile posts open sorted by the most recent or popular posts. |  |
| [NewX: Set default reply sorting](#newx-set-default-reply-sorting) | Lets you choose the default reply sorting order for NewX post detail. |  |
| [NewX: Show poll results](#newx-show-poll-results) | Adds an option to show NewX poll results without voting. |  |
| [NewX: Show sensitive media](#newx-show-sensitive-media) | Shows sensitive and age-restricted media without confirmation in NewX. |  |
| [NewX: Theme](#newx-theme) | Chooses between the original NewX colors and the Material You, high-contrast, and Dim themes. |  |
| [NewX: Timeline post-type filters](#newx-timeline-post-type-filters) | Adds toggles to hide reposts, quote posts, and social-proof recommendations in timelines. |  |
| [NewX: Translator](#newx-translator) | Adds a Translate post-menu option and optional inline/auto translation across timelines, replies, quoted posts, X Articles, Community Notes, bios, and notifications with free or custom translators (Google, Bing, Lingva, FxTwitter, OpenAI-compatible, Anthropic, Gemini, DeepL, DeepLX, LibreTranslate). |  |
| [NewX: Unlock color customization](#newx-unlock-color-customization) | Unlocks the built-in app color selector for non-Premium users. |  |
| [NewX: Unlock downloads](#newx-unlock-downloads) | Unlocks media downloads and offline video saving in NewX. |  |
| [NewX: Video player enhancements](#newx-video-player-enhancements) | Adds default video quality and playback speed controls, hold-to-speed-up, resume position, HEVC preference, refresh-rate switch blocking, overlay auto-hide timer, double-tap-to-like blocking, Force PiP, and playback tuning flags. |  |
| [X Enhanced branding](#x-enhanced-branding) | Renames the app to X Enhanced and replaces the launcher icon with the X Enhanced logo. Do not enable this together with 'NewX: Restore Twitter branding'. |  |

</details>

<details>
<summary>📦 Google Photos&nbsp;&nbsp;•&nbsp;&nbsp;22 patches</summary>
<br>

**🎯 Supported versions:**

| 🧪&nbsp;8.4.0.1038368332 | 🧪&nbsp;8.3.0.1035852144 | 🧪&nbsp;8.3.0.1034681970 | 8.3.0.1032258758 | 🧪&nbsp;8.2.1.1030301731 | 🧪&nbsp;8.2.1.1030128190 | 🧪&nbsp;8.2.0.1026567706 | 🧪&nbsp;8.2.0.1023899193 | 🧪&nbsp;8.1.0.1023737660 | 🧪&nbsp;8.1.0.1020990585 | 8.0.0.1011730683 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [AMOLED dark theme](#amoled-dark-theme) | Makes Google Photos dark surfaces true black while keeping light mode untouched. |  |
| [Auto-download AI models](#auto-download-ai-models) | Auto-seeds Gemini Nano, Magic Eraser, and MDD editing models so on-device AI tools work without Play Store MDD waits. Leave off for stock on-demand downloads, or enable with bypass mode for manual control in Morphe Settings. | • Bypass auto-download (manual only) |
| [Backup Health & Pipeline Ledger](#backup-health-pipeline-ledger) | Adds a read-only Backup Health console for failed uploads plus a local pipeline & storage ledger self-check (spoofed profile, GmsCore binding, local/cloud counts, Doze status). |  |
| [Comfort & Cleanup](#comfort-cleanup) | Quiet Google Photos: per-card declutter toggles for Explore/Memories promos, photo puzzles, hero banners, suggestion chips, and Google One upsell rings. |  |
| [Custom branding](#custom-branding) | Customizes the Google Photos app name, and optionally replaces launcher icon and in-app logos with custom branding (violet / teal / indigo / slate pinwheel, hand-drawn style). | • Application name<br>• Change launcher icon & branding |
| [DCIM & backup folder control](#dcim-backup-folder-control) | Prevents Camera/DCIM folders from auto-backing up unless enabled, restores independent Camera folder backup controls & upload status badges, and optionally adds the 'Upload photos only' toggle inside Morphe Settings. | • Decouple DCIM folders by default<br>• Upload photos only control |
| [External storage & USB media scanner](#external-storage-usb-media-scanner) | High-speed 2-phase USB pendrive & external storage media scanner for Google Photos with built-in SAF folder picker UI in Photos Settings, instant replug restore, passthrough zero-overhead default mode, LRU SAF cache, and >200MB video support. | • Bypass 200MB backup file size limit<br>• Always mirror native MediaStore<br>• Custom scan folders (optional) |
| [Flag Snapshots & Diff](#flag-snapshots-diff) | Save, diff with risk labels, import/export JSON, and roll back Phenotype flag experiments in one tap. Keeps up to 15 local snapshots. |  |
| [Floating tab bar](#floating-tab-bar) | Enables Floating Menu Bar style switching (Stock / Compact / Minimal), adjustable both at patch time and inside Morphe Settings. | • Default floating bar style |
| [Full-Speed Background Network](#full-speed-background-network) | Keeps Google Photos at foreground-service priority with optional high-performance Wi-Fi and partial wake locks so uploads and downloads keep full throughput while unfocused. Supports a time-window scheduler, timed boost, and Wi-Fi/charging guards. Default OFF. |  |
| [GmsCore support](#gmscore-support) | Enables GmsCore / MicroG support and renames package for non-root installs. Leave enabled for standard non-root installs; disable only for rooted system installs using genuine Google Play Services. | • Package name |
| [Google Photos toolkit](#google-photos-toolkit) | Enables the Native Media Toolkit, Safe Offload, Storage Cleaner, and resumable Batch Export Queue inside Morphe Settings. |  |
| [Library Power](#library-power) | Smart Views, date-drift audit and a versioned local library manifest export for the on-device photo library. |  |
| [Morphe settings](#morphe-settings) | Adds the in-app Morphe Settings hub inside Google Photos Settings, including diagnostics, session logs, and shared settings screens for other Morphe patches. |  |
| [Phenotype flag manager](#phenotype-flag-manager) | Enables the in-app Phenotype Flag Manager, curated feature flag presets (Ultra Pixel, Modern UI, Editor), and automatic curated flag overrides on startup. | • Apply curated flag presets on startup |
| [Remove telemetry & analytics](#remove-telemetry-analytics) | Strips AD_ID permission and Primes/Install analytics receivers and disables HTTP/Firebase telemetry metadata while keeping backups and notifications working. |  |
| [Restore Made for You & creation downloads](#restore-made-for-you-creation-downloads) | Restores the Made for You carousel in the Create tab and enables local saving of Creations and Stories without cloud upload. |  |
| [Share privacy & EXIF scrubber](#share-privacy-exif-scrubber) | Strips tracking parameters (utm_*, fbclid, gclid, si, igsh) from shared links and losslessly scrubs GPS, EXIF, XMP, IPTC, and Motion Photo trailers on outgoing JPEG shares. |  |
| [Spoof features](#spoof-features) | Spoofs a Pixel XL / Pixel 5 device identity for unlimited Google Photos backup, includes Exynos video encoder compatibility fixes, and works standalone with Auto profile selection. | • Default backup profile |
| [Storage Rescue Planner](#storage-rescue-planner) | Dry-run quota and verified free-space audit of on-device photos with keep-recent-days, RAW/HEIC and video skip rules. Never deletes anything without explicit confirmation. |  |
| [Story fonts & Memory carousel](#story-fonts-memory-carousel) | Fetches Google Sans story fonts on demand for Skottie rendering and enables the organic scrapbook Memory carousel styling and typography. |  |
| [Timeline folder filter](#timeline-folder-filter) | Adds per-folder allowlist / blocklist filtering in Morphe Settings to customize which local device folders appear in the main Photos timeline. |  |

</details>

<details>
<summary>📦 Twitter&nbsp;&nbsp;•&nbsp;&nbsp;77 patches</summary>
<br>

**🎯 Supported versions:**

| 12.19.1-release.0 |
| :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Add ability to copy media link](#add-ability-to-copy-media-link) |  |  |
| [Block redirecting to X Lite](#block-redirecting-to-x-lite) | Blocks redirecting to the new X Android UI on launch |  |
| [Block update screen](#block-update-screen) | Blocks the 'This app is out of date' update screen from being shown on launch |  |
| [Bring back twitter](#bring-back-twitter) | Bring back old twitter logo and name |  |
| [Change app icon](#change-app-icon) |  |  |
| [Clear tracking params](#clear-tracking-params) | Removes tracking parameters when sharing links |  |
| [Control video auto scroll](#control-video-auto-scroll) | Control video auto scroll in immersive view |  |
| [Custom download folder](#custom-download-folder) | Change the download directory for video downloads |  |
| [Custom emoji font](#custom-emoji-font) | Customise emoji font style |  |
| [Custom font](#custom-font) | Customise font style |  |
| [Custom share menu](#custom-share-menu) | Overrides existing share menu and adds a new one |  |
| [Custom sharing domain](#custom-sharing-domain) | Allows for using domains like fxtwitter when sharing tweets/posts. |  |
| [Customise post font size](#customise-post-font-size) |  |  |
| [Customize Inline action Bar items](#customize-inline-action-bar-items) |  |  |
| [Customize Navigation Bar items](#customize-navigation-bar-items) |  |  |
| [Customize default reply sorting](#customize-default-reply-sorting) |  |  |
| [Customize explore tabs](#customize-explore-tabs) |  |  |
| [Customize notification tabs](#customize-notification-tabs) |  |  |
| [Customize profile tabs](#customize-profile-tabs) |  |  |
| [Customize search suggestions](#customize-search-suggestions) |  |  |
| [Customize search tab items](#customize-search-tab-items) |  |  |
| [Customize side bar items](#customize-side-bar-items) |  |  |
| [Customize timeline top bar](#customize-timeline-top-bar) |  |  |
| [Delete from database](#delete-from-database) | Delete entries from database(cache) |  |
| [Disable Play Store updates](#disable-play-store-updates) | Prevents the patched app from being listed in Play Store updates by setting the version code to the maximum allowed. This also allows downgrading an existing app install to an older app version. |  |
| [Disable auto timeline scroll on launch](#disable-auto-timeline-scroll-on-launch) |  |  |
| [Disable chirp font](#disable-chirp-font) |  |  |
| [Download patch](#download-patch) | Unlocks the ability to download videos and gifs from Twitter/X |  |
| [Dynamic color](#dynamic-color) | Replaces the default Twitter Blue with the user's Material You palette. |  |
| [Enable PiP mode automatically](#enable-pip-mode-automatically) | Enables PiP mode when you close the app |  |
| [Enable Undo Posts](#enable-undo-posts) | Enables ability to undo posts before posting |  |
| [Enable debug menu for posts](#enable-debug-menu-for-posts) |  |  |
| [Enable force HD videos](#enable-force-hd-videos) | Videos will be played in highest quality always |  |
| [Export all activities](#export-all-activities) | Makes all app activities exportable. |  |
| [Fix 20 photos support](#fix-20-photos-support) | Fix the issue where photos turn black in gallery for posts containing more than 4 images. This patch does not increase the limit for posting. |  |
| [Force enable translate](#force-enable-translate) | Get translate option for all posts |  |
| [Handle custom twitter links](#handle-custom-twitter-links) | Adds support for opening custom twitter links such as vxtwitter, fxtwitter, and fixupx within the app. These will have to be manually enabled under the "Open by default" section in the app info! | • Custom sharing domains<br>• Include unofficial vxtwitter/fxtwitter instance links |
| [Hide Banner](#hide-banner) | Hide new post banner |  |
| [Hide Community Notes](#hide-community-notes) |  |  |
| [Hide FAB](#hide-fab) | Adds an option to hide Floating action button |  |
| [Hide FAB Menu Buttons](#hide-fab-menu-buttons) |  |  |
| [Hide Live Threads](#hide-live-threads) |  |  |
| [Hide Recommended Users](#hide-recommended-users) | Hide recommended users that pops up when you follow someone |  |
| [Hide badges from navigation bar icons](#hide-badges-from-navigation-bar-icons) | Hides notification nudges & counts from navigation bar icons |  |
| [Hide bookmark icon in timeline](#hide-bookmark-icon-in-timeline) |  |  |
| [Hide community badges](#hide-community-badges) |  |  |
| [Hide followed by context](#hide-followed-by-context) | Hides followed by context under profile |  |
| [Hide hidden replies](#hide-hidden-replies) |  |  |
| [Hide immersive player](#hide-immersive-player) | Removes swipe up for more videos in video player |  |
| [Hide nudge button](#hide-nudge-button) | Hides follow/subscribe/follow back buttons on posts |  |
| [Hide post metrics](#hide-post-metrics) | Hides like, reposts etc counts. |  |
| [Hide promote button](#hide-promote-button) | Hides promote button under self posts |  |
| [Hide recommendation items](#hide-recommendation-items) | Adds options to hide recommendation items such as "Who to follow" and "Today's news" in timeline, search, and replies. |  |
| [Hook feature flag](#hook-feature-flag) |  |  |
| [Import/Export login token](#import-export-login-token) | Adds an feature to export and import the token of accounts. This is useful when logging in on your second device or when re-installing piko. |  |
| [Legacy share links](#legacy-share-links) | Brings back username on post share links. Works post 11.4x.xx |  |
| [Log server response](#log-server-response) | Log json responses received from server |  |
| [More information on profile](#more-information-on-profile) | Adds more details on the profile page |  |
| [Native downloader](#native-downloader) | Requires X 11.0.0-release.0 or higher. |  |
| [Native reader mode](#native-reader-mode) | Requires X 11.0.0-release.0 or higher. |  |
| [Native translator](#native-translator) | Requires X 11.0.0-release.0 or higher. |  |
| [No shortened URL](#no-shortened-url) | Get rid of t.co short urls. |  |
| [Pause search suggestions](#pause-search-suggestions) | Search suggestions will not be saved locally |  |
| [Remove Ads](#remove-ads) | Removed promoted posts, trends and google ads |  |
| [Remove premium upsell](#remove-premium-upsell) | Removes premium upsells |  |
| [Remove search suggestions](#remove-search-suggestions) | Hide/Remove search suggestion in explore section |  |
| [Remove view count](#remove-view-count) | Removes the view count from the bottom of tweets |  |
| [Restore legacy follower lists](#restore-legacy-follower-lists) | Restores the legacy follower and following list screen. |  |
| [Round off numbers](#round-off-numbers) | Enable or disable rounding off numbers |  |
| [Selectable Text](#selectable-text) | Makes bio and username selectable |  |
| [Share Tweet as Image](#share-tweet-as-image) | Share tweets as rendered image. Requires X 11.0.0-release.0 or higher. |  |
| [Show changelogs](#show-changelogs) | Shows changelogs when new a patch is installed. |  |
| [Show poll results](#show-poll-results) | Adds an option to show poll results without voting |  |
| [Show post source label](#show-post-source-label) | Source label will be shown only on public posts |  |
| [Show sensitive media](#show-sensitive-media) |  |  |
| [Spoof client version](#spoof-client-version) | Reports a newer app version to XChat's servers, which refuse old versions with "Update Required" (ClientRequiresUpdate). The rest of the app keeps reporting its real version. | • Reported version name<br>• Reported version code |
| [Support external downloader](#support-external-downloader) |  |  |

</details>

<!-- PATCHES_END -->

## Performance & Reliability Hardening

Recent extension reliability and performance improvements across both patch sets:

- **Hot-path regex & allocation fixes**: Hoisted per-call `Pattern.compile(...)` calls in `StorageScanner.parseDateFromFilename` (4 patterns), `PhotosModelSeeder` (7 patterns including inside manifest parsing loops), `LocalCreationDownloader` (6 patterns including recursive feature extraction), and `Video.parseResolution`; replaced `String.format("%02x", ...)` per-byte formatting in `CdnAssetDownloader.calculateSha1` with a zero-allocation hex lookup table.
- **Bounded LRU caches & JMM safety**: Replaced unbounded static `ConcurrentHashMap` caches in `StorageScanner`, `LocalCreationDownloader`, `GooglePhotosAccountAvatar`, and `TweetInfoAPI` with bounded synchronized LRU / `WeakHashMap` structures; moved `TweetInfoAPI.fetchStatusById` HTTP I/O off the global monitor and replaced unbounded `lock.wait()` with bounded interrupt-safe waits; published `UpdateFont` typefaces and `FxTwitterTranslate.PROVIDER_NAME` via `volatile`.
- **HTTP & crash-handler hygiene**: Added explicit connect/read timeouts, UTF-8 decoding, try-with-resources stream closing, and guaranteed `disconnect()` cleanup in `FxTwitterTranslate`, `GTranslate`, `GTranslateV2`, `TweetInfoAPI`, `ReaderModeFragment`, `ReaderModeUtils`, and `GooglePhotosAccountAvatar`; added re-entrancy, `Throwable` catch, and null/self-delegation guards in `CustomCrashHandler`, `NewXCrashHandler`, `SessionLogManager`, and `PhotosModelSeeder`.
- **Rust repository auditor (`rust/morphe-audit-fast`)**: Parallel Rust CLI (`rayon` + `memchr` + `serde_json`, fat LTO) for validating `patches-list.json`, scanning Kotlin/Java `Fingerprint(...)` declarations for structural duplicates, and auditing Android `ResourceType.*` ID references (`cargo test --release`, `cargo clippy --all-targets -- -D warnings` clean).

### Verified Benchmarks

| Workload | Before | After | Speedup |
| --- | ---: | ---: | ---: |
| Full repo audit (`patches-list.json` + 690 `.kt`/`.java` files, 416 fingerprints) | 200.27 ms (Python) | 7.39 ms (`morphe-audit-fast`) | **27.09x** |
| `StorageScanner.parseDateFromFilename` (20k calls) | 101.33 ms | 32.63 ms | **3.11x** |
| `CdnAssetDownloader.bytesToHex` (100k SHA-1 hashes) | 730.00 ms | 4.21 ms | **173.32x** |
| `Video.parseResolution` (200k timeline lookups) | 117.39 ms | 46.65 ms | **2.52x** |
| `ReflectionCache` (`200k` lookups, Colab `x-mega-opt`) | 121.73 ms | 15.38 ms (hit) / 11.79 ms (miss) | **7.9x / 10.3x** |
| `DiagnosticRedactor.sanitize` (`50k` calls, Colab `x-mega-opt`) | 3,098.59 ms | 83.87 ms | **36.9x** |


## Support

<p align="center">
  If <strong>MJYOKE Morphe Patches</strong> saves you time, consider supporting ongoing development:
</p>
<p align="center">
  <a href="https://buymeacoffee.com/mjyoke1111" target="_blank" rel="noopener noreferrer">
    <img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me a Coffee" height="48">
  </a>
</p>
