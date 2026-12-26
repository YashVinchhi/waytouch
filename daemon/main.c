#define _GNU_SOURCE
#include <arpa/inet.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/uinput.h>
#include <netinet/in.h>
#include <pthread.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/statvfs.h>
#include <sys/types.h>
#include <unistd.h>

#define UDP_PORT 9876
#define TCP_PORT 9877
#define STATS_PORT 45931
#define AUTH_TOKEN "yash-remote-2026"
#define UDP_MAGIC 0x59415348 /* "YASH" */

static int uinput_fd = -1;
static pthread_mutex_t uinput_lock = PTHREAD_MUTEX_INITIALIZER;

typedef struct __attribute__((packed)) {
    uint32_t magic;
    uint8_t type;   /* 1=move, 2=left, 3=right, 4=scroll */
    int16_t x;      /* dx or wheel */
    int16_t y;      /* dy */
    uint8_t state;  /* 0=up, 1=down, 2=tap */
} udp_packet_t;

static void emit(int type, int code, int val) {
    struct input_event ie;
    memset(&ie, 0, sizeof(ie));
    ie.type = type;
    ie.code = code;
    ie.value = val;
    write(uinput_fd, &ie, sizeof(ie));
}

static void syn(void) {
    emit(EV_SYN, SYN_REPORT, 0);
}

static int init_uinput(void) {
    uinput_fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (uinput_fd < 0) {
        perror("open /dev/uinput");
        return -1;
    }

    ioctl(uinput_fd, UI_SET_EVBIT, EV_KEY);
    ioctl(uinput_fd, UI_SET_EVBIT, EV_REL);

    ioctl(uinput_fd, UI_SET_KEYBIT, BTN_LEFT);
    ioctl(uinput_fd, UI_SET_KEYBIT, BTN_RIGHT);
    ioctl(uinput_fd, UI_SET_RELBIT, REL_X);
    ioctl(uinput_fd, UI_SET_RELBIT, REL_Y);
    ioctl(uinput_fd, UI_SET_RELBIT, REL_WHEEL);
    ioctl(uinput_fd, UI_SET_RELBIT, REL_HWHEEL);

    for (int k = 1; k < 256; k++) {
        ioctl(uinput_fd, UI_SET_KEYBIT, k);
    }

    struct uinput_setup usetup;
    memset(&usetup, 0, sizeof(usetup));
    usetup.id.bustype = BUS_USB;
    usetup.id.vendor = 0x1234;
    usetup.id.product = 0x5678;
    strcpy(usetup.name, "RemoteControl Virtual Input");

    if (ioctl(uinput_fd, UI_DEV_SETUP, &usetup) < 0) {
        perror("UI_DEV_SETUP");
        close(uinput_fd);
        return -1;
    }
    if (ioctl(uinput_fd, UI_DEV_CREATE) < 0) {
        perror("UI_DEV_CREATE");
        close(uinput_fd);
        return -1;
    }
    return 0;
}

static void send_key(int code, int shift) {
    if (shift) {
        emit(EV_KEY, KEY_LEFTSHIFT, 1);
        syn();
    }
    emit(EV_KEY, code, 1);
    syn();
    usleep(8000);
    emit(EV_KEY, code, 0);
    syn();
    if (shift) {
        emit(EV_KEY, KEY_LEFTSHIFT, 0);
        syn();
    }
    usleep(8000);
}

static void type_char(char c) {
    if (c >= 'a' && c <= 'z') {
        static const int map[26] = {
            KEY_A, KEY_B, KEY_C, KEY_D, KEY_E, KEY_F, KEY_G, KEY_H, KEY_I,
            KEY_J, KEY_K, KEY_L, KEY_M, KEY_N, KEY_O, KEY_P, KEY_Q, KEY_R,
            KEY_S, KEY_T, KEY_U, KEY_V, KEY_W, KEY_X, KEY_Y, KEY_Z
        };
        send_key(map[c - 'a'], 0);
    } else if (c >= 'A' && c <= 'Z') {
        static const int map[26] = {
            KEY_A, KEY_B, KEY_C, KEY_D, KEY_E, KEY_F, KEY_G, KEY_H, KEY_I,
            KEY_J, KEY_K, KEY_L, KEY_M, KEY_N, KEY_O, KEY_P, KEY_Q, KEY_R,
            KEY_S, KEY_T, KEY_U, KEY_V, KEY_W, KEY_X, KEY_Y, KEY_Z
        };
        send_key(map[c - 'A'], 1);
    } else if (c >= '1' && c <= '9') {
        send_key(KEY_1 + (c - '1'), 0);
    } else if (c == '0') {
        send_key(KEY_0, 0);
    } else {
        switch (c) {
            case ' ': send_key(KEY_SPACE, 0); break;
            case '\n': send_key(KEY_ENTER, 0); break;
            case '-': send_key(KEY_MINUS, 0); break;
            case '_': send_key(KEY_MINUS, 1); break;
            case '=': send_key(KEY_EQUAL, 0); break;
            case '+': send_key(KEY_EQUAL, 1); break;
            case '.': send_key(KEY_DOT, 0); break;
            case ',': send_key(KEY_COMMA, 0); break;
            case '/': send_key(KEY_SLASH, 0); break;
            case '@': send_key(KEY_2, 1); break;
            case '!': send_key(KEY_1, 1); break;
            case '#': send_key(KEY_3, 1); break;
            case '$': send_key(KEY_4, 1); break;
            case '%': send_key(KEY_5, 1); break;
            case '^': send_key(KEY_6, 1); break;
            case '&': send_key(KEY_7, 1); break;
            case '*': send_key(KEY_8, 1); break;
            case '(': send_key(KEY_9, 1); break;
            case ')': send_key(KEY_0, 1); break;
            default: break;
        }
    }
}

