import base64
import hashlib
import json
import os
import re
import socket
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
import tkinter as tk
from tkinter import ttk, messagebox, filedialog, simpledialog

# ---------------------------------------------------------------------------
# Config Yab - Windows Desktop Edition (Obsidian Cyber-Minimalism)
# Standalone pure-stdlib Python GUI (tkinter) - compiles cleanly to .exe via PyInstaller
# ---------------------------------------------------------------------------

SUBS_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "configyab_subs.json")

DEFAULT_FEEDS = [
    {
        "name": "Barry-Far Sub1 (Combined)",
        "url": "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Sub1.txt",
        "enabled": True,
        "last_status": "Never updated",
        "last_count": 0,
    },
    {
        "name": "MatinGhanbari VLESS (Filtered)",
        "url": "https://raw.githubusercontent.com/MatinGhanbari/v2ray-configs/main/subscriptions/filtered/subs/vless.txt",
        "enabled": True,
        "last_status": "Never updated",
        "last_count": 0,
    },
    {
        "name": "Barry-Far Trojan",
        "url": "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Splitted-By-Protocol/trojan.txt",
        "enabled": True,
        "last_status": "Never updated",
        "last_count": 0,
    },
    {
        "name": "Barry-Far VMess",
        "url": "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Splitted-By-Protocol/vmess.txt",
        "enabled": False,
        "last_status": "Never updated",
        "last_count": 0,
    },
    {
        "name": "Barry-Far Shadowsocks",
        "url": "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Splitted-By-Protocol/ss.txt",
        "enabled": False,
        "last_status": "Never updated",
        "last_count": 0,
    },
]

SCHEME_RE = re.compile(r"(vless|vmess|trojan|ss|hy2|hysteria2|tuic)://[^\s\"'<>]+", re.IGNORECASE)
COUNTRY_RULES = [
    (["germany", "frankfurt", "berlin", "de"], "DE"),
    (["netherlands", "holland", "amsterdam", "nl"], "NL"),
    (["united states", "usa", "america", "new york", "los angeles", "dallas", "us"], "US"),
    (["united kingdom", "britain", "london", "uk", "gb"], "GB"),
    (["france", "paris", "fr"], "FR"),
    (["finland", "helsinki", "fi"], "FI"),
    (["sweden", "stockholm", "se"], "SE"),
    (["switzerland", "zurich", "ch"], "CH"),
    (["turkey", "istanbul", "ankara", "tr"], "TR"),
    (["canada", "toronto", "montreal", "ca"], "CA"),
    (["singapore", "sg"], "SG"),
    (["japan", "tokyo", "osaka", "jp"], "JP"),
    (["korea", "seoul", "kr"], "KR"),
    (["hong kong", "hk"], "HK"),
    (["poland", "warsaw", "pl"], "PL"),
    (["italy", "milan", "rome", "it"], "IT"),
    (["austria", "vienna", "at"], "AT"),
    (["uae", "dubai", "ae"], "AE"),
    (["russia", "moscow", "ru"], "RU"),
    (["iran", "tehran", "ir"], "IR"),
]

BG_VOID = "#080C14"
BG_SURFACE = "#101724"
BG_ELEVATED = "#182338"
BORDER = "#26354F"
CYAN = "#22D3EE"
EMERALD = "#34D399"
AMBER = "#FBBF24"
ROSE = "#FB7185"
FG_PRIMARY = "#F1F5F9"
FG_MUTED = "#94A3B8"


def b64_decode_safe(data: str):
    clean = re.sub(r"\s+", "", data).replace("-", "+").replace("_", "/")
    pad = (-len(clean)) % 4
    clean += "=" * pad
    try:
        return base64.b64decode(clean).decode("utf-8", errors="replace")
    except Exception:
        return None


def detect_country(remark: str, host: str) -> str:
    hay = f"{remark.lower()} {host.lower()}"
    for keys, code in COUNTRY_RULES:
        if any(len(k) > 2 and k in hay for k in keys):
            return code
    tokens = {t for t in re.split(r"[^a-z]+", hay) if len(t) == 2}
    for keys, code in COUNTRY_RULES:
        if any(len(k) == 2 and k in tokens for k in keys):
            return code
    return "NET"


