package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val rootPath: String,
    val safTreeUri: String? = null,
    val instructions: String = "",
    val defaultTeamId: String? = null,
    val isGitRepo: Boolean = false,
    val gitBranch: String? = null,
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_runtimes")
data class AgentRuntimeEntity(
    @PrimaryKey val id: String,
    val runtimeType: String, // RuntimeType.name
    val displayName: String,
    val executableCommand: String,
    val acpArgs: String, // space-separated verified args e.g. "acp"
    val detectedVersion: String? = null,
    val installed: Boolean = false,
    val authState: String, // AuthState.name
    val authGuidance: String,
    val supportsProfiles: Boolean = false,
    val multiProfileIsolationVerified: Boolean = false,
    val protocolType: String, // ProtocolType.name
    val supportsAcp: Boolean = true,
    val supportsSessionResume: Boolean = false,
    val supportsImageInput: Boolean = false,
    val supportsExternalMcpTools: Boolean = false,
    val statusNote: String = "",
    val customAcpScript: String = ""
)

@Entity(
    tableName = "auth_profiles",
    indices = [Index("runtimeId")]
)
data class AuthProfileEntity(
    @PrimaryKey val id: String,
    val runtimeId: String,
    val label: String,
    val isolatedConfigPath: String? = null,
    val isolationVerified: Boolean = false,
    val authState: String, // AuthState.name
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_teams")
data class AgentTeamEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val orchestrationMode: String, // OrchestrationMode.name
    val maxConcurrency: Int = 2,
    val coordinatorAgentId: String? = null,
    val isTemplate: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "agents",
    indices = [Index("teamId"), Index("runtimeId")]
)
data class AgentEntity(
    @PrimaryKey val id: String,
    val teamId: String,
    val name: String,
    val role: String, // AgentRole.name
    val runtimeId: String,
    val authProfileId: String? = null,
    val modelLabel: String = "Runtime default",
    val instructions: String = "",
    val permissionMode: String = "WORKSPACE_ONLY", // DeviceAccessMode.name
    val customEndpointId: String? = null,
    val customAcpScript: String = "",
    val status: String = "IDLE", // AgentStatus.name
    val currentTaskId: String? = null,
    val sessionId: String? = null,
    val lastActivitySummary: String = "Ready"
)

@Entity(
    tableName = "tasks",
    indices = [Index("workspaceId"), Index("assignedAgentId"), Index("status")]
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val teamId: String? = null,
    val title: String,
    val description: String,
    val priority: String = "NORMAL",
    val assignedAgentId: String? = null,
    val assignedAgentName: String? = null,
    val dependencyIdsCsv: String = "",
    val status: String = "PENDING", // TaskStatus.name
    val worktreePath: String? = null,
    val outputSummary: String = "",
    val reviewStatus: String = "NONE",
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_sessions",
    indices = [Index("workspaceId"), Index("updatedAt")]
)
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val title: String,
    val selectedAgentId: String? = null, // null = Auto Squad Coordinator
    val selectedAgentName: String = "Auto (Squad Coordinator)",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "agent_messages",
    indices = [Index("workspaceId"), Index("sessionId"), Index("taskId"), Index("timestamp")]
)
data class AgentMessageEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val sessionId: String = "session_default",
    val taskId: String? = null,
    val senderAgentId: String,
    val senderLabel: String,
    val senderRole: String,
    val recipientAgentId: String = "ALL",
    val messageType: String, // MessageType.name
    val content: String,
    val artifactRefsCsv: String = "",
    val deliveryStatus: String = "DELIVERED",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "approval_requests",
    indices = [Index("workspaceId"), Index("status"), Index("createdAt")]
)
data class ApprovalRequestEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val taskId: String? = null,
    val agentId: String,
    val agentName: String,
    val toolCallId: String,
    val toolId: String,
    val actionSummary: String,
    val affectedScope: String,
    val riskTier: String, // RiskTier.name
    val reversible: Boolean,
    val dataLeavesDevice: Boolean,
    val expectedOutcome: String,
    val argumentsJson: String = "{}",
    val status: String = "PENDING", // PENDING, APPROVED_ONCE, APPROVED_FOR_TASK, DENIED, STOPPED
    val createdAt: Long = System.currentTimeMillis(),
    val resolvedAt: Long? = null
)

@Entity(
    tableName = "execution_events",
    indices = [Index("workspaceId"), Index("timestamp")]
)
data class ExecutionEventEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val agentId: String? = null,
    val agentName: String? = null,
    val toolCallId: String? = null,
    val toolId: String? = null,
    val eventType: String,
    val riskTier: String? = null,
    val title: String,
    val detail: String,
    val exitCode: Int? = null,
    val durationMs: Long? = null,
    val status: String,
    val verificationNote: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "artifacts",
    indices = [Index("workspaceId"), Index("taskId")]
)
data class ArtifactEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val taskId: String? = null,
    val agentId: String? = null,
    val type: String, // FILE_DIFF, SCREENSHOT, COMMAND_LOG, PLAN, REPORT
    val label: String,
    val pathOrUri: String,
    val summary: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "agent_skills",
    indices = [Index("slug"), Index("enabled"), Index("sharedWithAllAgents")]
)
data class AgentSkillEntity(
    @PrimaryKey val id: String,
    val name: String,
    val slug: String,
    val description: String,
    val category: String = "General",
    val contentMarkdown: String,
    val sourceType: String = "CUSTOM", // SkillSourceType.name: BUILT_IN, CUSTOM, DOWNLOADED_URL
    val sourceUrl: String? = null,
    val localFilePath: String? = null,
    val installedByAgent: String? = null,
    val sharedWithAllAgents: Boolean = true,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "prompt_instructions",
    indices = [Index("scope"), Index("enabled")]
)
data class PromptInstructionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val scope: String = "GLOBAL", // PromptScope.name: GLOBAL, TEAM, WORKSPACE
    val targetId: String? = null,
    val content: String,
    val priority: Int = 1,
    val sharedWithAllAgents: Boolean = true,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "external_tools",
    indices = [Index("slug"), Index("enabled"), Index("sharedWithAllAgents")]
)
data class ExternalToolEntity(
    @PrimaryKey val id: String,
    val name: String,
    val slug: String,
    val category: String = "CLI Tool",
    val binaryCommand: String,
    val defaultArgs: String = "",
    val installCommand: String = "",
    val skillUrl: String? = null,
    val description: String = "",
    val installedInTermux: Boolean = false,
    val detectedPath: String? = null,
    val installedByAgent: String? = null,
    val transportType: String = "STDIO", // REMOTE_OAUTH, REMOTE_HTTP, MCP_TUNNEL, STDIO
    val endpointUrl: String? = null,
    val oauthStatus: String = "NONE", // NONE, PENDING, CONNECTED, EXPIRED, ERROR
    val oauthAccountLabel: String? = null,
    val discoveredToolsCsv: String = "",
    val sharedWithAllAgents: Boolean = true,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_endpoints")
data class CustomEndpointEntity(
    @PrimaryKey val id: String,
    val name: String,
    val providerFormat: String = "OPENAI_COMPATIBLE", // ApiProviderFormat.name
    val baseUrl: String,
    val defaultModel: String = "",
    val apiKeyPreview: String = "",
    val customHeadersJson: String = "{}",
    val isDefault: Boolean = false,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

