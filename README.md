# Tether

Minimalist, feature-complete SSH client for Android.

## Features
- **VT100 / xterm-256color Terminal**: Streaming UTF-8, 16/256/24-bit TrueColor, alternate screen (`?1049h/l`), scrollback history, pinch-to-zoom font scaling, and 6 built-in themes (`Tether Dark`, `OLED Pure`, `Catppuccin Mocha`, `Dracula`, `Nord`, `Solarized Dark`).
- **Modern SSH2 Engine**: Powered by `com.github.mwiede:jsch` with Ed25519/RSA/ECDSA keys, password & keyboard-interactive auth, `ProxyJump` bastion chaining, and keepalives.
- **Security**: AES-256-GCM credential & key encryption backed by `AndroidKeyStore`, interactive TOFU & MITM host key verification with SHA-256 fingerprints + OpenSSH randomart, and optional Biometric app lock.
- **Port Forwarding**: Local (`-L`), Remote (`-R`), and Dynamic SOCKS5 (`-D`) tunnels configurable per host or toggled live in-session.
- **SFTP Browser**: Upload, download, mkdir, rename, delete, and text preview via Android Storage Access Framework.
- **Efficiency**: Quick Connect (`user@host[:port]`), multi-tab sessions, sticky Extra-Keys Bar (`ESC`, `TAB`, `CTRL`, `ALT`, arrows, `HOME`, `END`, `PGUP`, `PGDN`), command snippets, OpenSSH `~/.ssh/config` import/export, and background foreground-service keepalive.

## Build & Test
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
```
