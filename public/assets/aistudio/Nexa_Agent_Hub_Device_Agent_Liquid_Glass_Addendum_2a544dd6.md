# NEXA AGENT HUB — DEVICE AGENT, TOOL EXECUTION & LIQUID GLASS UI ADDENDUM

> **Purpose:** This document extends `Nexa_Agent_Hub_Master_Prompt.md`. It adds real agent tool use and user-authorized Android device interaction, plus a professional UI, Liquid Glass, and motion-design brief.
>
> **Precedence:** Keep the original master prompt's architecture, runtime/account rules, security requirements, and phased implementation. This addendum supplements them. If a conflict appears, inspect the repository and explain the conflict before choosing the technically safer approach.

---

# 1. PRODUCT REQUIREMENT: A REAL TOOL-USING AI AGENT

Nexa Agent Hub must behave like a genuine tool-using AI agent, not merely a chat interface that displays answers from a CLI.

An agent must be able to follow an observable loop:

1. Receive a user goal.
2. Inspect available tools and permissions.
3. Form a short execution plan.
4. Request a tool when needed.
5. Wait for approval when required.
6. Execute the tool through the correct adapter.
7. Observe the actual result.
8. Verify whether the action succeeded.
9. Continue, recover, or ask the user when blocked.
10. Report completed actions, evidence, errors, and remaining work.

The agent must not claim that it opened an app, ran a command, changed a setting, edited a file, or captured a screenshot unless the corresponding tool returned a verifiable result. A response that only says “I would do this” is not a completed device action.

## Agent execution loop

Implement a structured controller around the selected runtime:

`User Goal → Planner → Tool Selection → Permission Gate → Tool Broker → Execution Adapter → Observation → Verification → Next Step / Final Report`

Support multiple tool calls per task, streaming progress, timeouts, cancellation, safe retries, idempotency protection, partial success, recovery, checkpoints, and a maximum step/iteration budget. Do not expose private chain-of-thought. Show concise plans, action summaries, safe-to-display tool inputs, results, and verification evidence.

---

# 2. DEVICE ACCESS: DEFINE REAL ANDROID CAPABILITIES

Translate “access the device” into specific, permissioned capabilities. Android does not give an ordinary application unrestricted system access.

Implement a `DeviceToolProvider` exposing only capabilities supported by the Android version, granted permissions, and device environment. The application must work without root. Do not make root access a requirement or attempt to bypass Android's security model.

## 2.1 Device command execution through Termux

Use the Termux execution bridge from the master prompt. The agent should be able to run shell commands in a selected working directory, inspect project files, create/edit/move files inside approved workspace roots, run builds/tests/Git commands, read stdout and stderr separately, receive exit code/duration/process status, start supported long-running sessions, send input to an existing session, cancel a process, and inspect Nexa-owned sessions.

Every command result must be structured and available to the agent for its next decision.

Show the user the exact command or safely rendered argument list, working directory, runtime/environment, whether it modifies files or accesses the network, execution status, exit code, and relevant output.

Do not confuse a Termux shell with Android's privileged system shell. Termux commands run with Termux's app-level permissions. They do not automatically grant access to private data belonging to other applications, protected Android settings, or privileged system operations. Do not claim ordinary Termux provides unrestricted `adb shell`, root, or system-level access. Detect what is actually installed and permitted.

### Command permission classes

- **Read-only:** inspect files/environment inside an approved workspace.
- **Workspace write:** create or modify files inside an approved workspace.
- **Build/test:** run development tools and tests in an approved workspace.
- **Network-capable:** commands that access external networks.
- **Destructive/system-sensitive:** commands that can delete substantial data, change security settings, affect other applications, or modify system-level state.

Default to least privilege. Require confirmation for destructive or system-sensitive actions. Validate working-directory boundaries and paths. Reject path traversal and attempts to escape an approved workspace unless the user explicitly authorizes a different location. Do not execute a command merely because it appears in an agent-generated message; validate its structured request first.

---

# 3. ANDROID DEVICE CONTROL ADAPTER

Create a separate Android-native device-control layer. Do not implement Android UI automation by pretending Termux has unrestricted system access.

Suggested components (names may be adapted):

- `DeviceToolProvider`
- `DeviceToolRegistry`
- `DeviceToolBroker`
- `DevicePermissionPolicy`
- `AccessibilityAutomationService`
- `ScreenCaptureController`
- `AndroidIntentController`
- `DeviceObservationRepository`
- `DeviceActionAuditRepository`