def parse_host_port(raw: str):
    raw = raw.strip().rstrip("/")
    if raw.startswith("["):
        end = raw.find("]")
        if end <= 1:
            return None
        host = raw[1:end]
        port_s = raw[end + 1 :].lstrip(":")
        return (host, int(port_s)) if port_s.isdigit() else None
    if ":" not in raw:
        return None
    host, port_s = raw.rsplit(":", 1)
    return (host.strip(), int(port_s)) if host.strip() and port_s.isdigit() else None


def make_fp(proto: str, host: str, port: int, cred: str, sec: str, net: str) -> str:
    seed = f"{proto}|{host.lower()}|{port}|{cred}|{sec.lower()}|{net.lower()}"
    return hashlib.sha256(seed.encode("utf-8")).hexdigest()[:24]


def parse_single_uri(raw_uri: str, source_name: str = ""):
    uri = raw_uri.strip()
    if "://" not in uri:
        return None
    scheme_raw, rest = uri.split("://", 1)
    scheme = scheme_raw.lower()
    if scheme in ("hy2", "hysteria2", "hysteria"):
        proto = "HY2"
    elif scheme in ("vless", "vmess", "trojan", "ss", "tuic"):
        proto = scheme.upper() if scheme != "vmess" else "VMESS"
    else:
        return None

    if proto == "VMESS":
        payload = rest.split("#", 1)[0]
        decoded = b64_decode_safe(payload)
        if not decoded:
            return None
        try:
            obj = json.loads(decoded)
        except Exception:
            return None
        host = str(obj.get("add", "")).strip()
        try:
            port = int(str(obj.get("port", "")).strip())
        except Exception:
            return None
        if not host or not (1 <= port <= 65535):
            return None
        name = str(obj.get("ps", "")).strip() or f"VMess {host}"
        sec = "TLS" if str(obj.get("tls", "")).lower() == "tls" else ""
        net = str(obj.get("net", "TCP")).upper() or "TCP"
        sni = str(obj.get("sni") or obj.get("host") or "")
        fp = make_fp(proto, host, port, str(obj.get("id", "")), sec, net)
        return {
            "raw": uri,
            "protocol": proto,
            "name": name[:70],
            "host": host,
            "port": port,
            "security": sec,
            "network": net,
            "sni": sni,
            "country": detect_country(name, host),
            "source": source_name,
            "ping": None,
            "fp": fp,
        }

    if proto == "SS":
        before_frag, _, frag = rest.partition("#")
        body = before_frag.split("?", 1)[0]
        if "@" in body:
            left, right = body.rsplit("@", 1)
            creds = b64_decode_safe(left) or left
        else:
            decoded = b64_decode_safe(body)
            if not decoded or "@" not in decoded:
                return None
            creds, right = decoded.rsplit("@", 1)
        hp = parse_host_port(right)
        if not hp:
            return None
        host, port = hp
        if not (1 <= port <= 65535):
            return None
        cipher = creds.split(":", 1)[0].upper()[:20] or "AEAD"
        name = urllib.parse.unquote(frag).strip() or f"SS {host}"
        fp = make_fp(proto, host, port, creds, cipher, "TCP")
        return {
            "raw": uri,
            "protocol": proto,
            "name": name[:70],
            "host": host,
            "port": port,
            "security": cipher,
            "network": "TCP",
            "sni": "",
            "country": detect_country(name, host),
            "source": source_name,
            "ping": None,
            "fp": fp,
        }

    before_frag, _, frag = rest.partition("#")
    before_q, _, query = before_frag.partition("?")
    authority = before_q.split("/", 1)[0]
    cred, _, hp_raw = authority.rpartition("@") if "@" in authority else ("", "", authority)
    hp = parse_host_port(hp_raw)
    if not hp:
        return None
    host, port = hp
    if not (1 <= port <= 65535):
        return None
    params = dict(urllib.parse.parse_qsl(query, keep_blank_values=False))
    name = urllib.parse.unquote(frag).strip() or f"{proto} {host}"
    sec = params.get("security", "").upper()
    if not sec and proto in ("TROJAN", "HY2", "TUIC"):
        sec = "TLS"
    net = (params.get("type") or params.get("net") or ("QUIC" if proto in ("HY2", "TUIC") else "TCP")).upper()
    sni = params.get("sni") or params.get("peer") or params.get("host") or ""
    fp = make_fp(proto, host, port, cred, sec, net)
    return {
        "raw": uri,
        "protocol": proto,
        "name": name[:70],
        "host": host,
        "port": port,
        "security": sec,
        "network": net,
        "sni": sni,
        "country": detect_country(name, host),
        "source": source_name,
        "ping": None,
        "fp": fp,
    }


