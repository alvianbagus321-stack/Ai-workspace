package com.example.execution.acp

data class AcpScriptPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val script: String,
    val builderConfig: AcpVisualBuilderConfig? = null
)

/**
 * Easy Visual Builder configuration for ACP / CLI protocol invocation.
 * Lets users configure step-by-step fields without writing complex bash scripts manually:
 * 1. Distro Login Prefix (opsional): e.g. `proot-distro login debian --shared-tmp --` or empty for Termux Native
 * 2. CLI Binary / Command: e.g. `agy`, `opencode run`, `opencode`, `claude`, `codex`, or custom path
 * 3. Protocol / Subcommand Mode: e.g. `CLI Flag (-p / run)` vs `ACP JSON-RPC (acp)`
 * 4. Prompt Flag: e.g. `-p`, `--prompt`, `(tanpa flag / positional)`, `acp`
 * 5. Model Flag: e.g. `-m`, `--model`, `(tanpa flag model)`
 * 6. Extra Flags / Env: e.g. `--yes`, `--no-color`, etc.
 */
data class AcpVisualBuilderConfig(
    val useDistroLogin: Boolean = true,
    val distroCommand: String = "proot-distro login debian --shared-tmp --",
    val cliBinary: String = "agy",
    val useAcpJsonRpc: Boolean = false,
    val promptFlag: String = "-p",
    val modelFlag: String = "-m",
    val extraArgs: String = "",
    val autoCdWorkdir: Boolean = true
)

/**
 * Editable ACP (Agent Client Protocol) & CLI Invocation Script Templates.
 * Allows users to customize how Antigravity (`agy` / `agyd`), OpenCode (`opencode`),
 * or custom ACP JSON-RPC 2.0 agents are invoked over the Termux loopback bridge,
 * either via the Easy Visual Builder (Variabel Langkah-demi-Langkah) or Raw Script Mode.
 *
 * Available injected variables & placeholders:
 * - `$NEXA_PROMPT` or `{{PROMPT}}`: Full prompt (including system instructions & conversation history)
 * - `$NEXA_WORKDIR` or `{{WORKDIR}}`: Active workspace directory path
 * - `$NEXA_MODE` or `{{MODE}}`: Runtime mode (`auto`, `agyd`, `debian`, `termux`, `opencode`)
 * - `$NEXA_MODEL` or `{{MODEL}}`: Configured model ID (or empty for runtime default)
 * - `$NEXA_AGENT_NAME` or `{{AGENT_NAME}}`: Active agent display name
 */
object AcpProtocolScriptTemplates {

    private const val BUILDER_META_PREFIX = "# NEXA_BUILDER_V1:"

    val distroOptions: List<Pair<String, String>> = listOf(
        "Debian (proot-distro)" to "proot-distro login debian --shared-tmp --",
        "Ubuntu (proot-distro)" to "proot-distro login ubuntu --shared-tmp --",
        "Termux Native (Tanpa Distro)" to ""
    )

    val cliBinaryOptions: List<Pair<String, String>> = listOf(
        "agy (Antigravity)" to "agy",
        "opencode run" to "opencode run",
        "opencode" to "opencode",
        "claude" to "claude",
        "gemini" to "gemini"
    )

    val promptFlagOptions: List<Pair<String, String>> = listOf(
        "-p (agy / opencode -p)" to "-p",
        "Tanpa Flag / Positional (opencode run)" to "",
        "--prompt" to "--prompt",
        "ACP JSON-RPC (stdio acp)" to "acp"
    )

    val modelFlagOptions: List<Pair<String, String>> = listOf(
        "-m (Default)" to "-m",
        "--model" to "--model",
        "Tanpa Flag Model" to ""
    )