## 3.1 AccessibilityService for user-authorized UI automation

Investigate Android's official `AccessibilityService` APIs. Where justified and compliant, use an explicitly user-enabled Accessibility Service to support:

- Inspecting accessible UI nodes and window hierarchy.
- Reading accessible labels and visible UI descriptions.
- Tapping an accessible node.
- Performing a long press.
- Scrolling and swiping.
- Entering non-sensitive text into a user-selected field.
- Navigating Back where supported.
- Observing whether the UI changed after an action.
- Reporting controls that are unavailable.

Use semantic node actions whenever possible. Coordinate-based taps are a fallback and require uncertainty checks.

The service must have an accurate, prominent disclosure explaining what on-screen content it can inspect, what actions it can perform, when it is active, what data is sent to the selected agent, and how to pause or disable it.

Requirements:
- The user must explicitly enable the service in Android Settings.
- Provide an obvious in-app active indicator and immediate pause/stop control.
- Do not monitor every system accessibility event continuously by default.
- Subscribe only to event types needed for the current user-authorized task.
- Stop task-scoped observation when the task ends, the user pauses it, or permission is revoked.
- Do not collect screen content in the background for unrelated purposes.
- Do not bypass app protections or Android security restrictions.
- Do not claim every app is automatable; some apps expose incomplete or protected accessibility trees.

AccessibilityService is powerful. Verify current Android and Google Play requirements, declarations, disclosure, and permitted use before choosing a distribution channel. Do not hide the service's purpose or misrepresent it as an unrelated accessibility feature.

Official references:
- https://developer.android.com/guide/topics/ui/accessibility/service
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityService

## 3.2 Screen capture and screenshot analysis

Implement a dedicated screenshot tool. Choose the method based on actual platform support:

1. `MediaProjection` with Android's official user-consent flow for a screen-capture session.
2. `AccessibilityService.takeScreenshot()` only when the API level, service declaration, and user-enabled permission make it available and appropriate.
3. Another documented, user-authorized capture API only if verified.

For Android 14/API 34 and newer targets, verify current MediaProjection rules. Android 14 requires user consent for each capture session, and a `MediaProjection` instance must not be reused to create multiple virtual displays. Implement the required foreground-service type, lifecycle, callback, and cleanup for the target SDK. Do not cache and reuse a consent result to evade user approval.

Screenshot tool behavior:
- Capture only after the user has authorized the applicable capture session.
- Show a visible “Screen sharing/capture active” indicator.
- Allow the user to stop capture immediately.
- Return a real image artifact, timestamp, display dimensions, and capture status.
- Do not silently capture continuously.
- Do not save screenshots permanently unless the user chooses to retain them.
- Allow deletion of screenshot artifacts and associated agent context.
- Do not transmit screenshots to an agent unless the user has enabled that data flow for the current task.
- If the selected agent/runtime cannot accept image input, clearly report that limitation.

Respect secure/protected windows. If Android or an application blocks capture (for example, a protected secure surface), report the limitation. Never attempt to bypass secure-window protections.

Official references:
- https://developer.android.com/about/versions/14/behavior-changes-14
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityService

## 3.3 Screenshot-to-agent pipeline

Build:

`Screen Capture → Image Artifact → Optional Redaction → Capability Check → Agent Input → Visual Analysis → Proposed Action`

Preserve image dimensions and timestamp metadata. Prefer passing image content through a runtime-supported multimodal message format. Check whether the selected runtime and model accept image input. If unsupported, show “image input not supported by this agent”; do not silently pretend it can visually inspect the screenshot.

Do not automatically run OCR or upload screenshots to an external service without a clearly disclosed and authorized data path. Where practical, let the user crop or redact sensitive areas before sharing. Do not automatically read passwords, one-time codes, authentication tokens, private messages, or financial information from screenshots. If a screen appears to contain a password, one-time code, authentication secret, or similarly sensitive field, stop automated reading/entry and ask the user to handle that step directly.

## 3.4 Android intents and app launching

Provide documented, permission-compliant actions such as launching an installed app through its supported launch intent, opening a URL through an Android intent, opening a Settings page where an official intent exists, sharing content through the Android Sharesheet after approval, and opening a selected file through the Storage Access Framework.

