package com.example.core.security

import com.example.core.model.CommandPermissionClass
import java.io.File

/**
 * Enforces canonical workspace confinement and safe command argument validation.
 * Prevents path traversal (..), symlink escape, and shell metacharacter injection.
 */
object WorkspacePathGuard {

    private val forbiddenAbsolutePrefixes = listOf(
        "/system",
        "/proc",
        "/dev",
        "/etc",
        "/sbin",
        "/vendor",
        "/root"
    )

    private val shellInjectionPattern = Regex("""[;&|`$\n\r]|\$\(|\$\{""")

    private val destructiveCommandTokens = setOf(
        "rm", "mkfs", "dd", "chmod", "chown", "su", "sudo", "reboot", "shutdown", "wipe", "format"
    )

    private val networkCommandTokens = setOf(
        "curl", "wget", "ssh", "scp", "rsync", "nc", "ncat", "ping", "npm", "pip", "cargo", "git"
    )

    private val readOnlyCommandTokens = setOf(
        "ls", "pwd", "cat", "head", "tail", "wc", "find", "grep", "rg", "which", "uname", "env", "stat", "file",
        "whoami", "id", "date", "uptime", "df", "free", "ps", "echo", "true", "hostname", "arch"
    )

    private val buildTestCommandTokens = setOf(
        "gradle", "pytest", "jest", "vitest", "go", "rustc", "javac", "kotlinc", "python3", "node"
    )

    sealed class PathValidationResult {
        data class Allowed(val canonicalFile: File) : PathValidationResult()
        data class Denied(val reason: String) : PathValidationResult()
    }

    fun resolveInsideWorkspace(workspaceRoot: File, requestedRelativeOrAbsolute: String): PathValidationResult {
        if (requestedRelativeOrAbsolute.isBlank()) {
            return PathValidationResult.Denied("Path cannot be empty.")
        }
        if (requestedRelativeOrAbsolute.contains('\u0000')) {
            return PathValidationResult.Denied("Path contains illegal null byte.")
        }

        val canonicalRoot = workspaceRoot.canonicalFile
        val candidate = if (requestedRelativeOrAbsolute.startsWith("/")) {
            File(requestedRelativeOrAbsolute)
        } else {
            File(canonicalRoot, requestedRelativeOrAbsolute)
        }

        val canonicalCandidate = try {
            candidate.canonicalFile
        } catch (e: Exception) {
            return PathValidationResult.Denied("Cannot canonicalize path: ${e.message}")
        }

        val rootPathWithSep = if (canonicalRoot.path.endsWith(File.separator)) {
            canonicalRoot.path
        } else {
            canonicalRoot.path + File.separator
        }

        if (canonicalCandidate.path != canonicalRoot.path && !canonicalCandidate.path.startsWith(rootPathWithSep)) {
            return PathValidationResult.Denied(
                "Path '${requestedRelativeOrAbsolute}' escapes approved workspace root."
            )
        }

        if (forbiddenAbsolutePrefixes.any { canonicalCandidate.path.startsWith(it) }) {
            return PathValidationResult.Denied("Access to protected system directory is forbidden.")
        }

        return PathValidationResult.Allowed(canonicalCandidate)
    }

    /**
     * Validates a working directory for Termux terminal execution.
     * Allows paths inside the workspace root as well as legitimate Termux/shared storage paths
     * (`/data/data/com.termux/...`, `/sdcard/...`, `/storage/emulated/0/...`, `~`) while blocking protected system roots.
     */
    fun resolveTerminalWorkingDir(workspaceRoot: File, requestedCwd: String?): PathValidationResult {
        val raw = requestedCwd?.trim().orEmpty()
        if (raw.isBlank() || raw == "~" || raw.startsWith("~/") || raw.startsWith("\$HOME")) {
            return PathValidationResult.Allowed(workspaceRoot.canonicalFile)
        }
        if (raw.contains('\u0000')) {
            return PathValidationResult.Denied("Path contains illegal null byte.")
        }
        if (raw.startsWith("/data/data/com.termux") ||
            raw.startsWith("/sdcard") ||
            raw.startsWith("/storage/emulated/0")
        ) {
            return PathValidationResult.Allowed(File(raw))
        }
        return resolveInsideWorkspace(workspaceRoot, raw)
    }

    fun validateCommandArguments(args: List<String>): Result<List<String>> {
        if (args.isEmpty()) {
            return Result.failure(IllegalArgumentException("Command argument list cannot be empty."))
        }
        val executable = args.first().trim()
        if (executable.isBlank()) {
            return Result.failure(IllegalArgumentException("Executable name cannot be blank."))
        }
        if (shellInjectionPattern.containsMatchIn(executable)) {
            return Result.failure(IllegalArgumentException("Shell metacharacters are disallowed in executable name."))
        }
        for (arg in args) {
            if (arg.contains('\u0000')) {
                return Result.failure(IllegalArgumentException("Null bytes are disallowed in arguments."))
            }
        }
        return Result.success(args)
    }

    fun classifyCommand(args: List<String>): CommandPermissionClass {
        if (args.isEmpty()) return CommandPermissionClass.DESTRUCTIVE_SYSTEM
        val unwrappedTokens = if (
            args.size >= 3 &&
            (File(args[0]).name.lowercase() == "sh" || File(args[0]).name.lowercase() == "bash") &&
            (args[1] == "-c" || args[1] == "-lc")
        ) {
            args[2].trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        } else if (args.size == 1 && args[0].contains(" ")) {
            args[0].trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        } else {
            args
        }
        if (unwrappedTokens.isEmpty()) return CommandPermissionClass.DESTRUCTIVE_SYSTEM
        val bin = File(unwrappedTokens.first()).name.lowercase()
        val joined = unwrappedTokens.joinToString(" ").lowercase()

        if (bin in destructiveCommandTokens ||
            joined.contains("rm -rf") ||
            joined.contains("git reset --hard") ||
            joined.contains("git push --force") ||
            joined.contains("git clean -fd")
        ) {
            return CommandPermissionClass.DESTRUCTIVE_SYSTEM
        }
        if (bin == "git") {
            val sub = unwrappedTokens.getOrNull(1)?.lowercase() ?: ""
            return when (sub) {
                "status", "log", "diff", "branch", "show", "rev-parse" -> CommandPermissionClass.READ_ONLY
                "fetch", "pull", "push", "clone" -> CommandPermissionClass.NETWORK_CAPABLE
                "commit", "checkout", "switch", "worktree", "add", "merge" -> CommandPermissionClass.WORKSPACE_WRITE
                else -> CommandPermissionClass.WORKSPACE_WRITE
            }
        }
        val hasShellChainOrRedirect = joined.contains("&&") ||
            joined.contains("||") ||
            joined.contains(";") ||
            joined.contains(">")
        if (bin in readOnlyCommandTokens && !hasShellChainOrRedirect) return CommandPermissionClass.READ_ONLY
        if (bin in buildTestCommandTokens) return CommandPermissionClass.BUILD_TEST
        if (bin in networkCommandTokens) return CommandPermissionClass.NETWORK_CAPABLE
        return CommandPermissionClass.WORKSPACE_WRITE
    }

    fun isSafeWebUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }
}
