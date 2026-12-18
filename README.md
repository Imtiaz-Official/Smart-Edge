<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_web.png" width="112" height="112" alt="Smart Edge Icon" />

# Smart Edge: Sidebar & Gestures

**A Material 3 Android edge sidebar, gesture launcher, and multitasking hub.**  
Swipe from the screen edge for your pinned apps, active notifications, quick tools, and instant split-screen or floating windows.

<p>
  <a href="https://f-droid.org/en/packages/com.imi.smartedge.sidebar.panel/"><img src="https://img.shields.io/f-droid/v/com.imi.smartedge.sidebar.panel?style=flat&logo=f-droid&logoColor=white&label=F-Droid&labelColor=1F222C&color=1976D2" alt="F-Droid"></a>
  <a href="https://github.com/Imtiaz-Official/Smart-Edge/releases/latest"><img src="https://img.shields.io/github/v/release/Imtiaz-Official/Smart-Edge?style=flat&logo=github&logoColor=white&label=Release&labelColor=1F222C&color=6366F1" alt="GitHub Release"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-34D399?style=flat&logo=android&logoColor=white&labelColor=1F222C" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-M3-7F52FF?style=flat&logo=kotlin&logoColor=white&labelColor=1F222C" alt="Kotlin">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-F59E0B?style=flat&labelColor=1F222C" alt="MIT License"></a>
</p>

<p>
  <a href="https://f-droid.org/en/packages/com.imi.smartedge.sidebar.panel/"><img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="Get it on F-Droid" height="64"></a>
  <a href="https://github.com/Imtiaz-Official/Smart-Edge/releases/latest"><img src="https://raw.githubusercontent.com/machiav3lli/oandbackupx/master/badge_github.png" alt="Get it on GitHub" height="64"></a>
</p>

</div>

---

## Screenshots

<p align="center">
  <img src="https://raw.githubusercontent.com/Imtiaz-Official/Smart-Edge/main/docs/showcase_banner.png?v=142" width="100%" alt="Smart Edge v1.4.0 Showcase" />
</p>

<details>
<summary><b>View individual full-size screenshots (5)</b></summary>
<br>
<p align="center">
  <img src="https://raw.githubusercontent.com/Imtiaz-Official/Smart-Edge/main/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png?v=141" width="230" alt="Home Dashboard" />
  <img src="https://raw.githubusercontent.com/Imtiaz-Official/Smart-Edge/main/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png?v=141" width="230" alt="Appearance & Live Preview" />
  <img src="https://raw.githubusercontent.com/Imtiaz-Official/Smart-Edge/main/fastlane/metadata/android/en-US/images/phoneScreenshots/3.png?v=141" width="230" alt="Settings Hub" />
</p>
<p align="center">
  <img src="https://raw.githubusercontent.com/Imtiaz-Official/Smart-Edge/main/fastlane/metadata/android/en-US/images/phoneScreenshots/4.png?v=141" width="230" alt="Dashboard Tools" />
  <img src="https://raw.githubusercontent.com/Imtiaz-Official/Smart-Edge/main/fastlane/metadata/android/en-US/images/phoneScreenshots/5.png?v=141" width="230" alt="Guided Setup" />
</p>
</details>

---

## Highlights

### Visual Design & Global Theming
- **Four Sidebar Styles:** Switch between **OriginOS**, **HyperOS (Glass)**, **Realme UI**, and **Rich UI** looks with a live in-settings preview.
- **Global App Accent Engine:** Pick from **8 curated accent presets**, choose any custom shade via the HSV/ARGB color sheet (`#AARRGGBB`), or sync to wallpaper **Material You** palettes (Android 12+).
- **Full Light, Dark & System Modes:** Obsidian & Violet dark palette, high-contrast Light mode with synchronized status/navigation bars, and solid Material 3 modals and capsule toasts.
- **Glassmorphism & Custom Surfaces:** Adjustable real-time window blur intensity (Android 12+), glass sheen, corner radius, panel transparency, and full 8-digit ARGB accent/background pickers.

### Adaptive Icon Engine
- **Unified Icon Shaping:** Built-in `IconShapeHelper` applies consistent masking across the sidebar, drawer, and live preview (**Auto**, **Circle**, **Square**, **Rounded**, and **Squircle**).
- **Icon Pack Support:** Compatible with third-party Android icon packs (`appfilter.xml` + masking), per-shape scaling, drop shadows, monochrome icon tinting, and notification badge dots.

### Multitasking & Productivity
- **Modern Drag-to-Split & Freeform (`DragDropOverlayView`):** Long-press and drag any app out of the sidebar or drawer into accent-tinted drop cards for **Top split**, **Freeform**, or **Bottom split** — complete with layout wireframe icons, cutout/nav safe insets, and haptic zone feedback.
- **OriginOS / Vivo Native Multitasking:** Supports Vivo windowing mode `106` scaled floating windows (`setVivoFreeformStartInfo`) and Shizuku-proxied native split-screen requests (`performVivoMultiWindowPolicy`), alongside standard AOSP split-screen and freeform (`windowingMode = 5`) on other Android ROMs.
- **All Apps Drawer & Active Notifications:** Customizable drawer columns (default 3-column grid), live **Recommended** frequent/recent apps row, quick search capsule, and a collapsible **Notification Hub** that launches notified apps straight into floating windows.

