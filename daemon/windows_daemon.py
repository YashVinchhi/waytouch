#!/usr/bin/env python3
"""
WayTouch Windows Daemon
Compatible with the WayTouch Android app (UDP:9876 trackpad/mouse, TCP:9877 HTTP API).
Requires Python 3.8+ on Windows 10/11 (no third-party packages required).
"""

import ctypes
import json
import os
import socket
import struct
import subprocess
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

UDP_PORT = 9876
TCP_PORT = 9877
UDP_MAGIC = 0x59415348
AUTH_TOKEN = "yash-remote-2026"

user32 = ctypes.windll.user32

MOUSEEVENTF_MOVE = 0x0001
MOUSEEVENTF_LEFTDOWN = 0x0002
MOUSEEVENTF_LEFTUP = 0x0004
MOUSEEVENTF_RIGHTDOWN = 0x0008
MOUSEEVENTF_RIGHTUP = 0x0010
MOUSEEVENTF_WHEEL = 0x0800
MOUSEEVENTF_HWHEEL = 0x01000

KEYEVENTF_KEYUP = 0x0002

VK_MAP = {
    "ESC": 0x1B, "ESCAPE": 0x1B, "TAB": 0x09, "ENTER": 0x0D, "RETURN": 0x0D,
    "BACKSPACE": 0x08, "SPACE": 0x20,
    "UP": 0x26, "DOWN": 0x28, "LEFT": 0x25, "RIGHT": 0x27,
    "CTRL": 0x11, "LCTRL": 0x11, "ALT": 0x12, "LALT": 0x12,
    "SHIFT": 0x10, "LSHIFT": 0x10, "SUPER": 0x5B, "WIN": 0x5B, "META": 0x5B,
    "VOL_UP": 0xAF, "VOLUMEUP": 0xAF, "VOLUP": 0xAF,
    "VOL_DOWN": 0xAE, "VOLUMEDOWN": 0xAE, "VOLDOWN": 0xAE,
    "MUTE": 0xAD,
    "PLAY_PAUSE": 0xB3, "PLAYPAUSE": 0xB3, "PLAY": 0xB3, "PAUSE": 0xB3,
    "NEXT": 0xB0, "NEXTSONG": 0xB0,
    "PREV": 0xB1, "PREVIOUS": 0xB1, "PREVSONG": 0xB1,
    "STOP": 0xB2,
    "HOME": 0x24, "END": 0x23,
    "PGUP": 0x21, "PAGEUP": 0x21, "PGDN": 0x22, "PAGEDOWN": 0x22,
    "DEL": 0x2E, "DELETE": 0x2E, "INSERT": 0x2D, "INS": 0x2D,
    "PRTSC": 0x2C, "PRINT": 0x2C,
    "CAPSLOCK": 0x14, "NUMLOCK": 0x90,
    **{f"F{i}": 0x6F + i for i in range(1, 13)},
}


def send_key_combo(combo: str):
    parts = [p.strip().upper() for p in combo.split("+") if p.strip()]
    vks = []
    for p in parts:
        if p in VK_MAP:
            vks.append(VK_MAP[p])
        elif len(p) == 1:
            vks.append(ord(p))
    for vk in vks:
        user32.keybd_event(vk, 0, 0, 0)
    for vk in reversed(vks):
        user32.keybd_event(vk, 0, KEYEVENTF_KEYUP, 0)


def type_text(text: str):
    for ch in text:
        vk_scan = user32.VkKeyScanW(ord(ch))
        vk = vk_scan & 0xFF
        shift = (vk_scan >> 8) & 1
        if shift:
            user32.keybd_event(0x10, 0, 0, 0)
        user32.keybd_event(vk, 0, 0, 0)
        user32.keybd_event(vk, 0, KEYEVENTF_KEYUP, 0)
        if shift:
            user32.keybd_event(0x10, 0, KEYEVENTF_KEYUP, 0)


def udp_listener():
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.bind(("0.0.0.0", UDP_PORT))
    print(f"[WayTouch] UDP trackpad listening on :{UDP_PORT}")
    while True:
        data, _ = sock.recvfrom(1024)
        if len(data) >= 10:
            magic, kind, dx, dy, state = struct.unpack("!IBhhB", data[:10])
            if magic != UDP_MAGIC:
                continue
            if kind == 1:  # move
                user32.mouse_event(MOUSEEVENTF_MOVE, dx, dy, 0, 0)
            elif kind == 2:  # left click
                if state == 1:
                    user32.mouse_event(MOUSEEVENTF_LEFTDOWN, 0, 0, 0, 0)
                elif state == 0:
                    user32.mouse_event(MOUSEEVENTF_LEFTUP, 0, 0, 0, 0)
                else:
                    user32.mouse_event(MOUSEEVENTF_LEFTDOWN | MOUSEEVENTF_LEFTUP, 0, 0, 0, 0)
            elif kind == 3:  # right click
                if state == 1:
                    user32.mouse_event(MOUSEEVENTF_RIGHTDOWN, 0, 0, 0, 0)
                elif state == 0:
                    user32.mouse_event(MOUSEEVENTF_RIGHTUP, 0, 0, 0, 0)
                else:
                    user32.mouse_event(MOUSEEVENTF_RIGHTDOWN | MOUSEEVENTF_RIGHTUP, 0, 0, 0, 0)
            elif kind == 4:  # scroll
                if dx != 0:
                    user32.mouse_event(MOUSEEVENTF_WHEEL, 0, 0, dx * 120, 0)
                if dy != 0:
                    user32.mouse_event(MOUSEEVENTF_HWHEEL, 0, 0, dy * 120, 0)


