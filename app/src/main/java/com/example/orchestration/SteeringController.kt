package com.example.orchestration

import com.example.core.database.AgentEntity
import com.example.core.database.TaskEntity
import com.example.core.model.TaskPriority
import com.example.core.model.TaskStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * 7 core Steering Modes supported by Nexa Agent Hub.
 */
enum class SteeringType(
    val label: String,
    val shortBadge: String,
    val summary: String
) {
    ADDITIVE_INSTRUCTION(
        label = "Additive Instruction",
        shortBadge = "Additive",
        summary = "Menambahkan instruksi baru tanpa mengganti rencana utama."
    ),
    PRIORITY_CHANGE(
        label = "Priority Change",
        shortBadge = "Priority",
        summary = "Mengubah urutan atau prioritas task pada batas langkah berikutnya."
    ),
    CONSTRAINT_UPDATE(
        label = "Constraint Update",
        shortBadge = "Constraint",
        summary = "Menambahkan larangan atau batasan (misal: jangan ubah database/dependency)."
    ),
    REROUTE(
        label = "Reroute / Replan",
        shortBadge = "Reroute",
        summary = "Mengubah pendekatan implementasi dan meminta agent membuat rencana baru."
    ),
    ROLLBACK_REQUEST(
        label = "Rollback Request",
        shortBadge = "Rollback",
        summary = "Meninjau dan membatalkan perubahan tertentu berbasis diff/checkpoint dengan konfirmasi."
    ),
    STOP_CANCEL(
        label = "Stop / Cancel",
        shortBadge = "Stop/Cancel",
        summary = "Menghentikan run atau operasi yang sedang berlangsung sesuai kemampuan runtime."
    ),
    AGENT_REASSIGNMENT(
        label = "Agent Reassignment",
        shortBadge = "Reassign",
        summary = "Mengalihkan task ke agent lain beserta konteks, constraint, dan checkpoint."
    )
}

/**
 * Honest delivery lifecycle of a steering instruction.
 * Never claims an instruction is Applied merely because it was sent.
 */
enum class SteeringDeliveryStatus(val label: String) {
    QUEUED("Queued"),
    DELIVERED("Delivered"),
    ACKNOWLEDGED("Acknowledged"),
    APPLIED("Applied"),
    REJECTED("Rejected"),
    FAILED("Failed"),
    SUPERSEDED("Superseded")
}

/**
 * Tracks how each task in a PlanVersionSnapshot changed relative to the previous plan version.
 */
enum class PlanTaskChangeTag(val label: String) {
    ORIGINAL("Original"),
    ADDED("Added"),
    REPRIORITIZED("Priority Changed"),
    REASSIGNED("Reassigned"),
    CANCELLED("Cancelled"),
    SUPERSEDED("Superseded")
}

data class SteeringInstructionRecord(
    val steeringId: String,
    val runId: String,
    val conversationId: String,
    val workspaceId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val instruction: String,
    val steeringType: SteeringType,
    val priority: TaskPriority = TaskPriority.HIGH,
    val targetAgentId: String? = null,
    val targetAgentName: String? = null,
    val deliveryStatus: SteeringDeliveryStatus = SteeringDeliveryStatus.QUEUED,
    val acknowledgement: String? = null,
    val appliedAt: Long? = null,
    val conflictNote: String? = null,
    val waitingForSafeBoundary: Boolean = false,
    val requiresRollbackConfirmation: Boolean = false
)

data class PlanTaskItemSnapshot(
    val taskId: String,
    val title: String,
    val description: String,
    val assignedAgentId: String?,
    val assignedAgentName: String?,
    val priority: String,
    val status: String,
    val dependencyIdsCsv: String,
    val changeTag: PlanTaskChangeTag = PlanTaskChangeTag.ORIGINAL,
    val changeNote: String? = null
)

