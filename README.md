# KeyCmd for Android

<p align="center"><strong>README language</strong> · <em>GitHub shows this file by default</em></p>
<p align="center">
<a href="README.md"><img src="https://img.shields.io/badge/English-current-2ea043?style=for-the-badge" alt="English README"/></a>
<a href="README.zh-CN.md"><img src="https://img.shields.io/badge/Chinese%20(Simplified)-README-656d76?style=for-the-badge" alt="简体中文 README"/></a>
<a href="README.zh-TW.md"><img src="https://img.shields.io/badge/繁體中文%28台灣%29-README-656d76?style=for-the-badge" alt="台灣繁體 README"/></a>
<a href="README.zh-HK.md"><img src="https://img.shields.io/badge/繁體中文%28香港%29-README-656d76?style=for-the-badge" alt="香港繁體中文 README"/></a>
<a href="README.es.md"><img src="https://img.shields.io/badge/Español-README-656d76?style=for-the-badge" alt="README en español"/></a>
<a href="README.fr.md"><img src="https://img.shields.io/badge/Français-README-656d76?style=for-the-badge" alt="README en français"/></a>
<a href="README.de.md"><img src="https://img.shields.io/badge/Deutsch-README-656d76?style=for-the-badge" alt="README auf Deutsch"/></a>
<a href="README.ja.md"><img src="https://img.shields.io/badge/日本語-README-656d76?style=for-the-badge" alt="日本語 README"/></a>
<a href="README.ko.md"><img src="https://img.shields.io/badge/한국어-README-656d76?style=for-the-badge" alt="한국어 README"/></a>
<a href="README.it.md"><img src="https://img.shields.io/badge/Italiano-README-656d76?style=for-the-badge" alt="README in italiano"/></a>
<a href="README.ru.md"><img src="https://img.shields.io/badge/Русский-README-656d76?style=for-the-badge" alt="README на русском"/></a>
<a href="README.pt-BR.md"><img src="https://img.shields.io/badge/Portugu%C3%AAs%20(Brasil)-README-656d76?style=for-the-badge" alt="README em português (Brasil)"/></a>
</p>

---

**KeyCmd** is the companion Android app for [Openterface](https://openterface.com/) — a hardware KVM-style bridge that lets you control a host computer from your phone over **USB** or **Bluetooth**. This repository contains the Java/Android implementation (`com.openterface.keymod`).

- **Requirements:** Android 8.0+ (API 26), USB OTG where you use USB control  
- **Docs:** See [docs/USER_GUIDE.md](docs/USER_GUIDE.md) for connection steps, modes, and shortcuts (English).  
- **Install:** Prebuilt APKs are published via [GitHub Releases](https://github.com/TechxArtisanStudio/Openterface_KeyCmd_Android/releases) and [GitHub Actions](https://github.com/TechxArtisanStudio/Openterface_KeyCmd_Android/actions) artifacts  

## Features at a glance

| Area | What you get |
|------|----------------|
| **Keyboard & mouse** | Touchpad, full QWERTY, modifiers, editing shortcuts, optional macro rows, numpad-style layouts, and a buffer to compose long text and send it to the host |
| **Presentation** | Presenter-style controls tuned for apps like Google Slides (timer, prev/next, present, black screen, app switch, touchpad) |
| **Shortcut Hub** | Profiles of shortcuts for creative and dev tools (e.g. Blender, KiCAD, Photoshop, VS Code) with create/import/export |
| **Gamepad, macros, voice** | Additional modes from the same shell (see the in-app drawer and user guide) |

## Building from source

Open the project in Android Studio (Giraffe or newer recommended) or build from the command line:

```bash
./gradlew assembleDebug
```

Debug APK output path follows the usual Gradle layout under `app/build/outputs/apk/`.

## Upstream

Hardware and product context: [TechxArtisan — Openterface](https://openterface.com/).
