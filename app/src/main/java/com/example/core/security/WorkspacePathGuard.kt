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
        "ls", "pwd", "cat", "head", "tail", "wc", "find", "grep", "rg", "which", "uname", "env", "stat", "file"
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
        val bin = File(args.first()).name.lowercase()
        val joined = args.joinToString(" ").lowercase()

        if (bin in destructiveCommandTokens ||
            joined.contains("rm -rf") ||
            joined.contains("git reset --hard") ||
            joined.contains("git push --force") ||
            joined.contains("git clean -fd")
        ) {
            return CommandPermissionClass.DESTRUCTIVE_SYSTEM
        }
        if (bin == "git") {
            val sub = args.getOrNull(1)?.lowercase() ?: ""
            return when (sub) {
                "status", "log", "diff", "branch", "show", "rev-parse" -> CommandPermissionClass.READ_ONLY
                "fetch", "pull", "push", "clone" -> CommandPermissionClass.NETWORK_CAPABLE
                "commit", "checkout", "switch", "worktree", "add", "merge" -> CommandPermissionClass.WORKSPACE_WRITE
                else -> CommandPermissionClass.WORKSPACE_WRITE
            }
        }
        if (bin in readOnlyCommandTokens) return CommandPermissionClass.READ_ONLY
        if (bin in buildTestCommandTokens) return CommandPermissionClass.BUILD_TEST
        if (bin in networkCommandTokens) return CommandPermissionClass.NETWORK_CAPABLE
        return CommandPermissionClass.WORKSPACE_WRITE
    }

    fun isSafeWebUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }
}
