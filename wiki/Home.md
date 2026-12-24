# WayTouch Wiki

Welcome to **WayTouch** — an ultra-lightweight native **C daemon** (~520 KB RAM) and **Kotlin Android app** built for controlling an Ubuntu GNOME (Wayland) laptop from an Android phone.

## Pages
- [[Architecture]] — How `/dev/uinput`, UDP mouse packets, TCP/HTTP endpoints, and Android `WorkManager` + `BiometricPrompt` fit together.
- [[Setup and API|Setup-and-API]] — Building, systemd installation, Tailscale/LAN usage, and HTTP/UDP protocol reference.

## Key Features
- **Wayland & Lock-Screen Compatible:** Uses kernel `/dev/uinput` directly (works on Wayland, X11, and GDM lock screens).
- **Zero-Latency Trackpad:** 10-byte binary UDP packets on port `9876`.
- **Fingerprint Unlock:** Android `BiometricPrompt` verifies your identity before sending your saved password as `/dev/uinput` keystrokes.
- **Service Monitor & Alerts:** Tracks `gitea-compose.service`, `immich.service`, `slms.service`, and `iveraxis.service`, with background Android notifications via `WorkManager`.
