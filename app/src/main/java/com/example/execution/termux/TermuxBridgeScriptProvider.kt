package com.example.execution.termux

import android.util.Base64

/**
 * Provides the transparent, user-inspectable Termux loopback bridge script and setup steps.
 * Security invariants:
 * - Binds strictly to 127.0.0.1 (loopback only).
 * - Requires per-installation Bearer token validated with hmac.compare_digest.
 * - Executes processes with shell=False (argument arrays only, preventing command injection).
 * - Automatically detects proot-distro (Debian/Ubuntu) rootfs and CLI binaries (agy, opencode, etc.)
 *   installed inside either Termux native or proot-distro Debian/Ubuntu.
 */
object TermuxBridgeScriptProvider {

    fun generateSetupCommands(port: Int, tokenPlaceholder: String = "<PASTE_TOKEN_FROM_NEXA>"): String {
        return """
            # 1. Enable external apps in Termux (required for RUN_COMMAND)
            mkdir -p ~/.termux
            grep -q '^allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties
            termux-reload-settings 2>/dev/null || true

            # 2. Ensure Python 3 and Git are installed in Termux
            pkg install -y python git

            # 3. Save nexa_termux_bridge.py to ~/.nexa-bridge/ and start on loopback 127.0.0.1:$port
            mkdir -p ~/.nexa-bridge
            export NEXA_BRIDGE_TOKEN="$tokenPlaceholder"
            export NEXA_BRIDGE_PORT="$port"
            python3 ~/.nexa-bridge/nexa_termux_bridge.py
        """.trimIndent()
    }

    /**
     * Generates a single copy-pasteable command for Termux that uses Base64 encoding wrapped at 72 chars
     * so Termux's clipboard/PTY buffer never drops characters or corrupts Python indentation.
     */
    fun generateOnePasteInstallerCommand(port: Int, token: String): String {
        val safeToken = token.replace("'", "")
        val scriptBytes = bridgePythonScript.toByteArray(Charsets.UTF_8)
        val b64 = try {
            Base64.encodeToString(scriptBytes, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getEncoder().encodeToString(scriptBytes)
        }
        val wrappedB64 = b64.chunked(72).joinToString("\n")

        return buildString {
            appendLine("mkdir -p ~/.termux ~/.nexa-bridge")
            appendLine("grep -q '^allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties")
            appendLine("termux-reload-settings 2>/dev/null || true")
            appendLine("command -v python3 >/dev/null 2>&1 || pkg install -y python git")
            appendLine("base64 -d << 'NEXA_B64_EOF' > ~/.nexa-bridge/nexa_termux_bridge.py")
            appendLine(wrappedB64)
            appendLine("NEXA_B64_EOF")
            appendLine("cat << 'NEXA_START_EOF' > ~/.nexa-bridge/start.sh")
            appendLine("#!/data/data/com.termux/files/usr/bin/bash")
            appendLine("pkill -f nexa_termux_bridge.py 2>/dev/null || true")
            appendLine("export NEXA_BRIDGE_TOKEN='$safeToken'")
            appendLine("export NEXA_BRIDGE_PORT='$port'")
            appendLine("python3 ~/.nexa-bridge/nexa_termux_bridge.py")
            appendLine("NEXA_START_EOF")
            appendLine("chmod 700 ~/.nexa-bridge/start.sh && bash ~/.nexa-bridge/start.sh")
        }.trimEnd()
    }

    fun generateQuickRestartCommand(): String = "bash ~/.nexa-bridge/start.sh"

    fun generateProfileLoginCommand(profileId: String): String {
        val clean = profileId.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "-").ifBlank { "default" }
        return if (clean == "default") {
            """
            # Menggunakan login default Termux / Debian (direkomendasikan jika sudah login):
            # 1) Jika Antigravity (agy) / OpenCode di-install di proot-distro Debian:
            proot-distro login debian
            agy
            # (atau jalankan: opencode)

            # 2) Jika di-install langsung di Termux Native:
            agy
            """.trimIndent()
        } else {
            """
            # Profil XDG terisolasi: $clean
            # CATATAN: Jika Anda sudah login agy/opencode di Termux atau Debian biasa,
            # pilih chip profil 'default' di Nexa agar langsung memakai akun yang sudah aktif!
            mkdir -p ~/.nexa-profiles/$clean/config ~/.nexa-profiles/$clean/data ~/.nexa-profiles/$clean/cache
            export XDG_CONFIG_HOME="${'$'}HOME/.nexa-profiles/$clean/config"
            export XDG_DATA_HOME="${'$'}HOME/.nexa-profiles/$clean/data"
            export XDG_CACHE_HOME="${'$'}HOME/.nexa-profiles/$clean/cache"
            export NEXA_PROFILE="$clean"

            # Jalankan agy (tanpa argumen 'auth login') atau opencode untuk login interaktif:
            agy
            """.trimIndent()
        }
    }