def parse_subscription_body(body: str, source_name: str = "", max_count: int = 180):
    text = body.strip()
    if not text:
        return []
    if not any(s in text.lower() for s in ("vless://", "vmess://", "trojan://", "ss://", "hy2://", "hysteria2://", "tuic://")):
        decoded = b64_decode_safe(text)
        if decoded:
            text = decoded
    seen = set()
    items = []
    for match in SCHEME_RE.finditer(text):
        if len(items) >= max_count:
            break
        uri = match.group(0).rstrip(",;)")
        cfg = parse_single_uri(uri, source_name)
        if cfg and cfg["fp"] not in seen:
            seen.add(cfg["fp"])
            items.append(cfg)
    return items


def tcp_ping(host: str, port: int, timeout_s: float = 2.5) -> int:
    start = time.perf_counter()
    sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    sock.settimeout(timeout_s)
    try:
        sock.connect((host, port))
        return max(1, int((time.perf_counter() - start) * 1000))
    except Exception:
        return -1
    finally:
        try:
            sock.close()
        except Exception:
            pass


def fetch_url(url: str):
    req = urllib.request.Request(
        url.strip(),
        headers={"User-Agent": "ConfigYab-Windows/1.0 (v2rayN compatible)"},
    )
    with urllib.request.urlopen(req, timeout=18) as resp:
        data = resp.read(4 * 1024 * 1024).decode("utf-8", errors="replace")
        userinfo = resp.headers.get("Subscription-Userinfo", "")
        return data, userinfo


