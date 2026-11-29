package com.example.execution.termux

/**
 * Provides the transparent, user-inspectable Termux loopback bridge script and setup steps.
 * Security invariants:
 * - Binds strictly to 127.0.0.1 (loopback only).
 * - Requires per-installation Bearer token validated with hmac.compare_digest.
 * - Executes processes with shell=False (argument arrays only, preventing command injection).
 * - Keeps protocol stdout strictly separated from stderr diagnostics.
 */
object TermuxBridgeScriptProvider {

    fun generateSetupCommands(port: Int, tokenPlaceholder: String = "<PASTE_TOKEN_FROM_NEXA>"): String {
        return """
            # 1. Enable external apps in Termux (required for RUN_COMMAND)
            mkdir -p ~/.termux
            grep -q '^allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties
            termux-reload-settings

            # 2. Ensure Python 3 and Git are installed in Termux
            pkg update -y && pkg install -y python git

            # 3. Save nexa_termux_bridge.py to ~/.nexa-bridge/ and start on loopback 127.0.0.1:$port
            mkdir -p ~/.nexa-bridge
            export NEXA_BRIDGE_TOKEN="$tokenPlaceholder"
            export NEXA_BRIDGE_PORT="$port"
            python3 ~/.nexa-bridge/nexa_termux_bridge.py
        """.trimIndent()
    }

