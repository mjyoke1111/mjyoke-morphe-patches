# Roadmap

## Shipping now

| Item | State |
| --- | --- |
| One-tap source for X / NewX and Google Photos | ✅ shipped |
| Bundle built and released by CI on every `main` push | ✅ shipped |
| Translation: single words and short lines | ✅ shipped |
| Auto-translate the timeline | ✅ shipped |
| In-app settings renamed from Piko to MJYOKE1111 Morphe Patches Settings | ✅ shipped |
| Full Google Photos feature set folded into this bundle (22 patches) | ✅ shipped |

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

The companion source `mjyoke1111/gphotos-ultimate` is superseded — its releases stay archived.

## Next

- Verify-bindings coverage for the 8.4.0 target (currently the extras are only exercised on the
  8.3.0 builds).
- Per-app download counters on the homepage once each app has its own release asset.
- Settings export format shared between the X and Photos settings screens.
