package com.example.core.model

enum class AgentRole(val label: String, val defaultPromptHint: String) {
    COORDINATOR("Coordinator", "Analyze goals, create dependency-aware task plans, delegate to workers, and synthesize verified reports."),
    DEVELOPER("Developer", "Implement scoped code changes inside approved workspace paths or isolated Git worktrees."),
    REVIEWER("Reviewer", "Inspect diffs, tests, and tool evidence; approve or request concrete revisions."),
    TESTER("Tester", "Execute verification commands and unit tests; report actual exit codes and logs."),
    RESEARCHER("Researcher", "Read files, inspect docs, and summarize technical constraints without mutating files.")
}

enum class OrchestrationMode(val label: String, val summary: String) {
    SEQUENTIAL("Sequential", "Tasks run strictly in dependency order one after another."),
    PARALLEL("Parallel", "Independent tasks run concurrently up to the concurrency limit."),
    PIPELINE("Pipeline", "Output artifacts from one stage feed directly into the next agent."),
    SUPERVISOR("Supervisor", "Coordinator plans, delegates, monitors, and verifies worker outputs."),
    REVIEWER_LOOP("Reviewer Loop", "Developer submits changes -> Reviewer inspects -> corrections or approval."),
    HYBRID("Hybrid", "Combines Supervisor coordination with parallel independent tasks and review gates.")
}

enum class AgentStatus(val label: String) {
    IDLE("Idle"),
    PLANNING("Planning"),
    RUNNING("Running"),
    WAITING_APPROVAL("Waiting Approval"),
    BLOCKED("Blocked"),
    ERROR("Error"),
    STOPPED("Stopped")
}

enum class TaskStatus(val label: String) {
    PENDING("Pending"),
    ASSIGNED("Assigned"),
    RUNNING("Running"),
    WAITING("Waiting"),
    REVIEW("In Review"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
    BLOCKED("Blocked")
}

enum class TaskPriority(val label: String) {
    LOW("Low"),
    NORMAL("Normal"),
    HIGH("High"),
    CRITICAL("Critical")
}

enum class MessageType(val label: String) {
    USER_GOAL("User Goal"),
    STEERING_INSTRUCTION("Steering"),
    STEERING_EVENT("Steering Event"),
    PLAN_UPDATED("Plan Updated"),
    AGENT_HANDOFF("Agent Handoff"),
    COORDINATOR_PLAN("Coordinator Plan"),
    TASK_ASSIGNMENT("Task Assignment"),
    PROGRESS_UPDATE("Progress Update"),
    TOOL_REQUEST("Tool Request"),
    TOOL_RESULT("Tool Result"),
    REVIEW_REQUEST("Review Request"),
    REVIEW_FEEDBACK("Review Feedback"),
    BLOCKED_NOTICE("Blocked"),
    FINAL_REPORT("Final Report"),
    DIRECT_AGENT("Agent Message"),
    TEAM_BROADCAST("Broadcast")
}

enum class ActiveAgentVisualStatus(val label: String) {
    IDLE("Idle"),
    PROCESSING("Processing"),
    PAUSED("Paused"),
    CONNECTED_TO_MCP("Connected to MCP Tool")
}

enum class ExecutionLoopStage(val stepIndex: Int, val label: String) {
    USER_GOAL(0, "User Goal"),
    PLANNER(1, "Planner"),
    TOOL_SELECTION(2, "Tool Selection"),
    PERMISSION_GATE(3, "Permission Gate"),
    TOOL_BROKER(4, "Tool Broker"),
    EXECUTION_ADAPTER(5, "Execution"),
    OBSERVATION(6, "Observation"),
    VERIFICATION(7, "Verification"),
    FINAL_REPORT(8, "Final Report")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

enum class AccentTheme(
    val label: String,
    val darkSwatchHex: Long,
    val lightSwatchHex: Long
) {
    SIGNAL_EMBER("Ember", 0xFFEB602A, 0xFFD14B1A),
    ICE_COBALT("Cobalt", 0xFF4C8DFF, 0xFF2864D9),
    JADE_MINT("Jade", 0xFF34B388, 0xFF1E8764),
    TITANIUM_VIOLET("Violet", 0xFF8E74F7, 0xFF664CD9),
    AMBER_GOLD("Amber", 0xFFE3A037, 0xFFB87812),
    MONOCHROME_STEEL("Steel", 0xFFB4BCC8, 0xFF3F4754)
}

enum class SkillSourceType(val label: String) {
    BUILT_IN("Built-in"),
    CUSTOM("Custom"),
    DOWNLOADED_URL("Downloaded")
}

enum class PromptScope(val label: String) {
    GLOBAL("Global"),
    TEAM("Team"),
    WORKSPACE("Workspace")
}

enum class ElevatedBackendMode(val label: String, val summary: String) {
    TERMUX_STANDARD("Termux", "Standard loopback Termux bridge (workspace shell)"),
    TERMUX_ADB("Termux ADB", "Wireless ADB (`adb shell`) via Termux android-tools"),
    SHIZUKU_RISH("Shizuku", "Shizuku privileged shell (`rish`) via Shizuku Manager")
}

enum class LinuxEnvironmentMode(
    val label: String,
    val distroId: String?,
    val summary: String
) {
    TERMUX_NATIVE("Termux", null, "Native Termux Bionic shell (lightweight, fast)"),
    PROOT_DEBIAN("Debian", "debian", "Full glibc Debian via Termux proot-distro (no root; runs Linux AI CLIs, Remotion & apt)"),
    PROOT_UBUNTU("Ubuntu", "ubuntu", "Full glibc Ubuntu via Termux proot-distro (no root; runs Linux AI CLIs, Remotion & apt)")
}

