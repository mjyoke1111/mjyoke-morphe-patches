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
> **[v3.0.1](https://github.com/mjyoke1111/mjyoke1111-morphe-patches/releases/tag/v3.0.1)**&nbsp;&nbsp;•&nbsp;&nbsp;`main`&nbsp;&nbsp;•&nbsp;&nbsp;206 patches total
<details>
<summary>📦 NewX&nbsp;&nbsp;•&nbsp;&nbsp;56 patches</summary>
<br>

**🎯 Supported versions:**

| 12.48.1-prod.01 | 12.49.0-prod.01 | 12.50.0-prod.01 | 12.51.0-prod.01 |
| :---: | :---: | :---: | :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Disable Play Store updates](#disable-play-store-updates) | Prevents the patched app from being listed in Play Store updates by setting the version code to the maximum allowed. This also allows downgrading an existing app install to an older app version. |  |
| [NewX: Browse tweet object](#newx-browse-tweet-object) | Adds a debug option to browse the tweet object in NewX post menus. |  |
| [NewX: Client-side bookmark folders](#newx-client-side-bookmark-folders) | Organize posts into local bookmark folders by long-pressing the bookmark icon, without X Premium. |  |
| [NewX: Clone](#newx-clone) | Changes the package name and the app name. This allows you to install the patched X alongside the original X or other patched X. | • Package name<br>• App name |
| [NewX: Crash logs](#newx-crash-logs) | Saves crash logs and shows a notification with share and copy actions. |  |
| [NewX: Custom font](#newx-custom-font) | Customise font style |  |
| [NewX: Custom sharing domain](#newx-custom-sharing-domain) | Allows for using domains like fxtwitter when sharing tweets/posts. |  |
| [NewX: Customize drawer items](#newx-customize-drawer-items) | Lets you hide selected items from the NewX navigation drawer, and optionally add Messages and Grok shortcuts. |  |
| [NewX: Customize inline actions](#newx-customize-inline-actions) | Lets you hide selected actions from NewX post action bars. |  |
| [NewX: Customize media menu items](#newx-customize-media-menu-items) | Lets you hide selected items from the NewX photo and video long-press menu. |  |
| [NewX: Customize navigation bar](#newx-customize-navigation-bar) | Reorder, hide, and replace NewX bottom navigation bar items. |  |
| [NewX: Customize post menu items](#newx-customize-post-menu-items) | Lets you hide selected items from the NewX post menu. |  |
| [NewX: Customize profile tabs](#newx-customize-profile-tabs) | Reorder and hide the tabs shown on profile screens. |  |
| [NewX: Customize timeline tabs](#newx-customize-timeline-tabs) | Lets you hide the For You or Following tab from the NewX home timeline. |  |
| [NewX: Disable automatic timeline refresh](#newx-disable-automatic-timeline-refresh) | Prevents automatic timeline jumps on startup and foregrounding. |  |
| [NewX: Disable blur effects](#newx-disable-blur-effects) | Disables Haze blur in NewX Compose UI while preserving configured fallback tint and scrim effects. |  |
| [NewX: Disable video player scrolling](#newx-disable-video-player-scrolling) | Disables vertical swipes in the NewX video player while keeping playback controls and other gestures available. |  |
| [NewX: Enable quality-of-life feature flags](#newx-enable-quality-of-life-feature-flags) | Enables profile Photos and Videos tabs and sharing post screenshots. |  |
| [NewX: Feature switch overrides](#newx-feature-switch-overrides) | Adds searchable, typed NewX feature switch overrides. |  |
| [NewX: Filter For You by topic](#newx-filter-for-you-by-topic) | Restricts the NewX For You timeline to selected topics. |  |
| [NewX: Filter posts by keyword](#newx-filter-posts-by-keyword) | Filters NewX posts using user-defined words and phrases. |  |
| [NewX: Gallery profile Photos tab](#newx-gallery-profile-photos-tab) | Replaces the profile Photos timeline with a three-column media gallery. |  |
| [NewX: Hide AI-generated posts](#newx-hide-ai-generated-posts) | Hides selected AI-generated posts from NewX timelines. |  |
| [NewX: Hide Discover more](#newx-hide-discover-more) | Removes the Discover more module from post-detail timelines. |  |
| [NewX: Hide Spaces bar](#newx-hide-spaces-bar) | Hides the Spaces bar above NewX timelines. |  |
| [NewX: Hide Videos for you](#newx-hide-videos-for-you) | Removes the Videos for you carousel from NewX timelines. |  |
| [NewX: Hide compose button](#newx-hide-compose-button) | Hides the floating compose button on NewX timelines. |  |
| [NewX: Hide new posts pill](#newx-hide-new-posts-pill) | Hides the new posts pill in NewX timelines. |  |
| [NewX: Hide post author actions](#newx-hide-post-author-actions) | Hides the Follow and Message buttons for post authors on post details. |  |
| [NewX: Hide post dividers](#newx-hide-post-dividers) | Removes post and reply dividers shown in NewX timelines. |  |
| [NewX: Hide post reply bar](#newx-hide-post-reply-bar) | Hides the persistent post-detail reply bar while keeping the compose button available. |  |
| [NewX: Hide posts by verified account type](#newx-hide-posts-by-verified-account-type) | Hides posts and replies authored by selected timeline-reported verification types. |  |
| [NewX: Hide premium upsell](#newx-hide-premium-upsell) | Hides the premium upsell chip from the NewX home top bar. |  |
| [NewX: Hide profile Grok button](#newx-hide-profile-grok-button) | Hides the Grok button from NewX profile headers. |  |
| [NewX: Hide timeline tabs bar](#newx-hide-timeline-tabs-bar) | Removes the For You and Following tabs bar from NewX home timelines, with an option to hide the add-tab (+) button. |  |
| [NewX: Hide who to follow](#newx-hide-who-to-follow) | Hides recommended-user sections ("Who to follow") from NewX timelines and profile pages. |  |
| [NewX: Inline download button](#newx-inline-download-button) | Adds a Download button below NewX posts and saves media to a folder you choose, with a customizable filename template. |  |
| [NewX: Native text selection menu](#newx-native-text-selection-menu) | Restores Android's native floating text selection menu with Share and standard PROCESS_TEXT actions. |  |
| [NewX: Open canonical URLs](#newx-open-canonical-urls) | Opens the expanded (canonical) URL directly when clicking links instead of the shortened t.co link. |  |
| [NewX: Permanent share links](#newx-permanent-share-links) | Uses stable account and post IDs in shared links when enabled. |  |
| [NewX: Redirect downloads to chosen folder](#newx-redirect-downloads-to-chosen-folder) | Saves media downloaded with NewX's own download buttons into the folders chosen for the download feature, using the configured filename template. |  |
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
| [NewX: Translator](#newx-translator) | Adds a Translate post-menu option and optional inline translation with free or custom translators (Google, FxTwitter, OpenAI-compatible, DeepL, LibreTranslate). |  |
| [NewX: Unlock color customization](#newx-unlock-color-customization) | Unlocks the built-in app color selector for non-Premium users. |  |
| [NewX: Unlock downloads](#newx-unlock-downloads) | Unlocks media downloads and offline video saving in NewX. |  |

</details>

<details>
<summary>📦 Instagram&nbsp;&nbsp;•&nbsp;&nbsp;73 patches</summary>
<br>

**🎯 Supported versions:**

| 458.0.0.58.163 |
| :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Add settings](#add-settings) | Adds settings to control preferences are patching |  |
| [Change app icon](#change-app-icon) | Adds an option in Piko settings to change the home screen icon.<br>To use your own image, select it when patching | • App icon<br>• Custom icon |
| [Change like animation](#change-like-animation) | Change the animation to one from existing Rings like animations |  |
| [Clone](#clone) | Changes the package name and the app name. This allows you to install the patched app alongside the original Instagram app. | • Package name<br>• App name |
| [Copy comment](#copy-comment) | Adds buttons to copy comments and their authors' usernames on posts and reels. |  |
| [Copy media comment](#copy-media-comment) | Adds a button to copy images and GIFs from comments on posts and reels. |  |
| [Custom emoji font](#custom-emoji-font) | Adds options to import or delete a custom emoji font. |  |
| [Custom font](#custom-font) | Adds an option to replace the app font with a font file from the device storage. |  |
| [Custom sharing domain](#custom-sharing-domain) | Allows for using custom domains when sharing posts, reels and stories. |  |
| [Customise story ring size](#customise-story-ring-size) |  |  |
| [Customise story timestamp](#customise-story-timestamp) | Customise the timestamp that shows when the story was posted |  |
| [Customize navigation bar](#customize-navigation-bar) | Choose and reorder bottom navigation tabs and the Saved shortcut |  |
| [Disable Play Store updates](#disable-play-store-updates) | Prevents the patched app from being listed in Play Store updates by setting the version code to the maximum allowed. This also allows downgrading an existing app install to an older app version. |  |
| [Disable Reels scrolling](#disable-reels-scrolling) | Disables the endless scrolling behavior in Instagram Reels, preventing swiping to the next Reel. Note: On a clean install, the 'Tip' animation may appear but will stop on its own after a few seconds. |  |
| [Disable ads](#disable-ads) |  |  |
| [Disable comments](#disable-comments) | Disables comments and hides comment buttons on posts, reels and stories |  |
| [Disable disappearing messages swipe](#disable-disappearing-messages-swipe) | Prevents swiping up in a chat from enabling disappearing messages |  |
| [Disable discover people](#disable-discover-people) | Hides suggested accounts |  |
| [Disable double tap like](#disable-double-tap-like) | Disable double tap like on post, reel, comment and message |  |
| [Disable explore](#disable-explore) |  |  |
| [Disable highlights](#disable-highlights) |  |  |
| [Disable screenshot detection](#disable-screenshot-detection) | Disables screenshots detection in DM |  |
| [Disable stories](#disable-stories) |  |  |
| [Disable story flipping](#disable-story-flipping) | Disable automatic flipping/moving to next story |  |
| [Disable swipe to create](#disable-swipe-to-create) | Prevents opening the creation screen by swiping right on the home tab. |  |
| [Disable swipe-up quick reactions](#disable-swipe-up-quick-reactions) | Adds a setting to prevent swiping up on a story from opening quick reactions |  |
| [Disable typing status](#disable-typing-status) |  |  |
| [Disable video autoplay](#disable-video-autoplay) |  |  |
| [Download media](#download-media) | Adds ability to download posts, reels, stories and highlights |  |
| [Download voice message](#download-voice-message) | Enables ability to download voice messages |  |
| [External downloader](#external-downloader) | Adds support to share post links directly to external downloader |  |
| [Filter stories](#filter-stories) | Filter stories to hide based on different categories |  |
| [Focus Lock](#focus-lock) | Commitment mode for cutting down on Instagram. Pick what to block (Reels, Explore) and a duration; once locked those protections are forced on and cannot be switched off. Reels shared with you still open. Unlocking early requires a 24 hour cooling-off period, and resetting or importing settings is blocked while locked. |  |
| [Friendship status indicator](#friendship-status-indicator) | Adds a follows you back status label on the profile page and shows a detailed friendship status breakdown on click |  |
| [Hidden chats](#hidden-chats) | Adds an option to the chat menu that moves the chat to a private inbox, opened from Piko settings. |  |
| [Hide Reels comment bar](#hide-reels-comment-bar) | Hides the comment bar at the bottom of Reels |  |
| [Hide Reels follow button](#hide-reels-follow-button) | Removes the follow button from Reels. |  |
| [Hide feed posts](#hide-feed-posts) | Hides posts from the home feed |  |
| [Hide group creation button on sharesheet](#hide-group-creation-button-on-sharesheet) |  |  |
| [Hide hidden requests](#hide-hidden-requests) | Hides the hidden requests (spam) button in the message requests page |  |
| [Hide like buttons](#hide-like-buttons) | Hides like buttons on posts, reels and stories |  |
| [Hide notes tray](#hide-notes-tray) | Hides notes tray in DM section |  |
| [Hide reshare button](#hide-reshare-button) | Hides the reshare button on posts and reels |  |
| [Hide save buttons](#hide-save-buttons) | Hides save buttons on posts and reels |  |
| [Hide share button](#hide-share-button) | Hides the share button on posts, reels and stories |  |
| [Hide stories tray](#hide-stories-tray) | Hides stories tray from main feed. |  |
| [Hide story follow button](#hide-story-follow-button) | Hides the follow button at the top of stories. |  |
| [Hide suggested content](#hide-suggested-content) | Hides suggested stories, reels, threads (Suggested posts will still be shown). |  |
| [Improve image viewing](#improve-image-viewing) | Fetches max resolution images from server. |  |
| [Inbox lock](#inbox-lock) | Asks for your fingerprint, face or screen lock before the inbox is shown. |  |
| [Limit feed to following profiles](#limit-feed-to-following-profiles) | Filters the home feed to display only content from profiles you follow. |  |
| [Loop story](#loop-story) | Replay the current story when it ends |  |
| [Make ephemeral media permanent](#make-ephemeral-media-permanent) | Changes unexpired view once, view twice media to permanent view. |  |
| [Mark as read after reply](#mark-as-read-after-reply) | Adds an option to mark chats as read after replying while viewing DMs anonymously. |  |
| [Mark chat as read manually](#mark-chat-as-read-manually) | Adds option to mark a thread aka message as read manually |  |
| [More options on post](#more-options-on-post) | Adds an overflow menu button to get more options on post/reels, like copy description, copy username etc |  |
| [More options on profile](#more-options-on-profile) | Adds a new button to handle user related data like copy handle, download profile picture etc |  |
| [Open links externally](#open-links-externally) | Changes links to always open in your external browser, instead of the in-app browser. |  |
| [Pause Reels watch history](#pause-reels-watch-history) |  |  |
| [Recommended flags](#recommended-flags) | Developer flags suggested by the community |  |
| [Remove empty bottom space](#remove-empty-bottom-space) | Removes empty space below bottom navigation bar |  |
| [Resume Reels after scrolling](#resume-reels-after-scrolling) | Resumes videos from where you left off when you scroll back to them in Reels |  |
| [Sanitize share links](#sanitize-share-links) |  |  |
| [Save Instants](#save-instants) | Captures view-once Instants as you view them so you can re-view and download them later. |  |
| [Save deleted messages](#save-deleted-messages) | Captures incoming DMs locally as they arrive from the server and marks them when the sender deletes them. |  |
| [Save media comment](#save-media-comment) | Adds a button to save media comments on posts and reels. |  |
| [Send keyboard GIFs](#send-keyboard-gifs) | Sends GIFs picked in the keyboard's GIF picker as animated images in DMs |  |
| [Theme](#theme) | On Android 12 and later, use Piko settings to customize Material You colors and toggle AMOLED | • AMOLED (Android 9–11) |
| [Unlock developer options](#unlock-developer-options) | Unlocks developer option by long pressing home icon |  |
| [View DMs anonymously](#view-dms-anonymously) |  |  |
| [View live anonymously](#view-live-anonymously) |  |  |
| [View stories anonymously](#view-stories-anonymously) |  |  |
| [View story mentions](#view-story-mentions) | Add option to view visible and hidden story mentions. |  |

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
