package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM workspaces WHERE archived = 0 ORDER BY updatedAt DESC")
    fun observeActiveWorkspaces(): Flow<List<WorkspaceEntity>>

    @Query("SELECT * FROM workspaces ORDER BY updatedAt DESC")
    fun observeAllWorkspaces(): Flow<List<WorkspaceEntity>>

    @Query("SELECT * FROM workspaces WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WorkspaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(workspace: WorkspaceEntity)

    @Query("UPDATE workspaces SET archived = :archived, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM workspaces WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface RuntimeDao {
    @Query("SELECT * FROM agent_runtimes ORDER BY displayName ASC")
    fun observeRuntimes(): Flow<List<AgentRuntimeEntity>>

    @Query("SELECT * FROM agent_runtimes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AgentRuntimeEntity?

    @Query("SELECT * FROM agent_runtimes")
    suspend fun getAll(): List<AgentRuntimeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(runtime: AgentRuntimeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(runtimes: List<AgentRuntimeEntity>)

    @Query("SELECT * FROM auth_profiles WHERE runtimeId = :runtimeId ORDER BY updatedAt DESC")
    fun observeProfilesForRuntime(runtimeId: String): Flow<List<AuthProfileEntity>>

    @Query("SELECT * FROM auth_profiles ORDER BY updatedAt DESC")
    fun observeAllProfiles(): Flow<List<AuthProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: AuthProfileEntity)

    @Query("DELETE FROM auth_profiles WHERE id = :id")
    suspend fun deleteProfile(id: String)
}

@Dao
interface TeamAndAgentDao {
    @Query("SELECT * FROM agent_teams ORDER BY isTemplate ASC, createdAt DESC")
    fun observeTeams(): Flow<List<AgentTeamEntity>>

    @Query("SELECT * FROM agent_teams WHERE id = :id LIMIT 1")
    suspend fun getTeamById(id: String): AgentTeamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTeam(team: AgentTeamEntity)

    @Query("DELETE FROM agent_teams WHERE id = :id")
    suspend fun deleteTeam(id: String)

    @Query("SELECT * FROM agents ORDER BY role ASC, name ASC")
    fun observeAllAgents(): Flow<List<AgentEntity>>

    @Query("SELECT * FROM agents WHERE teamId = :teamId ORDER BY role ASC, name ASC")
    fun observeAgentsByTeam(teamId: String): Flow<List<AgentEntity>>

    @Query("SELECT * FROM agents WHERE teamId = :teamId")
    suspend fun getAgentsByTeam(teamId: String): List<AgentEntity>

    @Query("SELECT * FROM agents WHERE id = :id LIMIT 1")
    suspend fun getAgentById(id: String): AgentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAgent(agent: AgentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAgents(agents: List<AgentEntity>)

    @Query("UPDATE agents SET status = :status, lastActivitySummary = :summary, currentTaskId = :taskId WHERE id = :id")
    suspend fun updateAgentStatus(id: String, status: String, summary: String, taskId: String?)

    @Query("UPDATE agents SET status = 'STOPPED', lastActivitySummary = 'Stopped by user', currentTaskId = NULL WHERE status IN ('RUNNING', 'PLANNING', 'WAITING_APPROVAL')")
    suspend fun markAllActiveAgentsStopped()

    @Query("DELETE FROM agents WHERE id = :id")
    suspend fun deleteAgent(id: String)

    @Query("DELETE FROM agents WHERE teamId = :teamId")
    suspend fun deleteAgentsByTeam(teamId: String)
}

@Dao
interface OrchestrationDao {
    @Query("SELECT * FROM tasks WHERE workspaceId = :workspaceId ORDER BY updatedAt DESC")
    fun observeTasksForWorkspace(workspaceId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY updatedAt DESC")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE workspaceId = :workspaceId")
    suspend fun getTasksForWorkspace(workspaceId: String): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: String): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("UPDATE tasks SET status = 'CANCELLED', updatedAt = :now WHERE status IN ('RUNNING', 'ASSIGNED', 'WAITING')")
    suspend fun cancelAllActiveTasks(now: Long = System.currentTimeMillis())

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: String)

    @Query("DELETE FROM tasks WHERE workspaceId = :workspaceId")
    suspend fun deleteTasksForWorkspace(workspaceId: String)

    @Query("SELECT * FROM chat_sessions WHERE workspaceId = :workspaceId ORDER BY updatedAt DESC")
    fun observeSessionsForWorkspace(workspaceId: String): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions WHERE workspaceId = :workspaceId ORDER BY updatedAt DESC")
    suspend fun getSessionsForWorkspace(workspaceId: String): List<ChatSessionEntity>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatSession(session: ChatSessionEntity)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteChatSession(sessionId: String)

    @Query("DELETE FROM chat_sessions WHERE workspaceId = :workspaceId")
    suspend fun deleteChatSessionsForWorkspace(workspaceId: String)

    @Query("SELECT * FROM agent_messages WHERE workspaceId = :workspaceId ORDER BY timestamp ASC")
    fun observeMessagesForWorkspace(workspaceId: String): Flow<List<AgentMessageEntity>>

    @Query("SELECT * FROM agent_messages WHERE workspaceId = :workspaceId AND sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeMessagesForSession(workspaceId: String, sessionId: String): Flow<List<AgentMessageEntity>>

    @Query("SELECT * FROM agent_messages WHERE workspaceId = :workspaceId AND sessionId = :sessionId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessagesForSession(workspaceId: String, sessionId: String, limit: Int = 20): List<AgentMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: AgentMessageEntity)

    @Query("DELETE FROM agent_messages WHERE workspaceId = :workspaceId AND sessionId = :sessionId")
    suspend fun deleteMessagesForSession(workspaceId: String, sessionId: String)

    @Query("DELETE FROM agent_messages WHERE workspaceId = :workspaceId")
    suspend fun deleteMessagesForWorkspace(workspaceId: String)

    @Query("SELECT * FROM approval_requests ORDER BY createdAt DESC")
    fun observeAllApprovals(): Flow<List<ApprovalRequestEntity>>

    @Query("SELECT * FROM approval_requests WHERE status = 'PENDING' ORDER BY createdAt ASC")
    fun observePendingApprovals(): Flow<List<ApprovalRequestEntity>>

    @Query("SELECT * FROM approval_requests WHERE id = :id LIMIT 1")
    suspend fun getApprovalById(id: String): ApprovalRequestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertApproval(approval: ApprovalRequestEntity)

    @Query("UPDATE approval_requests SET status = :status, resolvedAt = :resolvedAt WHERE id = :id")
    suspend fun resolveApproval(id: String, status: String, resolvedAt: Long = System.currentTimeMillis())

    @Query("UPDATE approval_requests SET status = 'STOPPED', resolvedAt = :now WHERE status = 'PENDING'")
    suspend fun cancelAllPendingApprovals(now: Long = System.currentTimeMillis())

    @Query("SELECT * FROM execution_events ORDER BY timestamp DESC LIMIT 200")
    fun observeRecentEvents(): Flow<List<ExecutionEventEntity>>

    @Query("SELECT * FROM execution_events WHERE workspaceId = :workspaceId ORDER BY timestamp DESC LIMIT 150")
    fun observeWorkspaceEvents(workspaceId: String): Flow<List<ExecutionEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: ExecutionEventEntity)

    @Query("SELECT * FROM artifacts WHERE workspaceId = :workspaceId ORDER BY createdAt DESC")
    fun observeWorkspaceArtifacts(workspaceId: String): Flow<List<ArtifactEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArtifact(artifact: ArtifactEntity)

    @Query("DELETE FROM artifacts WHERE id = :id")
    suspend fun deleteArtifact(id: String)
}

@Dao
interface SkillAndPromptDao {
    @Query("SELECT * FROM agent_skills ORDER BY updatedAt DESC")
    fun observeAllSkills(): Flow<List<AgentSkillEntity>>

    @Query("SELECT * FROM agent_skills WHERE enabled = 1 AND sharedWithAllAgents = 1 ORDER BY updatedAt DESC")
    fun observeEnabledSharedSkills(): Flow<List<AgentSkillEntity>>

    @Query("SELECT * FROM agent_skills WHERE enabled = 1 AND sharedWithAllAgents = 1 ORDER BY updatedAt DESC")
    suspend fun getEnabledSharedSkills(): List<AgentSkillEntity>

    @Query("SELECT * FROM agent_skills")
    suspend fun getAllSkills(): List<AgentSkillEntity>

    @Query("SELECT * FROM agent_skills WHERE id = :id LIMIT 1")
    suspend fun getSkillById(id: String): AgentSkillEntity?

    @Query("SELECT * FROM agent_skills WHERE slug = :slug LIMIT 1")
    suspend fun getSkillBySlug(slug: String): AgentSkillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSkill(skill: AgentSkillEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSkills(skills: List<AgentSkillEntity>)

    @Query("UPDATE agent_skills SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setSkillEnabled(id: String, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE agent_skills SET sharedWithAllAgents = :shared, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setSkillShared(id: String, shared: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM agent_skills WHERE id = :id")
    suspend fun deleteSkill(id: String)

    @Query("SELECT * FROM prompt_instructions ORDER BY priority ASC, updatedAt DESC")
    fun observeAllPromptInstructions(): Flow<List<PromptInstructionEntity>>

    @Query("SELECT * FROM prompt_instructions WHERE enabled = 1 ORDER BY priority ASC, updatedAt DESC")
    suspend fun getEnabledPromptInstructions(): List<PromptInstructionEntity>

    @Query("SELECT * FROM prompt_instructions")
    suspend fun getAllPromptInstructions(): List<PromptInstructionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPromptInstruction(instruction: PromptInstructionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPromptInstructions(instructions: List<PromptInstructionEntity>)

    @Query("UPDATE prompt_instructions SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPromptEnabled(id: String, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE prompt_instructions SET sharedWithAllAgents = :shared, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPromptShared(id: String, shared: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM prompt_instructions WHERE id = :id")
    suspend fun deletePromptInstruction(id: String)

    // External CLI Tools (Remotion, Rea, FFmpeg, custom Termux binaries)
    @Query("SELECT * FROM external_tools ORDER BY updatedAt DESC")
    fun observeAllExternalTools(): Flow<List<ExternalToolEntity>>

    @Query("SELECT * FROM external_tools WHERE enabled = 1 AND sharedWithAllAgents = 1 ORDER BY name ASC")
    suspend fun getEnabledSharedExternalTools(): List<ExternalToolEntity>

    @Query("SELECT * FROM external_tools")
    suspend fun getAllExternalTools(): List<ExternalToolEntity>

    @Query("SELECT * FROM external_tools WHERE slug = :slug LIMIT 1")
    suspend fun getExternalToolBySlug(slug: String): ExternalToolEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExternalTool(tool: ExternalToolEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExternalTools(tools: List<ExternalToolEntity>)

    @Query("UPDATE external_tools SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setExternalToolEnabled(id: String, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE external_tools SET sharedWithAllAgents = :shared, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setExternalToolShared(id: String, shared: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE external_tools SET installedInTermux = :installed, detectedPath = :path, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateExternalToolProbe(id: String, installed: Boolean, path: String?, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM external_tools WHERE id = :id")
    suspend fun deleteExternalTool(id: String)
}

@Dao
interface CustomEndpointDao {
    @Query("SELECT * FROM custom_endpoints ORDER BY isDefault DESC, updatedAt DESC")
    fun observeAllEndpoints(): Flow<List<CustomEndpointEntity>>

    @Query("SELECT * FROM custom_endpoints ORDER BY isDefault DESC, updatedAt DESC")
    suspend fun getAllEndpoints(): List<CustomEndpointEntity>

    @Query("SELECT * FROM custom_endpoints WHERE id = :id LIMIT 1")
    suspend fun getEndpointById(id: String): CustomEndpointEntity?

    @Query("SELECT * FROM custom_endpoints WHERE enabled = 1 ORDER BY isDefault DESC, updatedAt DESC LIMIT 1")
    suspend fun getDefaultEndpoint(): CustomEndpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEndpoint(endpoint: CustomEndpointEntity)

    @Query("UPDATE custom_endpoints SET isDefault = 0")
    suspend fun clearAllDefaults()

    @Query("DELETE FROM custom_endpoints WHERE id = :id")
    suspend fun deleteEndpointById(id: String)
}

