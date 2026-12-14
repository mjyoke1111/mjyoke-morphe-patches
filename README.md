<div align="center">

<img src="docs/brand/banner.png" alt="MJYOKE1111 Morphe Patches" width="100%" />

<br/>

<img src="docs/brand/logo.png" alt="MJYOKE1111 logo" width="96" height="96" />

# MJYOKE1111 Morphe Patches

**One Morphe source. Several apps. Stock-first, reversible, nothing forced.**

<p>
  <a href="https://github.com/mjyoke1111/mjyoke1111-morphe-patches/releases/latest"><img src="https://img.shields.io/github/v/release/mjyoke1111/mjyoke1111-morphe-patches?style=for-the-badge&label=release&color=22D3EE" alt="Latest release" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke1111-morphe-patches/releases"><img src="https://img.shields.io/github/downloads/mjyoke1111/mjyoke1111-morphe-patches/total?style=for-the-badge&label=downloads&color=34D399" alt="Total downloads" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke1111-morphe-patches/commits/main"><img src="https://img.shields.io/github/last-commit/mjyoke1111/mjyoke1111-morphe-patches/main?style=for-the-badge&color=60A5FA" alt="Last commit" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke1111-morphe-patches/actions/workflows/release.yml"><img src="https://img.shields.io/github/actions/workflow/status/mjyoke1111/mjyoke1111-morphe-patches/release.yml?style=for-the-badge&label=build" alt="Build status" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-A78BFA?style=for-the-badge" alt="GPL-3.0" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke1111-morphe-patches/stargazers"><img src="https://img.shields.io/github/stars/mjyoke1111/mjyoke1111-morphe-patches?style=for-the-badge&color=FBBF24" alt="Stars" /></a>
</p>

<p>
  <a href="https://morphe.software/add-source?github=mjyoke1111/mjyoke1111-morphe-patches&name=MJYOKE1111%20Morphe%20Patches">
    <img src="docs/brand/add-to-morphe.png" alt="Add MJYOKE1111 Morphe Patches to Morphe Manager" height="56" />
  </a>
</p>

<p>
  <a href="https://buymeacoffee.com/mjyoke1111"><img src="https://img.shields.io/badge/Buy%20me%20a%20coffee-FFDD00?style=for-the-badge&logo=buymeacoffee&logoColor=black" alt="Buy me a coffee" /></a>
  <a href="https://github.com/mjyoke1111"><img src="https://img.shields.io/badge/GitHub-mjyoke1111-181717?style=for-the-badge&logo=github&logoColor=white" alt="GitHub profile" /></a>
  <a href="https://github.com/mjyoke1111/mjyoke1111-morphe-patches/issues"><img src="https://img.shields.io/badge/report%20a%20bug-ef4444?style=for-the-badge&logo=github&logoColor=white" alt="Report a bug" /></a>
</p>

</div>

---

## ⚡ One tap, one source

Tap **Add to Morphe** above on your phone. Morphe asks once, then the source sits next to
**Morphe Patches** and offers every app it supports — no file hunting, no manual JSON.

Already on desktop? Paste this into **Morphe Manager → Sources → Add remote**:

```
github.com/mjyoke1111/mjyoke1111-morphe-patches
```

## 📱 Apps in this source

<table>
<tr><th align="left">App</th><th align="left">Target</th><th align="left">Patches</th><th align="left">Highlights</th></tr>
<tr>
<td><b>X / NewX</b><br/><code>com.twitter.android</code></td>
<td><code>12.51.0-prod.01</code><br/>(12.27.0 → 12.51.0)</td>
<td>55 NewX<br/>+ legacy set</td>
<td>Timeline cleanup, downloads, translation, drawer, bookmarks, vanity, media, ads removal</td>
</tr>
<tr>
<td><b>Instagram</b><br/><code>com.instagram.android</code></td>
<td>Piko's supported builds</td>
<td>Instagram set</td>
<td>Ads removal, downloads, theme, developer options, links</td>
</tr>
</table>

<img src="docs/brand/poster.png" alt="What this source brings" width="100%" />

### Google Photos