SKIP_KEYWORDS = ("uninstall", "readme", "help", "documentation", "license", "release notes", "website", "changelog")
USAGE_FILE = os.path.join(os.path.expanduser("~"), ".waytouch_usage.json")
MAX_APPS = 15


def _load_usage():
    try:
        with open(USAGE_FILE, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {}


def _record_usage(cmd: str):
    usage = _load_usage()
    key = cmd.strip().lower()
    usage[key] = usage.get(key, 0) + 1
    try:
        with open(USAGE_FILE, "w", encoding="utf-8") as f:
            json.dump(usage, f)
    except Exception:
        pass


def discover_apps():
    return [
        {"name": "Task Manager", "cmd": "taskmgr.exe", "icon": ""},
        {"name": "File Explorer", "cmd": "explorer.exe", "icon": ""},
        {"name": "Chrome (Person 1)", "cmd": r'"C:\Program Files\Google\Chrome\Application\chrome.exe" --profile-directory="Default"', "icon": ""},
        {"name": "Settings", "cmd": "ms-settings:", "icon": ""},
        {"name": "Termius", "cmd": r"C:\Users\Admin\AppData\Roaming\Microsoft\Windows\Start Menu\Programs\Termius.lnk", "icon": ""},
        {"name": "Another", "cmd": r"C:\Users\Admin\AppData\Roaming\Microsoft\Windows\Start Menu\Programs\Another.lnk", "icon": ""},
        {"name": "OBS Studio", "cmd": r"C:\ProgramData\Microsoft\Windows\Start Menu\Programs\OBS Studio.lnk", "icon": ""},
    ]


def launch_app(cmd: str):
    target = cmd.strip()
    if target.lower().startswith("start "):
        target = target[6:].strip()
    print(f"[WayTouch] Launching: {target}")
    try:
        if target.lower() in ("cmd", "cmd.exe", "powershell", "powershell.exe"):
            subprocess.Popen([target], creationflags=subprocess.CREATE_NEW_CONSOLE)
        elif target.lower().startswith(("http://", "https://")):
            os.startfile(target)
        else:
            try:
                os.startfile(target)
            except OSError:
                subprocess.Popen(cmd, shell=True)
        return True, None
    except Exception as e:
        print(f"[WayTouch] Launch failed for '{cmd}': {e}")
        return False, str(e)


class Handler(BaseHTTPRequestHandler):
    def _send_json(self, code, obj):
        body = json.dumps(obj).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.headers.get("X-Auth-Token") != AUTH_TOKEN:
            return self._send_json(401, {"error": "unauthorized"})
        if self.path == "/ping":
            return self._send_json(200, {"status": "ok"})
        if self.path == "/apps":
            return self._send_json(200, discover_apps())
        if self.path == "/services":
            services = [
                {"name": "Spooler", "unit": "Spooler", "running": True},
                {"name": "W32Time", "unit": "W32Time", "running": True},
                {"name": "WinRM", "unit": "WinRM", "running": False},
            ]
            return self._send_json(200, services)
        self._send_json(404, {"error": "not found"})

    def do_POST(self):
        if self.headers.get("X-Auth-Token") != AUTH_TOKEN:
            return self._send_json(401, {"error": "unauthorized"})
        length = int(self.headers.get("Content-Length", 0))
        payload = json.loads(self.rfile.read(length) or b"{}")

        if self.path == "/key":
            send_key_combo(payload.get("key", ""))
            return self._send_json(200, {"ok": True})
        if self.path == "/type":
            type_text(payload.get("text", ""))
            return self._send_json(200, {"ok": True})
        if self.path == "/launch":
            cmd = payload.get("cmd", "")
            if not cmd:
                return self._send_json(400, {"ok": False, "error": "missing cmd"})
            ok, err = launch_app(cmd)
            if ok:
                _record_usage(cmd)
                return self._send_json(200, {"ok": True})
            return self._send_json(500, {"ok": False, "error": err})
        if self.path == "/service":
            name = payload.get("unit") or payload.get("name", "")
            action = payload.get("action", "restart")
            if name and action in ("start", "stop"):
                subprocess.Popen(["net", action, name], shell=True)
            elif name and action == "restart":
                subprocess.Popen(f'net stop "{name}" && net start "{name}"', shell=True)
            return self._send_json(200, {"ok": True})
        if self.path == "/unlock":
            password = payload.get("password", "")
            if not password:
                return self._send_json(400, {"error": "missing password"})
            # Wake screen / dismiss lock screen overlay with Shift, wait, type password, press Enter
            import time
            send_key_combo("SHIFT")
            time.sleep(0.3)
            type_text(password)
            send_key_combo("ENTER")
            return self._send_json(200, {"unlocked": True})
        self._send_json(404, {"error": "not found"})

    def log_message(self, format, *args):
        pass


def setup_windows():
    """Configure Windows Firewall (UDP 9876, TCP 9877) and print local IP."""
    for proto, port in [("UDP", UDP_PORT), ("TCP", TCP_PORT)]:
        rule = f"WayTouch-{proto}-{port}"
        subprocess.run(
            ["netsh", "advfirewall", "firewall", "add", "rule",
             f"name={rule}", "dir=in", "action=allow", f"protocol={proto}", f"localport={port}"],
            capture_output=True
        )
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
    except Exception:
        ip = "127.0.0.1"
    print(f"[WayTouch] Firewall configured for UDP:{UDP_PORT} & TCP:{TCP_PORT}")
    print(f"[WayTouch] Enter this PC IP in the Android app: {ip}")


if __name__ == "__main__":
    setup_windows()
    threading.Thread(target=udp_listener, daemon=True).start()
    print(f"[WayTouch] HTTP API listening on :{TCP_PORT}")
    ThreadingHTTPServer(("0.0.0.0", TCP_PORT), Handler).serve_forever()
