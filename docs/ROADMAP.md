# Roadmap

## Shipping now

| Item | State |
| --- | --- |
| Unified Morphe source (`79` X Enhanced + `22` G Photos = `101` patches) | ✅ shipped (`v4.3.0`) |
| Legacy Twitter removal & `-30.3%` `.mpp` slimming (`15.99 MB → 11.14 MB`) | ✅ shipped (`v4.0.0`) |
| Instant scroll-ahead translation, mixed-language batching, `450 ms` pre-translate hold & zero-flash Post Detail | ✅ shipped (`v4.1.0`) |
| Master `Auto-translate everywhere` switch, 10 translation providers (`clients5` anti-429 Google, Bing Edge, custom LLMs), `113+` languages, fullscreen photo & video captions, Compose bio cards, nested sub-quotes & X Articles (native + WebView + in-app browser) | ✅ shipped (`v4.0.0–v4.3.0`) |
| Root Mount support, standalone Clone (`com.twitter.android.xenhanced`) & in-app updater (`App updates`) | ✅ shipped (`v3.8.0+`) |
| Automated CI release, attestation & downstream sync to `mjyoke1111/x-enhanced` (`v4.2.0`, `79` X Enhanced patches) | ✅ shipped |
| In-app settings hub (`MJYOKE1111 Morphe Patches Settings`) & backup/restore | ✅ shipped |
| Full Google Photos Ultimate suite (`22` patches) on patcher `2.8.2` | ✅ shipped |

## Google Photos

All 22 Photos patches from the standalone `mjyoke1111/gphotos-ultimate` source now live in this
bundle and compile against patcher `2.8.2` / patch library `2.3.3`:

- **Core**: Morphe settings hub, Spoof features (Pixel XL / Pixel 5 / stock), DCIM & backup folder
  control, Timeline folder filter, Floating tab bar, Story fonts & Memory carousel, Restore Made
  for You & creation downloads, Remove telemetry & analytics, Share privacy & EXIF scrubber,
  External storage & USB media scanner.
- **Opt-in extras** (all `default = false`): Full-Speed Background Network, Backup Health &
  Pipeline Ledger, Storage Rescue Planner, Library Power, Comfort & Cleanup, Flag Snapshots &
  Diff, Auto-download AI models.
- **Theming**: AMOLED dark theme, Custom branding.

Both **`mjyoke1111/x-enhanced`** (`v4.2.0`, `79` patches) and **`mjyoke1111/gphotos-ultimate`** (`v1.2.1`, `22` patches) remain actively maintained standalone repositories alongside this unified Morphe source.

## Next

- Verify-bindings coverage for the 8.4.0 target (currently the extras are only exercised on the
  8.3.0 builds).
- Per-app download counters on the homepage once each app has its own release asset.
- Settings export format shared between the X and Photos settings screens.