Unlimited Pixel backup, Full-Speed v2 background network, Backup Health, Storage Rescue and
Library Power live in the companion source, which is added the same one-tap way:

<p>
  <a href="https://morphe.software/add-source?github=mjyoke1111/gphotos-ultimate&name=GPhotos%20Ultimate">
    <img src="https://img.shields.io/badge/Add%20GPhotos%20Ultimate-0EA5E9?style=for-the-badge" alt="Add GPhotos Ultimate" />
  </a>
  <a href="https://github.com/mjyoke1111/gphotos-ultimate/releases"><img src="https://img.shields.io/github/downloads/mjyoke1111/gphotos-ultimate/total?style=for-the-badge&label=gphotos%20downloads&color=FC3F3C" alt="GPhotos downloads" /></a>
</p>

It stays a separate source because its patch set is compiled against a different Morphe patcher
generation; folding it in here is tracked in [`docs/ROADMAP.md`](docs/ROADMAP.md).

## 🧩 What "stock-first" means

Nothing in this source changes an app until you turn it on. Every patch ships with the behaviour
the developers intended, every switch is reversible, and the settings live inside a
**X Enhanced Settings** screen the patch adds to the app itself.

- Defaults are conservative — no silent rewrites, no background jobs you did not ask for
- Every toggle can be turned back off without reinstalling
- Settings can be exported and imported as JSON from **Advanced → Backup and restore**

## 🈳 Translation

The translator runs inside X and never sends your timeline anywhere except the translator you
pick: Google, FxTwitter, or your own OpenAI-compatible / DeepL / LibreTranslate endpoint.

- **Translate in post menu** — long-press a post, choose Translate
- **Use selected translator inline** — X's own translate button answers from your provider
- **Auto-translate the timeline** — every post that is not in your target language is translated
  for you, including one-word posts and poll choices
- Provider keys are kept out of settings backups

## 🛠️ Build it yourself

```bash
git clone https://github.com/mjyoke1111/mjyoke1111-morphe-patches
cd mjyoke1111-morphe-patches
GITHUB_ACTOR=you GITHUB_TOKEN=ghp_xxx ./gradlew :patches:buildAndroid
```

The bundle lands in `patches/build/libs/patches-<version>.mpp`. Full notes in
[`docs/BUILDING.md`](docs/BUILDING.md) and [`docs/VERIFICATION.md`](docs/VERIFICATION.md).

## 📦 Releases

Every push to `main` runs semantic-release: it bumps the version, builds the `.mpp`, publishes a
GitHub release with the bundle attached, and refreshes [`patches-bundle.json`](patches-bundle.json)
so Morphe picks the update up on its own. Release notes come from
[`CHANGELOG.md`](CHANGELOG.md).

| Channel | Branch | Versions |
| --- | --- | --- |
| Stable | `main` | `3.0.0`, `3.0.1`, … |
| Pre-release | `dev` | `3.1.0-dev.1`, … |

## 📚 Patch catalog

Auto-generated from [`patches-list.json`](patches-list.json) on every release:

<!-- PATCHES_START -->
<!-- PATCHES_END -->

## 🤝 Credits and licence

This source stands on other people's work and says so plainly.

- **[Piko](https://github.com/crimera/piko)** by crimera — the X and Instagram patch sets, the
  settings framework and the resolver tooling this project builds on. GPL-3.0.
- **[MGP / morphe-google-photos](https://github.com/Akash-Sriram/morphe-google-photos)** — the
  Google Photos foundation behind the companion source.
- **[Morphe](https://github.com/MorpheApp)** — the patcher, manager and patch library.
- Every upstream contributor listed in [`CREDITS.md`](CREDITS.md).

Released under **GPL-3.0**. See [`LICENSE`](LICENSE), [`NOTICE`](NOTICE) and
[`CREDITS.md`](CREDITS.md).

<div align="center">

**[Buy me a coffee](https://buymeacoffee.com/mjyoke1111)** · **[GitHub](https://github.com/mjyoke1111)** · **[Report a bug](https://github.com/mjyoke1111/mjyoke1111-morphe-patches/issues)**

</div>