    fun defaultBuilderConfigForRuntime(runtimeId: String): AcpVisualBuilderConfig {
        return when {
            runtimeId.contains("opencode", ignoreCase = true) -> AcpVisualBuilderConfig(
                useDistroLogin = true,
                distroCommand = "proot-distro login debian --shared-tmp --",
                cliBinary = "opencode run",
                useAcpJsonRpc = false,
                promptFlag = "",
                modelFlag = "-m",
                extraArgs = "",
                autoCdWorkdir = true
            )
            runtimeId == "rt_antigravity_termux" -> AcpVisualBuilderConfig(
                useDistroLogin = false,
                distroCommand = "",
                cliBinary = "agy",
                useAcpJsonRpc = false,
                promptFlag = "-p",
                modelFlag = "-m",
                extraArgs = "",
                autoCdWorkdir = true
            )
            runtimeId == "rt_custom_acp" -> AcpVisualBuilderConfig(
                useDistroLogin = true,
                distroCommand = "proot-distro login debian --shared-tmp --",
                cliBinary = "agy",
                useAcpJsonRpc = true,
                promptFlag = "acp",
                modelFlag = "-m",
                extraArgs = "",
                autoCdWorkdir = true
            )
            else -> AcpVisualBuilderConfig(
                useDistroLogin = true,
                distroCommand = "proot-distro login debian --shared-tmp --",
                cliBinary = "agy",
                useAcpJsonRpc = false,
                promptFlag = "-p",
                modelFlag = "-m",
                extraArgs = "",
                autoCdWorkdir = true
            )
        }
    }

