package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.NexaDatabase
import com.example.core.database.NexaRepository
import com.example.core.model.AuthState
import com.example.core.model.DeviceAccessMode
import com.example.core.model.ToolCallRequest
import com.example.core.model.ToolCallStatus
import com.example.core.security.KeystoreSecretManager
import com.example.device.AndroidIntentController
import com.example.device.DevicePermissionPolicy
import com.example.device.DeviceToolBroker
import com.example.device.SkillRepositoryManager
import com.example.device.WorkspaceFileManager
import com.example.execution.elevated.ElevatedBridgeManager
import com.example.execution.termux.TermuxBridgeClient
import com.example.execution.termux.TermuxEnvironmentDetector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexaRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: NexaDatabase
    private lateinit var tempWorkspaces: File
    private lateinit var repository: NexaRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, NexaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempWorkspaces = File(context.cacheDir, "test_workspaces_${System.nanoTime()}").apply { mkdirs() }
        repository = NexaRepository(db, tempWorkspaces)
    }

    @After
    fun teardown() {
        db.close()
        tempWorkspaces.deleteRecursively()
    }

    @Test
    fun `seeded runtimes reflect authentic auth requirements without forcing OpenCode login`() = runBlocking {
        repository.ensureDefaultsSeeded()
        val runtimes = repository.runtimes.first()

        val openCode = runtimes.first { it.id == "rt_opencode" }
        assertEquals(AuthState.NOT_REQUIRED.name, openCode.authState)
        assertFalse(openCode.supportsProfiles)

        val antigravity = runtimes.first { it.id == "rt_antigravity_cli" }
        assertEquals(AuthState.LOGIN_REQUIRED.name, antigravity.authState)
        assertFalse(antigravity.multiProfileIsolationVerified)
    }

    @Test
    fun `device tool broker executes safe workspace read and queues Tier 3 delete for approval`() = runBlocking {
        repository.ensureDefaultsSeeded()
        val ws = repository.createWorkspace("Test App", "Keep clean", "team_android_dev")
        val secretManager = KeystoreSecretManager(context)
        val bridgeClient = TermuxBridgeClient(secretManager)
        val broker = DeviceToolBroker(
            context = context,
            repository = repository,
            permissionPolicy = DevicePermissionPolicy(),
            workspaceFileManager = WorkspaceFileManager(context),
            intentController = AndroidIntentController(context),
            termuxDetector = TermuxEnvironmentDetector(context),
            termuxBridgeClient = bridgeClient,
            skillRepositoryManager = SkillRepositoryManager(repository, File(tempWorkspaces, "shared_skills")),
            elevatedBridgeManager = ElevatedBridgeManager(context, bridgeClient)
        )

        // Tier 0 workspace.list_files succeeds immediately
        val listRes = broker.submitToolCall(
            request = ToolCallRequest(
                toolCallId = "tc_list_1",
                agentId = "agent_1",
                agentName = "Atlas",
                workspaceId = ws.id,
                toolId = "workspace.list_files",
                requestedScope = ws.rootPath,
                reason = "List project files"
            ),
            workspaceRootPath = ws.rootPath,
            activeAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            bridgePort = 47821
        )
        assertEquals(ToolCallStatus.SUCCEEDED, listRes.status)
        assertTrue(listRes.structuredOutput["files"].orEmpty().contains("README.md"))

        // Tier 3 workspace.delete_file MUST queue for explicit user approval
        val delRes = broker.submitToolCall(
            request = ToolCallRequest(
                toolCallId = "tc_del_1",
                agentId = "agent_1",
                agentName = "Atlas",
                workspaceId = ws.id,
                toolId = "workspace.delete_file",
                arguments = mapOf("path" to "README.md"),
                requestedScope = "${ws.name}/README.md",
                reason = "Remove README"
            ),
            workspaceRootPath = ws.rootPath,
            activeAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            bridgePort = 47821
        )
        assertEquals(ToolCallStatus.PENDING_APPROVAL, delRes.status)
        val pending = repository.pendingApprovals.first()
        assertEquals(1, pending.size)
        assertEquals("workspace.delete_file", pending.first().toolId)
    }

    @Test
    fun `app name string resource matches Nexa Agent Hub`() {
        assertEquals("Nexa Agent Hub", context.getString(R.string.app_name))
    }
}