Do not claim an intent succeeded until Android reports that the request was accepted and the resulting state is verified where possible. Do not silently send messages, publish content, make purchases, or submit forms.

---

# 4. DEVICE TOOL CATALOG

Build a typed, capability-based tool registry. This is a target catalog; implement only what is supported and tested.

## 4.1 Observation tools

Examples:
- `device.get_basic_info`
- `device.get_battery_status`
- `device.get_runtime_capabilities`
- `screen.capture`
- `screen.get_accessibility_tree`
- `screen.get_visible_app_context`
- `process.list_nexa_sessions`
- `workspace.list_files`
- `workspace.read_file`
- `git.get_status`

Do not expose sensitive device identifiers or broad personal data as default context.

## 4.2 Interaction tools

Examples:
- `app.launch`
- `app.open_url`
- `ui.tap_node`
- `ui.tap_coordinates`
- `ui.long_press`
- `ui.swipe`
- `ui.scroll`
- `ui.press_back`
- `ui.input_text`
- `ui.wait_for_state`
- `screen.capture_after_action`

For every UI action:
1. Confirm the relevant screen is still the expected screen.
2. Resolve the target using the accessibility tree when possible.
3. Execute the action.
4. Observe the screen/UI state again.
5. Verify the intended state change.
6. Stop and report uncertainty if the target cannot be identified reliably.

Do not repeatedly tap blindly when an action fails.

## 4.3 Execution and project tools

Examples:
- `terminal.execute`
- `terminal.start_session`
- `terminal.send_input`
- `terminal.read_output`
- `terminal.stop_session`
- `workspace.create_file`
- `workspace.edit_file`
- `workspace.move_file`
- `workspace.delete_file`
- `git.create_branch`
- `git.create_worktree`
- `git.diff`
- `git.commit`

Tool schemas must use typed arguments, validation, bounded output, timeouts, and structured results. Constrain file paths to approved workspace roots unless the user grants a different scope. For interactive sessions, preserve session identity and process ownership.

## 4.4 Tool-call schema

Design a consistent internal request model with fields such as:

- `toolCallId`
- `agentId`
- `workspaceId`
- `toolId`
- `arguments`
- `permissionClass`
- `requestedScope`
- `reason`
- `timeoutMs`
- `idempotencyKey`
- `createdAt`

Every result should include:

- `toolCallId`
- `status`
- `structuredOutput`
- `humanReadableSummary`
- `artifacts`
- `exitCode` when applicable
- `durationMs`
- `errorCode` and safe diagnostics
- `verificationResult`
- `completedAt`

Validate all requests against the registry and permission policy. The AI must never invent an arbitrary tool ID and execute it.

---

# 5. HOW AGENTS RECEIVE DEVICE TOOLS

This is a critical integration issue. Having tools inside the Android application does not automatically make them callable by Antigravity, OpenCode, or another CLI agent.

ACP session communication and device-tool exposure are separate concerns. Do not assume ACP automatically transports arbitrary Nexa-defined tools into every runtime.

Before implementation, verify the current supported extension mechanism of each runtime.

Preferred integration order:

1. **MCP server/tool bridge:** Expose Nexa's permitted tools through a local MCP server when the agent runtime officially supports connecting to that server.
2. **Documented runtime extension:** Use an official documented tool/plugin/extension mechanism where available.
3. **Provider-native tool calling:** For a compatible provider/API agent, use structured function/tool calling and route requests through Nexa's Tool Broker.
4. **Explicit unsupported state:** If the selected runtime cannot receive or call Nexa device tools, say so in the UI. Do not fake tool availability or parse natural-language text as executable tool calls.

The Tool Broker remains the single enforcement point regardless of transport.

The runtime adapter must report whether external tools are supported, which tools are connected, whether the selected agent/model can use image input, whether tool results can be returned to the agent, and which capabilities are unavailable.

Test the full round trip: agent requests tool → Nexa validates → permission is handled → tool executes → result returns to the same agent session → agent uses the result. Do not count “MCP server started” as proof that an agent can actually use its tools.

---

# 6. PERMISSION MODEL AND ACTION RISK

Use deny-by-default, least-privilege permissions. Provide user-readable modes:

### Mode A — Workspace Only
The agent can use approved project files and Termux commands inside the selected workspace. It cannot inspect or control other Android apps.