    /**
     * Generates a clean, readable, and reliable shell script from the Easy Visual Builder fields,
     * embedding a metadata header so the Visual Builder fields can be restored when reopening the editor.
     */
    fun generateScriptFromBuilder(config: AcpVisualBuilderConfig): String {
        val cleanDistro = if (config.useDistroLogin) config.distroCommand.trim() else ""
        val cleanCli = config.cliBinary.trim().ifBlank { "agy" }
        val isAcpMode = config.useAcpJsonRpc || config.promptFlag.trim().equals("acp", ignoreCase = true)
        val cleanPromptFlag = if (isAcpMode) "acp" else config.promptFlag.trim()
        val cleanModelFlag = config.modelFlag.trim()
        val cleanExtra = config.extraArgs.trim()

        val metaHeader = buildString {
            append(BUILDER_META_PREFIX)
            append("useDistro=").append(config.useDistroLogin).append(";")
            append("distro=").append(cleanDistro.replace(";", ",")).append(";")
            append("cli=").append(cleanCli.replace(";", ",")).append(";")
            append("acp=").append(isAcpMode).append(";")
            append("pFlag=").append(cleanPromptFlag.replace(";", ",")).append(";")
            append("mFlag=").append(cleanModelFlag.replace(";", ",")).append(";")
            append("extra=").append(cleanExtra.replace(";", ",")).append(";")
            append("cd=").append(config.autoCdWorkdir)
        }

        val extraPart = if (cleanExtra.isNotBlank()) " $cleanExtra" else ""
        val promptInvocation = if (cleanPromptFlag.isBlank()) {
            "\"\$PROMPT\""
        } else {
            "$cleanPromptFlag \"\$PROMPT\""
        }
        val cmdWithModel = if (cleanModelFlag.isNotBlank()) {
            "$cleanCli $cleanModelFlag \"\$MODEL\"$extraPart $promptInvocation </dev/null"
        } else {
            "$cleanCli$extraPart $promptInvocation </dev/null"
        }
        val cmdWithoutModel = "$cleanCli$extraPart $promptInvocation </dev/null"

        val baseBinName = cleanCli.substringBefore(" ").trim().ifBlank { "agy" }

        if (isAcpMode) {
            return if (cleanDistro.isNotBlank()) {
                """
                $metaHeader
                # Mode: Distro ($cleanDistro) + CLI ($baseBinName acp JSON-RPC 2.0)
                export CI=true TERM=dumb NO_COLOR=1
                $cleanDistro bash -c '
                  PROMPT="${'$'}1"
                  TARGET_DIR="${'$'}2"
                  MODEL="${'$'}3"
                  export CI=true TERM=dumb NO_COLOR=1
                  if [ "${if (config.autoCdWorkdir) "1" else "0"}" = "1" ] && [ -n "${'$'}TARGET_DIR" ] && [ -d "${'$'}TARGET_DIR" ]; then
                    cd "${'$'}TARGET_DIR" 2>/dev/null || true
                  fi
                  export PATH="/root/.antigravity/bin:/root/.agy/bin:/root/.opencode/bin:/root/.local/bin:/root/.bun/bin:/root/.npm-global/bin:/root/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:${'$'}PATH"
                  if command -v python3 >/dev/null 2>&1; then
                    python3 - "${'$'}PROMPT" "${'$'}MODEL" << "PYEOF"
                import sys, json, subprocess
                prompt = sys.argv[1]
                model = sys.argv[2] if len(sys.argv) > 2 else ""
                cmd = ["$baseBinName", "acp"] + (["${cleanModelFlag.ifBlank { "-m" }}", model] if model else [])
                try:
                    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
                    init_req = {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2025-01-01", "clientInfo": {"name": "nexa-agent-hub", "version": "1.0"}}}
                    prompt_req = {"jsonrpc": "2.0", "id": 2, "method": "session/prompt", "params": {"prompt": prompt}}
                    out, _ = proc.communicate(json.dumps(init_req) + "\n" + json.dumps(prompt_req) + "\n", timeout=45)
                    parts = []
                    for line in out.splitlines():
                        line = line.strip()
                        if line.startswith("{"):
                            try:
                                obj = json.loads(line)
                                res = obj.get("result") or obj.get("params") or {}
                                if isinstance(res, dict):
                                    c = res.get("text") or res.get("output") or res.get("content")
                                    if isinstance(c, str) and c.strip():
                                        parts.append(c.strip())
                            except Exception:
                                pass
                    if parts:
                        print("\n".join(parts))
                        sys.exit(0)
                except Exception:
                    pass
                fb = ["$baseBinName"] + (["${cleanModelFlag.ifBlank { "-m" }}", model] if model else []) + ["-p", prompt]
                r = subprocess.run(fb, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=55)
                sys.stdout.write(r.stdout or r.stderr)
                sys.exit(r.returncode)
                PYEOF
                  else
                    $ baseBinName -p "${'$'}PROMPT" </dev/null
                  fi
                ' nexa-acp-builder "${'$'}NEXA_PROMPT" "${'$'}NEXA_WORKDIR" "${'$'}NEXA_MODEL" </dev/null
                """.trimIndent()
            } else {
                """
                $metaHeader
                # Mode: Termux Native + CLI ($baseBinName -p / ACP)
                export CI=true TERM=dumb NO_COLOR=1
                if [ "${if (config.autoCdWorkdir) "1" else "0"}" = "1" ] && [ -n "${'$'}NEXA_WORKDIR" ] && [ -d "${'$'}NEXA_WORKDIR" ]; then
                  cd "${'$'}NEXA_WORKDIR" 2>/dev/null || true
                fi
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/bin:${'$'}HOME/.antigravity/bin:${'$'}HOME/.agy/bin:${'$'}HOME/.opencode/bin:/data/data/com.termux/files/usr/bin:${'$'}PATH"
                if [ -n "${'$'}NEXA_MODEL" ]; then
                  $baseBinName ${cleanModelFlag.ifBlank { "-m" }} "${'$'}NEXA_MODEL" -p "${'$'}NEXA_PROMPT" </dev/null
                else
                  $baseBinName -p "${'$'}NEXA_PROMPT" </dev/null
                fi
                """.trimIndent()
            }
        }

        return if (cleanDistro.isNotBlank()) {
            """
            $metaHeader
            # Variabel Distro : $cleanDistro
            # Variabel CLI    : $cleanCli
            # Variabel Prompt : ${cleanPromptFlag.ifBlank { "(positional)" }} "{{PROMPT}}"
            # Variabel Model  : ${cleanModelFlag.ifBlank { "(none)" }} "{{MODEL}}"
            export CI=true TERM=dumb NO_COLOR=1
            $cleanDistro bash -c '
              PROMPT="${'$'}1"
              TARGET_DIR="${'$'}2"
              MODEL="${'$'}3"
              export CI=true TERM=dumb NO_COLOR=1
              if [ "${if (config.autoCdWorkdir) "1" else "0"}" = "1" ] && [ -n "${'$'}TARGET_DIR" ] && [ -d "${'$'}TARGET_DIR" ]; then
                cd "${'$'}TARGET_DIR" 2>/dev/null || true
              fi
              export PATH="/root/.antigravity/bin:/root/.agy/bin:/root/.opencode/bin:/root/.local/bin:/root/.bun/bin:/root/.npm-global/bin:/root/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:${'$'}PATH"
              for EXTRA_D in /root/.nvm/versions/node/*/bin /home/*/.antigravity/bin /home/*/.agy/bin /home/*/.opencode/bin /home/*/.local/bin; do
                [ -d "${'$'}EXTRA_D" ] && PATH="${'$'}EXTRA_D:${'$'}PATH"
              done
              if [ -n "${'$'}MODEL" ]; then
                $cmdWithModel
              else
                $cmdWithoutModel
              fi
            ' nexa-cli-runner "${'$'}NEXA_PROMPT" "${'$'}NEXA_WORKDIR" "${'$'}NEXA_MODEL" </dev/null
            """.trimIndent()
        } else {
            val hostPromptPart = if (cleanPromptFlag.isBlank()) {
                "\"\$NEXA_PROMPT\""
            } else {
                "$cleanPromptFlag \"\$NEXA_PROMPT\""
            }
            val hostWithModel = if (cleanModelFlag.isNotBlank()) {
                "$cleanCli $cleanModelFlag \"\$NEXA_MODEL\"$extraPart $hostPromptPart </dev/null"
            } else {
                "$cleanCli$extraPart $hostPromptPart </dev/null"
            }
            val hostWithoutModel = "$cleanCli$extraPart $hostPromptPart </dev/null"
            """
            $metaHeader
            # Variabel Distro : (Termux Native / Tanpa Distro)
            # Variabel CLI    : $cleanCli
            # Variabel Prompt : ${cleanPromptFlag.ifBlank { "(positional)" }} "{{PROMPT}}"
            # Variabel Model  : ${cleanModelFlag.ifBlank { "(none)" }} "{{MODEL}}"
            export CI=true TERM=dumb NO_COLOR=1
            if [ "${if (config.autoCdWorkdir) "1" else "0"}" = "1" ] && [ -n "${'$'}NEXA_WORKDIR" ] && [ -d "${'$'}NEXA_WORKDIR" ]; then
              cd "${'$'}NEXA_WORKDIR" 2>/dev/null || true
            fi
            export PATH="${'$'}HOME/.local/bin:${'$'}HOME/bin:${'$'}HOME/.antigravity/bin:${'$'}HOME/.agy/bin:${'$'}HOME/.opencode/bin:/data/data/com.termux/files/usr/bin:${'$'}PATH"
            unset PROOT_TMP_DIR PROOT_ROOTFS PROOT_L2S_DIR
            if [ -n "${'$'}NEXA_MODEL" ]; then
              $hostWithModel
            else
              $hostWithoutModel
            fi
            """.trimIndent()
        }
    }

