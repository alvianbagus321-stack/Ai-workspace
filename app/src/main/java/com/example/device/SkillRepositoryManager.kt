package com.example.device

import com.example.core.database.AgentSkillEntity
import com.example.core.database.NexaRepository
import com.example.core.model.SkillSourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Manages the shared cross-agent Skill Library (`SKILL.md` / Markdown / JSON specs).
 *
 * Security & Google Play Policy Invariants:
 * - Downloads strictly declarative text/Markdown/JSON skill instructions over HTTPS only.
 * - Never downloads or executes `.dex`, `.jar`, `.so`, `.apk`, or binary executables (zero DCL).
 * - Enforces SSRF protection blocking loopback, private LAN, and link-local addresses.
 * - Mirrors every installed skill into `filesDir/nexa_shared_skills/<slug>.md` so every agent
 *   and team can read and reuse downloaded skills together.
 */
class SkillRepositoryManager(
    private val repository: NexaRepository,
    private val sharedSkillsRoot: File
) {
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    companion object {
        const val MAX_SKILL_BYTES = 512 * 1024 // 512 KB declarative spec limit

        private val BLOCKED_EXTENSIONS = setOf(
            ".apk", ".dex", ".jar", ".so", ".elf", ".exe", ".bin", ".zip", ".tar", ".gz", ".dmg"
        )

        private val ALLOWED_CONTENT_PREFIXES = listOf(
            "text/", "application/json", "application/yaml", "application/x-yaml", "application/markdown"
        )

        /**
         * Pure, unit-testable HTTPS URL validation and GitHub blob -> raw normalization.
         */
        fun validateAndNormalizeUrl(rawUrl: String): Result<String> {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) {
                return Result.failure(IllegalArgumentException("Skill URL cannot be empty."))
            }
            val parsed = runCatching { URI(trimmed) }.getOrElse {
                return Result.failure(IllegalArgumentException("Malformed skill URL: ${it.message}"))
            }
            if (!parsed.scheme.equals("https", ignoreCase = true)) {
                return Result.failure(IllegalArgumentException("Only HTTPS URLs are allowed for agent skill downloads."))
            }
            val host = parsed.host?.lowercase()?.trim()
            if (host.isNullOrBlank()) {
                return Result.failure(IllegalArgumentException("Skill URL is missing a valid host."))
            }
            if (isBlockedHostLiteral(host)) {
                return Result.failure(IllegalArgumentException("Blocked local/private host '$host' (SSRF protection)."))
            }

            val pathLower = (parsed.path ?: "").lowercase()
            if (BLOCKED_EXTENSIONS.any { pathLower.endsWith(it) }) {
                return Result.failure(
                    IllegalArgumentException("Executable or binary archives cannot be downloaded as skills (declarative Markdown/JSON only).")
                )
            }

            // Convert github.com/<owner>/<repo>/blob/<branch>/<path> -> raw.githubusercontent.com/<owner>/<repo>/<branch>/<path>
            val normalized = if (host == "github.com" && parsed.path != null) {
                val segments = parsed.path.split("/").filter { it.isNotBlank() }
                if (segments.size >= 5 && segments[2] == "blob") {
                    val owner = segments[0]
                    val repo = segments[1]
                    val branchAndPath = segments.drop(3).joinToString("/")
                    "https://raw.githubusercontent.com/$owner/$repo/$branchAndPath"
                } else {
                    trimmed
                }
            } else {
                trimmed
            }

            return Result.success(normalized)
        }

        internal fun isBlockedHostLiteral(host: String): Boolean {
            val clean = host.trim().lowercase().removePrefix("[").removeSuffix("]")
            if (clean == "localhost" ||
                clean.endsWith(".localhost") ||
                clean.endsWith(".local") ||
                clean.endsWith(".internal") ||
                clean == "::1" ||
                clean == "0.0.0.0"
            ) {
                return true
            }
            // Literal IPv4 private/loopback/link-local ranges
            val ipv4Regex = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
            val match = ipv4Regex.matchEntire(clean)
            if (match != null) {
                val a = match.groupValues[1].toIntOrNull() ?: return true
                val b = match.groupValues[2].toIntOrNull() ?: return true
                if (a == 127 || a == 10 || a == 0) return true
                if (a == 169 && b == 254) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
            }
            // IPv6 unique local / link-local
            if (clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80:")) {
                return true
            }
            return false
        }

        fun slugify(name: String): String =
            name.lowercase()
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
                .ifBlank { "skill-${UUID.randomUUID().toString().take(6)}" }

        fun parseMetadataFromMarkdown(content: String, fallbackName: String): Pair<String, String> {
            val lines = content.lines()
            var name: String? = null
            var description: String? = null

            // Check optional YAML frontmatter (`---` ... `---`)
            if (lines.firstOrNull()?.trim() == "---") {
                for (line in lines.drop(1)) {
                    val trimmed = line.trim()
                    if (trimmed == "---") break
                    if (trimmed.startsWith("name:", ignoreCase = true) && name == null) {
                        name = trimmed.substringAfter(":").trim().trim('"', '\'')
                    } else if (trimmed.startsWith("description:", ignoreCase = true) && description == null) {
                        description = trimmed.substringAfter(":").trim().trim('"', '\'')
                    }
                }
            }

            if (name.isNullOrBlank()) {
                val heading = lines.firstOrNull { it.trim().startsWith("# ") }
                    ?.trim()?.removePrefix("# ")?.trim()
                if (!heading.isNullOrBlank()) name = heading
            }

            if (description.isNullOrBlank()) {
                val bodyLine = lines.firstOrNull { line ->
                    val t = line.trim()
                    t.isNotBlank() && !t.startsWith("#") && !t.startsWith("---") && !t.startsWith("name:") && !t.startsWith("description:")
                }
                description = bodyLine?.trim()?.take(180) ?: "Shared declarative agent skill."
            }

            return (name?.take(64) ?: fallbackName) to description.take(200)
        }
    }

    suspend fun downloadAndInstallSkill(
        rawUrl: String,
        optionalName: String? = null,
        category: String = "Downloaded",
        installedByAgent: String? = null,
        sharedWithAllAgents: Boolean = true
    ): Result<AgentSkillEntity> = withContext(Dispatchers.IO) {
        val normalizedRes = validateAndNormalizeUrl(rawUrl)
        if (normalizedRes.isFailure) return@withContext Result.failure(normalizedRes.exceptionOrNull()!!)
        val finalUrl = normalizedRes.getOrThrow()

        // DNS-level SSRF guard before opening socket
        val uri = URI(finalUrl)
        val resolvedAddresses = runCatching { InetAddress.getAllByName(uri.host) }.getOrElse {
            return@withContext Result.failure(IllegalStateException("Could not resolve host '${uri.host}': ${it.message}"))
        }
        if (resolvedAddresses.any {
                it.isLoopbackAddress || it.isSiteLocalAddress || it.isLinkLocalAddress || it.isAnyLocalAddress
            }
        ) {
            return@withContext Result.failure(SecurityException("Resolved IP for '${uri.host}' points to a private/local address (blocked)."))
        }

        val request = Request.Builder()
            .url(finalUrl)
            .header("User-Agent", "NexaAgentHub/1.0 (DeclarativeSkillClient)")
            .header("Accept", "text/markdown, text/plain, application/json;q=0.9")
            .get()
            .build()

        val bodyText = try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    val loc = response.header("Location").orEmpty()
                    return@withContext Result.failure(
                        IllegalStateException("Redirect blocked for security (${response.code}). Use direct raw HTTPS URL: $loc")
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Failed to download skill: HTTP ${response.code} ${response.message}")
                    )
                }
                val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                if (contentType.isNotBlank() && ALLOWED_CONTENT_PREFIXES.none { contentType.startsWith(it) }) {
                    return@withContext Result.failure(
                        SecurityException("Unsupported skill Content-Type '$contentType'. Only Markdown/text/JSON declarative skills are permitted.")
                    )
                }
                val bytes = response.body?.bytes() ?: ByteArray(0)
                if (bytes.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Downloaded skill file is empty."))
                }
                if (bytes.size > MAX_SKILL_BYTES) {
                    return@withContext Result.failure(
                        IllegalStateException("Skill exceeds maximum 512 KB size limit (${bytes.size} bytes).")
                    )
                }
                bytes.toString(Charsets.UTF_8)
            }
        } catch (e: Exception) {
            return@withContext Result.failure(IllegalStateException("Network error downloading skill: ${e.message}"))
        }

        val fallbackName = optionalName?.takeIf { it.isNotBlank() }
            ?: uri.path?.substringAfterLast("/")?.removeSuffix(".md")?.removeSuffix(".txt")?.ifBlank { null }
            ?: "Downloaded Skill"
        val (parsedName, parsedDescription) = parseMetadataFromMarkdown(bodyText, fallbackName)
        val effectiveName = optionalName?.takeIf { it.isNotBlank() } ?: parsedName
        val slug = slugify(effectiveName)
        val mirrorFile = writeMirrorFile(slug, bodyText)

        val existing = repository.getSkillBySlug(slug)
        val entity = AgentSkillEntity(
            id = existing?.id ?: "skl_${UUID.randomUUID().toString().take(8)}",
            name = effectiveName,
            slug = slug,
            description = parsedDescription,
            category = category.ifBlank { "Downloaded" },
            contentMarkdown = bodyText,
            sourceType = SkillSourceType.DOWNLOADED_URL.name,
            sourceUrl = finalUrl,
            localFilePath = mirrorFile.canonicalPath,
            installedByAgent = installedByAgent,
            sharedWithAllAgents = sharedWithAllAgents,
            enabled = true,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        repository.upsertSkill(entity)
        Result.success(entity)
    }

    suspend fun saveCustomSkill(
        name: String,
        category: String,
        description: String,
        contentMarkdown: String,
        sharedWithAllAgents: Boolean = true
    ): Result<AgentSkillEntity> = withContext(Dispatchers.IO) {
        if (name.isBlank() || contentMarkdown.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Skill name and Markdown instructions are required."))
        }
        val slug = slugify(name)
        val mirrorFile = writeMirrorFile(slug, contentMarkdown)
        val entity = AgentSkillEntity(
            id = "skl_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            slug = slug,
            description = description.trim().ifBlank { parseMetadataFromMarkdown(contentMarkdown, name).second },
            category = category.trim().ifBlank { "Custom" },
            contentMarkdown = contentMarkdown.trim(),
            sourceType = SkillSourceType.CUSTOM.name,
            sourceUrl = null,
            localFilePath = mirrorFile.canonicalPath,
            installedByAgent = null,
            sharedWithAllAgents = sharedWithAllAgents,
            enabled = true
        )
        repository.upsertSkill(entity)
        Result.success(entity)
    }

    suspend fun deleteSkillAndMirror(skill: AgentSkillEntity) = withContext(Dispatchers.IO) {
        skill.localFilePath?.let { path ->
            runCatching {
                val f = File(path)
                if (f.canonicalPath.startsWith(sharedSkillsRoot.canonicalPath) && f.exists()) {
                    f.delete()
                }
            }
        }
        repository.deleteSkill(skill.id)
    }

    private fun writeMirrorFile(slug: String, content: String): File {
        if (!sharedSkillsRoot.exists()) sharedSkillsRoot.mkdirs()
        val file = File(sharedSkillsRoot, "$slug.md")
        file.writeText(content, Charsets.UTF_8)
        return file
    }
}
