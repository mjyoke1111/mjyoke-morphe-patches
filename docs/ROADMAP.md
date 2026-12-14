# Roadmap

## Shipping now

| Item | State |
| --- | --- |
| One-tap source for X / NewX and Google Photos | ✅ shipped |
| Bundle built and released by CI on every `main` push | ✅ shipped |
| Translation: single words and short lines | ✅ shipped |
| Auto-translate the timeline | ✅ shipped |
| In-app settings renamed from Piko to MJYOKE1111 Morphe Patches Settings | ✅ shipped |

## Next

### Google Photos

Google Photos is now part of this bundle: three user-facing patches (Morphe Core, AMOLED
dark theme, Custom branding) and the `extensions/gphotos.mpe` extension compile against the
current patcher and library. The full
GPhotos Ultimate feature set (microG support, the Photos settings screen, patch-environment
checks) is still in the separate `mjyoke1111/gphotos-ultimate` source, which is added with the
same one tap:

```
https://morphe.software/add-source?github=mjyoke1111/gphotos-ultimate&name=GPhotos%20Ultimate
```

### Not ported yet

The Google Photos code now compiles into this bundle against patcher `2.8.2` / patch library
`2.3.3`, but a few pieces were dropped instead of being rewritten. The remaining Photos patches
apply on stock Google Photos with normal Play services.

- **Google Photos microG / GmsCore support** — dropped. There is no
  `app.morphe.patches.shared.misc.gms.gmsCoreSupportResourcePatch` in library `2.3.3`, and the
  Photos port (`googlephotos/misc/gms`, `shared_photos/misc/gms`) depends on it, so both packages
  are gone. Photos ships without the microG path until the library grows an equivalent patch.
- **Google Photos in-app settings screen** — dropped. `app.morphe.patches.shared.misc.settings`
  and its preference DSL (`shared_photos/misc/settings`) do not exist in library `2.3.3`; the
  Photos preference tree was a copy of it. Restoring it means writing a settings DSL against the
  current library.
- **Patch-environment / experimental-build checks** — dropped
  (`shared_photos/misc/checks`). They read `android.os.Build` at patch-build time, and this
  project does not put the Android boot classpath on the patch compile classpath.

### Also planned

- Restore the dropped Photos pieces once the library grows equivalents.
- Per-app download counters on the homepage once each app has its own release asset
- Settings export format shared between the X and Photos sources
