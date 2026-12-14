# Roadmap

## Shipping now

| Item | State |
| --- | --- |
| One-tap source for X / NewX and Instagram | ✅ shipped |
| Bundle built and released by CI on every `main` push | ✅ shipped |
| Translation: single words and short lines | ✅ shipped |
| Auto-translate the timeline | ✅ shipped |
| In-app settings renamed from Piko to MJYOKE1111 Morphe Patches Settings | ✅ shipped |

## Next

### Fold Google Photos into this source

GPhotos Ultimate still publishes its own source. Its patch set is compiled against Morphe
patcher `2.0.1` and the `2.0.0` patch library, while this project runs patcher `2.8.2` and the
`2.3.3` library. A bundle carries one patcher generation, so moving Photos in here means porting
its 64 patch files and its extension module onto the current library, then re-verifying all 48
end-to-end checks against Google Photos 8.0 and 8.3.

Until that lands, `mjyoke1111/gphotos-ultimate` stays a separate source that is added with the
same one tap, so nothing is lost:

```
https://morphe.software/add-source?github=mjyoke1111/gphotos-ultimate&name=GPhotos%20Ultimate
```

### Also planned

- Instagram: follow new Piko targets as they are published
- Per-app download counters on the homepage once each app has its own release asset
- Settings export format shared between the X and Photos sources
