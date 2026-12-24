# Architecture

## Overview

```
[Android Phone (PC Remote)]
   ├── UDP :9876  ──▶ 10-byte binary packets (mouse move, click, scroll)
   ├── TCP :9877  ──▶ HTTP/JSON API (unlock, type, launch apps, services)
   └── WorkManager (15 min) ──▶ GET /services ──▶ Native Android Notification
            │
            ▼
[Ubuntu Laptop (remote-daemon)]
   ├── C binary (~520 KB RAM)
   ├── /dev/uinput virtual mouse + keyboard
   ├── systemctl (start / stop / status)
   └── Wayland app launcher (WAYLAND_DISPLAY=wayland-0)
```

## Components
1. **`daemon/main.c`**: Single-binary POSIX C server using `pthread` (one UDP listener thread, one TCP accept loop) and Linux `uinput`.
2. **`daemon/remote-daemon.service`**: Systemd unit with `Restart=always` and `Nice=-5` for always-on reliability.
3. **`android/`**: Pure Kotlin + XML Views app (`MainActivity.kt`, `ServiceCheckWorker.kt`) with `BiometricPrompt` and `WorkManager`.
