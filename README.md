<div align="center">

  <img src="app/src/main/res/drawable-nodpi/ic_launcher_logo.png" alt="Antigravity Logo" width="88" height="88" style="border-radius: 18px;" />

  # Antigravity for Android

  <p align="center">
    <a href="README.md"><img src="https://img.shields.io/badge/English-007ACC?style=for-the-badge" alt="English" /></a>
    &nbsp;
    <a href="README.id.md"><img src="https://img.shields.io/badge/Bahasa%20Indonesia-DC3545?style=for-the-badge" alt="Bahasa Indonesia" /></a>
  </p>

  [![Latest Release](https://img.shields.io/github/v/release/Apel100/Antigravity?style=flat-square&logo=github&color=2563EB)](https://github.com/Apel100/Antigravity/releases/latest)
  [![Build APK](https://img.shields.io/github/actions/workflow/status/Apel100/Antigravity/android-release.yml?branch=main&style=flat-square&logo=githubactions&logoColor=white&label=CI%20Build)](https://github.com/Apel100/Antigravity/actions/workflows/android-release.yml)
  [![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://android.com)
  [![Architecture](https://img.shields.io/badge/Architecture-ARM64-blue?style=flat-square)](https://arm.com)
  [![UI](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
  [![Kotlin](https://img.shields.io/badge/Kotlin-2.1.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
  [![License](https://img.shields.io/badge/License-AGPL_3.0-blue?style=flat-square)](LICENSE)

  <br /><br />

  <img src="assets/banner.png" alt="Antigravity for Android Showcase" width="100%" />

</div>

**Antigravity for Android** (actively maintained & expanded by **[Apel100](https://github.com/Apel100)**) brings Google Antigravity's autonomous AI coding agents directly to Android devices. It bundles a standalone ARM64 Linux userspace with a native Jetpack Compose + Material 3 interface, allowing agents to inspect workspaces, edit code, browse the web via an integrated Chromium WebView MCP bridge, and execute real terminal workflows (`git`, `bash`, `python3`, `pkg`) right on your phone without a PC.

---

## Key Features

### Agentic Runtime & Intelligence
- **Official Antigravity Core (`language_server`)**: Runs the native ARM64 Antigravity daemon via glibc compatibility & length-preserving ELF binary patching (`CoreBinaryPatcher`), authenticated through Google OAuth 2.0 PKCE.
- **Live Mid-Turn Steering & Conversation Queueing**: Steer or queue follow-up instructions while the agent is actively working without aborting or losing generation state, with isolated per-conversation execution.
- **Rolling Context Memory (`ProjectContextMemoryService`)**: Persists rolling per-project and per-conversation living history so resumed or new ACP sessions retain established work context seamlessly.
- **Interactive Permissions & Multi-Question Prompts**: Native Android dialogs (`InteractiveAgentDialogs`) for reviewing command/tool permissions and answering structured multi-choice questions inline.
- **Multi-Account OAuth & Adaptive Quota Sync**: Switch Google accounts cleanly and view server-driven quota usage and model reasoning effort controls (`Low` / `Medium` / `High` / `XHigh`).

### Built-in Tools, Browser & Customizations
- **In-App Chromium WebView Browser + MCP Bridge**: Built-in WebView browser (`WebViewBrowserManager`, `AndroidBridgeInstaller`) exposed as `agy-browser`, `agy-device`, and an `android-browser` MCP server so agents can navigate pages, click, type, evaluate JS, take screenshots, and access clipboard/intents.
- **Custom Agents, Subagents & Hook Rules Manager**: Create, edit, and manage custom agent personas and lifecycle hooks directly inside the UI (`AgentAndHookConfigService`).
- **Skills, Plugins & MCP Server Manager**: Browse, install, track updates for, and configure MCP servers, community skills, and plugins (`catalogue/`), including `rtk` token optimization.
- **Self-Hosted Bootstrap & Catalogue Mirrors**: Core ARM64 rootfs (`core-v1` release), `rtk` binary, and `catalogue/` manifests are mirrored directly inside this repository with automatic fallback.

### Mobile Workspace & Background Reliability
- **Native Jetpack Compose Workspace & Code Editor**: Responsive phone/landscape 3-zone layout, syntax-highlighted editor with preview/raw modes, Git status integration (`GitStatusDelegate`), and interactive changelog/diff viewer.
- **Background Survival & Foreground Service Hardening**: Ref-counted `WakeLockHolder`, `CoreServerService`, live execution status notifications, and persistent conversation/daemon state so long-running tasks survive backgrounding.
- **ARM64 Linux Userspace (`pkg` & `agy-daemon`)**: Built-in `bash`, `python3`, `git`, `curl`, Termux-compatible `pkg` manager, and lightweight `agy-daemon` scheduler (cron, intervals, file watchers, webhooks, GitHub polling).

---

## Installation

1. Download the latest signed APK from [**Releases**](https://github.com/Apel100/Antigravity/releases/latest).
2. Install on an **`arm64-v8a`** Android device running **Android 8.0+ (API 26+)** (Android 11+ recommended for full storage & background capabilities).
3. Grant storage & notification permissions when prompted; on first launch, the app downloads and verifies `bootstrap-aarch64.zip` (`SHA-256`) and the core `agy` engine automatically.
4. For uninterrupted long-running tasks, allow **Unrestricted** battery optimization in Android settings when prompted.

---

## Architecture Overview

| Module / Component | Responsibility |
| :--- | :--- |
| `executor/` & `service/` | `EngineExecutor`, `CoreServerService`, `ProjectContextMemoryService`, `WakeLockHolder`, `TerminalSessionManager`, `AgyModelsService` |
| `install/` | `BootstrapInstaller`, `CoreBinaryPatcher` (ELF & glibc patching), `CoreUpdateManager` |
| `browser/` & `gateway/` | `WebViewBrowserManager`, `AndroidBridgeInstaller`, `SystemGatewayServer` (`127.0.0.1:45161`) |
| `oauth/` | `OAuthManager` (Google OAuth 2.0 PKCE) & `AccountManager` |
| `viewmodel/` | Modular domain delegates (`AntigravityViewModel`, `ConversationPersistence`, `CustomizationCatalogue`, `GitStatusDelegate`, `SettingsPreferencesDelegate`) |
| `ui/` | Jetpack Compose Material 3 screens (`ChatScreen`, `WorkspaceScreen`, `SettingsScreen`), `CodeEditor`, `InteractiveAgentDialogs`, `InAppBrowserDialog` |
| `assets/overlay/` & `pkg/` | `agy-daemon`, `agy-browser`, `agy-device`, `agy-upgrade`, `agy-fix-paths`, `pkg` package manager |
| `catalogue/` | Self-hosted `skills.json` and `plugins.json` catalogue manifests |

---

## Building from Source

### Prerequisites
- **JDK 17**
- **Android SDK** (`compileSdk = 36`, `minSdk = 26`)

### Local Debug Build
```bash
git clone https://github.com/Apel100/Antigravity.git
cd Antigravity
./gradlew assembleDebug
```

### Signed Release Build (CI / Local)
GitHub Actions (`.github/workflows/android-release.yml`) compiles signed release APKs on pushes to `main` using repository secrets (`KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`). Locally, configure `signing.storeFile`, `signing.storePassword`, `signing.keyAlias`, and `signing.keyPassword` in `local.properties` (ignored by git) and run:
```bash
./gradlew assembleRelease
```

---

## Contributing

Contributions, bug reports, and feature ideas are warmly welcome!
- Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a Pull Request.
- Direct pushes to `main` are protected — please **fork** the repository, work on a feature branch, ensure CI builds pass, and open a PR.
- Check [SECURITY.md](SECURITY.md) for responsible disclosure of security issues.

---

## License & Upstream Credits

Licensed under the **GNU Affero General Public License v3.0 ([AGPL-3.0](LICENSE))**.

- **[Apel100](https://github.com/Apel100)** — Active maintainer & developer of v1.0.3–v1.0.7+ capabilities (in-app WebView browser & MCP bridge, custom agents/hooks, interactive permissions, live mid-turn steering, rolling context memory, background survival hardening, Git diff/changelog viewer, and self-hosted infrastructure).
- **Upstream Base**: Evolved from `KuatoDev/Antigravity` by **[Vern (KuatoDev)](https://github.com/KuatoDev)** with upstream contributions from **[Muhamad Irsyad Al Bana (irsyadbana31)](https://github.com/irsyadbana31)**, **[Douglas (douglasmidiacerta)](https://github.com/douglasmidiacerta)**, and **[Werdik (werdio325-png)](https://github.com/werdio325-png)**.
- **Foundations**: **[Termux](https://github.com/termux)** (Android ARM64 rootfs base & `libtermux-exec`) and **[Google DeepMind](https://deepmind.google)** (Antigravity core `language_server`).