### Mode B — Device Observer
The agent may capture the screen and inspect accessible UI only after the required user consent and while the authorized observation session is active. No UI interaction.

### Mode C — Assisted Device Control
The agent may open apps and perform low-risk UI navigation within the task scope. It must ask before entering sensitive information or performing consequential changes.

### Mode D — User-Approved Automation
The agent may perform a broader set of actions within explicitly selected apps and scopes, but risky actions still require per-action approval.

Do not create an “unrestricted system access” mode.

## Risk tiers

- **Tier 0 — Read-only, scoped:** basic capability checks and approved workspace reads.
- **Tier 1 — Reversible navigation:** opening an app, moving between screens, scrolling, or non-destructive navigation.
- **Tier 2 — State changes:** file edits, text entry, settings changes, and other modifications. Require approval or a clearly scoped, time-limited grant.
- **Tier 3 — High-impact/destructive/external:** deleting important data, sending or publishing content, submitting forms, installing applications, changing security/account settings, making purchases, or other consequential actions. Require explicit per-action confirmation.

The permission UI must show what action is requested, which app/file/setting/scope is affected, whether data leaves the device, whether the action is reversible, and what the agent expects to happen.

Provide Approve once, Approve for this task (only for eligible low-risk scopes), Deny, and Stop agent. Never auto-approve Tier 3 actions. A denied permission must remain denied; the agent must not retry through another tool, runtime, or shell command to bypass the decision.

## Sensitive content handling

- Do not extract or store passwords, one-time codes, authentication cookies, private keys, or access tokens from the screen.
- Do not automate login or security verification by reading secrets.
- Let the user complete authentication steps directly.
- Do not access or export private content from other apps unless it is clearly required for the user-requested task and the user explicitly authorizes the specific scope.
- Do not monitor another person or device.
- Do not hide device-control activity or permission indicators.
- Do not bypass lock screens, app protections, secure surfaces, or OS permission prompts.

Provide a persistent device-access status panel with current permissions and a one-tap Stop All / Pause Device Access control.

---

# 7. PROFESSIONAL UI/UX AND LIQUID GLASS DESIGN DIRECTION

The interface should feel like a polished mobile AI operations workspace: professional, precise, calm, modern, technically credible, and visually distinctive without looking like a generic AI dashboard.

Use Liquid Glass as a material language for selected floating UI layers—not as a blur filter applied to every card.

## 7.1 Liquid Glass principles

Implement with background sampling, controlled blur, subtle refraction/lens distortion where supported, edge highlights, refined translucent tint, controlled light response, rounded geometry, and depth through lighting rather than heavy shadows alone.

Use glass selectively for floating bottom navigation, a top app bar when overlaying scrolling content, floating action controls, contextual toolbars, bottom sheets/dialogs, and small status/agent control surfaces.

Avoid full-screen blur that makes content unreadable, glass on every list row/card, stacked glass layers that reduce contrast, excessive outlines/glows, decorative refraction behind dense code/terminal text, and making glass a prerequisite for app functionality.

Use solid or near-solid surfaces for dense information, terminal output, code editors, task lists, and long-form content.

## 7.2 Liquid Glass library and skill research

Before choosing a dependency, inspect these references and verify their current state.

### A. Android Liquid Glass Agent Skill
Repository: https://github.com/vvccwang/android-liquid-glass  
Skill: https://github.com/vvccwang/android-liquid-glass/blob/main/SKILL.md  
Raw skill: https://raw.githubusercontent.com/vvccwang/android-liquid-glass/main/SKILL.md

This skill contains Jetpack Compose-specific guidance for Backdrop, source/surface wiring, effect stacks, highlights, fallback behavior, and performance. Its repository declares MIT for the skill; the Backdrop library has a separate Apache-2.0 license.

Read the skill and `references/full-example.md`. Do not install blindly. Verify exact dependency coordinates, versions, `minCompileSdk`, AGP/Gradle/Kotlin compatibility, and the existing project's build configuration.

The skill's documented examples include Backdrop 1.0.6 with compileSdk 36 and Backdrop 2.0.1 with compileSdk 37. These are reference points, not permission to upgrade the project blindly. Re-check current Maven/GitHub release information before use.

### B. Backdrop — Liquid Glass for Compose
Repository: https://github.com/Kyant0/AndroidLiquidGlass  
Documentation: https://kyant.gitbook.io/backdrop