### Controls, Handle & Gestures
- **Edge Handle Customization:** Choose between **Modern Rounded** and **Curved Arc** pill styles on the Left, Right, or Both edges with live `EdgeHandlePreviewView`, width/height/offset sliders, custom colors, idle auto-fade, and notch-area tap trigger support.
- **Edge Slide Gestures:** Swipe up/down along the trigger handle for instant Volume or Brightness adjustment.
- **Quick Tools & Shortcuts:** Built-in toggles and shortcuts for **Screenshot**, **Flashlight**, **Volume / Brightness**, **Media Controls** (Play/Pause, Next, Previous), **Do Not Disturb**, **Lock Screen**, **Power Menu**, and **Previous App**.
- **Spring Physics & Haptics:** Tunable `DynamicAnimation` spring feel (Calm to Instant) and multi-tier haptic intensity (Light, Medium, Strong).

---

## Setup & Permissions

1. **Install** Smart Edge from [F-Droid](https://f-droid.org/en/packages/com.imi.smartedge.sidebar.panel/) or [GitHub Releases](https://github.com/Imtiaz-Official/Smart-Edge/releases/latest).
2. Complete the guided **Setup** screen (accessible anytime from the **Setup** pill or **System Permissions**):
   - **Display Over Other Apps** *(Required)* — lets the edge handle, sidebar, and drop zones float over other apps.
   - **Control Engine** *(Accessibility Service OR Shizuku / Root required)* — powers system navigation/shortcuts, app-based auto-hide (`Blacklist`), and auto-close behavior. Enabling Accessibility automatically activates the sidebar when Overlay is granted.
   - **Notification Access** *(Optional)* — enables the live Notification Hub and app notification badges.
   - **Battery Optimization & Auto-Start** *(Recommended)* — prevents background killing and restores the panel after reboot.
3. **Swipe inward** from the edge pill to launch the sidebar, or long-press **Edit / All Apps** to pin favorites.

---

## Settings Structure

| Section | What You Can Configure |
| :--- | :--- |
| **Appearance** | Theme mode (`System` / `Light` / `Dark`), Material You, Global App Accent preset/custom hex, UI style (`OriginOS` / `HyperOS` / `Realme` / `Rich`), Blur intensity, Sheen, Corner radius, Custom ARGB colors, Icon pack, Icon shape, Icon scale, Shadows, Monochrome tint, Badges, Sidebar width & grid columns |
| **Handle & Pill** | Live edge visualizer, Trigger edge (`Left` / `Right` / `Both`), Pill style (`Rounded` / `Arc`), Pill color & hex preview, Width, Height, Opacity, Vertical position, Auto-fade when idle, Landscape visibility, Notch tap trigger |
| **Interaction** | Gesture sensitivity, Tap & Long-press actions, Single/Double/Triple tap delays, Edge slide gestures (Volume / Brightness), Haptic intensity, Drag-to-Split & Freeform windowing mode/bounds, Shizuku/Root automation toggle, Drawer columns/gap/height/animation, Auto-close & Scroll memory |
| **Tools** | Toggle quick tools (Screenshot, Media, Volume, Brightness, Lock, Power) and system indicators inside the sidebar footer |
| **Miscellaneous** | **Home Button Style**, in-app **Language** selector, **Per-App Hide List** (blacklist), **JSON Backup Export / Import**, and **Reset to Defaults** |

---

## Supported Languages

Smart Edge includes full in-app localization (`resConfigs`) across 6 languages:
- **English** (`en`)
- **Español** (`es`)
- **Українська** (`uk`)
- **বাংলা** (`bn`)
- **हिंदी** (`hi`)
- **Bahasa Indonesia** (`in`)

---

## Requirements & Tech Stack

- **Minimum Android Version:** Android 8.0 Oreo (`minSdk = 26`, `targetSdk = 34`)
- **Android 12+ (`API 31+`):** Enables native `WindowManager` background blur, Material You wallpaper color extraction, and dynamic custom accent seed generation.
- **Libraries & Architecture:**
  - Kotlin, ViewBinding, Material Components 3 (`Theme.Material3`), `androidx.dynamicanimation`
  - `Glide` for async cached app/pack icon loading
  - `HiddenApiBypass` (`org.lsposed.hiddenapibypass`) for windowing mode & OEM multi-window options
  - `Shizuku API & Provider` (`dev.rikka.shizuku`) for privileged shell/binder automation without full root
  - `ColorPickerView` (`com.github.skydoves`) for ARGB color customization
  - Play/dependency metadata disabled (`dependenciesInfo.includeInApk = false`) for clean F-Droid reproducible builds

---

## Credits & Acknowledgments

- **[SmartDock (Axel358)](https://github.com/Axel358/SmartDock)** — Early inspiration for desktop-style Android multitasking flows.
- **[HiddenApiBypass (LSPosed)](https://github.com/LSPosed/Android-HiddenApiBypass)** — Safe hidden API access for windowing modes.
- **[Shizuku (RikkaApps)](https://github.com/RikkaApps/Shizuku)** — Privileged system automation without root.
- **[ColorPickerView (skydoves)](https://github.com/skydoves/ColorPickerView)** — HSV & alpha color wheel component.
- **[Glide](https://github.com/bumptech/glide)** — Smooth image caching and rendering.

---

## License

Smart Edge is open-source software licensed under the **MIT License**. See [LICENSE](LICENSE) for full details.