    /**
     * Parses a saved script back into [AcpVisualBuilderConfig] so the Easy Builder UI
     * reflects the user's saved variables accurately.
     */
    fun parseBuilderConfigFromScript(script: String, runtimeId: String): AcpVisualBuilderConfig {
        val trimmed = script.trim()
        if (trimmed.isBlank()) return defaultBuilderConfigForRuntime(runtimeId)

        val metaLine = trimmed.lineSequence().firstOrNull { it.trim().startsWith(BUILDER_META_PREFIX) }
        if (metaLine != null) {
            val kvMap = metaLine.trim().removePrefix(BUILDER_META_PREFIX)
                .split(";")
                .mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx > 0) part.substring(0, idx).trim() to part.substring(idx + 1).trim() else null
                }
                .toMap()
            return AcpVisualBuilderConfig(
                useDistroLogin = kvMap["useDistro"]?.toBooleanStrictOrNull() ?: true,
                distroCommand = kvMap["distro"] ?: "proot-distro login debian --shared-tmp --",
                cliBinary = kvMap["cli"] ?: "agy",
                useAcpJsonRpc = kvMap["acp"]?.toBooleanStrictOrNull() ?: false,
                promptFlag = kvMap["pFlag"] ?: "-p",
                modelFlag = kvMap["mFlag"] ?: "-m",
                extraArgs = kvMap["extra"].orEmpty(),
                autoCdWorkdir = kvMap["cd"]?.toBooleanStrictOrNull() ?: true
            )
        }

        // Heuristic fallback for custom scripts without metadata header
        val hasProotUbuntu = trimmed.contains("proot-distro login ubuntu")
        val hasProotDebian = trimmed.contains("proot-distro login debian")
        val useDistro = hasProotDebian || hasProotUbuntu
        val distroCmd = when {
            hasProotUbuntu -> "proot-distro login ubuntu --shared-tmp --"
            hasProotDebian -> "proot-distro login debian --shared-tmp --"
            else -> ""
        }
        val cli = when {
            trimmed.contains("opencode run") -> "opencode run"
            trimmed.contains("opencode") -> "opencode"
            else -> "agy"
        }
        val isAcp = trimmed.contains("\"session/prompt\"") || trimmed.contains("agy\", \"acp\"")
        val pFlag = when {
            isAcp -> "acp"
            cli == "opencode run" -> ""
            trimmed.contains("--prompt") -> "--prompt"
            else -> "-p"
        }
        return AcpVisualBuilderConfig(
            useDistroLogin = useDistro,
            distroCommand = distroCmd.ifBlank { "proot-distro login debian --shared-tmp --" },
            cliBinary = cli,
            useAcpJsonRpc = isAcp,
            promptFlag = pFlag,
            modelFlag = if (trimmed.contains("--model")) "--model" else "-m",
            extraArgs = "",
            autoCdWorkdir = true
        )
    }

    /**
     * Builds a concise one-line preview showing how the configured variables combine into a command.
     */
    fun buildCommandPreviewSummary(config: AcpVisualBuilderConfig): String {
        val distroPrefix = if (config.useDistroLogin && config.distroCommand.isNotBlank()) {
            "${config.distroCommand.trim()} "
        } else {
            ""
        }
        val cli = config.cliBinary.trim().ifBlank { "agy" }
        val modelPart = if (config.modelFlag.isNotBlank()) " ${config.modelFlag.trim()} \"<MODEL>\"" else ""
        val extraPart = if (config.extraArgs.isNotBlank()) " ${config.extraArgs.trim()}" else ""
        val isAcp = config.useAcpJsonRpc || config.promptFlag.trim().equals("acp", ignoreCase = true)
        val promptPart = when {
            isAcp -> " acp  (stdin JSON-RPC: session/prompt \"<PROMPT>\")"
            config.promptFlag.isBlank() -> " \"<PROMPT>\""
            else -> " ${config.promptFlag.trim()} \"<PROMPT>\""
        }
        return "$distroPrefix$cli$modelPart$extraPart$promptPart"
    }

    val AGY_DEBIAN_NON_INTERACTIVE: String = generateScriptFromBuilder(
        AcpVisualBuilderConfig(
            useDistroLogin = true,
            distroCommand = "proot-distro login debian --shared-tmp --",
            cliBinary = "agy",
            useAcpJsonRpc = false,
            promptFlag = "-p",
            modelFlag = "-m"
        )
    )

    val AGY_ACP_JSON_RPC: String = generateScriptFromBuilder(
        AcpVisualBuilderConfig(
            useDistroLogin = true,
            distroCommand = "proot-distro login debian --shared-tmp --",
            cliBinary = "agy",
            useAcpJsonRpc = true,
            promptFlag = "acp",
            modelFlag = "-m"
        )
    )

    val OPENCODE_DEBIAN_NON_INTERACTIVE: String = generateScriptFromBuilder(
        AcpVisualBuilderConfig(
            useDistroLogin = true,
            distroCommand = "proot-distro login debian --shared-tmp --",
            cliBinary = "opencode run",
            useAcpJsonRpc = false,
            promptFlag = "",
            modelFlag = "-m"
        )
    )

    val OPENCODE_ACP_JSON_RPC: String = generateScriptFromBuilder(
        AcpVisualBuilderConfig(
            useDistroLogin = true,
            distroCommand = "proot-distro login debian --shared-tmp --",
            cliBinary = "opencode",
            useAcpJsonRpc = false,
            promptFlag = "-p",
            modelFlag = "-m"
        )
    )

    val AGY_TERMUX_NATIVE: String = generateScriptFromBuilder(
        AcpVisualBuilderConfig(
            useDistroLogin = false,
            distroCommand = "",
            cliBinary = "agy",
            useAcpJsonRpc = false,
            promptFlag = "-p",
            modelFlag = "-m"
        )
    )

    val CUSTOM_ACP_SHELL_TEMPLATE: String = """
        # Custom ACP / CLI Script Template
        # Variabel otomatis:
        #   ${'$'}NEXA_PROMPT     atau {{PROMPT}}     -> Prompt lengkap untuk agent
        #   ${'$'}NEXA_MODEL      atau {{MODEL}}      -> Model ID (opsional)
        #   ${'$'}NEXA_WORKDIR    atau {{WORKDIR}}    -> Direktori kerja workspace
        #   ${'$'}NEXA_AGENT_NAME atau {{AGENT_NAME}} -> Nama agent
        export CI=true TERM=dumb NO_COLOR=1
        proot-distro login debian --shared-tmp -- bash -lc 'agy -p "{{PROMPT}}" </dev/null'
    """.trimIndent()

    val allPresets: List<AcpScriptPreset> = listOf(
        AcpScriptPreset(
            id = "preset_agy_debian",
            title = "Debian + agy -p",
            subtitle = "proot-distro login debian -> agy -m <MODEL> -p <PROMPT>",
            script = AGY_DEBIAN_NON_INTERACTIVE,
            builderConfig = defaultBuilderConfigForRuntime("rt_antigravity_debian")
        ),
        AcpScriptPreset(
            id = "preset_opencode_debian",
            title = "Debian + opencode run",
            subtitle = "proot-distro login debian -> opencode run -m <MODEL> <PROMPT>",
            script = OPENCODE_DEBIAN_NON_INTERACTIVE,
            builderConfig = defaultBuilderConfigForRuntime("rt_opencode")
        ),
        AcpScriptPreset(
            id = "preset_agy_acp",
            title = "Debian + agy acp (JSON-RPC)",
            subtitle = "proot-distro login debian -> agy acp (JSON-RPC 2.0 stdio)",
            script = AGY_ACP_JSON_RPC,
            builderConfig = defaultBuilderConfigForRuntime("rt_custom_acp")
        ),
        AcpScriptPreset(
            id = "preset_opencode_acp",
            title = "Debian + opencode -p",
            subtitle = "proot-distro login debian -> opencode -m <MODEL> -p <PROMPT>",
            script = OPENCODE_ACP_JSON_RPC,
            builderConfig = AcpVisualBuilderConfig(
                useDistroLogin = true,
                distroCommand = "proot-distro login debian --shared-tmp --",
                cliBinary = "opencode",
                useAcpJsonRpc = false,
                promptFlag = "-p",
                modelFlag = "-m"
            )
        ),
        AcpScriptPreset(
            id = "preset_agy_termux",
            title = "Termux Native + agy -p",
            subtitle = "Langsung di Termux tanpa proot-distro -> agy -p <PROMPT>",
            script = AGY_TERMUX_NATIVE,
            builderConfig = defaultBuilderConfigForRuntime("rt_antigravity_termux")
        ),
        AcpScriptPreset(
            id = "preset_custom_acp",
            title = "Custom Script Manual",
            subtitle = "Template bash bebas dengan {{PROMPT}}, {{MODEL}}, {{WORKDIR}}",
            script = CUSTOM_ACP_SHELL_TEMPLATE,
            builderConfig = null
        )
    )

    fun defaultScriptForRuntime(runtimeId: String): String {
        return when {
            runtimeId.contains("opencode", ignoreCase = true) -> OPENCODE_DEBIAN_NON_INTERACTIVE
            runtimeId == "rt_antigravity_termux" -> AGY_TERMUX_NATIVE
            runtimeId == "rt_custom_acp" -> AGY_ACP_JSON_RPC
            else -> AGY_DEBIAN_NON_INTERACTIVE
        }
    }

    /**
     * Wraps a user-edited ACP protocol script with environment variable assignments
     * and safely resolves `{{PROMPT}}`, `{{MODEL}}`, `{{WORKDIR}}`, `{{AGENT_NAME}}`, `{{MODE}}`
     * to positional environment variable references so prompts with quotes/newlines never cause shell syntax errors.
     */
    fun buildExecutableRunnerScript(rawScript: String): String {
        val normalizedBody = rawScript
            .replace("\"{{PROMPT}}\"", "\"\$NEXA_PROMPT\"")
            .replace("'{{PROMPT}}'", "\"\$NEXA_PROMPT\"")
            .replace("{{PROMPT}}", "\"\$NEXA_PROMPT\"")
            .replace("\"{{MODEL}}\"", "\"\$NEXA_MODEL\"")
            .replace("'{{MODEL}}'", "\"\$NEXA_MODEL\"")
            .replace("{{MODEL}}", "\$NEXA_MODEL")
            .replace("\"{{WORKDIR}}\"", "\"\$NEXA_WORKDIR\"")
            .replace("'{{WORKDIR}}'", "\"\$NEXA_WORKDIR\"")
            .replace("{{WORKDIR}}", "\"\$NEXA_WORKDIR\"")
            .replace("\"{{AGENT_NAME}}\"", "\"\$NEXA_AGENT_NAME\"")
            .replace("{{AGENT_NAME}}", "\$NEXA_AGENT_NAME")
            .replace("{{MODE}}", "\$NEXA_MODE")

        return """
            export NEXA_PROMPT="${'$'}1"
            export NEXA_WORKDIR="${'$'}2"
            export NEXA_MODE="${'$'}3"
            export NEXA_MODEL="${'$'}4"
            export NEXA_AGENT_NAME="${'$'}5"
            export PROMPT="${'$'}1"
            export TARGET_DIR="${'$'}2"
            export MODE="${'$'}3"
            export MODEL="${'$'}4"
            $normalizedBody
        """.trimIndent()
    }
}
