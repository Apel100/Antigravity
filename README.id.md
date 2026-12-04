<div align="center">

  <img src="app/src/main/res/drawable-nodpi/ic_launcher_logo.png" alt="Logo Antigravity" width="88" height="88" style="border-radius: 18px;" />

  # Antigravity for Android

  <p align="center">
    <a href="README.md"><img src="https://img.shields.io/badge/English-007ACC?style=for-the-badge" alt="English" /></a>
    &nbsp;
    <a href="README.id.md"><img src="https://img.shields.io/badge/Bahasa%20Indonesia-DC3545?style=for-the-badge" alt="Bahasa Indonesia" /></a>
  </p>

  [![Rilis Terbaru](https://img.shields.io/github/v/release/Apel100/Antigravity?style=flat-square&logo=github&color=2563EB)](https://github.com/Apel100/Antigravity/releases/latest)
  [![Build APK](https://img.shields.io/github/actions/workflow/status/Apel100/Antigravity/android-release.yml?branch=main&style=flat-square&logo=githubactions&logoColor=white&label=CI%20Build)](https://github.com/Apel100/Antigravity/actions/workflows/android-release.yml)
  [![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://android.com)
  [![Arsitektur](https://img.shields.io/badge/Arsitektur-ARM64-blue?style=flat-square)](https://arm.com)
  [![UI](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
  [![Kotlin](https://img.shields.io/badge/Kotlin-2.1.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
  [![Lisensi](https://img.shields.io/badge/Lisensi-AGPL_3.0-blue?style=flat-square)](LICENSE)

  <br /><br />

  <img src="assets/banner.png" alt="Antigravity for Android Showcase" width="100%" />

</div>

**Antigravity for Android** (dikelola & dikembangkan aktif oleh **[Apel100](https://github.com/Apel100)**) menghadirkan agen coding AI otonom Google Antigravity langsung di perangkat Android. Aplikasi ini menyediakan userspace Linux ARM64 mandiri dengan antarmuka native Jetpack Compose + Material 3, sehingga agen dapat memeriksa workspace, mengedit kode, menjelajah web lewat WebView MCP bridge bawaan, dan menjalankan perintah terminal (`git`, `bash`, `python3`, `pkg`) langsung di HP tanpa PC.

> Jika proyek ini bermanfaat, pertimbangkan untuk memberi **Star** atau cek [**Good First Issues**](https://github.com/Apel100/Antigravity/issues?q=is%3Aissue+is%3Aopen+label%3A%22good+first+issue%22) untuk ikut berkontribusi!

---

## Fitur Utama

### Runtime Agen & Kecerdasan
- **Core Resmi Antigravity (`language_server`)**: Menjalankan daemon native ARM64 Antigravity melalui lapisan kompatibilitas glibc dan patching ELF (`CoreBinaryPatcher`), terautentikasi via Google OAuth 2.0 PKCE.
- **Steering Mid-Turn & Antrean Percakapan**: Arahkan atau antrekan instruksi lanjutan saat agen sedang berjalan tanpa menghentikan proses generasi, dengan isolasi eksekusi per percakapan.
- **Memori Konteks Bergulir (`ProjectContextMemoryService`)**: Menyimpan riwayat hidup per proyek dan per percakapan agar sesi lanjutan tetap memahami konteks kerja sebelumnya.
- **Izin Interaktif & Pertanyaan Terstruktur**: Dialog Android native (`InteractiveAgentDialogs`) untuk meninjau izin perintah dan menjawab pertanyaan pilihan ganda langsung di layar.
- **Multi-Akun OAuth & Sinkronisasi Kuota Adaptif**: Ganti akun Google dengan mudah dan pantau kuota serta tingkat penalaran model (`Low` / `Medium` / `High` / `XHigh`).

### Alat Bawaan, Browser & Kustomisasi
- **Browser WebView Chromium + MCP Bridge**: Browser WebView internal (`WebViewBrowserManager`, `AndroidBridgeInstaller`) yang terhubung melalui `agy-browser`, `agy-device`, dan server MCP `android-browser`.
- **Manajer Agen Kustom, Subagen & Hook**: Buat dan kelola persona agen kustom serta aturan hook langsung dari pengaturan aplikasi (`AgentAndHookConfigService`).
- **Katalog Skills, Plugins & Manajer MCP**: Jelajahi, pasang, perbarui, dan konfigurasi server MCP serta skills/plugins (`catalogue/`), termasuk `rtk`.
- **Bootstrap & Katalog Self-Hosted**: Rootfs ARM64 (`core-v1` release), binary `rtk`, dan manifest `catalogue/` di-mirror langsung di repositori ini dengan fallback otomatis.

### Workspace Mobile, UX & Performa
- **Startup Cepat dengan Cache (`BootstrapInstaller`)**: Caching fingerprint environment (`.env_sync_stamp`, `.overlay_sync_stamp`) dan marker patch binary melewati scan berulang pada peluncuran normal.
- **Prompt Panjang Dapat Diciutkan (`ChatBubble`)**: Prompt pengguna yang panjang otomatis diringkas menjadi 2–3 baris dan dapat diperluas/diciutkan kapan saja agar progres agen tetap terlihat.
- **Workspace & Code Editor Jetpack Compose**: Tata letak responsif 3-zona untuk layar portrait & landscape, editor kode dengan mode Preview/Raw, status Git (`GitStatusDelegate`), serta penampil diff/changelog.
- **Ketahanan Tugas Background**: `WakeLockHolder` dengan reference-counting, `CoreServerService`, notifikasi status langsung, dan persistensi percakapan agar tugas panjang tidak terhenti di latar belakang.
- **Userspace Linux ARM64 (`pkg` & `agy-daemon`)**: Dilengkapi `bash`, `python3`, `git`, `curl`, package manager `pkg`, dan penjadwal `agy-daemon`.

---

## Instalasi

1. Unduh APK bertanda tangan terbaru dari halaman [**Releases**](https://github.com/Apel100/Antigravity/releases/latest) (atau lacak otomatis via [**Obtainium**](https://github.com/ImranR98/Obtainium) dengan URL `https://github.com/Apel100/Antigravity`).
2. Pasang di perangkat Android **`arm64-v8a`** dengan **Android 8.0+ (API 26+)** (disarankan Android 11+ untuk akses penyimpanan penuh).
3. Berikan izin penyimpanan dan notifikasi saat diminta; saat pertama kali dibuka, aplikasi akan mengunduh serta memverifikasi `bootstrap-aarch64.zip` (`SHA-256`) dan engine inti `agy` secara otomatis.
4. Untuk tugas panjang di background, izinkan mode baterai **Tidak dibatasi / Unrestricted** saat diminta.

---

## Membangun dari Source Code

Prasyarat: **JDK 17** dan **Android SDK** (`compileSdk = 36`, `minSdk = 26`).

```bash
git clone https://github.com/Apel100/Antigravity.git
cd Antigravity
./gradlew assembleDebug
```

---

## Kontribusi & Keamanan

- Cek [**Good First Issues**](https://github.com/Apel100/Antigravity/issues?q=is%3Aissue+is%3Aopen+label%3A%22good+first+issue%22) atau [**GitHub Discussions**](https://github.com/Apel100/Antigravity/discussions).
- Lihat [CONTRIBUTING.md](CONTRIBUTING.md) dan [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) untuk panduan fork, branch, dan Pull Request. Branch `main` dilindungi agar stabil untuk seluruh pengguna.
- Lihat [SECURITY.md](SECURITY.md) untuk pelaporan celah keamanan secara bertanggung jawab.

---

## Lisensi & Kredit Upstream

Dirilis di bawah lisensi **GNU Affero General Public License v3.0 ([AGPL-3.0](LICENSE))**.

- **[Apel100](https://github.com/Apel100)** — Pengelola aktif & pengembang fitur v1.0.3–v1.0.8+ (browser WebView & bridge MCP bawaan, agen/hook kustom, izin interaktif, steering mid-turn langsung, memori konteks bergulir, ketahanan layanan background, penampil diff/changelog Git, startup cache cepat, kartu prompt yang dapat diciutkan, serta mirror infrastruktur self-hosted).
- **Basis Upstream**: Dikembangkan dari `KuatoDev/Antigravity` oleh **[Vern (KuatoDev)](https://github.com/KuatoDev)** bersama kontributor upstream **[Muhamad Irsyad Al Bana (irsyadbana31)](https://github.com/irsyadbana31)**, **[Douglas (douglasmidiacerta)](https://github.com/douglasmidiacerta)**, dan **[Werdik (werdio325-png)](https://github.com/werdio325-png)**.
- **Fondasi**: **[Termux](https://github.com/termux)** (basis rootfs ARM64 & `libtermux-exec`) dan **[Google DeepMind](https://deepmind.google)** (binary inti `language_server` Antigravity).