class ConfigYabApp(tk.Tk):
    def __init__(self):
        super().__init__()
        self.title("Config Yab - Windows")
        self.geometry("1080x700")
        self.minsize(860, 560)
        self.configure(bg=BG_VOID)

        self.subs = self._load_subs()
        self.configs = []
        self.configs_by_fp = {}
        self.filtered = []
        self.is_busy = False

        self.protocol_var = tk.StringVar(value="ALL")
        self.search_var = tk.StringVar(value="")
        self.status_var = tk.StringVar(value="Ready - click Fetch Configs to update from active sources.")

        self._configure_styles()
        self._build_ui()
        self._refresh_subs_tree()
        self._refresh_configs_tree()

    def _load_subs(self):
        if os.path.exists(SUBS_FILE):
            try:
                with open(SUBS_FILE, "r", encoding="utf-8") as f:
                    data = json.load(f)
                    if isinstance(data, list) and data:
                        return data
            except Exception:
                pass
        return [dict(item) for item in DEFAULT_FEEDS]

    def _save_subs(self):
        try:
            with open(SUBS_FILE, "w", encoding="utf-8") as f:
                json.dump(self.subs, f, indent=2, ensure_ascii=False)
        except Exception:
            pass

    def _configure_styles(self):
        style = ttk.Style(self)
        style.theme_use("clam")
        style.configure(".", background=BG_VOID, foreground=FG_PRIMARY, fieldbackground=BG_ELEVATED)
        style.configure("TNotebook", background=BG_VOID, borderwidth=0)
        style.configure("TNotebook.Tab", background=BG_SURFACE, foreground=FG_MUTED, padding=(16, 8), font=("Segoe UI", 10, "bold"))
        style.map("TNotebook.Tab", background=[("selected", BG_ELEVATED)], foreground=[("selected", CYAN)])
        style.configure("Treeview", background=BG_SURFACE, foreground=FG_PRIMARY, fieldbackground=BG_SURFACE, rowheight=28, borderwidth=0, font=("Consolas", 9))
        style.configure("Treeview.Heading", background=BG_ELEVATED, foreground=CYAN, font=("Segoe UI", 9, "bold"), borderwidth=0)
        style.map("Treeview", background=[("selected", "#0E3A4A")], foreground=[("selected", "#FFFFFF")])
        style.configure("TCombobox", fieldbackground=BG_ELEVATED, background=BG_ELEVATED, foreground=FG_PRIMARY)

    def _build_ui(self):
        # Header
        header = tk.Frame(self, bg=BG_SURFACE, highlightbackground=BORDER, highlightthickness=1)
        header.pack(fill="x", padx=12, pady=(12, 8))

        left = tk.Frame(header, bg=BG_SURFACE)
        left.pack(side="left", padx=14, pady=10)
        tk.Label(left, text="Config Yab", bg=BG_SURFACE, fg=CYAN, font=("Segoe UI", 18, "bold")).pack(anchor="w")
        tk.Label(left, text="V2Ray Config Finder & Subscription Updater (Windows)", bg=BG_SURFACE, fg=FG_MUTED, font=("Segoe UI", 9)).pack(anchor="w")

        self.stats_label = tk.Label(header, text="Total: 0   Healthy: 0   Best: --", bg=BG_SURFACE, fg=EMERALD, font=("Consolas", 10, "bold"))
        self.stats_label.pack(side="right", padx=16)

        # Tabs
        self.notebook = ttk.Notebook(self)
        self.notebook.pack(fill="both", expand=True, padx=12, pady=(0, 8))

        self.tab_discover = tk.Frame(self.notebook, bg=BG_VOID)
        self.tab_subs = tk.Frame(self.notebook, bg=BG_VOID)
        self.tab_extract = tk.Frame(self.notebook, bg=BG_VOID)

        self.notebook.add(self.tab_discover, text="  Discover Configs  ")
        self.notebook.add(self.tab_subs, text="  Subscriptions  ")
        self.notebook.add(self.tab_extract, text="  Extract Text / Base64  ")

        self._build_discover_tab()
        self._build_subs_tab()
        self._build_extract_tab()

        # Status bar
        status_bar = tk.Label(
            self,
            textvariable=self.status_var,
            bg=BG_SURFACE,
            fg=FG_MUTED,
            anchor="w",
            padx=12,
            pady=6,
            font=("Segoe UI", 9),
        )
        status_bar.pack(fill="x", side="bottom")

    def _btn(self, parent, text, cmd, bg=CYAN, fg=BG_VOID):
        return tk.Button(
            parent,
            text=text,
            command=cmd,
            bg=bg,
            fg=fg,
            activebackground=bg,
            activeforeground=fg,
            relief="flat",
            padx=12,
            pady=6,
            cursor="hand2",
            font=("Segoe UI", 9, "bold"),
        )

    def _build_discover_tab(self):
        toolbar = tk.Frame(self.tab_discover, bg=BG_VOID)
        toolbar.pack(fill="x", pady=8)

        self._btn(toolbar, "Fetch Configs", self.start_fetch_all, CYAN, BG_VOID).pack(side="left", padx=(0, 6))
        self._btn(toolbar, "TCP Ping All", self.start_ping_all, EMERALD, BG_VOID).pack(side="left", padx=6)
        self._btn(toolbar, "Copy Selected", self.copy_selected_config, BG_ELEVATED, FG_PRIMARY).pack(side="left", padx=6)
        self._btn(toolbar, "Copy Working (Base64)", lambda: self.export_working(as_base64=True), BG_ELEVATED, FG_PRIMARY).pack(side="left", padx=6)
        self._btn(toolbar, "Save .txt", self.save_working_file, BG_ELEVATED, FG_PRIMARY).pack(side="left", padx=6)

        filter_bar = tk.Frame(self.tab_discover, bg=BG_VOID)
        filter_bar.pack(fill="x", pady=(0, 8))
        tk.Label(filter_bar, text="Protocol:", bg=BG_VOID, fg=FG_MUTED, font=("Segoe UI", 9)).pack(side="left")
        combo = ttk.Combobox(filter_bar, textvariable=self.protocol_var, values=["ALL", "VLESS", "VMESS", "TROJAN", "SS", "HY2", "TUIC"], state="readonly", width=10)
        combo.pack(side="left", padx=(6, 16))
        combo.bind("<<ComboboxSelected>>", lambda _: self._refresh_configs_tree())

        tk.Label(filter_bar, text="Search:", bg=BG_VOID, fg=FG_MUTED, font=("Segoe UI", 9)).pack(side="left")
        entry = tk.Entry(filter_bar, textvariable=self.search_var, bg=BG_ELEVATED, fg=FG_PRIMARY, insertbackground=CYAN, relief="flat", width=34, font=("Segoe UI", 9))
        entry.pack(side="left", padx=6, ipady=4)
        self.search_var.trace_add("write", lambda *_: self._refresh_configs_tree())

        cols = ("ping", "proto", "country", "name", "host", "sec", "net", "source")
        frame = tk.Frame(self.tab_discover, bg=BG_VOID)
        frame.pack(fill="both", expand=True)

        self.config_tree = ttk.Treeview(frame, columns=cols, show="headings", selectmode="browse")
        widths = {"ping": 80, "proto": 75, "country": 65, "name": 260, "host": 210, "sec": 85, "net": 70, "source": 170}
        titles = {"ping": "Ping", "proto": "Protocol", "country": "Region", "name": "Name", "host": "Host:Port", "sec": "Security", "net": "Net", "source": "Source"}
        for c in cols:
            self.config_tree.heading(c, text=titles[c])
            self.config_tree.column(c, width=widths[c], anchor="center" if c in ("ping", "proto", "country", "sec", "net") else "w")

        self.config_tree.tag_configure("good", foreground=EMERALD)
        self.config_tree.tag_configure("medium", foreground=AMBER)
        self.config_tree.tag_configure("bad", foreground=ROSE)

        vsb = ttk.Scrollbar(frame, orient="vertical", command=self.config_tree.yview)
        self.config_tree.configure(yscrollcommand=vsb.set)
        self.config_tree.pack(side="left", fill="both", expand=True)
        vsb.pack(side="right", fill="y")
        self.config_tree.bind("<Double-1>", lambda _: self.copy_selected_config())

    def _build_subs_tab(self):
        bar = tk.Frame(self.tab_subs, bg=BG_VOID)
        bar.pack(fill="x", pady=8)
        self._btn(bar, "Add Subscription", self.add_subscription, CYAN, BG_VOID).pack(side="left", padx=(0, 6))
        self._btn(bar, "Toggle Enabled", self.toggle_selected_sub, BG_ELEVATED, FG_PRIMARY).pack(side="left", padx=6)
        self._btn(bar, "Delete Selected", self.delete_selected_sub, ROSE, BG_VOID).pack(side="left", padx=6)
        self._btn(bar, "Update All Enabled", self.start_fetch_all, EMERALD, BG_VOID).pack(side="right")

        cols = ("enabled", "name", "count", "status", "url")
        self.sub_tree = ttk.Treeview(self.tab_subs, columns=cols, show="headings", selectmode="browse")
        for c, t, w in [
            ("enabled", "Active", 70),
            ("name", "Name", 220),
            ("count", "Configs", 75),
            ("status", "Status", 200),
            ("url", "Subscription URL", 440),
        ]:
            self.sub_tree.heading(c, text=t)
            self.sub_tree.column(c, width=w, anchor="center" if c in ("enabled", "count") else "w")
        self.sub_tree.pack(fill="both", expand=True)

    def _build_extract_tab(self):
        tk.Label(
            self.tab_extract,
            text="Paste raw Telegram messages, config URIs (vless://, vmess://, trojan://, ss://, hy2://), or Base64 subscription text:",
            bg=BG_VOID,
            fg=FG_MUTED,
            font=("Segoe UI", 10),
            anchor="w",
        ).pack(fill="x", pady=(10, 6))
        self.extract_box = tk.Text(
            self.tab_extract,
            bg=BG_SURFACE,
            fg=FG_PRIMARY,
            insertbackground=CYAN,
            relief="flat",
            font=("Consolas", 9),
            height=18,
        )
        self.extract_box.pack(fill="both", expand=True)
        bar = tk.Frame(self.tab_extract, bg=BG_VOID)
        bar.pack(fill="x", pady=8)
        self._btn(bar, "Extract & Add Configs", self.extract_from_box, CYAN, BG_VOID).pack(side="left")
        self._btn(bar, "Clear", lambda: self.extract_box.delete("1.0", "end"), BG_ELEVATED, FG_PRIMARY).pack(side="left", padx=8)

    def _refresh_subs_tree(self):
        self.sub_tree.delete(*self.sub_tree.get_children())
        for idx, sub in enumerate(self.subs):
            self.sub_tree.insert(
                "",
                "end",
                iid=str(idx),
                values=(
                    "ON" if sub.get("enabled") else "OFF",
                    sub.get("name", ""),
                    sub.get("last_count", 0),
                    sub.get("last_status", ""),
                    sub.get("url", ""),
                ),
            )

    def _refresh_configs_tree(self):
        proto = self.protocol_var.get()
        q = self.search_var.get().strip().lower()
        filtered = []
        for cfg in self.configs:
            if proto != "ALL" and cfg["protocol"] != proto:
                continue
            if q and q not in f"{cfg['name']} {cfg['host']} {cfg['country']} {cfg['protocol']} {cfg['source']}".lower():
                continue
            filtered.append(cfg)

        def sort_key(c):
            p = c["ping"]
            if p is not None and p >= 0:
                return (0, p)
            if p is None:
                return (1, 999999)
            return (2, 999999)

        filtered.sort(key=sort_key)
        self.filtered = filtered

        self.config_tree.delete(*self.config_tree.get_children())
        for cfg in filtered:
            p = cfg["ping"]
            if p is None:
                ping_txt, tag = "untested", ""
            elif p < 0:
                ping_txt, tag = "timeout", "bad"
            elif p <= 250:
                ping_txt, tag = f"{p} ms", "good"
            elif p <= 600:
                ping_txt, tag = f"{p} ms", "medium"
            else:
                ping_txt, tag = f"{p} ms", "bad"
            self.config_tree.insert(
                "",
                "end",
                iid=cfg["fp"],
                values=(ping_txt, cfg["protocol"], cfg["country"], cfg["name"], f"{cfg['host']}:{cfg['port']}", cfg["security"], cfg["network"], cfg["source"]),
                tags=(tag,) if tag else (),
            )

        healthy = [c["ping"] for c in self.configs if c["ping"] is not None and c["ping"] >= 0]
        best = f"{min(healthy)}ms" if healthy else "--"
        self.stats_label.config(text=f"Total: {len(self.configs)}   Healthy: {len(healthy)}   Best: {best}")

    def add_subscription(self):
        name = simpledialog.askstring("Add Subscription", "Source name:", parent=self)
        if name is None:
            return
        url = simpledialog.askstring("Add Subscription", "Subscription URL (https://...):", parent=self)
        if not url or not url.strip().startswith(("http://", "https://")):
            messagebox.showwarning("Invalid URL", "Please enter a valid http:// or https:// URL.")
            return
        self.subs.append({
            "name": name.strip() or "Custom Sub",
            "url": url.strip(),
            "enabled": True,
            "last_status": "Ready",
            "last_count": 0,
        })
        self._save_subs()
        self._refresh_subs_tree()

    def toggle_selected_sub(self):
        sel = self.sub_tree.selection()
        if not sel:
            return
        idx = int(sel[0])
        self.subs[idx]["enabled"] = not self.subs[idx].get("enabled", True)
        self._save_subs()
        self._refresh_subs_tree()

    def delete_selected_sub(self):
        sel = self.sub_tree.selection()
        if not sel:
            return
        idx = int(sel[0])
        del self.subs[idx]
        self._save_subs()
        self._refresh_subs_tree()

    def extract_from_box(self):
        raw = self.extract_box.get("1.0", "end").strip()
        if not raw:
            return
        parsed = parse_subscription_body(raw, source_name="Manual Extract", max_count=500)
        added = 0
        for cfg in parsed:
            if cfg["fp"] not in self.configs_by_fp:
                self.configs_by_fp[cfg["fp"]] = cfg
                self.configs.append(cfg)
                added += 1
        self._refresh_configs_tree()
        self.status_var.set(f"Extracted {added} new configs ({len(parsed)} found).")
        self.notebook.select(self.tab_discover)

    def start_fetch_all(self):
        if self.is_busy:
            return
        enabled = [s for s in self.subs if s.get("enabled")]
        if not enabled:
            messagebox.showinfo("Config Yab", "No enabled subscriptions found.")
            return
        self.is_busy = True
        self.status_var.set(f"Fetching {len(enabled)} active subscription sources...")

        def worker():
            added_total = 0
            for sub in enabled:
                try:
                    body, _ = fetch_url(sub["url"])
                    parsed = parse_subscription_body(body, source_name=sub["name"], max_count=160)
                    sub["last_count"] = len(parsed)
                    sub["last_status"] = f"OK ({len(parsed)} configs)"
                    for cfg in parsed:
                        if cfg["fp"] not in self.configs_by_fp:
                            self.configs_by_fp[cfg["fp"]] = cfg
                            self.configs.append(cfg)
                            added_total += 1
                except Exception as exc:
                    sub["last_status"] = f"Error: {str(exc)[:45]}"
                self.after(0, self._refresh_subs_tree)
                self.after(0, self._refresh_configs_tree)

            self._save_subs()
            self.is_busy = False
            self.after(0, lambda: self.status_var.set(f"Done - {added_total} new configs added (total {len(self.configs)})."))

        threading.Thread(target=worker, daemon=True).start()

    def start_ping_all(self):
        if self.is_busy or not self.filtered:
            return
        targets = list(self.filtered[:180])
        self.is_busy = True
        self.status_var.set(f"Running real TCP ping on {len(targets)} configs...")

        def worker():
            done = 0
            with ThreadPoolExecutor(max_workers=16) as pool:
                future_map = {pool.submit(tcp_ping, c["host"], c["port"], 2.5): c for c in targets}
                for fut in as_completed(future_map):
                    cfg = future_map[fut]
                    try:
                        cfg["ping"] = fut.result()
                    except Exception:
                        cfg["ping"] = -1
                    done += 1
                    if done % 5 == 0 or done == len(targets):
                        self.after(0, self._refresh_configs_tree)
                        self.after(0, lambda d=done: self.status_var.set(f"Testing TCP ping: {d}/{len(targets)}"))
            self.is_busy = False
            self.after(0, lambda: self.status_var.set(f"TCP ping completed for {len(targets)} configs."))

        threading.Thread(target=worker, daemon=True).start()

    def copy_selected_config(self):
        sel = self.config_tree.selection()
        if not sel:
            return
        cfg = self.configs_by_fp.get(sel[0])
        if not cfg:
            return
        self.clipboard_clear()
        self.clipboard_append(cfg["raw"])
        self.status_var.set(f"Copied config: {cfg['name']}")

    def _get_export_configs(self):
        working = [c for c in self.configs if c["ping"] is not None and c["ping"] >= 0]
        return working if working else self.filtered

    def export_working(self, as_base64=True):
        items = self._get_export_configs()
        if not items:
            messagebox.showinfo("Config Yab", "No configs to export yet.")
            return
        plain = "\n".join(c["raw"] for c in items)
        payload = base64.b64encode(plain.encode("utf-8")).decode("ascii") if as_base64 else plain
        self.clipboard_clear()
        self.clipboard_append(payload)
        fmt = "Base64" if as_base64 else "Plain"
        self.status_var.set(f"Copied {len(items)} configs ({fmt}) to clipboard.")

    def save_working_file(self):
        items = self._get_export_configs()
        if not items:
            messagebox.showinfo("Config Yab", "No configs to save yet.")
            return
        path = filedialog.asksaveasfilename(
            title="Save Subscription File",
            defaultextension=".txt",
            initialfile="configyab_sub.txt",
            filetypes=[("Text Files", "*.txt")],
        )
        if not path:
            return
        plain = "\n".join(c["raw"] for c in items)
        b64 = base64.b64encode(plain.encode("utf-8")).decode("ascii")
        with open(path, "w", encoding="utf-8") as f:
            f.write(b64)
        self.status_var.set(f"Saved {len(items)} configs (Base64) to {os.path.basename(path)}")


if __name__ == "__main__":
    app = ConfigYabApp()
    app.mainloop()