    /**
     * Generates a single copy-pasteable command for Termux that:
     * 1) Enables allow-external-apps=true
     * 2) Installs python & git
     * 3) Writes ~/.nexa-bridge/nexa_termux_bridge.py automatically
     * 4) Saves a reusable ~/.nexa-bridge/start.sh launcher (chmod 700)
     * 5) Starts the loopback bridge immediately on 127.0.0.1:<port>
     */
    fun generateOnePasteInstallerCommand(port: Int, token: String): String {
        val safeToken = token.replace("'", "")
        return buildString {
            appendLine("mkdir -p ~/.termux ~/.nexa-bridge && \\")
            appendLine("(grep -q '^allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties) && \\")
            appendLine("termux-reload-settings 2>/dev/null || true")
            appendLine("pkg update -y && pkg install -y python git")
            appendLine("cat << 'NEXA_BRIDGE_EOF' > ~/.nexa-bridge/nexa_termux_bridge.py")
            appendLine(bridgePythonScript)
            appendLine("NEXA_BRIDGE_EOF")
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
            # Active profile: default (uses standard Termux home config)
            # Run official login for your CLI runtime in Termux:
            agy auth login
            # Or launch OpenCode (no forced login):
            opencode
            """.trimIndent()
        } else {
            """
            # Isolated XDG profile: $clean
            mkdir -p ~/.nexa-profiles/$clean/config ~/.nexa-profiles/$clean/data ~/.nexa-profiles/$clean/cache
            export XDG_CONFIG_HOME="${'$'}HOME/.nexa-profiles/$clean/config"
            export XDG_DATA_HOME="${'$'}HOME/.nexa-profiles/$clean/data"
            export XDG_CACHE_HOME="${'$'}HOME/.nexa-profiles/$clean/cache"
            export NEXA_PROFILE="$clean"

            # Now sign in with your official CLI inside this isolated profile:
            agy auth login
            # (Or run any other CLI such as: opencode, claude, codex)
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

            # 3. Install Node.js, Python, Git, FFmpeg & Chromium libs inside $safeDistro
            #    (Required for glibc AI CLIs, Remotion, Playwright, and apt packages)
            proot-distro login $safeDistro --shared-tmp -- bash -c "apt-get update && apt-get install -y curl git python3 python3-pip nodejs npm ffmpeg ca-certificates"

            # 4. Keep nexa_termux_bridge.py running in Termux, then select '${safeDistro.replaceFirstChar { it.uppercase() }}' in Nexa Settings -> Linux Environment!
        """.trimIndent()
    }

    val bridgePythonScript: String = """
        #!/usr/bin/env python3
        \"\"\"
        Nexa Agent Hub — Local Loopback Termux Execution Bridge
        Binds strictly to 127.0.0.1, requires Bearer auth, uses shell=False.
        \"\"\"
        import hmac
        import json
        import os
        import shutil
        import subprocess
        import threading
        import time
        import uuid
        from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

        HOST = "127.0.0.1"
        PORT = int(os.environ.get("NEXA_BRIDGE_PORT", "47821"))
        TOKEN = os.environ.get("NEXA_BRIDGE_TOKEN", "")
        MAX_BODY_BYTES = 512 * 1024

        if not TOKEN or len(TOKEN) < 16:
            raise SystemExit("NEXA_BRIDGE_TOKEN must be set (min 16 chars).")

        SESSIONS = {}
        SESSIONS_LOCK = threading.Lock()


        def detect_runtime(cmd: str):
            path = shutil.which(cmd)
            if not path:
                return {"installed": False, "path": None, "version": None}
            try:
                proc = subprocess.run(
                    [path, "--version"],
                    capture_output=True,
                    text=True,
                    timeout=5,
                    shell=False,
                )
                version = (proc.stdout or proc.stderr).strip().splitlines()[0] if (proc.stdout or proc.stderr) else "unknown"
            except Exception:
                version = "unknown"
            return {"installed": True, "path": path, "version": version}


        class NexaBridgeHandler(BaseHTTPRequestHandler):
            def log_message(self, format, *args):
                # Never log headers or tokens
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
                    prefix = os.environ.get("PREFIX", "/data/data/com.termux/files/usr")
                    rootfs_dir = os.path.join(prefix, "var", "lib", "proot-distro", "installed-rootfs")
                    installed_distros = []
                    if os.path.isdir(rootfs_dir):
                        installed_distros = sorted(
                            d for d in os.listdir(rootfs_dir)
                            if os.path.isdir(os.path.join(rootfs_dir, d))
                        )
                    return self._send_json(200, {
                        "status": "ok",
                        "host": HOST,
                        "port": PORT,
                        "arch": os.uname().machine,
                        "installedDistros": installed_distros,
                        "runtimes": {
                            "agy": detect_runtime("agy"),
                            "opencode": detect_runtime("opencode"),
                            "git": detect_runtime("git"),
                            "adb": detect_runtime("adb"),
                            "rish": detect_runtime("rish"),
                            "proot-distro": detect_runtime("proot-distro"),
                            "node": detect_runtime("node"),
                            "npx": detect_runtime("npx"),
                            "ffmpeg": detect_runtime("ffmpeg"),
                            "remotion": detect_runtime("remotion"),
                            "rea": detect_runtime("rea"),
                        },
                    })
                if self.path == "/sessions":
                    with SESSIONS_LOCK:
                        items = [
                            {"sessionId": sid, "pid": s["proc"].pid, "alive": s["proc"].poll() is None, "cmd": s["cmd"]}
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
                    cwd = body.get("cwd") or os.getcwd()
                    timeout = min(int(body.get("timeoutSec", 30)), 120)
                    raw_env = body.get("env")
                    if not isinstance(args, list) or not args or not all(isinstance(a, str) for a in args):
                        return self._send_json(400, {"error": "args must be a non-empty list of strings"})
                    allowed_env_keys = {"XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME", "NEXA_PROFILE"}
                    proc_env = os.environ.copy()
                    if isinstance(raw_env, dict):
                        for k, v in raw_env.items():
                            if k in allowed_env_keys and isinstance(v, str) and v.strip():
                                expanded = os.path.expanduser(v.strip())
                                if k.startswith("XDG_"):
                                    os.makedirs(expanded, exist_ok=True)
                                proc_env[k] = expanded
                    started = time.time()
                    try:
                        proc = subprocess.run(
                            args,
                            cwd=cwd,
                            env=proc_env,
                            capture_output=True,
                            text=True,
                            timeout=timeout,
                            shell=False,
                        )
                        return self._send_json(200, {
                            "exitCode": proc.returncode,
                            "stdout": proc.stdout[:65536],
                            "stderr": proc.stderr[:65536],
                            "durationMs": int((time.time() - started) * 1000),
                        })
                    except subprocess.TimeoutExpired:
                        return self._send_json(408, {"error": "Command timed out"})
                    except Exception as exc:
                        return self._send_json(500, {"error": str(exc)})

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
            print(f"Nexa Termux Bridge listening on http://{HOST}:{PORT} (loopback only)")
            server.serve_forever()
    """.trimIndent()
}
