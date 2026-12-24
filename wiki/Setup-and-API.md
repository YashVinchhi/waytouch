# Setup and API

## 1. Linux Daemon Setup
```bash
cd daemon
make
sudo cp remote-daemon.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now remote-daemon.service
```

Verify it is running:
```bash
systemctl status remote-daemon.service
```

## 2. Android App Setup
1. Build the APK:
   ```bash
   cd android
   gradle assembleDebug
   ```
2. Install via ADB (`app/build/outputs/apk/debug/app-debug.apk`).
3. Enter your laptop's **LAN or Tailscale IP** in the top bar.
4. Tap **Set Pass** once to save your lock-screen password.
5. Disable battery optimization for **PC Remote** on Android so `WorkManager` background checks run reliably.

## 3. Protocol Reference

### UDP (`:9876`)
10-byte big-endian packet:
- `uint32 magic` (`0x59415348`)
- `uint8 type` (`1`=move, `2`=left click, `3`=right click, `4`=scroll)
- `int16 x` (`dx` or wheel)
- `int16 y` (`dy`)
- `uint8 state` (`0`=up, `1`=down, `2`=tap)

### TCP/HTTP (`:9877`)
All requests require header `X-Auth-Token: yash-remote-2026`.
- `GET /ping` — Health check (`{"status":"ok"}`)
- `GET /services` — JSON array of monitored services (`running: true/false`)
- `POST /unlock` — `{"password":"..."}` types password via `/dev/uinput` + Enter
- `POST /type` — `{"text":"..."}` types text via `/dev/uinput`
- `POST /service` — `{"unit":"...","action":"start|stop|restart"}`
- `POST /launch` — `{"cmd":"..."}` launches an app in the Wayland session