static void type_string(const char *s, int press_enter) {
    pthread_mutex_lock(&uinput_lock);
    /* Wake screen with a harmless Left Shift tap */
    send_key(KEY_LEFTSHIFT, 0);
    usleep(150000);
    for (size_t i = 0; s[i] != '\0'; i++) {
        type_char(s[i]);
    }
    if (press_enter) {
        send_key(KEY_ENTER, 0);
    }
    pthread_mutex_unlock(&uinput_lock);
}

static void *udp_thread(void *arg) {
    (void)arg;
    int sock = socket(AF_INET, SOCK_DGRAM, 0);
    if (sock < 0) {
        perror("udp socket");
        return NULL;
    }

    struct sockaddr_in addr;
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons(UDP_PORT);
    addr.sin_addr.s_addr = INADDR_ANY;

    if (bind(sock, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        perror("udp bind");
        close(sock);
        return NULL;
    }

    udp_packet_t pkt;
    while (1) {
        ssize_t n = recvfrom(sock, &pkt, sizeof(pkt), 0, NULL, NULL);
        if (n == sizeof(pkt) && ntohl(pkt.magic) == UDP_MAGIC) {
            int16_t x = (int16_t)ntohs((uint16_t)pkt.x);
            int16_t y = (int16_t)ntohs((uint16_t)pkt.y);

            pthread_mutex_lock(&uinput_lock);
            if (pkt.type == 1) {
                if (x != 0) emit(EV_REL, REL_X, x);
                if (y != 0) emit(EV_REL, REL_Y, y);
                syn();
            } else if (pkt.type == 2 || pkt.type == 3) {
                int btn = (pkt.type == 2) ? BTN_LEFT : BTN_RIGHT;
                if (pkt.state == 2) {
                    emit(EV_KEY, btn, 1); syn();
                    usleep(10000);
                    emit(EV_KEY, btn, 0); syn();
                } else {
                    emit(EV_KEY, btn, pkt.state ? 1 : 0); syn();
                }
            } else if (pkt.type == 4) {
                if (x != 0) emit(EV_REL, REL_WHEEL, x);
                if (y != 0) emit(EV_REL, REL_HWHEEL, y);
                syn();
            }
            pthread_mutex_unlock(&uinput_lock);
        }
    }
    return NULL;
}

static int is_service_active(const char *unit) {
    char cmd[256];
    if (strncmp(unit, "docker:", 7) == 0) {
        snprintf(cmd, sizeof(cmd),
            "docker inspect -f '{{.State.Running}}' %s 2>/dev/null | grep -q true",
            unit + 7);
    } else if (strncmp(unit, "proc:", 5) == 0) {
        snprintf(cmd, sizeof(cmd), "pgrep -f '%s' >/dev/null 2>&1", unit + 5);
    } else {
        snprintf(cmd, sizeof(cmd), "systemctl is-active --quiet %s 2>/dev/null", unit);
    }
    int rc = system(cmd);
    return (rc == 0) ? 1 : 0;
}

static void get_service_since(const char *unit, char *out, size_t max_len) {
    out[0] = '\0';
    char cmd[256];
    if (strncmp(unit, "docker:", 7) == 0) {
        snprintf(cmd, sizeof(cmd),
            "docker inspect -f '{{.State.StartedAt}}' %s 2>/dev/null | cut -c1-16 | tr 'T' ' '",
            unit + 7);
    } else if (strncmp(unit, "proc:", 5) == 0) {
        snprintf(cmd, sizeof(cmd),
            "pid=$(pgrep -f '%s' | head -n1); [ -n \"$pid\" ] && ps -p \"$pid\" -o lstart= 2>/dev/null",
            unit + 5);
    } else {
        snprintf(cmd, sizeof(cmd),
            "systemctl show -p ActiveEnterTimestamp --value %s 2>/dev/null",
            unit);
    }
    FILE *fp = popen(cmd, "r");
    if (fp) {
        if (fgets(out, (int)max_len, fp)) {
            size_t len = strlen(out);
            while (len > 0 && (out[len - 1] == '\n' || out[len - 1] == '\r' || out[len - 1] == ' ')) {
                out[--len] = '\0';
            }
        }
        pclose(fp);
    }
}

static void send_http(int client, int status, const char *body) {
    char resp[16384];
    const char *st = (status == 200) ? "200 OK" :
                     (status == 401) ? "401 Unauthorized" : "400 Bad Request";
    int len = snprintf(resp, sizeof(resp),
        "HTTP/1.1 %s\r\n"
        "Content-Type: application/json\r\n"
        "Content-Length: %zu\r\n"
        "Connection: close\r\n\r\n%s",
        st, strlen(body), body);
    write(client, resp, len);
}

static void extract_json_str(const char *json, const char *key, char *out, size_t max_len) {
    char pat[64];
    snprintf(pat, sizeof(pat), "\"%s\":\"", key);
    const char *p = strstr(json, pat);
    if (!p) {
        out[0] = '\0';
        return;
    }
    p += strlen(pat);
    size_t i = 0;
    while (*p && *p != '"' && i + 1 < max_len) {
        out[i++] = *p++;
    }
    out[i] = '\0';
}

static int lookup_keycode(const char *name) {
    if (strcasecmp(name, "ctrl") == 0 || strcasecmp(name, "lctrl") == 0) return KEY_LEFTCTRL;
    if (strcasecmp(name, "shift") == 0 || strcasecmp(name, "lshift") == 0) return KEY_LEFTSHIFT;
    if (strcasecmp(name, "alt") == 0 || strcasecmp(name, "lalt") == 0) return KEY_LEFTALT;
    if (strcasecmp(name, "super") == 0 || strcasecmp(name, "win") == 0 || strcasecmp(name, "meta") == 0) return KEY_LEFTMETA;
    if (strcasecmp(name, "fn") == 0) return KEY_FN;
    if (strcasecmp(name, "esc") == 0 || strcasecmp(name, "escape") == 0) return KEY_ESC;
    if (strcasecmp(name, "tab") == 0) return KEY_TAB;
    if (strcasecmp(name, "enter") == 0 || strcasecmp(name, "return") == 0) return KEY_ENTER;
    if (strcasecmp(name, "space") == 0) return KEY_SPACE;
    if (strcasecmp(name, "backspace") == 0) return KEY_BACKSPACE;
    if (strcasecmp(name, "delete") == 0 || strcasecmp(name, "del") == 0) return KEY_DELETE;
    if (strcasecmp(name, "insert") == 0 || strcasecmp(name, "ins") == 0) return KEY_INSERT;
    if (strcasecmp(name, "home") == 0) return KEY_HOME;
    if (strcasecmp(name, "end") == 0) return KEY_END;
    if (strcasecmp(name, "pageup") == 0 || strcasecmp(name, "pgup") == 0) return KEY_PAGEUP;
    if (strcasecmp(name, "pagedown") == 0 || strcasecmp(name, "pgdn") == 0) return KEY_PAGEDOWN;
    if (strcasecmp(name, "up") == 0) return KEY_UP;
    if (strcasecmp(name, "down") == 0) return KEY_DOWN;
    if (strcasecmp(name, "left") == 0) return KEY_LEFT;
    if (strcasecmp(name, "right") == 0) return KEY_RIGHT;
    if (strcasecmp(name, "capslock") == 0) return KEY_CAPSLOCK;
    if (strcasecmp(name, "numlock") == 0) return KEY_NUMLOCK;
    if (strcasecmp(name, "prtsc") == 0 || strcasecmp(name, "print") == 0) return KEY_SYSRQ;
    if (strcasecmp(name, "f1") == 0) return KEY_F1;
    if (strcasecmp(name, "f2") == 0) return KEY_F2;
    if (strcasecmp(name, "f3") == 0) return KEY_F3;
    if (strcasecmp(name, "f4") == 0) return KEY_F4;
    if (strcasecmp(name, "f5") == 0) return KEY_F5;
    if (strcasecmp(name, "f6") == 0) return KEY_F6;
    if (strcasecmp(name, "f7") == 0) return KEY_F7;
    if (strcasecmp(name, "f8") == 0) return KEY_F8;
    if (strcasecmp(name, "f9") == 0) return KEY_F9;
    if (strcasecmp(name, "f10") == 0) return KEY_F10;
    if (strcasecmp(name, "f11") == 0) return KEY_F11;
    if (strcasecmp(name, "f12") == 0) return KEY_F12;
    if (strcasecmp(name, "volumeup") == 0 || strcasecmp(name, "volup") == 0) return KEY_VOLUMEUP;
    if (strcasecmp(name, "volumedown") == 0 || strcasecmp(name, "voldown") == 0) return KEY_VOLUMEDOWN;
    if (strcasecmp(name, "mute") == 0) return KEY_MUTE;
    if (strcasecmp(name, "playpause") == 0 || strcasecmp(name, "play") == 0 || strcasecmp(name, "pause") == 0) return KEY_PLAYPAUSE;
    if (strcasecmp(name, "next") == 0 || strcasecmp(name, "nextsong") == 0) return KEY_NEXTSONG;
    if (strcasecmp(name, "prev") == 0 || strcasecmp(name, "previous") == 0 || strcasecmp(name, "prevsong") == 0) return KEY_PREVIOUSSONG;
    if (strcasecmp(name, "stop") == 0) return KEY_STOPCD;
    if (strlen(name) == 1) {
        static const int letter_keys[26] = {
            KEY_A, KEY_B, KEY_C, KEY_D, KEY_E, KEY_F, KEY_G, KEY_H, KEY_I,
            KEY_J, KEY_K, KEY_L, KEY_M, KEY_N, KEY_O, KEY_P, KEY_Q, KEY_R,
            KEY_S, KEY_T, KEY_U, KEY_V, KEY_W, KEY_X, KEY_Y, KEY_Z
        };
        char c = name[0];
        if (c >= 'a' && c <= 'z') return letter_keys[c - 'a'];
        if (c >= 'A' && c <= 'Z') return letter_keys[c - 'A'];
        if (c >= '1' && c <= '9') return KEY_1 + (c - '1');
        if (c == '0') return KEY_0;
    }
    return -1;
}

static void press_combo(const char *combo) {
    char copy[128];
    strncpy(copy, combo, sizeof(copy) - 1);
    copy[sizeof(copy) - 1] = '\0';

    int codes[8];
    int count = 0;
    char *tok = strtok(copy, "+");
    while (tok && count < 8) {
        int kc = lookup_keycode(tok);
        if (kc >= 0) codes[count++] = kc;
        tok = strtok(NULL, "+");
    }
    if (count == 0) return;

    pthread_mutex_lock(&uinput_lock);
    for (int i = 0; i < count; i++) {
        emit(EV_KEY, codes[i], 1);
        emit(EV_SYN, SYN_REPORT, 0);
        usleep(10000);
    }
    usleep(35000);
    for (int i = count - 1; i >= 0; i--) {
        emit(EV_KEY, codes[i], 0);
        emit(EV_SYN, SYN_REPORT, 0);
        usleep(10000);
    }
    pthread_mutex_unlock(&uinput_lock);
}

static void *handle_client(void *arg) {
    int client = *(int *)arg;
    free(arg);

    char buf[4096];
    ssize_t n = read(client, buf, sizeof(buf) - 1);
    if (n <= 0) {
        close(client);
        return NULL;
    }
    buf[n] = '\0';

    if (!strstr(buf, AUTH_TOKEN)) {
        send_http(client, 401, "{\"error\":\"unauthorized\"}");
        close(client);
        return NULL;
    }

    char *body = strstr(buf, "\r\n\r\n");
    body = body ? body + 4 : "";

    if (strncmp(buf, "GET /ping", 9) == 0) {
        send_http(client, 200, "{\"status\":\"ok\"}");
    } else if (strncmp(buf, "GET /apps", 9) == 0) {
        char out[16384] = "[";
        int count = 0;
        const char *dirs[] = {"/usr/share/applications", "/home/yash-vinchhi/.local/share/applications"};
        for (int d = 0; d < 2 && count < 40; d++) {
            DIR *dir = opendir(dirs[d]);
            if (!dir) continue;
            struct dirent *ent;
            while ((ent = readdir(dir)) != NULL && count < 40) {
                size_t len = strlen(ent->d_name);
                if (len < 9 || strcmp(ent->d_name + len - 8, ".desktop") != 0) continue;
                char path[512];
                snprintf(path, sizeof(path), "%s/%s", dirs[d], ent->d_name);
                FILE *f = fopen(path, "r");
                if (!f) continue;
                char line[512], name[128] = "", exec_cmd[256] = "", icon[128] = "";
                int no_display = 0, in_entry = 0;
                while (fgets(line, sizeof(line), f)) {
                    line[strcspn(line, "\r\n")] = 0;
                    if (line[0] == '[') {
                        in_entry = (strcmp(line, "[Desktop Entry]") == 0);
                        continue;
                    }
                    if (!in_entry) continue;
                    if (strncmp(line, "NoDisplay=true", 14) == 0) { no_display = 1; break; }
                    if (strncmp(line, "Name=", 5) == 0 && name[0] == 0) snprintf(name, sizeof(name), "%s", line + 5);
                    else if (strncmp(line, "Exec=", 5) == 0 && exec_cmd[0] == 0) snprintf(exec_cmd, sizeof(exec_cmd), "%s", line + 5);
                    else if (strncmp(line, "Icon=", 5) == 0 && icon[0] == 0) snprintf(icon, sizeof(icon), "%s", line + 5);
                }
                fclose(f);
                if (no_display || name[0] == 0 || exec_cmd[0] == 0) continue;
                char *pct = strstr(exec_cmd, " %");
                if (pct) *pct = 0;
                for (char *p = name; *p; p++) if (*p == '"') *p = '\'';
                for (char *p = exec_cmd; *p; p++) if (*p == '"') *p = '\'';
                for (char *p = icon; *p; p++) if (*p == '"') *p = '\'';
                char item[600];
                snprintf(item, sizeof(item), "%s{\"name\":\"%s\",\"cmd\":\"%s\",\"icon\":\"%s\"}",
                    (count > 0 ? "," : ""), name, exec_cmd, icon);
                if (strlen(out) + strlen(item) + 2 < sizeof(out)) {
                    strcat(out, item);
                    count++;
                }
            }
            closedir(dir);
        }
        strcat(out, "]");
        send_http(client, 200, out);
    } else if (strncmp(buf, "GET /app-icon?name=", 19) == 0) {
        char icon_name[128] = "";
        const char *q = buf + 19;
        size_t i = 0;
        while (q[i] && q[i] != ' ' && q[i] != '&' && i < sizeof(icon_name) - 1) {
            icon_name[i] = q[i];
            i++;
        }
        icon_name[i] = 0;
        char found_path[512] = "";
        if (icon_name[0] == '/' && access(icon_name, R_OK) == 0) {
            snprintf(found_path, sizeof(found_path), "%s", icon_name);
        } else if (icon_name[0] != 0) {
            const char *icon_dirs[] = {
                "/usr/share/icons/hicolor/64x64/apps",
                "/usr/share/icons/hicolor/48x48/apps",
                "/usr/share/icons/hicolor/128x128/apps",
                "/usr/share/icons/hicolor/256x256/apps",
                "/usr/share/pixmaps"
            };
            for (int d = 0; d < 5; d++) {
                snprintf(found_path, sizeof(found_path), "%s/%s.png", icon_dirs[d], icon_name);
                if (access(found_path, R_OK) == 0) break;
                found_path[0] = 0;
            }
        }
        FILE *f = found_path[0] ? fopen(found_path, "rb") : NULL;
        if (!f) {
            send_http(client, 404, "{\"error\":\"icon not found\"}");
        } else {
            fseek(f, 0, SEEK_END);
            long sz = ftell(f);
            fseek(f, 0, SEEK_SET);
            if (sz > 0 && sz < 512000) {
                char *data = malloc(sz);
                if (data && fread(data, 1, sz, f) == (size_t)sz) {
                    char hdr[256];
                    snprintf(hdr, sizeof(hdr), "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: %ld\r\nConnection: close\r\n\r\n", sz);
                    send(client, hdr, strlen(hdr), 0);
                    send(client, data, sz, 0);
                }
                free(data);
            } else {
                send_http(client, 404, "{\"error\":\"icon too large\"}");
            }
            fclose(f);
        }
    } else if (strncmp(buf, "GET /services", 13) == 0) {
        const char *names[]  = {"Gitea", "Immich", "Iveraxis", "SLMS", "1Panel", "Ollama", "Infra Wiki", "AttendX", "MySQL", "Nginx"};
        const char *units[]  = {"docker:gitea", "docker:immich_server", "docker:iveraxis-backend-1", "nginx.service", "docker:1panel", "ollama.service", "docker:infra-wiki", "proc:AttendX/server/server.js", "mysql.service", "nginx.service"};
        const char *ports[]  = {"8087", "2283", "3001", "6969", "8099", "11434", "8092", "8098", "3306", "80"};
        const char *urls[]   = {"http://{host}:8087", "http://{host}:2283", "http://{host}:3001", "http://slms.ripaldesign.studio", "http://{host}:8099", "http://{host}:11434", "http://{host}:8092", "http://{host}:8098", "", "http://{host}:80"};
        char out[8192] = "[";
        for (int i = 0; i < 10; i++) {
            int active = is_service_active(units[i]);
            char since[128] = "";
            if (active) get_service_since(units[i], since, sizeof(since));
            char item[512];
            snprintf(item, sizeof(item),
                "%s{\"name\":\"%s\",\"unit\":\"%s\",\"running\":%s,\"port\":\"%s\",\"since\":\"%s\",\"url\":\"%s\"}",
                (i > 0 ? "," : ""), names[i], units[i], active ? "true" : "false", ports[i], since, urls[i]);
            strcat(out, item);
        }
        strcat(out, "]");
        send_http(client, 200, out);
    } else if (strncmp(buf, "POST /unlock", 12) == 0) {
        char pass[256];
        extract_json_str(body, "password", pass, sizeof(pass));
        if (strlen(pass) > 0) {
            type_string(pass, 1);
            send_http(client, 200, "{\"unlocked\":true}");
        } else {
            send_http(client, 400, "{\"error\":\"missing password\"}");
        }
    } else if (strncmp(buf, "POST /type", 10) == 0) {
        char text[512];
        extract_json_str(body, "text", text, sizeof(text));
        type_string(text, 0);
        send_http(client, 200, "{\"typed\":true}");
    } else if (strncmp(buf, "POST /key", 9) == 0) {
        char key[128];
        extract_json_str(body, "key", key, sizeof(key));
        if (strlen(key) > 0) {
            press_combo(key);
            send_http(client, 200, "{\"ok\":true}");
        } else {
            send_http(client, 400, "{\"error\":\"missing key\"}");
        }
    } else if (strncmp(buf, "POST /service", 13) == 0) {
        char unit[128], action[32];
        extract_json_str(body, "unit", unit, sizeof(unit));
        extract_json_str(body, "action", action, sizeof(action));
        if (strlen(unit) > 0 && (strcmp(action, "start") == 0 || strcmp(action, "stop") == 0 || strcmp(action, "restart") == 0)) {
            char cmd[256];
            if (strncmp(unit, "docker:", 7) == 0) {
                snprintf(cmd, sizeof(cmd), "docker %s %s >/dev/null 2>&1 &", action, unit + 7);
            } else {
                snprintf(cmd, sizeof(cmd), "systemctl %s %s >/dev/null 2>&1 &", action, unit);
            }
            system(cmd);
            send_http(client, 200, "{\"ok\":true}");
        } else {
            send_http(client, 400, "{\"error\":\"invalid unit or action\"}");
        }
    } else if (strncmp(buf, "POST /launch", 12) == 0) {
        char app[256];
        extract_json_str(body, "cmd", app, sizeof(app));
        if (strlen(app) > 0) {
            char cmd[512];
            if (strcmp(app, "htop") == 0 || strncmp(app, "htop ", 5) == 0) {
                snprintf(cmd, sizeof(cmd),
                    "systemd-run --uid=1000 --gid=1000 --setenv=DISPLAY=:0 --setenv=WAYLAND_DISPLAY=wayland-0 --setenv=XDG_RUNTIME_DIR=/run/user/1000 --setenv=DBUS_SESSION_BUS_ADDRESS=unix:path=/run/user/1000/bus /bin/sh -c 'ptyxis -- %s' >/dev/null 2>&1 &",
                    app);
            } else {
                snprintf(cmd, sizeof(cmd),
                    "systemd-run --uid=1000 --gid=1000 --setenv=DISPLAY=:0 --setenv=WAYLAND_DISPLAY=wayland-0 --setenv=XDG_RUNTIME_DIR=/run/user/1000 --setenv=DBUS_SESSION_BUS_ADDRESS=unix:path=/run/user/1000/bus /bin/sh -c '%s' >/dev/null 2>&1 &",
                    app);
            }
            system(cmd);
            send_http(client, 200, "{\"launched\":true}");
        } else {
            send_http(client, 400, "{\"error\":\"missing cmd\"}");
        }
    } else {
        send_http(client, 400, "{\"error\":\"unknown endpoint\"}");
    }

    close(client);
    return NULL;
}

static void read_cpu_times(unsigned long long *total, unsigned long long *idle) {
    FILE *f = fopen("/proc/stat", "r");
    if (!f) { *total = 0; *idle = 0; return; }
    unsigned long long user=0, nice=0, sys=0, id=0, iow=0, irq=0, sirq=0, steal=0;
    if (fscanf(f, "cpu %llu %llu %llu %llu %llu %llu %llu %llu",
               &user, &nice, &sys, &id, &iow, &irq, &sirq, &steal) >= 4) {
        *idle = id + iow;
        *total = user + nice + sys + id + iow + irq + sirq + steal;
    }
    fclose(f);
}

static void read_net_bytes(unsigned long long *rx_bytes, unsigned long long *tx_bytes) {
    FILE *f = fopen("/proc/net/dev", "r");
    *rx_bytes = 0; *tx_bytes = 0;
    if (!f) return;
    char line[512];
    while (fgets(line, sizeof(line), f)) {
        char *colon = strchr(line, ':');
        if (!colon) continue;
        *colon = '\0';
        char *iface = line;
        while (*iface == ' ') iface++;
        if (strcmp(iface, "lo") == 0) continue;
        unsigned long long rx = 0, tx = 0, dummy;
        if (sscanf(colon + 1, "%llu %llu %llu %llu %llu %llu %llu %llu %llu",
                   &rx, &dummy, &dummy, &dummy, &dummy, &dummy, &dummy, &dummy, &tx) == 9) {
            *rx_bytes += rx;
            *tx_bytes += tx;
        }
    }
    fclose(f);
}

static unsigned long long read_disk_io_ms(const char *dev_path) {
    const char *base = strrchr(dev_path, '/');
    base = base ? base + 1 : dev_path;
    FILE *f = fopen("/proc/diskstats", "r");
    if (!f) return 0;
    char line[512];
    unsigned long long io_ms = 0;
    while (fgets(line, sizeof(line), f)) {
        int maj, min; char name[64];
        unsigned long long d1, d2, d3, d4, d5, d6, d7, d8, d9, ticks;
        if (sscanf(line, "%d %d %63s %llu %llu %llu %llu %llu %llu %llu %llu %llu %llu",
                   &maj, &min, name, &d1, &d2, &d3, &d4, &d5, &d6, &d7, &d8, &d9, &ticks) == 13) {
            if (strcmp(name, base) == 0) {
                io_ms = ticks;
                break;
            }
        }
    }
    fclose(f);
    return io_ms;
}

static void *stats_server_thread(void *arg) {
    (void)arg;
    int srv = socket(AF_INET, SOCK_STREAM, 0);
    int opt = 1;
    setsockopt(srv, SOL_SOCKET, SO_REUSEADDR, &opt, sizeof(opt));
    struct sockaddr_in addr;
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons(STATS_PORT);
    addr.sin_addr.s_addr = INADDR_ANY;
    if (bind(srv, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        perror("stats bind");
        return NULL;
    }
    listen(srv, 8);
    printf("remote-daemon stats listening on TCP:%d\n", STATS_PORT);

    unsigned long long prev_total = 0, prev_idle = 0;
    unsigned long long prev_rx = 0, prev_tx = 0;
    unsigned long long prev_disk_io[16] = {0};
    read_cpu_times(&prev_total, &prev_idle);
    read_net_bytes(&prev_rx, &prev_tx);

    while (1) {
        int c = accept(srv, NULL, NULL);
        if (c < 0) continue;

        char req[64] = {0};
        struct timeval tv = {0, 50000};
        setsockopt(c, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));
        ssize_t n = recv(c, req, sizeof(req) - 1, 0);
        if (n > 0 && strncmp(req, "KILL ", 5) == 0) {
            int kpid = atoi(req + 5);
            if (kpid > 1) kill(kpid, SIGTERM);
            const char *ok = "{\"ok\":true}\n";
            send(c, ok, strlen(ok), 0);
            close(c);
            continue;
        }

        unsigned long long cur_total = 0, cur_idle = 0;
        read_cpu_times(&cur_total, &cur_idle);
        double cpu_pct = 0.0;
        if (cur_total > prev_total) {
            unsigned long long dt = cur_total - prev_total;
            unsigned long long di = cur_idle - prev_idle;
            cpu_pct = 100.0 * (double)(dt - di) / (double)dt;
        }
        prev_total = cur_total;
        prev_idle = cur_idle;

        unsigned long long cur_rx = 0, cur_tx = 0;
        read_net_bytes(&cur_rx, &cur_tx);
        double rx_kbps = (cur_rx >= prev_rx) ? (double)(cur_rx - prev_rx) / 1024.0 : 0.0;
        double tx_kbps = (cur_tx >= prev_tx) ? (double)(cur_tx - prev_tx) / 1024.0 : 0.0;
        prev_rx = cur_rx;
        prev_tx = cur_tx;

        long mem_total_kb = 0, mem_avail_kb = 0, mem_cached_kb = 0;
        FILE *mf = fopen("/proc/meminfo", "r");
        if (mf) {
            char k[64]; long v;
            while (fscanf(mf, "%63s %ld %*s", k, &v) == 2) {
                if (strcmp(k, "MemTotal:") == 0) mem_total_kb = v;
                else if (strcmp(k, "MemAvailable:") == 0) mem_avail_kb = v;
                else if (strcmp(k, "Cached:") == 0) mem_cached_kb = v;
            }
            fclose(mf);
        }
        long mem_used_mb = (mem_total_kb - mem_avail_kb) / 1024;
        long mem_total_mb = mem_total_kb / 1024;
        long mem_cached_mb = mem_cached_kb / 1024;
        double mem_pct = mem_total_kb > 0 ? 100.0 * (double)(mem_total_kb - mem_avail_kb) / (double)mem_total_kb : 0.0;

        char cpu_model[128] = "Linux CPU";
        double cpu_mhz = 0.0;
        FILE *cf = fopen("/proc/cpuinfo", "r");
        if (cf) {
            char line[256];
            while (fgets(line, sizeof(line), cf)) {
                if (strncmp(line, "model name", 10) == 0 && strcmp(cpu_model, "Linux CPU") == 0) {
                    char *c2 = strchr(line, ':');
                    if (c2) {
                        c2++; while (*c2 == ' ') c2++;
                        c2[strcspn(c2, "\r\n")] = 0;
                        snprintf(cpu_model, sizeof(cpu_model), "%s", c2);
                    }
                } else if (strncmp(line, "cpu MHz", 7) == 0 && cpu_mhz == 0.0) {
                    char *c2 = strchr(line, ':');
                    if (c2) cpu_mhz = atof(c2 + 1);
                }
            }
            fclose(cf);
        }

        double uptime_sec = 0;
        FILE *uf = fopen("/proc/uptime", "r");
        if (uf) { if (fscanf(uf, "%lf", &uptime_sec) != 1) uptime_sec = 0; fclose(uf); }
        int cores = (int)sysconf(_SC_NPROCESSORS_ONLN);

        char buf[16384];
        int pos = snprintf(buf, sizeof(buf),
            "{\"cpu\":%.1f,\"cpu_model\":\"%s\",\"cpu_ghz\":%.2f,\"cores\":%d,"
            "\"mem_used_mb\":%ld,\"mem_total_mb\":%ld,\"mem_cached_mb\":%ld,\"mem_pct\":%.1f,"
            "\"net_rx_kbps\":%.1f,\"net_tx_kbps\":%.1f,\"uptime_sec\":%.0f,\"disks\":[",
            cpu_pct, cpu_model, cpu_mhz / 1000.0, cores,
            mem_used_mb, mem_total_mb, mem_cached_mb, mem_pct,
            rx_kbps, tx_kbps, uptime_sec);

        // Scan /proc/mounts for real block devices (/dev/sd*, /dev/nvme*, /dev/mapper/*)
        FILE *mntf = fopen("/proc/mounts", "r");
        int dfirst = 1;
        if (mntf) {
            char dev[128], mnt[256], fstype[64];
            char seen_devs[16][128];
            int seen_cnt = 0;
            while (fscanf(mntf, "%127s %255s %63s %*s %*d %*d", dev, mnt, fstype) == 3) {
                if (strncmp(dev, "/dev/sd", 7) != 0 && strncmp(dev, "/dev/nvme", 9) != 0 && strncmp(dev, "/dev/mapper/", 12) != 0)
                    continue;
                int dup = 0;
                for (int i = 0; i < seen_cnt; i++) if (strcmp(seen_devs[i], dev) == 0) dup = 1;
                if (dup || seen_cnt >= 16) continue;
                snprintf(seen_devs[seen_cnt++], 128, "%s", dev);
                struct statvfs sv;
                if (statvfs(mnt, &sv) == 0 && sv.f_blocks > 0) {
                    unsigned long long tb = (unsigned long long)sv.f_blocks * sv.f_frsize;
                    unsigned long long ab = (unsigned long long)sv.f_bavail * sv.f_frsize;
                    double tg = (double)tb / (1024.0 * 1024.0 * 1024.0);
                    double ug = (double)(tb - ab) / (1024.0 * 1024.0 * 1024.0);
                    double dp = 100.0 * (double)(tb - ab) / (double)tb;
                    unsigned long long cur_io = read_disk_io_ms(dev);
                    int idx = seen_cnt - 1;
                    double io_pct = (prev_disk_io[idx] > 0 && cur_io >= prev_disk_io[idx])
                        ? (double)(cur_io - prev_disk_io[idx]) / 10.0 : 0.0;
                    if (io_pct > 100.0) io_pct = 100.0;
                    prev_disk_io[idx] = cur_io;
                    pos += snprintf(buf + pos, sizeof(buf) - pos,
                        "%s{\"mount\":\"%s\",\"dev\":\"%s\",\"used_gb\":%.1f,\"total_gb\":%.1f,\"pct\":%.1f,\"io_pct\":%.1f}",
                        dfirst ? "" : ",", mnt, dev, ug, tg, dp, io_pct);
                    dfirst = 0;
                }
            }
            fclose(mntf);
        }

        pos += snprintf(buf + pos, sizeof(buf) - pos, "],\"gpus\":[");
        // Try nvidia-smi first
        FILE *gf = popen("nvidia-smi --query-gpu=name,utilization.gpu,memory.used,memory.total,temperature.gpu --format=csv,noheader,nounits 2>/dev/null", "r");
        int gfirst = 1;
        if (gf) {
            char gname[128]; double gutil = 0, gmu = 0, gmt = 0, gtemp = 0;
            while (fscanf(gf, " %127[^,], %lf, %lf, %lf, %lf", gname, &gutil, &gmu, &gmt, &gtemp) == 5) {
                pos += snprintf(buf + pos, sizeof(buf) - pos,
                    "%s{\"name\":\"%s\",\"util\":%.1f,\"mem_used_mb\":%.0f,\"mem_total_mb\":%.0f,\"temp\":%.0f}",
                    gfirst ? "" : ",", gname, gutil, gmu, gmt, gtemp);
                gfirst = 0;
            }
            pclose(gf);
        }
        if (gfirst) {
            // Fallback: check /sys/class/drm/card*/device/gpu_busy_percent (AMD/Intel)
            for (int card = 0; card < 4; card++) {
                char pbuf[128];
                snprintf(pbuf, sizeof(pbuf), "/sys/class/drm/card%d/device/gpu_busy_percent", card);
                FILE *bf = fopen(pbuf, "r");
                if (bf) {
                    double util = 0;
                    if (fscanf(bf, "%lf", &util) == 1) {
                        pos += snprintf(buf + pos, sizeof(buf) - pos,
                            "%s{\"name\":\"GPU %d\",\"util\":%.1f,\"mem_used_mb\":0,\"mem_total_mb\":0,\"temp\":0}",
                            gfirst ? "" : ",", card, util);
                        gfirst = 0;
                    }
                    fclose(bf);
                }
            }
        }

        pos += snprintf(buf + pos, sizeof(buf) - pos, "],\"procs\":[");

        FILE *pf = popen("ps -eo pid,comm,%cpu,%mem --sort=-%cpu --no-headers | head -n 15", "r");
        if (pf) {
            int pid; char comm[128]; double pcpu, pmem; int first = 1;
            while (fscanf(pf, "%d %127s %lf %lf", &pid, comm, &pcpu, &pmem) == 4) {
                for (int i = 0; comm[i]; i++) if (comm[i] == '"' || comm[i] == '\\') comm[i] = '_';
                pos += snprintf(buf + pos, sizeof(buf) - pos,
                    "%s{\"pid\":%d,\"name\":\"%s\",\"cpu\":%.1f,\"mem\":%.1f}",
                    first ? "" : ",", pid, comm, pcpu, pmem);
                first = 0;
                if (pos >= (int)sizeof(buf) - 256) break;
            }
            pclose(pf);
        }
        pos += snprintf(buf + pos, sizeof(buf) - pos, "]}\n");
        send(c, buf, pos, 0);
        close(c);
    }
    return NULL;
}

int main(void) {
    if (init_uinput() < 0) {
        return 1;
    }

    pthread_t udp_tid;
    pthread_create(&udp_tid, NULL, udp_thread, NULL);
    pthread_detach(udp_tid);

    pthread_t stats_tid;
    pthread_create(&stats_tid, NULL, stats_server_thread, NULL);
    pthread_detach(stats_tid);

    int srv = socket(AF_INET, SOCK_STREAM, 0);
    int opt = 1;
    setsockopt(srv, SOL_SOCKET, SO_REUSEADDR, &opt, sizeof(opt));

    struct sockaddr_in addr;
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons(TCP_PORT);
    addr.sin_addr.s_addr = INADDR_ANY;

    if (bind(srv, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        perror("tcp bind");
        return 1;
    }
    listen(srv, 16);
    printf("remote-daemon listening on UDP:%d TCP:%d\n", UDP_PORT, TCP_PORT);

    while (1) {
        int *client = malloc(sizeof(int));
        *client = accept(srv, NULL, NULL);
        if (*client >= 0) {
            pthread_t t;
            pthread_create(&t, NULL, handle_client, client);
            pthread_detach(t);
        } else {
            free(client);
        }
    }
    return 0;
}