Backdrop is a Liquid Glass effect library for Compose Multiplatform and Jetpack Compose. It provides low-level effects; build reusable product components around it rather than expecting a complete UI component library. Check the current release and API signatures. Verify RuntimeShader/device compatibility and provide a graceful fallback.

### C. Haze — Compose visual effects
Repository: https://github.com/chrisbanes/haze

Haze provides background blur and a modular visual-effects API for Jetpack Compose/Compose Multiplatform. Its reviewed documentation includes a Glass module with refraction, tint, highlights, and related effects; the Glass module is marked experimental in that documentation. Use Haze if its maturity, API stability, and compatibility are a better fit. Do not depend on experimental APIs for critical app functionality without a fallback and explicit risk assessment.

### Selection rule

Do not install Backdrop and Haze merely to use both. Compare build compatibility, Android/API support, effect quality, real-device performance, API stability, license, maintenance/release activity, fallback behavior, and integration cost. Choose one primary rendering approach. Keep a plain translucent Material 3 fallback for unsupported or low-performance devices.

## 7.3 Visual design skill

Use this general UI/UX skill as a design-process reference:

Repository: https://github.com/Emmraan/agent-skills  
Skill: `skills/design-ux/ui-ux/SKILL.md`  
Direct file: https://github.com/Emmraan/agent-skills/blob/main/skills/design-ux/ui-ux/SKILL.md

Use its guidance for information architecture, user/task analysis, screen flows, wireframes, design tokens, component systems, accessibility, interaction design, empty/loading/error states, and design rationale. Adapt it to native Android and Jetpack Compose; do not copy web-only implementation instructions into the Android app.

## 7.4 Motion design skill

Use LottieFiles' Motion Design Skill:

Repository: https://github.com/LottieFiles/motion-design-skill  
Skill: https://github.com/LottieFiles/motion-design-skill/blob/main/skills/motion-design/SKILL.md

It is implementation-agnostic and covers timing, easing, motion personality, choreography, state feedback, and animation quality. The repository declares MIT. Adapt its principles to Compose animation APIs rather than adding an unrelated web animation framework.

Official Compose animation documentation: https://developer.android.com/develop/ui/compose/animation/quick-guide

Before using any third-party skill:
- Inspect its `SKILL.md`, license, attribution, and bundled references.
- Prefer plain text instructions and reference material.
- Do not run installation scripts or executable code from a skill repository without reviewing it.
- Do not blindly copy dependencies or build configuration from a demo project.
- If a skill is unavailable, use this prompt and official Android documentation.

---

# 8. DESIGN SYSTEM AND MOTION SPECIFICATION

Create a unified design system before polishing individual screens.

## 8.1 Tokens

Define reusable tokens for color and semantic colors, typography, spacing, corner radii, borders, surface tint/opacity, elevation/light, blur/refraction presets, motion duration/easing, icon sizes, and minimum touch-target sizes.

Support dark and light themes. Keep code/terminal areas high contrast and readable in both. Do not communicate status by color alone.

## 8.2 Motion language

Motion should communicate state, hierarchy, continuity, and feedback.

Use native Compose tools such as `AnimatedVisibility`, `AnimatedContent`, `updateTransition`, `animate*AsState`, `animateContentSize`, `spring`, `tween`, and `graphicsLayer`. Select APIs based on the effect and measured performance.

Suggested starting motion tokens (adjust after device testing):
- Micro feedback: approximately 100–180 ms.
- Small component transition: approximately 180–260 ms.
- Sheet/dialog transition: approximately 220–360 ms.
- Larger navigation transition: approximately 250–400 ms.

These are starting values, not universal rules.

Examples:
- Agent state changes: status icon/label transition with subtle color and shape feedback.
- Tool approval: deliberate sheet entrance with clear focus.
- Agent activity: restrained progress pulse, not constant flashing.
- Task completion: concise check transition.
- Error: clear state change and recovery action; do not rely on shaking alone.
- Navigation: consistent, interruptible transitions.
- Glass interaction: subtle press/touch response if the chosen library supports it.

Rules:
- No unnecessary perpetual animation.
- No excessive parallax or bounce.
- Do not animate every list item at once.
- Do not block the primary action until decoration completes.
- Avoid animating large, expensive blur surfaces during continuous scrolling.
- Use efficient rendering mechanisms where appropriate.
- Honor Android accessibility/reduced-motion settings as closely as practical.
- Provide a reduced-motion mode.
- Measure frame time, jank, GPU and memory usage on a real device.