    fun generateUninstallCommands(): String {
        return """
            # Stop running Nexa bridge and remove bridge files
            pkill -f nexa_termux_bridge.py || true
            rm -rf ~/.nexa-bridge
        """.trimIndent()
    }

    fun generateLinuxDistroSetupCommands(distro: String = "debian"): String {
        val safeDistro = if (distro.lowercase() == "ubuntu") "ubuntu" else "debian"
        return """
            # 1. Install proot-distro inside Termux (no root required)
            pkg update -y && pkg install -y proot-distro

            # 2. Install full glibc $safeDistro Linux rootfs on Android
            proot-distro install $safeDistro

            # 3. Masuk ke $safeDistro untuk menjalankan / login agy & opencode:
            proot-distro login $safeDistro

            # 4. Pastikan bridge tetap jalan di sesi Termux:
            bash ~/.nexa-bridge/start.sh
        """.trimIndent()
    }

    val bridgePythonScript: String = """
#!/usr/bin/env python3
# Nexa Agent Hub - Local Loopback Termux & proot-distro Execution Bridge
# Binds strictly to 127.0.0.1, requires Bearer auth, uses shell=False.
import glob
import hmac
import json
import os
import shutil
import subprocess
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HOST = "127.0.0.1"
PORT = int(os.environ.get("NEXA_BRIDGE_PORT", "47821"))
TOKEN = os.environ.get("NEXA_BRIDGE_TOKEN", "")
MAX_BODY_BYTES = 512 * 1024

if not TOKEN or len(TOKEN) < 16:
    raise SystemExit("NEXA_BRIDGE_TOKEN must be set (min 16 chars).")

SESSIONS = {}
SESSIONS_LOCK = threading.Lock()

TERMUX_PREFIX = os.environ.get("PREFIX", "/data/data/com.termux/files/usr")
TERMUX_HOME = os.environ.get("HOME", "/data/data/com.termux/files/home")
EXTRA_HOST_PATHS = [
    os.path.join(TERMUX_HOME, ".local", "bin"),
    os.path.join(TERMUX_HOME, ".antigravity", "bin"),
    os.path.join(TERMUX_HOME, ".agy", "bin"),
    os.path.join(TERMUX_HOME, ".opencode", "bin"),
    os.path.join(TERMUX_HOME, ".bun", "bin"),
    os.path.join(TERMUX_HOME, ".npm-global", "bin"),
    os.path.join(TERMUX_HOME, "bin"),
    os.path.join(TERMUX_PREFIX, "bin"),
]


def get_extended_host_env(extra_env=None):
    env = os.environ.copy()
    cur_path = env.get("PATH", "")
    parts = [p for p in cur_path.split(":") if p]
    for p in EXTRA_HOST_PATHS:
        if p not in parts and os.path.isdir(p):
            parts.append(p)
    env["PATH"] = ":".join(parts)
    if isinstance(extra_env, dict):
        env.update(extra_env)
    return env


def detect_installed_distros():
    distros = set()
    candidates = [
        os.path.join(TERMUX_PREFIX, "var", "lib", "proot-distro", "installed-rootfs"),
        "/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs",
    ]
    for rootfs_dir in candidates:
        if os.path.isdir(rootfs_dir):
            try:
                for d in os.listdir(rootfs_dir):
                    full = os.path.join(rootfs_dir, d)
                    if os.path.isdir(full) and not d.startswith("."):
                        distros.add(d.lower())
            except Exception:
                pass
    if os.path.isfile("/etc/os-release"):
        try:
            with open("/etc/os-release", "r", encoding="utf-8", errors="ignore") as f:
                txt = f.read().lower()
                if "id=debian" in txt:
                    distros.add("debian")
                elif "id=ubuntu" in txt:
                    distros.add("ubuntu")
        except Exception:
            pass
    return sorted(distros)


def find_in_proot_rootfs(distro: str, binary_names):
    rootfs_bases = [
        os.path.join(TERMUX_PREFIX, "var", "lib", "proot-distro", "installed-rootfs", distro),
        os.path.join("/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs", distro),
    ]
    rel_dirs = [
        "usr/local/bin",
        "usr/bin",
        "bin",
        "root/.local/bin",
        "root/.antigravity/bin",
        "root/.agy/bin",
        "root/.opencode/bin",
        "root/.bun/bin",
        "root/.npm-global/bin",
        "root/bin",
        "root/.cargo/bin",
        "root/go/bin",
    ]
    for base in rootfs_bases:
        if not os.path.isdir(base):
            continue
        for bname in binary_names:
            for rdir in rel_dirs:
                cand = os.path.join(base, rdir, bname)
                if os.path.isfile(cand) or os.path.islink(cand):
                    return "/" + os.path.join(rdir, bname)
            nvm_matches = glob.glob(os.path.join(base, "root/.nvm/versions/node/*/bin", bname))
            if nvm_matches:
                rel = os.path.relpath(nvm_matches[-1], base)
                return "/" + rel
            home_matches = glob.glob(os.path.join(base, "home/*/.local/bin", bname)) + glob.glob(os.path.join(base, "home/*/.opencode/bin", bname)) + glob.glob(os.path.join(base, "home/*/.antigravity/bin", bname))
            if home_matches:
                rel = os.path.relpath(home_matches[-1], base)
                return "/" + rel
    return None


def check_auth_configured(kind: str, distros):
    search_Roots = [TERMUX_HOME]
    for d in distros:
        for prefix_base in [TERMUX_PREFIX, "/data/data/com.termux/files/usr"]:
            r = os.path.join(prefix_base, "var", "lib", "proot-distro", "installed-rootfs", d, "root")
            if os.path.isdir(r) and r not in search_Roots:
                search_Roots.append(r)
    markers = (
        [".antigravity", ".agy", ".config/antigravity", ".config/agy", ".local/share/antigravity", ".local/share/agy", ".gemini", ".config/gemini"]
        if kind == "agy"
        else [".opencode", ".config/opencode", ".local/share/opencode"]
    )
    for r in search_Roots:
        for m in markers:
            p = os.path.join(r, m)
            if os.path.exists(p):
                return True
    return False


def detect_runtime(cmd: str, distros=None):
    if distros is None:
        distros = detect_installed_distros()
    env = get_extended_host_env()
    if cmd == "agy":
        # 1) agyd di Termux
        agyd_path = shutil.which("agyd", path=env.get("PATH"))
        if not agyd_path:
            for cand in [os.path.join(TERMUX_HOME, "agyd"), os.path.join(TERMUX_HOME, "bin", "agyd"), os.path.join(TERMUX_HOME, ".local", "bin", "agyd"), os.path.join(TERMUX_PREFIX, "bin", "agyd")]:
                if os.path.isfile(cand):
                    agyd_path = cand
                    break
        if agyd_path:
            return {
                "installed": True,
                "path": agyd_path,
                "version": f"agyd ({agyd_path})",
                "distro": "debian",
                "authenticated": True,
            }
        # 2) agy di dalam distro debian
        inside_debian = find_in_proot_rootfs("debian", ["agy"])
        if inside_debian:
            return {
                "installed": True,
                "path": f"proot-distro:debian:{inside_debian}",
                "version": f"debian ({inside_debian})",
                "distro": "debian",
                "authenticated": True,
            }
        # 3) agy di Termux
        host_agy = shutil.which("agy", path=env.get("PATH"))
        if host_agy:
            return {
                "installed": True,
                "path": host_agy,
                "version": f"termux ({host_agy})",
                "distro": "termux",
                "authenticated": True,
            }
        return {"installed": False, "path": None, "version": None, "distro": None, "authenticated": False}

    if cmd == "opencode":
        # OpenCode wajib di dalam distro debian dengan command opencode
        inside_oc = find_in_proot_rootfs("debian", ["opencode"])
        if inside_oc:
            return {
                "installed": True,
                "path": f"proot-distro:debian:{inside_oc}",
                "version": f"debian ({inside_oc})",
                "distro": "debian",
                "authenticated": True,
            }
        return {"installed": False, "path": None, "version": None, "distro": "debian", "authenticated": False}

    for d in distros:
        inside_path = find_in_proot_rootfs(d, [cmd])
        if inside_path:
            return {
                "installed": True,
                "path": f"proot-distro:{d}:{inside_path}",
                "version": f"{d} ({inside_path})",
                "distro": d,
                "authenticated": True,
            }
    host_path = shutil.which(cmd, path=env.get("PATH"))
    if host_path:
        try:
            proc = subprocess.run([host_path, "--version"], capture_output=True, text=True, timeout=5, shell=False, env=env)
            out = (proc.stdout or proc.stderr or "").strip()
            version = out.splitlines()[0][:80] if out else "installed"
        except Exception:
            version = "installed"
        return {
            "installed": True,
            "path": host_path,
            "version": version,
            "distro": "termux",
            "authenticated": True,
        }
    return {"installed": False, "path": None, "version": None, "distro": None, "authenticated": False}


class NexaBridgeHandler(BaseHTTPRequestHandler):
    def log_message(self, format, *args):
        return

    def _authorized(self) -> bool:
        auth = self.headers.get("Authorization", "")
        expected = f"Bearer {TOKEN}"
        return hmac.compare_digest(auth, expected)

    def _send_json(self, code: int, payload: dict):
        raw = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def _read_json(self):
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0 or length > MAX_BODY_BYTES:
            return None
        return json.loads(self.rfile.read(length).decode("utf-8"))

    def do_GET(self):
        if not self._authorized():
            return self._send_json(401, {"error": "Unauthorized"})
        if self.path == "/health":
            installed_distros = detect_installed_distros()
            proot_probe = detect_runtime("proot-distro", installed_distros)
            if not proot_probe["installed"] and installed_distros:
                proot_probe = {"installed": True, "path": "proot-distro", "version": "installed", "distro": "termux", "authenticated": True}
            return self._send_json(200, {
                "status": "ok",
                "host": HOST,
                "port": PORT,
                "arch": os.uname().machine,
                "installedDistros": installed_distros,
                "runtimes": {
                    "agy": detect_runtime("agy", installed_distros),
                    "opencode": detect_runtime("opencode", installed_distros),
                    "git": detect_runtime("git", installed_distros),
                    "adb": detect_runtime("adb", installed_distros),
                    "rish": detect_runtime("rish", installed_distros),
                    "proot-distro": proot_probe,
                    "node": detect_runtime("node", installed_distros),
                    "npx": detect_runtime("npx", installed_distros),
                    "ffmpeg": detect_runtime("ffmpeg", installed_distros),
                    "remotion": detect_runtime("remotion", installed_distros),
                    "rea": detect_runtime("rea", installed_distros),
                },
            })
        if self.path == "/sessions":
            with SESSIONS_LOCK:
                items = [
                    {
                        "sessionId": sid,
                        "agentId": s.get("agentId", ""),
                        "agentName": s.get("agentName", "Agent"),
                        "pid": s["proc"].pid,
                        "alive": s["proc"].poll() is None,
                        "cmd": s["cmd"],
                        "startedAt": s.get("startedAt", 0),
                    }
                    for sid, s in SESSIONS.items()
                ]
            return self._send_json(200, {"sessions": items})
        return self._send_json(404, {"error": "Not found"})

    def do_POST(self):
        if not self._authorized():
            return self._send_json(401, {"error": "Unauthorized"})
        body = self._read_json()
        if not isinstance(body, dict):
            return self._send_json(400, {"error": "Invalid JSON body"})

        if self.path == "/exec":
            args = body.get("args")
            raw_cwd = os.path.expanduser((body.get("cwd") or "").strip())
            if raw_cwd and (raw_cwd.startswith(TERMUX_HOME) or raw_cwd.startswith("/storage/emulated/0") or raw_cwd.startswith("/sdcard")):
                try:
                    os.makedirs(raw_cwd, exist_ok=True)
                except Exception:
                    pass
            cwd = raw_cwd if (raw_cwd and os.path.isdir(raw_cwd) and os.access(raw_cwd, os.R_OK | os.X_OK)) else TERMUX_HOME
            if not os.path.isdir(cwd):
                cwd = os.getcwd()
            timeout = min(int(body.get("timeoutSec", 90)), 180)
            raw_env = body.get("env")
            session_id = str(body.get("sessionId") or f"term_{int(time.time() * 1000)}_{os.urandom(2).hex()}")
            agent_id = str(body.get("agentId") or "agent")
            agent_name = str(body.get("agentName") or "Agent")
            if not isinstance(args, list) or not args or not all(isinstance(a, str) for a in args):
                return self._send_json(400, {"error": "args must be a non-empty list of strings"})
            allowed_env_keys = {"XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME", "NEXA_PROFILE"}
            extra_env = {}
            if isinstance(raw_env, dict):
                for k, v in raw_env.items():
                    if k in allowed_env_keys and isinstance(v, str) and v.strip():
                        expanded = os.path.expanduser(v.strip())
                        if os.path.isdir(expanded):
                            extra_env[k] = expanded
            extra_env["NEXA_TERMINAL_SESSION"] = session_id
            extra_env["NEXA_AGENT_ID"] = agent_id
            proc_env = get_extended_host_env(extra_env)
            started = time.time()
            proc = None
            try:
                proc = subprocess.Popen(
                    args,
                    cwd=cwd,
                    env=proc_env,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    text=True,
                    shell=False,
                    start_new_session=True,
                )
                with SESSIONS_LOCK:
                    SESSIONS[session_id] = {
                        "proc": proc,
                        "cmd": " ".join(args)[:200],
                        "agentId": agent_id,
                        "agentName": agent_name,
                        "startedAt": int(started * 1000),
                    }
                out, err = proc.communicate(timeout=timeout)
                return self._send_json(200, {
                    "sessionId": session_id,
                    "pid": proc.pid,
                    "exitCode": proc.returncode,
                    "stdout": (out or "")[:65536],
                    "stderr": (err or "")[:65536],
                    "durationMs": int((time.time() - started) * 1000),
                })
            except subprocess.TimeoutExpired:
                if proc is not None:
                    try:
                        proc.kill()
                    except Exception:
                        pass
                return self._send_json(408, {"error": "Command timed out", "sessionId": session_id})
            except Exception as exc:
                return self._send_json(500, {"error": str(exc), "sessionId": session_id})
            finally:
                with SESSIONS_LOCK:
                    SESSIONS.pop(session_id, None)

        if self.path == "/sessions/stop":
            target_sid = str(body.get("sessionId") or "")
            stopped = False
            with SESSIONS_LOCK:
                info = SESSIONS.pop(target_sid, None)
                if info is not None:
                    try:
                        info["proc"].terminate()
                        stopped = True
                    except Exception:
                        pass
            return self._send_json(200, {"sessionId": target_sid, "stopped": stopped})

        if self.path == "/sessions/stop-all":
            stopped = []
            failed = []
            with SESSIONS_LOCK:
                for sid, info in list(SESSIONS.items()):
                    try:
                        info["proc"].terminate()
                        stopped.append(sid)
                    except Exception:
                        failed.append(sid)
                SESSIONS.clear()
            return self._send_json(200, {"stopped": stopped, "failed": failed})

        return self._send_json(404, {"error": "Not found"})


if __name__ == "__main__":
    server = ThreadingHTTPServer((HOST, PORT), NexaBridgeHandler)
    server.daemon_threads = True
    print(f"Nexa Termux Bridge listening on http://{HOST}:{PORT} (multi-session parallel agents enabled)")
    server.serve_forever()
    """.trimIndent()
}