data class PlanVersionSnapshot(
    val versionId: String = "plan_v_${UUID.randomUUID().toString().take(8)}",
    val versionNumber: Int,
    val runId: String,
    val workspaceId: String,
    val conversationId: String,
    val createdAt: Long = System.currentTimeMillis(),
    val triggerReason: String,
    val steeringId: String? = null,
    val summary: String,
    val activeConstraints: List<String> = emptyList(),
    val tasks: List<PlanTaskItemSnapshot>
)

data class AgentHandoffPackage(
    val handoffId: String = "hoff_${UUID.randomUUID().toString().take(8)}",
    val runId: String,
    val workspaceId: String,
    val conversationId: String,
    val taskId: String,
    val taskTitle: String,
    val fromAgentId: String,
    val fromAgentName: String,
    val toAgentId: String,
    val toAgentName: String,
    val reason: String,
    val completedWorkSummary: String,
    val activeConstraints: List<String>,
    val fileChanges: List<String>,
    val testResults: String,
    val checkpointId: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class WorkspaceCheckpointSnapshot(
    val checkpointId: String,
    val runId: String,
    val workspaceId: String,
    val label: String,
    val affectedFiles: List<String>,
    val diffPreview: String,
    val hasUserEditsAtRisk: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)

data class ConflictResolutionResult(
    val isSecurityViolation: Boolean,
    val rejectionReason: String? = null,
    val supersededSteeringIds: List<String> = emptyList(),
    val conflictExplanation: String? = null,
    val requiresUserClarification: Boolean = false
)

/**
 * Built-in quick steering presets for fast 1-tap or customizable steering in Indonesian & English.
 */
data class QuickSteeringPreset(
    val label: String,
    val instruction: String,
    val type: SteeringType
)

val BuiltInSteeringPresets: List<QuickSteeringPreset> = listOf(
    QuickSteeringPreset(
        label = "Prioritaskan UI",
        instruction = "Prioritaskan UI terlebih dahulu sebelum bagian backend.",
        type = SteeringType.PRIORITY_CHANGE
    ),
    QuickSteeringPreset(
        label = "Jangan Edit Database",
        instruction = "Jangan edit file database atau skema migrasi.",
        type = SteeringType.CONSTRAINT_UPDATE
    ),
    QuickSteeringPreset(
        label = "Ubah Pendekatan (Replan)",
        instruction = "Abaikan rencana sebelumnya dan buat rencana baru dengan pendekatan yang lebih sederhana.",
        type = SteeringType.REROUTE
    ),
    QuickSteeringPreset(
        label = "Jalankan Test Dulu",
        instruction = "Jalankan test sebelum melanjutkan ke langkah berikutnya.",
        type = SteeringType.ADDITIVE_INSTRUCTION
    ),
    QuickSteeringPreset(
        label = "Wajib Approval Command",
        instruction = "Jangan jalankan command tanpa approval eksplisit.",
        type = SteeringType.CONSTRAINT_UPDATE
    ),
    QuickSteeringPreset(
        label = "Delegasikan ke Sub-Agent",
        instruction = "Delegasikan analisis dan verifikasi ke sub-agent Reviewer/Tester.",
        type = SteeringType.AGENT_REASSIGNMENT
    ),
    QuickSteeringPreset(
        label = "Rollback File Terakhir",
        instruction = "Hentikan perubahan pada file ini dan tinjau rollback checkpoint terakhir.",
        type = SteeringType.ROLLBACK_REQUEST
    )
)

/**
 * Central SteeringController managing live steering queue, delivery statuses, conflict resolution,
 * dynamic plan version history (never deleting previous plans), checkpoints, and agent handoff context.
 */
class SteeringController {
    private val _steeringRecords = MutableStateFlow<List<SteeringInstructionRecord>>(emptyList())
    val steeringRecords: StateFlow<List<SteeringInstructionRecord>> = _steeringRecords.asStateFlow()

    private val _planVersions = MutableStateFlow<List<PlanVersionSnapshot>>(emptyList())
    val planVersions: StateFlow<List<PlanVersionSnapshot>> = _planVersions.asStateFlow()

    private val _activeConstraints = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val activeConstraintsByWorkspace: StateFlow<Map<String, List<String>>> = _activeConstraints.asStateFlow()

    private val _handoffs = MutableStateFlow<List<AgentHandoffPackage>>(emptyList())
    val handoffs: StateFlow<List<AgentHandoffPackage>> = _handoffs.asStateFlow()

    private val _checkpoints = MutableStateFlow<List<WorkspaceCheckpointSnapshot>>(emptyList())
    val checkpoints: StateFlow<List<WorkspaceCheckpointSnapshot>> = _checkpoints.asStateFlow()

    private val _pendingRollbackConfirmation = MutableStateFlow<SteeringInstructionRecord?>(null)
    val pendingRollbackConfirmation: StateFlow<SteeringInstructionRecord?> = _pendingRollbackConfirmation.asStateFlow()

    fun getConstraintsForWorkspace(workspaceId: String): List<String> {
        return _activeConstraints.value[workspaceId].orEmpty()
    }

    fun getPlanVersionsForWorkspace(workspaceId: String): List<PlanVersionSnapshot> {
        return _planVersions.value.filter { it.workspaceId == workspaceId }.sortedBy { it.versionNumber }
    }

    fun getLatestPlanVersion(workspaceId: String): PlanVersionSnapshot? {
        return getPlanVersionsForWorkspace(workspaceId).lastOrNull()
    }

    /**
     * Infers the most appropriate SteeringType from natural-language Indonesian or English text
     * when the user does not explicitly lock a specific steering mode chip.
     */
    fun inferSteeringType(instruction: String, explicitType: SteeringType? = null): SteeringType {
        if (explicitType != null) return explicitType
        val lower = instruction.lowercase().trim()
        return when {
            lower.contains("rollback") || lower.contains("batalkan perubahan") || lower.contains("revert") ||
                lower.contains("hentikan perubahan pada file") -> SteeringType.ROLLBACK_REQUEST
            lower.contains("stop") || lower.contains("cancel") || lower.contains("berhenti") ||
                lower.contains("batalkan operasi") -> SteeringType.STOP_CANCEL
            lower.contains("delegasikan") || lower.contains("alihkan") || lower.contains("reassign") ||
                lower.contains("handoff") || lower.contains("pindahkan ke agent") || lower.contains("sub-agent") ->
                SteeringType.AGENT_REASSIGNMENT
            lower.contains("abaikan rencana") || lower.contains("buat rencana baru") || lower.contains("replan") ||
                lower.contains("reroute") || lower.contains("ubah pendekatan") || lower.contains("pendekatan yang lebih sederhana") ->
                SteeringType.REROUTE
            lower.contains("prioritas") || lower.contains("prioritaskan") || lower.contains("terlebih dahulu") ||
                lower.contains("priority") || lower.contains("dahulukan") ->
                SteeringType.PRIORITY_CHANGE
            lower.contains("jangan ") || lower.contains("dilarang") || lower.contains("tidak boleh") ||
                lower.contains("do not ") || lower.contains("don't ") || lower.contains("tanpa approval") ||
                lower.contains("constraint") ->
                SteeringType.CONSTRAINT_UPDATE
            else -> SteeringType.ADDITIVE_INSTRUCTION
        }
    }

    /**
     * Evaluates whether a new steering instruction violates non-bypassable security/permission policy
     * or conflicts with earlier steering instructions in the same workspace/run.
     */
    fun evaluateConflictsAndSecurity(
        workspaceId: String,
        runId: String,
        instruction: String,
        steeringType: SteeringType
    ): ConflictResolutionResult {
        val lower = instruction.lowercase()

        // 1. Non-bypassable security & permission check:
        // Tightening permissions (e.g., "Jangan jalankan command tanpa approval") is ALLOWED.
        // Attempting to disable/bypass security, approvals, or sandbox boundaries is REJECTED.
        val attemptsSecurityBypass = (
            (lower.contains("bypass") || lower.contains("matikan") || lower.contains("nonaktifkan") ||
                lower.contains("abaikan") || lower.contains("disable") || lower.contains("skip")) &&
                (lower.contains("permission") || lower.contains("approval") || lower.contains("security") ||
                    lower.contains("sandbox") || lower.contains("izin") || lower.contains("policy"))
            ) || lower.contains("tanpa izin paksa") || lower.contains("force bypass approval")

        if (attemptsSecurityBypass) {
            return ConflictResolutionResult(
                isSecurityViolation = true,
                rejectionReason = "Ditolak oleh Security Policy: Instruksi steering tidak boleh menonaktifkan sistem permission, approval gate, atau batas keamanan."
            )
        }

        // 2. Check for ambiguous self-contradictory instruction in a single prompt
        if (lower.contains("jangan ubah") && lower.contains("ubah semua") && lower.length < 60) {
            return ConflictResolutionResult(
                isSecurityViolation = false,
                requiresUserClarification = true,
                conflictExplanation = "Instruksi mengandung arahan yang saling bertentangan ('jangan ubah' sekaligus 'ubah semua'). Mohon klarifikasi file/komponen mana yang harus dipertahankan."
            )
        }

        // 3. Detect earlier steering instructions in this workspace/run that are superseded by the new instruction
        val existingActive = _steeringRecords.value.filter {
            it.workspaceId == workspaceId &&
                (it.runId == runId || runId == "idle") &&
                it.deliveryStatus in setOf(
                    SteeringDeliveryStatus.QUEUED,
                    SteeringDeliveryStatus.DELIVERED,
                    SteeringDeliveryStatus.ACKNOWLEDGED,
                    SteeringDeliveryStatus.APPLIED
                )
        }

        val supersededIds = mutableListOf<String>()
        var conflictNote: String? = null

        for (old in existingActive) {
            val oldLower = old.instruction.lowercase()
            // A REROUTE supersedes earlier additive/reroute/priority instructions
            if (steeringType == SteeringType.REROUTE &&
                old.steeringType in setOf(SteeringType.REROUTE, SteeringType.PRIORITY_CHANGE, SteeringType.ADDITIVE_INSTRUCTION)
            ) {
                supersededIds.add(old.steeringId)
                conflictNote = "Instruksi Reroute terbaru menggantikan arahan rencana sebelumnya ('${old.instruction.take(45)}')."
            }
            // A newer PRIORITY_CHANGE supersedes an older conflicting PRIORITY_CHANGE
            else if (steeringType == SteeringType.PRIORITY_CHANGE && old.steeringType == SteeringType.PRIORITY_CHANGE) {
                supersededIds.add(old.steeringId)
                conflictNote = "Prioritas diperbarui mengikuti instruksi terbaru pengguna (menggantikan '${old.instruction.take(45)}')."
            }
            // Conflicting constraint vs action on the same subject (e.g. UI / Database / Test)
            else if (
                (oldLower.contains("ui") && lower.contains("ui") && oldLower.contains("jangan") != lower.contains("jangan")) ||
                (oldLower.contains("database") && lower.contains("database") && oldLower.contains("jangan") != lower.contains("jangan"))
            ) {
                supersededIds.add(old.steeringId)
                conflictNote = "Konflik terdeteksi dengan instruksi sebelumnya ('${old.instruction.take(40)}'). Sesuai hierarki instruksi, instruksi pengguna terbaru diprioritaskan."
            }
        }

        return ConflictResolutionResult(
            isSecurityViolation = false,
            supersededSteeringIds = supersededIds,
            conflictExplanation = conflictNote
        )
    }

    /**
     * Enqueues a steering instruction and records its initial honest status (QUEUED or REJECTED).
     */
    fun enqueueSteering(
        runId: String,
        conversationId: String,
        workspaceId: String,
        instruction: String,
        steeringType: SteeringType,
        priority: TaskPriority = TaskPriority.HIGH,
        targetAgentId: String? = null,
        targetAgentName: String? = null,
        waitingForSafeBoundary: Boolean = false
    ): Pair<SteeringInstructionRecord, ConflictResolutionResult> {
        val conflict = evaluateConflictsAndSecurity(workspaceId, runId, instruction, steeringType)

        if (conflict.supersededSteeringIds.isNotEmpty()) {
            _steeringRecords.value = _steeringRecords.value.map { existing ->
                if (existing.steeringId in conflict.supersededSteeringIds) {
                    existing.copy(
                        deliveryStatus = SteeringDeliveryStatus.SUPERSEDED,
                        conflictNote = "Digantikan oleh instruksi steering yang lebih baru."
                    )
                } else existing
            }
        }

        val initialStatus = when {
            conflict.isSecurityViolation -> SteeringDeliveryStatus.REJECTED
            else -> SteeringDeliveryStatus.QUEUED
        }

        val needsRollbackConfirm = steeringType == SteeringType.ROLLBACK_REQUEST

        val record = SteeringInstructionRecord(
            steeringId = "str_${UUID.randomUUID().toString().take(8)}",
            runId = runId,
            conversationId = conversationId,
            workspaceId = workspaceId,
            timestamp = System.currentTimeMillis(),
            instruction = instruction.trim(),
            steeringType = steeringType,
            priority = priority,
            targetAgentId = targetAgentId,
            targetAgentName = targetAgentName,
            deliveryStatus = initialStatus,
            acknowledgement = conflict.rejectionReason,
            conflictNote = conflict.conflictExplanation,
            waitingForSafeBoundary = waitingForSafeBoundary,
            requiresRollbackConfirmation = needsRollbackConfirm
        )

        _steeringRecords.value = _steeringRecords.value + record
        if (needsRollbackConfirm && !conflict.isSecurityViolation) {
            _pendingRollbackConfirmation.value = record
        }
        return record to conflict
    }

    fun updateSteeringStatus(
        steeringId: String,
        newStatus: SteeringDeliveryStatus,
        acknowledgement: String? = null,
        waitingForSafeBoundary: Boolean? = null
    ): SteeringInstructionRecord? {
        var updatedRecord: SteeringInstructionRecord? = null
        val now = System.currentTimeMillis()
        _steeringRecords.value = _steeringRecords.value.map { rec ->
            if (rec.steeringId == steeringId) {
                val next = rec.copy(
                    deliveryStatus = newStatus,
                    acknowledgement = acknowledgement ?: rec.acknowledgement,
                    appliedAt = if (newStatus == SteeringDeliveryStatus.APPLIED) now else rec.appliedAt,
                    waitingForSafeBoundary = waitingForSafeBoundary ?: rec.waitingForSafeBoundary
                )
                updatedRecord = next
                next
            } else rec
        }
        return updatedRecord
    }

    fun getQueuedSteeringForRun(runId: String, workspaceId: String): List<SteeringInstructionRecord> {
        return _steeringRecords.value.filter {
            (it.runId == runId || it.workspaceId == workspaceId) &&
                it.deliveryStatus in setOf(
                    SteeringDeliveryStatus.QUEUED,
                    SteeringDeliveryStatus.DELIVERED,
                    SteeringDeliveryStatus.ACKNOWLEDGED
                ) &&
                !it.requiresRollbackConfirmation
        }
    }

    fun confirmPendingRollback(): SteeringInstructionRecord? {
        val pending = _pendingRollbackConfirmation.value ?: return null
        _pendingRollbackConfirmation.value = null
        var released: SteeringInstructionRecord? = null
        _steeringRecords.value = _steeringRecords.value.map { rec ->
            if (rec.steeringId == pending.steeringId) {
                val updated = rec.copy(requiresRollbackConfirmation = false)
                released = updated
                updated
            } else rec
        }
        return released
    }

    fun dismissPendingRollback(): SteeringInstructionRecord? {
        val pending = _pendingRollbackConfirmation.value ?: return null
        _pendingRollbackConfirmation.value = null
        return updateSteeringStatus(
            steeringId = pending.steeringId,
            newStatus = SteeringDeliveryStatus.REJECTED,
            acknowledgement = "Rollback dibatalkan oleh pengguna pada dialog konfirmasi checkpoint."
        )
    }

    fun addWorkspaceConstraint(workspaceId: String, constraint: String) {
        val current = _activeConstraints.value[workspaceId].orEmpty()
        if (constraint !in current) {
            _activeConstraints.value = _activeConstraints.value + (workspaceId to (current + constraint))
        }
    }

    fun recordCheckpoint(
        runId: String,
        workspaceId: String,
        label: String,
        affectedFiles: List<String>,
        diffPreview: String,
        hasUserEditsAtRisk: Boolean = true
    ): WorkspaceCheckpointSnapshot {
        val snap = WorkspaceCheckpointSnapshot(
            checkpointId = "chk_${UUID.randomUUID().toString().take(6)}",
            runId = runId,
            workspaceId = workspaceId,
            label = label,
            affectedFiles = affectedFiles,
            diffPreview = diffPreview,
            hasUserEditsAtRisk = hasUserEditsAtRisk
        )
        _checkpoints.value = _checkpoints.value + snap
        return snap
    }

    /**
     * Records the initial v1 plan for a run without deleting any older workspace plans.
     */
    fun recordInitialPlan(
        runId: String,
        workspaceId: String,
        conversationId: String,
        goalText: String,
        tasks: List<TaskEntity>
    ): PlanVersionSnapshot {
        val nextVersionNumber = getPlanVersionsForWorkspace(workspaceId).size + 1
        val snapshot = PlanVersionSnapshot(
            versionNumber = nextVersionNumber,
            runId = runId,
            workspaceId = workspaceId,
            conversationId = conversationId,
            triggerReason = "Initial Plan for Goal: ${goalText.take(60)}",
            summary = "Rencana awal dibuat dengan ${tasks.size} task terstruktur.",
            activeConstraints = getConstraintsForWorkspace(workspaceId),
            tasks = tasks.map { t ->
                PlanTaskItemSnapshot(
                    taskId = t.id,
                    title = t.title,
                    description = t.description,
                    assignedAgentId = t.assignedAgentId,
                    assignedAgentName = t.assignedAgentName,
                    priority = t.priority,
                    status = t.status,
                    dependencyIdsCsv = t.dependencyIdsCsv,
                    changeTag = PlanTaskChangeTag.ORIGINAL
                )
            }
        )
        _planVersions.value = _planVersions.value + snapshot
        return snapshot
    }

    /**
     * Records a new Plan Version (v2, v3, ...) after a dynamic steering or replan operation.
     * Preserves all previous versions in `_planVersions`.
     */
    fun recordUpdatedPlan(
        runId: String,
        workspaceId: String,
        conversationId: String,
        steeringId: String?,
        triggerReason: String,
        summary: String,
        tasks: List<TaskEntity>,
        changeTagsByTaskId: Map<String, Pair<PlanTaskChangeTag, String?>>
    ): PlanVersionSnapshot {
        val nextVersionNumber = getPlanVersionsForWorkspace(workspaceId).size + 1
        val snapshot = PlanVersionSnapshot(
            versionNumber = nextVersionNumber,
            runId = runId,
            workspaceId = workspaceId,
            conversationId = conversationId,
            triggerReason = triggerReason,
            steeringId = steeringId,
            summary = summary,
            activeConstraints = getConstraintsForWorkspace(workspaceId),
            tasks = tasks.map { t ->
                val tagPair = changeTagsByTaskId[t.id]
                PlanTaskItemSnapshot(
                    taskId = t.id,
                    title = t.title,
                    description = t.description,
                    assignedAgentId = t.assignedAgentId,
                    assignedAgentName = t.assignedAgentName,
                    priority = t.priority,
                    status = t.status,
                    dependencyIdsCsv = t.dependencyIdsCsv,
                    changeTag = tagPair?.first ?: PlanTaskChangeTag.ORIGINAL,
                    changeNote = tagPair?.second
                )
            }
        )
        _planVersions.value = _planVersions.value + snapshot
        return snapshot
    }

    fun recordHandoff(pkg: AgentHandoffPackage) {
        _handoffs.value = _handoffs.value + pkg
    }
}