## 8.3 Required screens and interactions

Implement complete loading, empty, success, error, permission-denied, offline, and partial states.

### Agent Workspace
- Main conversation.
- Selected Coordinator and team.
- Live worker status.
- Tool-call timeline.
- Approval requests.
- Artifacts and changed files.
- Stop/pause controls.

### Device Access Center
- Termux connection.
- Accessibility permission state.
- Screen-capture permission state.
- Active capture indicator.
- Enabled tool scopes.
- Last device action.
- Pause/disable all controls.
- Permission explanation and troubleshooting.

### Live Device View
- Current authorized screenshot.
- Timestamp and capture status.
- Refresh/capture control.
- Accessible UI tree when available.
- Agent's proposed next action.
- Approve/deny controls.
- Clear indication if image input is unsupported.

Do not create a fake live stream. Display an actual capture session or label the view as a static screenshot.

### Tool Activity Timeline
- Tool name.
- Requesting agent.
- Human-readable reason.
- Permission tier.
- Inputs safe to display.
- Execution state.
- Result and evidence.
- Retry/cancel/inspect controls.

### Command Console
- Working directory.
- Command.
- stdout/stderr.
- Exit code.
- Duration.
- Running/stopped state.
- Session controls.
- Approval state.

### Agent Detail
- Runtime and profile/authentication state.
- Tool capabilities.
- Current task.
- Session.
- Recent actions.
- Errors.
- Permission scope.

### Team Builder
- Coordinator and workers.
- Role assignments.
- Runtime capabilities.
- Optional account/profile when supported.
- Available device tools per agent.
- Concurrency and approval policy.

---

# 9. TESTING AND ACCEPTANCE CRITERIA

Do not call the agent fully functional until these tests pass.

## 9.1 Tool-calling tests

1. Agent receives a task and produces an actionable plan.
2. Agent correctly identifies an available tool.
3. Invalid tool IDs are rejected.
4. Invalid arguments are rejected.
5. Tool request appears in the activity timeline.
6. Permission approval allows the specific permitted action.
7. Permission denial prevents execution.
8. Tool results return to the requesting agent session.
9. Agent uses the result to decide its next step.
10. Timeouts and cancellation work.
11. Tool loops are bounded.
12. A failed tool is reported honestly.
13. Agent never reports success without a successful result and verification.

## 9.2 Termux command tests

1. Run a harmless read-only command.
2. Run a project-local write operation.
3. Run a test/build command.
4. Capture stdout and stderr separately.
5. Return a correct exit code.
6. Keep a long-running process session.
7. Send input to the correct process.
8. Cancel a running process.
9. Reject an unauthorized path outside the workspace.
10. Ask before a destructive command.

## 9.3 Device-control tests

Use a physical test device or appropriate emulator.

1. Accessibility service is disabled by default.
2. Onboarding accurately explains the permission.
3. User can enable and revoke the service.
4. User can pause device control immediately.
5. A supported accessible node can be inspected.
6. A harmless UI navigation action can be performed and verified.
7. Coordinate-based interaction handles uncertain targets safely.
8. Screenshot requires the correct consent flow.
9. Screenshot artifacts contain real image data.
10. MediaProjection is not reused incorrectly.
11. Protected windows are respected.
12. Missing accessibility nodes are handled gracefully.
13. A denied permission cannot be bypassed through another adapter.
14. No continuous unrelated screen monitoring occurs.
15. Stop All stops Nexa-owned device operations and reports any process that could not be stopped.

## 9.4 End-to-end example

Run this safe test with explicit user authorization:

1. User asks: “Open the calculator app and show me its current screen.”
2. Agent checks whether app launching and screen-capture tools are available.
3. Agent asks for required screen-capture consent if there is no active authorized session.
4. Agent launches the calculator through a supported Android intent.
5. Agent waits for the application to appear.
6. Agent captures a screenshot.
7. Agent sends the image to its selected vision-capable session if supported.
8. Agent reports what was actually observed.
9. Agent shows the screenshot artifact and action history in the UI.

Do not perform calculations that change external state. Do not use another person's device or account.

## 9.5 Visual quality tests

