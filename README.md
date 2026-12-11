![HEAD](https://socialify.git.ci/Mahmud0808/PixelLauncherEnhanced/image?description=1&font=Jost&forks=1&issues=1&logo=https%3A%2F%2Fi.postimg.cc%2FL4c2ZS1x%2FPLEnhanced.png&name=1&owner=1&pattern=Transparent&pulls=1&stargazers=1&theme=Auto)

<p align="center">
<b>PLE-Next</b> is an active feature fork of <a href="https://github.com/Mahmud0808/PixelLauncherEnhanced">Pixel Launcher Enhanced</a>, an Xposed module designed to unlock a variety of exciting features for Pixel Launcher and Launcher3.
</p>

## 🚀 Why PLE-Next?

PLE-Next builds on top of Pixel Launcher Enhanced with a focus on **Smart App Grouping (Smart Drawer)** inspired by AxionOS Launcher3, rapid UI/UX polish, and experimental launcher enhancements that aren't available upstream yet:

- **Smarter App Drawer Organization:** Replace or augment flat scrolling lists with categorized, auto-sized app group cards (Games, Social, Media, Productivity, News, Other, and custom groups).
- **Deep Customization & Control:** Drag-and-drop group ordering, custom group icons/names, per-group app reordering, pinned apps row, and multi-profile app support.
- **Native Visual Cohesion:** Window blur (`BlurPanels`) support on Smart Drawer cards, themed icons, and home screen icon style/shape matching (including frosted/glass icons).
- **Safe Portability:** Built-in JSON backup & restore for Smart Drawer groups, order, and preferences.

<br>
<p align="center">
  <a href="https://github.com/Hotaro26/PLE-Next/releases"><img src="https://img.shields.io/github/downloads/Hotaro26/PLE-Next/total?color=%233DDC84&logo=android&logoColor=%23fff&style=for-the-badge" alt="Downloads"></a>
  <a href="https://github.com/Hotaro26/PLE-Next"><img alt="Repo Size" src="https://img.shields.io/github/repo-size/Hotaro26/PLE-Next?style=for-the-badge"></a>
  <a href="https://t.me/DrDsProjects"><img src="https://img.shields.io/badge/Upstream%20Telegram-2CA5E0?style=for-the-badge&logo=telegram&logoColor=white" alt="Telegram"></a>
</p>

# ✨ New Features in PLE-Next

- **Smart Drawer (Smart App Grouping)**
  - Categorized app group cards with auto-fitted icon sizing (no edge cropping), smooth expand/collapse animations, swipe-down to close, and back-gesture navigation without flicker.
  - **Window Blur Support:** Smart Drawer cards adapt to Android's "Allow window blurs" setting with translucent frosted panels.
  - **Pinned Apps Row:** Optional pinned apps row at the top of the drawer.
  - **Smart Drawer Manager:** Create, rename, drag-and-drop reorder, reset, and customize icons for app groups (matching the Drawer Folders UI).
  - **Group App Editor:** Searchable app list (with scrolling search bar), strict group membership, multi-profile `LauncherApps` support, and **Reorder Mode** to sort enabled apps in any custom order.
  - **Auto-Categorize New Installs:** Newly installed apps are automatically assigned to their matching Smart Drawer group while respecting excluded/unchecked apps.
  - **Icon Styling Toggles:** Independent toggles for **Themed apps** and **Follow homescreen icons** (with launcher restart prompt).
  - **Smart Drawer Backup & Restore:** Export and import Smart Drawer configuration as JSON directly in Smart Drawer Settings, plus inclusion in App Drawer Layout backup & restore.

# 🌟 Feature List

> ✅ Fully supported
> ⚠️ Partially supported
> 🚫 Not supported

<details>
<summary>Home screen</summary>

| Feature                     | Pixel Launcher | Launcher3 Launcher |
|-----------------------------|:--------------:|:------------------:|
| Homescreen columns and rows |       ✅        |         ✅          |
| Icon labels on desktop      |       ✅        |         ✅          |
| Page transitions            |       ✅        |         ✅          |
| Endless page scrolling      |       ✅        |         ✅          |
| Hide At A Glance            |       ✅        |         ✅          |
| At A Glance frosted and liquid glass |       ✅        |         🚫          |
| Lock layout                 |       ✅        |         ✅          |
| Wallpaper zooming           |       ✅        |         ✅          |
| Hide statusbar              |       ✅        |         ✅          |
| Hide top shadow             |       ✅        |         ✅          |
| Dark statusbar icon         |       ✅        |         ✅          |
| Hide page indicator         |       ✅        |         ✅          |
| Dark page indicator         |       ✅        |         ✅          |

</details>

<details>
<summary>Dock</summary>

| Feature                             | Pixel Launcher | Launcher3 Launcher |
|-------------------------------------|:--------------:|:------------------:|
| Disable dock                        |       ✅        |         ✅          |
| Hide desktop search bar             |       ✅        |         ✅          |
| Search bar above dock icons         |       ✅        |         ✅          |
| Dock frosted and liquid glass       |       ✅        |         ✅          |
| Dock tint color                     |       ✅        |         ✅          |
| Floating or attached dock           |       ✅        |         ✅          |
| Dock margin, padding and corner     |       ✅        |         ✅          |
| Dock top and bottom spacing         |       ✅        |         ✅          |
| Search bar frosted and liquid glass |       ✅        |         🚫          |

</details>

<details>
<summary>Folders</summary>

| Feature                         | Pixel Launcher | Launcher3 Launcher |
|---------------------------------|:--------------:|:------------------:|
| Folder columns and rows         |       ✅        |         ✅          |
| Tap folder to open first app    |       ✅        |         ✅          |
| Folder cover mode               |       ✅        |         ✅          |
| Folder frosted and liquid glass |       ✅        |         ✅          |
| Folder background tint          |       ✅        |         ✅          |

</details>

<details>
<summary>Widgets</summary>

| Feature                         | Pixel Launcher | Launcher3 Launcher |
|---------------------------------|:--------------:|:------------------:|
| Free widget resizing            |       ✅        |         ✅          |
| Widget frosted and liquid glass |       ✅        |         ✅          |
| Remove widget backgrounds       |       ✅        |         ✅          |

</details>

<details>
<summary>App drawer</summary>

| Feature                                  | Pixel Launcher | Launcher3 Launcher |
|------------------------------------------|:--------------:|:------------------:|
| App drawer columns                       |       ✅        |         ✅          |
| Row height multiplier                    |       ✅        |         ✅          |
| Icon labels in app drawer                |       ✅        |         ✅          |
| Show long app names                      |       ✅        |         ✅          |
| Hide apps from app drawer                |       ✅        |         ✅          |
| Search hidden apps                       |       ✅        |         ✅          |
| Toggle hidden apps from homescreen popup |       ✅        |         ✅          |
| App drawer background opacity            |       ✅        |         ✅          |
| Hide scrollbar                           |       ✅        |         ✅          |
| Hide drag handle                         |       ✅        |         ✅          |
| Scroll fade                              |       ✅        |         ✅          |
| Toggle app search bar                    |       ✅        |         ✅          |
| App search bar frosted and liquid glass  |       ✅        |         ✅          |
| Quick launch                             |       ✅        |         ✅          |
| App drawer tabs                          |       ✅        |         ✅          |
| Tabs at the bottom                       |       ✅        |         ✅          |
| Edit apps in built-in tabs               |       ✅        |         ✅          |
| Disable app drawer                       |       ✅        |         ✅          |
| Smart Drawer (smart app grouping)        |       ✅        |         ✅          |
| Smart Drawer pinned apps row             |       ✅        |         ✅          |
| Custom Smart Drawer group order & icons  |       ✅        |         ✅          |

</details>

<details>
<summary>Icons</summary>

| Feature                        | Pixel Launcher | Launcher3 Launcher |
|--------------------------------|:--------------:|:------------------:|
| Icon packs with fallback order |       ✅        |         ✅          |
| Themed icon packs              |       ✅        |         ✅          |
| Per-app icons                  |       ✅        |         ✅          |
| Per-app themed icons           |       ✅        |         ✅          |
| Separate home screen icons     |       ✅        |         ✅          |
| Rename apps and shortcuts      |       ✅        |         ✅          |
| Home screen shortcut icons     |       ✅        |         ✅          |
| Custom icon shape              |       ✅        |         ✅          |
| Icon size                      |       ✅        |         ✅          |
| Text size                      |       ✅        |         ✅          |
| Remove shortcut icon badge     |       ✅        |         ✅          |
| Themed icons                   |       ✅        |         ✅          |
| Themed icons in app drawer     |       ✅        |         ✅          |
| Force themed icons             |       ✅        |         ✅          |
| Frosted and liquid glass icons |       ✅        |         ✅          |
| Custom themed icon color       |       ✅        |         ✅          |
| Notification dot count         |       ✅        |         ✅          |
| Hide notification dots per app |       ✅        |         ✅          |
| Edit app in app popup          |       ✅        |         ✅          |
| Kill app in app popup          |       ✅        |         ✅          |
| Uninstall in app popup         |       ✅        |         ✅          |

</details>

<details>
<summary>Gestures</summary>

| Feature                        | Pixel Launcher | Launcher3 Launcher |
|--------------------------------|:--------------:|:------------------:|
| Double tap actions             |       ✅        |         ✅          |
| Pinch in and out actions       |       ✅        |         ✅          |
| Icon swipe up and down actions |       ✅        |         ✅          |
| Hide gesture indicator         |       ✅        |         ✅          |
| Hide navigation bar space      |       ✅        |         ✅          |

</details>

<details>
<summary>Recents</summary>

| Feature                    | Pixel Launcher | Launcher3 Launcher |
|----------------------------|:--------------:|:------------------:|
| Disable recents live tile  |       ✅        |         ✅          |
| Kill app in recents        |       ✅        |         ✅          |
| Uninstall in recents       |       ✅        |         ✅          |
| Lock apps in recents       |       ✅        |         ✅          |
| Freeform mode gesture      |       ✅        |         ✅          |
| Clear all button           |       ✅        |         ✅          |
| Fixed button width         |       ✅        |         ✅          |
| Remove screenshot button   |       ✅        |         ✅          |
| Disable selection          |       ✅        |         🚫          |
| Memory info in recents     |       ✅        |         ✅          |
| Recents background opacity |       ✅        |         ✅          |

</details>

<details>
<summary>Backup & restore</summary>

| Feature                    | Pixel Launcher | Launcher3 Launcher |
|----------------------------|:--------------:|:------------------:|
| Back up home screen layout |       ✅        |         ✅          |
| Restore home screen layout |       ✅        |         ✅          |
| Back up app drawer layout  |       ✅        |         ✅          |
| Restore app drawer layout  |       ✅        |         ✅          |
| Back up Smart Drawer       |       ✅        |         ✅          |
| Restore Smart Drawer       |       ✅        |         ✅          |
| Back up settings           |       ✅        |         ✅          |
| Restore settings           |       ✅        |         ✅          |

</details>

<details>
<summary>Advanced</summary>

| Feature                                  | Pixel Launcher | Launcher3 Launcher |
|------------------------------------------|:--------------:|:------------------:|
| Prevent wallpaper dimming caused restart |       ✅        |         ✅          |
| Developer options                        |       ✅        |         🚫          |
| Show entry in launcher settings          |       ✅        |         ✅          |
| Show entry in homescreen popup           |       ✅        |         ✅          |

</details>

# 🛠 Requirements

- **Root access:** A few features require root to function properly.

- **Xposed Framework:** Make sure you have the Xposed framework installed.

- **Android version:** Android 12 or newer is required.

# 🔧 Installation

1. Download and install [PLE-Next APK](https://github.com/Hotaro26/PLE-Next/releases).

2. Grant root access for Pixel Launcher Enhanced app.

3. Enable the module from Xposed manager application.

4. Force close your launcher.

5. Enjoy your new launcher features! 🎉

# 📝 Notes

This module is only compatible with devices using the following launcher packages:

- Pixel Launcher `(com.google.android.apps.nexuslauncher)`

- Launcher3 Launcher `(com.android.launcher3)`

Root access is a requirement for the following features:

- Home screen gesture actions that turn off the screen, open the notifications, quick settings, recent apps or assistant, or take a screenshot

- Kill app

- Home screen layout backup and restore

- Restart launcher

# 🌍 Translations

Want to help translate Pixel Launcher Enhanced into your language? You can contribute translations on
our [Crowdin platform](https://crowdin.com/project/pixellauncher-enhanced).
