# Credits & Attribution

MJYOKE Morphe Patches is a derivative distribution of **Piko**, built on the work of its authors and
contributors. We are grateful for their effort and preserve their license and notices.

## Upstream project

| Project | Author | Link | License |
|---------|--------|------|---------|
| **Piko** | crimera and contributors | <https://github.com/crimera/piko> | GNU GPL-3.0 |
| **Morphe Patcher / Morphe Patches** | MorpheApp | <https://github.com/MorpheApp> | GNU GPL-3.0 |
| **material-color-utilities** | Google LLC | <https://github.com/material-foundation/material-color-utilities> | Apache-2.0 |

### What comes from Piko

- The patch implementations under `patches/` and extension code under `extensions/`
- The patch bundle structure, settings DSL integration, and resource overlays
- The original `LICENSE` (GPL-3.0) and `NOTICE` files, retained verbatim

### What MJYOKE Morphe Patches changes

- Adds `12.51.0-prod.01` to the NewX compatibility target (`versionCode 312510001`, `minSdk 32`)
- Pulls in upstream `dev` resolver updates for timeline models, drawer, reply bar, photo gallery,
  timeline refresh, navigation bar, and downloads
- Makes `NewX: Hide post dividers` degrade gracefully when the legacy reply-facepile renderer is
  not present in 12.51
- Adds provider-backed auto-translation across timelines, stacked comment lists, post details,
  X Articles, Community Notes, profile bios, and notifications, plus bilingual mode, excluded languages,
  custom AI system prompts, DeepL native batching, shared deduplicated caching, and custom BCP-47 target languages
- Adds an opt-in delta-compressed animated `.gif` export (with quality presets), lossless PNG/WebP
  downloads, audio-only `.m4a` extraction, direct media sharing, quoted-post media extraction,
  author subfolders, and external downloader routing
- Adds 21 new NewX patches: App lock, Video player enhancements, Handle custom Twitter links,
  External browser & link hygiene, Disable count abbreviations, Hide post metrics, Confirm before
  like/repost/follow, Hide system bars in fullscreen video, Customize Explore, Search & Notification tabs,
  Import & export login token, Quick copy post actions, Disable RTL layout, Hide Grok & AI UI,
  Hide recommendation modules, Timeline post-type filters, Privacy & telemetry controls (with ScribesWorker
  and periodic-flush bytecode blocking), Clean UI feature flags, Bypass withheld restrictions (opt-in relay),
  Native player for video website cards, DM translator, and Per-category settings reset
- Adds root Mount compatibility (`MountComponentProxy`), cold-start NavBar replacement dispatch,
  5 additional translation providers (Anthropic Claude, Google Gemini, DeepLX, Lingva, Bing),
  mixed-script reply auto-translate fixes, clickable entity re-spanning on translated posts,
  per-article Translate/Original toggle & preview-card auto-translate, quoted-post auto-translate,
  Post Filter v3 (media/hashtag/language/scope/expiration rules), gallery-viewer Save redirect,
  Live/HLS replay downloads, animated `.webp` export, and sub-screen Settings search indexing
- Adds AMOLED true-black theme & 7 custom accent color presets, complete settings backup/restore
  with post-restore setup notices, and one-tap sanitized bug-report bundle export
- Polishes and localizes NewX settings screens and adds configurable search engines and in-app
  Translate to the native text-selection menu
- Rebrands the repository homepage, release assets, and documentation as **MJYOKE Morphe Patches**
- Adds build/verification documentation and release automation

## License compliance

MJYOKE Morphe Patches is distributed under the **GNU General Public License v3.0** (or later). The full
license text is in [`LICENSE`](LICENSE). The upstream attribution notice is in [`NOTICE`](NOTICE)
and must be retained in all distributions.

## Trademarks

X, Twitter, and the X logo are trademarks of X Corp. This project is an independent community
project and is not affiliated with, endorsed by, or sponsored by X Corp. or the Piko maintainers.

### Community features consulted

- **Web search in text selection menu** inspired by [AugusDogus/twitter-web-search](https://github.com/AugusDogus/twitter-web-search) (GPL-3.0). This integration uses Android `ACTION_WEB_SEARCH` and the patch's existing text-selection hook.
- **Animated `.gif` download export option** inspired by [Piel-M/piko-gif-patch](https://github.com/Piel-M/piko-gif-patch) (GPL-3.0). Implemented in pure Java using `MediaMetadataRetriever` frame extraction and an embedded NeuQuant/GIF89a LZW encoder.
- **Fullscreen video system bars, count abbreviation toggle, Glass nav bar, root Mount component proxy,
  gallery-viewer Save redirect, Live/HLS replay downloads, native player for video website cards, and
  withheld-bypass relay concepts** inspired by open community discussions and PRs on
  [crimera/piko](https://github.com/crimera/piko) (GPL-3.0), implemented and hardened independently
  against X `12.51.0-prod.01` DEX targets.