- Test on a low/mid-range Android device and a more capable device.
- Test dark and light themes.
- Test long agent outputs and large terminal logs.
- Test long task lists.
- Test small and large display sizes.
- Test reduced motion.
- Test blur/glass fallbacks.
- Test text contrast over transparent surfaces.
- Test scrolling and animations for jank.
- Capture real screenshots of the rendered app.
- Inspect actual screens, not only source code or mockups.

---

# 10. DEVELOPMENT PHASES FOR THIS ADDENDUM

Do not develop all device-control capabilities simultaneously.

### Device Phase A — Real agent tool loop
- Tool registry.
- Tool broker.
- Structured schemas.
- Permission policy.
- Tool-call timeline.
- Mock tool provider.
- End-to-end tool request/result return.

### Device Phase B — Termux command tools
- Read-only command.
- Workspace file tools.
- Build/test execution.
- Interactive process session.
- Structured result and cancellation.
- Path and command permission rules.

### Device Phase C — Screen capture
- MediaProjection integration.
- User-consent flow.
- Foreground-service lifecycle where required.
- Screenshot artifact handling.
- Image-capability negotiation.
- Visible capture indicator and Stop control.

### Device Phase D — Accessibility automation
- Disclosure and onboarding.
- AccessibilityService.
- Accessible UI tree.
- Limited navigation and gestures.
- Observe/act/verify loop.
- Revocation and pause behavior.

### Device Phase E — Agent integration
- MCP or documented native tool connection per runtime.
- OpenCode integration verification.
- Antigravity integration verification.
- Multimodal image input verification.
- Full round-trip tool tests.
- Honest unsupported-capability states.

### UI Phase A — Design and audit
- Inspect existing app UI and repository.
- Load and review the referenced UI/UX and motion skills.
- Verify Liquid Glass implementation options.
- Define tokens, information architecture, screen states, and motion rules.
- Produce concise design rationale.

### UI Phase B — Core design system
- Typography, spacing, color, surfaces, icons.
- Native Material components.
- Liquid Glass prototype on representative screens.
- Light/dark themes.
- Fallback surfaces.

### UI Phase C — Motion and polish
- Navigation.
- Sheets/dialogs.
- Status transitions.
- Tool activity feedback.
- Agent/task progress.
- Reduced-motion support.
- Device performance validation.

---

# 11. IMPLEMENTATION RULES

1. Inspect the master prompt and repository before changing architecture.
2. Keep device tools separate from runtime adapters and UI screens.
3. Do not treat terminal text as a structured tool call.
4. Do not assume ACP automatically exposes Nexa's custom tools.
5. Do not mark a runtime tool-capable until the full round trip is tested.
6. Do not request Accessibility or screen-capture permissions at first launch without context.
7. Explain each permission when it becomes necessary.
8. Do not hide capture/automation indicators.
9. Do not claim unrestricted Android access.
10. Do not require root.
11. Do not bypass secure windows, app permissions, or authentication.
12. Do not silently send data outside the device.
13. Do not store screenshots indefinitely by default.
14. Do not allow an agent to override a user's denial.
15. Do not add every glass and animation library at once.
16. Do not apply blur to every component.
17. Do not sacrifice contrast, readability, or touch usability for appearance.
18. Do not claim smooth performance without real-device testing.
19. Check skill and library licenses before integrating code.
20. Keep a compatibility matrix for Android APIs, runtimes, and device tools.

# 12. FINAL EXPECTATIONS

Nexa Agent Hub should ultimately provide a real mobile AI agent experience:

- The agent can plan work.
- The agent can invoke real, registered tools.
- The agent can run permitted Termux commands.
- The agent can inspect and modify approved project files.
- The agent can request an authorized screenshot.
- The agent can inspect accessible Android UI content when enabled.
- The agent can perform supported UI actions with permission.
- The agent can observe outcomes and verify results.
- The user can inspect, approve, deny, pause, or stop actions.
- Multiple agents can collaborate through the existing orchestration system.
- The app presents all of this through a polished native Android UI with selective Liquid Glass surfaces and purposeful motion.

Always distinguish between supported and tested, supported but untested, unsupported, blocked by missing permission, denied by the user, and failed during execution.

**The objective is a genuinely useful, user-controlled Android AI agent workspace—not a fake autonomous demo and not an unrestricted device-control tool.**
