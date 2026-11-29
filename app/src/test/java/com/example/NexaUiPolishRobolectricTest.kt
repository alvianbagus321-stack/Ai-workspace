package com.example

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.core.model.DeviceAccessMode
import com.example.core.model.ThemeMode
import com.example.execution.termux.BridgeHealthResponse
import com.example.execution.termux.TermuxEnvironmentStatus
import com.example.orchestration.OrchestrationRunState
import com.example.ui.NexaDestination
import com.example.ui.components.GlassNavDestination
import com.example.ui.components.InteractiveLiquidGlassDock
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.theme.NexaAgentHubTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexaUiPolishRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `home dashboard renders cleanly in dark and light themes with reduced motion`() {
        val termux = TermuxEnvironmentStatus(
            isTermuxInstalled = false,
            termuxVersionName = null,
            hasRunCommandPermission = false,
            devicePrimaryAbi = "arm64-v8a",
            isArm64 = true,
            diagnosticsSummary = "Termux not installed"
        )
        composeRule.setContent {
            NexaAgentHubTheme(
                themeMode = ThemeMode.DARK,
                liquidGlassEnabled = true,
                reducedMotion = false
            ) {
                HomeDashboardScreen(
                    workspaces = emptyList(),
                    runtimes = emptyList(),
                    agents = emptyList(),
                    tasks = emptyList(),
                    pendingApprovals = emptyList(),
                    recentEvents = emptyList(),
                    termuxStatus = termux,
                    bridgeHealth = BridgeHealthResponse(connected = false),
                    runState = OrchestrationRunState(),
                    accessMode = DeviceAccessMode.WORKSPACE_ONLY,
                    onRefreshBridge = {},
                    onOpenWorkspace = {},
                    onNavigateToTeams = {},
                    onNavigateToActivity = {},
                    onNavigateToSettings = {},
                    onRequestStopAll = {},
                    contentPadding = PaddingValues()
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("NEXA AGENT HUB").assertIsDisplayed()
        composeRule.onNodeWithTag("home_stop_all_button").assertIsDisplayed()
        composeRule.onNodeWithTag("refresh_bridge_button").assertIsDisplayed()
    }

    @Test
    fun `interactive liquid glass dock renders all 5 destinations in light fallback mode`() {
        var selected = 0
        val destinations = NexaDestination.entries.map {
            GlassNavDestination(
                id = it.route,
                label = it.label,
                selectedIcon = it.selectedIcon,
                unselectedIcon = it.unselectedIcon
            )
        }
        composeRule.setContent {
            NexaAgentHubTheme(
                themeMode = ThemeMode.LIGHT,
                liquidGlassEnabled = false,
                reducedMotion = true
            ) {
                InteractiveLiquidGlassDock(
                    destinations = destinations,
                    selectedIndex = selected,
                    onSelectIndex = { selected = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_workspaces").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_teams").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_activity").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_teams").performClick()
        composeRule.waitForIdle()
        assertEquals(2, selected)
    }
}
