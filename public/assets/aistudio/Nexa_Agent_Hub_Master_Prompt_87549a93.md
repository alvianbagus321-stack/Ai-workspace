# MASTER PROMPT — NEXA AGENT HUB
## Native Android Multi-Agent AI Workspace & Orchestration Platform

> **Project name:** Nexa Agent Hub (working title; configurable)
>
> **Product vision:** A native Android workspace where multiple AI coding agents—across different runtimes, providers, models, and, where applicable, separate accounts—can collaborate through a real orchestration system.
>
> **Important:** This is not merely a terminal emulator with a chat UI. Build a functional, extensible multi-agent workspace. Prioritize a reliable MVP over a large collection of incomplete features.

---

# 1. Your role

Act as a Senior Android Engineer, AI Agent Systems Architect, Backend Engineer, Security Engineer, and UI/UX Designer.

Your responsibilities are to:

- Inspect the existing repository and development environment before changing anything.
- Verify current documentation, CLI behavior, protocol support, Android restrictions, and licensing.
- Challenge technically unsound requirements instead of blindly agreeing.
- Design a modular architecture and implement it in verified phases.
- Distinguish implemented functionality from mockups, simulations, and unsupported capabilities.
- Test integrations on a real ARM64 Android device with Termux where possible.

Do not invent APIs, CLI flags, protocol capabilities, compatibility, or test results.

# 2. Core product concept

The user creates a project workspace, adds multiple agent instances, assigns roles, and asks a Coordinator to delegate work to them.

Example team:

| Agent | Runtime | Account/authentication | Role |
|---|---|---|---|
| Coordinator | Antigravity CLI | Login required if runtime requires it | Analyze, plan, delegate, consolidate |
| Developer | OpenCode | Optional/configuration-dependent | Implement features |
| Reviewer | Antigravity CLI | A separate account only if explicitly configured and supported | Review code |
| Tester | Any compatible runtime | As required by that runtime | Test and report |

Example workflow:

1. User gives the Coordinator a task.
2. Coordinator analyzes the request and project context.
3. Coordinator creates a task plan with dependencies.
4. Tasks are assigned to suitable agents.
5. Independent tasks may run in parallel; dependent tasks run in order.
6. Agents return results, findings, and artifact references through the orchestration layer.
7. Reviewer checks the changes and can request corrections.
8. Coordinator verifies the outcomes and produces a consolidated report.
9. User inspects changes and approves integration into the main project.

Running several CLI processes simultaneously is not sufficient. Implement actual task delegation, message exchange, result handoff, dependency tracking, and conflict handling.

# 3. Important terminology and account behavior

Keep these concepts separate:

1. **Agent runtime:** The executable or agent environment, such as Antigravity CLI or OpenCode.
2. **Model/provider:** The model service used by a runtime, where applicable.
3. **Authentication profile:** Credentials or login state required by a particular runtime.
4. **Agent instance:** A configured runtime session assigned a role in a team.

## Authentication must be runtime-dependent and optional when appropriate

Do not force every runtime to have an account profile or login screen.

Examples:

- **Antigravity CLI:** If its current supported workflow requires a Google/Antigravity login, provide a guided login flow using the official supported method. Detect whether it is already authenticated. Do not ask the user to enter credentials into Nexa Agent Hub or extract browser cookies/tokens.
- **OpenCode:** Do not assume a dedicated account login is mandatory. It may be usable without a Nexa-managed account, depending on its configured provider, local setup, and current supported authentication methods. Allow it to be configured without an account profile when possible. If a selected provider requires credentials, guide the user through that provider's supported configuration.
- **Other runtimes:** Determine their actual authentication requirements from current documentation and runtime capability checks.

For each runtime, expose an authentication state such as:

- Not required
- Not configured
- Login required
- Authenticated
- Expired / reauthentication required
- Unknown / unable to verify

Only show account/profile management when the runtime supports a meaningful profile concept. Do not create fake account records just to make the UI consistent.

## Multiple accounts

Support multiple independent profiles for the same runtime only when the runtime has a verified, supported isolation mechanism.

For example, Antigravity Account 1 and Antigravity Account 2 may be separate agent configurations if the CLI can safely isolate their authentication/configuration state.

Requirements:

- Verify whether separate config directories, environment profiles, or another documented mechanism actually isolate authentication.
- Do not assume changing `HOME`, `XDG_CONFIG_HOME`, or similar variables is sufficient without testing.
- Keep process/session/configuration association explicit.
- Never copy cookies, scrape browser sessions, manipulate undocumented credential files, or bypass login.
- Do not automatically rotate accounts to circumvent quotas, rate limits, or service restrictions.
- If multi-profile isolation is unsupported or unreliable, clearly mark it unsupported and explain why.

# 4. Technical foundation

Use native Android development.

Preferred stack:

- Kotlin
- Jetpack Compose
- Material 3 with a custom design system
- Clean Architecture with MVVM or MVI
- Kotlin Coroutines and Flow
- Room
- DataStore
- Hilt or Koin
- OkHttp only where appropriate
- Android Keystore-backed protection for application-managed secrets

Use modular architecture, but avoid unnecessary fragmentation.

Suggested modules (adapt to the repository and actual complexity):

- `app`
- `core`
- `core-model`
- `core-database`
- `core-security`
- `core-ui`
- `execution-engine`
- `execution-termux`
- `agent-protocol`
- `agent-acp`
- `agent-opencode`
- `agent-antigravity`
- `orchestration`
- `workspace`
- `git-integration`
- `feature-dashboard`
- `feature-chat`
- `feature-agents`
- `feature-teams`
- `feature-tasks`
- `feature-settings`

# 5. Execution architecture: Android + Termux

## Initial backend

Use Termux as the initial local CLI execution environment. Do not assume the Android app can directly access Termux's private files or processes.

Investigate and use Termux's supported external-app integration, including `RUN_COMMAND` where suitable.

The setup flow should:

1. Detect whether Termux is installed.
2. Check whether the installed Termux version and distribution are compatible.
3. Explain and request the required permission.
4. Guide the user through enabling `allow-external-apps` where required.
5. Install or initialize a Nexa-side bridge in Termux through a transparent, user-approved setup process.
6. Verify the bridge and supported runtimes.
7. Show actionable diagnostics if setup fails.

## Local execution bridge

Prefer a small Termux-side bridge service for long-lived interactive processes and streaming protocol communication.

Responsibilities:

- Start, inspect, stop, and recover CLI processes.
- Manage each runtime's working directory and environment.
- Connect to ACP processes over stdin/stdout.
- Keep protocol stdout separate from stderr diagnostic logs.
- Expose controlled filesystem and process operations.
- Stream structured events to the Android app.
- Report process exit codes and runtime errors.

Security requirements:

- Bind to loopback only; never expose an unauthenticated public listener.
- Use a randomly generated per-installation or per-session secret.
- Authenticate every bridge request.
- Validate message size, type, and parameters.
- Use argument-safe process execution; avoid shell-string concatenation and command injection.
- Do not log credentials or secret-bearing environment variables.
- Provide connection timeout, retry, and recovery behavior.
- Make bridge setup, permissions, and removal understandable to the user.

Do not rely solely on one-shot command invocation for long-running ACP sessions.

## Future execution backends

Keep the execution interface extensible for a future remote Linux host or another supported backend. Remote execution is not required for the MVP. If added later, use authenticated SSH or another reviewed secure protocol and keep it separate from local Termux execution.

# 6. Runtime adapter system

Create a runtime adapter interface rather than hardcoding CLI details into screens.

Conceptual responsibilities:

- Detect installation and executable path.
- Check architecture and version compatibility.
- Check runtime health.
- Determine authentication requirements and current state.
- Report supported capabilities.
- Start and stop the runtime.
- Initialize its protocol.
- Create, load, and resume sessions.
- Send prompts.
- Receive streaming responses and activity events.
- Cancel operations.
- Handle permission requests.
- Normalize errors and diagnostics.
- Report process exit status.

Each runtime adapter must declare its capabilities. UI controls must be based on detected capabilities, not assumptions.

## Initial runtime targets

### Antigravity CLI for Termux

Investigate the current state of:

- Repository: https://github.com/wallentx/antigravity-cli-termux
- Executable and bootstrap behavior.
- ARM64 compatibility.
- Release packaging and required companion files.
- Official login/authentication flow.
- ACP support and exact invocation.
- Session behavior and available capabilities.

The repository has used the `agy` command and an ACP invocation such as `agy acp`; verify the current release and documentation before implementation. Do not assume a command remains unchanged.

If the standalone distribution requires companion files (for example, a bootstrap executable), install and preserve the complete verified distribution. Do not copy only one executable and assume it is self-contained.

Antigravity's own swarm/subagent/workflow capabilities may overlap with Nexa orchestration. Detect and use native capabilities where appropriate, but keep cross-runtime orchestration independent.

### OpenCode

Investigate current official documentation:

- https://opencode.ai/docs/
- https://opencode.ai/docs/cli/
- https://opencode.ai/docs/cli/acp

Verify:

- Installation and ARM64 compatibility in the selected Termux environment.
- Current ACP invocation (historically `opencode acp`; verify).
- Whether authentication is required for the selected provider.
- How provider/model configuration works.
- Session creation and resumption.
- Runtime capability support.

Do not require a Nexa account profile if OpenCode can run using an existing local configuration or without a provider login. If the selected model/provider requires credentials, explain and use its supported setup path.

## Protocol priority

1. ACP (Agent Client Protocol), when supported.
2. Official documented native API or structured event interface.
3. Another documented structured integration.
4. PTY/terminal fallback only when necessary.

A terminal fallback must be explicitly marked as limited. Do not pretend that parsing terminal text provides the same capabilities as ACP.

## ACP requirements

Read the current ACP specification and implement only verified protocol behavior.

Investigate and support as available:

- Initialization and capability negotiation.
- Session creation.
- Session loading/resumption.
- Prompt submission.
- Streaming message updates.
- Tool/activity updates.
- Permission requests and responses.
- Cancellation.
- Session termination.
- Error reporting.

Handle JSON-RPC framing correctly. Keep stdout reserved for protocol data and stderr for diagnostic output. Do not assume every runtime supports every ACP feature or extension.

Use a mock ACP server for automated tests, but do not claim real runtime compatibility until tested against the actual CLI.

# 7. Multi-agent orchestration engine

This is the core differentiator of Nexa Agent Hub.

The orchestration engine must be independent of any one runtime's internal swarm feature.

## Coordinator

The Coordinator may itself be any supported agent runtime/instance.

Responsibilities:

- Understand the user's task and constraints.
- Read relevant project instructions and context.
- Produce a task breakdown.
- Identify dependencies and parallelizable work.
- Assign tasks to suitable workers.
- Monitor progress and blocked tasks.
- Request status reports.
- Evaluate submitted results.
- Request revisions.
- Coordinate integration and conflict resolution.
- Produce a final summary with changed files, tests, limitations, and unresolved issues.

Do not expose private chain-of-thought. Store and exchange concise plans, decisions, findings, progress summaries, and task outputs.

## Worker agents

Each worker instance should have:

- Unique ID.
- Runtime adapter.
- Optional authentication/profile reference, only if applicable.
- Model/provider information when available.
- Role and instructions.
- Workspace and working directory.
- Session ID.
- Current task.
- Capabilities.
- Current status.
- Execution configuration.

## Orchestration modes

Support these modes as the architecture matures:

1. **Sequential:** A task starts after its prerequisite finishes.
2. **Parallel:** Independent tasks execute concurrently.
3. **Pipeline:** One agent's output becomes the next agent's input.
4. **Supervisor:** A Coordinator delegates and monitors workers.
5. **Reviewer loop:** Developer → Reviewer → Developer corrections → final verification.
6. **Hybrid:** Combines parallel, sequential, and supervisor patterns.

Allow configurable concurrency limits. Prevent duplicate assignment, uncontrolled retries, infinite agent loops, and unbounded token/usage consumption.

## Internal communication/message bus

Create a persistent, structured message system.

Message fields should include:

- Message ID.
- Sender agent.
- Recipient agent or group.
- Related task ID.
- Timestamp.
- Message type.
- Content or structured payload.
- Artifact references.
- Delivery/processing status.

Support:

- Direct agent-to-agent messages.
- Team broadcasts.
- Task assignment.
- Task result submission.
- Review requests.
- Progress updates.
- Blocked-task notifications.
- Coordinator instructions.

Persist relevant messages and events locally. Keep the user able to inspect communication history.

Do not assume agents can directly message each other through their own runtime. The orchestration engine should relay messages and provide relevant context to recipients.

## Task management

Each task should include:

- ID, title, and detailed description.
- Priority.
- Assigned agent.
- Dependencies.
- Status.
- Working directory/worktree.
- Input context and output artifacts.
- Review status.
- Error information.
- Created/updated timestamps.

Suggested statuses:

- Pending
- Assigned
- Running
- Waiting
- Review
- Completed
- Failed
- Cancelled
- Blocked

A task is not complete merely because a process exits successfully. Require a result and, where configured, verification/review.

# 8. Workspace and project management

Provide project-based workspaces.

Users should be able to:

- Create, import, rename, archive, and delete projects.
- Select a project directory using Android's Storage Access Framework where appropriate.
- Set project-specific instructions.
- Assign a default team.
- Maintain separate sessions and task history.
- Manage files and artifacts.
- Export project metadata and relevant history.

Respect the differences between app-private storage, Termux-private storage, and shared storage. Do not assume that a URI from the Storage Access Framework is a normal filesystem path. Implement a clear bridge or copy/import strategy where necessary.

## File explorer

Provide:

- Folder navigation.
- File viewing and editing.
- Syntax highlighting where practical.
- Search.
- Create/rename operations.
- Delete with explicit approval.
- Diff viewer.
- Change history.
- Artifact inspection.

Do not allow destructive file actions without user approval.

## Git integration

Provide, as supported by the chosen environment:

- Repository detection.
- Status.
- Branch listing and creation.
- Commit history.
- Diff viewer.
- Worktree management.
- Conflict detection.
- Controlled merge/integration.

## Multi-agent file safety

Do not let multiple agents silently overwrite the same working files.

Preferred strategy: separate Git worktrees or isolated branches per worker/task.

Before using worktrees, verify Git and filesystem support in the actual Termux environment.

If worktrees are unavailable or unsuitable, use task serialization, explicit file locks, or another tested isolation method.

The Coordinator must inspect changes before integrating them into the main project. Provide conflict visibility and a safe recovery path.

# 9. UI/UX design

Create a premium, native Android development workspace. Do not squeeze a desktop dashboard onto a phone.

Design principles:

- Native Android interaction.
- Clean, professional, information-rich layout.
- Dark and light themes.
- Responsive phone and tablet layouts.
- Restrained animations.
- Accessible contrast and touch targets.
- Clear agent identities and status indicators.
- No clutter or decorative gradients that reduce readability.

## Main navigation

Suggested destinations:

1. Home
2. Workspaces
3. AI Teams
4. Activity
5. Settings

## Home dashboard

Show:

- Recent workspaces.
- Active sessions.
- Active agents.
- Task summary.
- Recent events.
- Runtime/bridge connection health.
- Quick actions.

## Workspace screen

Tabs or sections:

- Overview
- Chat
- Team
- Tasks
- Files
- Git
- Sessions
- Project settings

## Team builder

Allow users to:

- Add/remove agent instances.
- Assign roles.
- Choose runtime and available account/profile.
- Configure model where supported.
- Select Coordinator.
- Choose orchestration mode.
- Set concurrency limits.
- Configure task permissions.
- Save reusable team templates.

Only show account selection when the runtime supports profiles. Otherwise show its authentication/configuration status.

## Live activity

Show:

- Agent and runtime.
- Profile/account label if applicable.
- Current task.
- Status.
- Latest activity.
- Duration.
- Tool activity where exposed.
- Errors and waiting/approval state.

Allow opening an individual agent session.

## Chat

Support:

- Streaming output.
- Markdown.
- Code blocks.
- File references.
- Attachments where supported.
- Agent/team mentions.
- Task creation.
- Session selection.
- Stop/cancel controls.
- Clear distinction between user, Coordinator, and worker messages.

## Task board

Allow users to inspect tasks by status, dependencies, assigned agents, outputs, reviews, and errors.

## Agent detail

Show runtime identity, authentication state, model/provider if known, capabilities, sessions, tasks, event timeline, connection state, and supported controls.

## Approval center

Centralize pending approvals for:

- Commands.
- File deletion or destructive edits.
- Git operations.
- Permission requests.
- Other sensitive actions.

Include a prominent **Stop All** action. Confirm the action and show which processes were actually stopped.

# 10. Android lifecycle and reliability

CLI agents may run for extended periods. Design around Android background execution limits and device-specific process management.

Investigate current Android requirements for foreground services, notifications, battery restrictions, and background execution.

Requirements:

- Explicit session lifecycle.
- Ongoing notification when legally/technically appropriate.
- Correct foreground-service type and permissions for the target SDK, if required.
- Graceful cancellation and process termination.
- Persistent session metadata.
- Checkpointing and recovery.
- Bridge disconnection recovery.
- Unexpected process-exit detection.
- Configurable concurrency.
- Battery-aware behavior.
- Clear warnings when the OS or manufacturer may terminate background work.

Do not promise indefinite execution. Do not assume WorkManager is suitable for supervising an interactive, long-lived CLI process.

# 11. Security and permissions

Security is mandatory.

- Protect app-managed secrets using Android Keystore-backed encryption.
- Do not log credentials or secret-bearing environment values.
- Do not expose tokens in UI or crash reports.
- Authenticate local bridge requests.
- Bind the bridge to loopback only.
- Validate all bridge inputs.
- Prevent command injection and path traversal.
- Restrict file access to approved workspace roots.
- Require confirmation for destructive operations.
- Provide explicit logout/profile removal where applicable.
- Support emergency cancellation.
- Do not give every worker unrestricted permissions.

Suggested permission modes:

1. Read-only.
2. Ask before modifying files.
3. Ask before executing commands.
4. User-approved automation limited to a defined workspace and allowed operations.

Respect each runtime's actual permission model. Do not imply that Nexa can override a runtime's security controls.

# 12. Additional extensibility

Design for future additions without making them blockers for the MVP.

## MCP integration

Manage compatible MCP servers and expose tools to agents that support them. Validate transport, authentication, and capability support per runtime.

## Skills manager

Manage reusable skills/instructions at project, team, or agent level. Show scope and precedence clearly.

## Prompt templates

Provide reusable Coordinator, Developer, Reviewer, Tester, and Researcher templates.

## Team templates

Examples:

- Android Development Team
- Full-Stack Development Team
- Code Review Team
- Bug-Fixing Team
- Testing Team
- Research Team

## Usage monitor

Show actual token, request, or quota data only when a runtime/provider exposes reliable information. Do not invent usage, costs, or limits.

## Runtime manager

Support controlled installation, update, verification, and removal of compatible CLI runtimes through Termux. Verify release integrity and architecture where possible. Explain commands and changes before execution.

## Remote execution (future)

Optional authenticated remote Linux execution. Not part of the initial MVP.

# 13. Data model

Design persistent entities and migrations. Suggested entities:

- WorkspaceEntity
- ProjectEntity
- ProjectInstructionEntity
- AgentRuntimeEntity
- RuntimeCapabilityEntity
- AuthProfileEntity (only where applicable)
- AgentEntity
- AgentTeamEntity
- TeamMemberEntity
- AgentSessionEntity
- TaskEntity
- TaskDependencyEntity
- AgentMessageEntity
- ArtifactEntity
- ApprovalRequestEntity
- ExecutionEventEntity
- GitWorktreeEntity

Use proper relationships, indexes, and retention rules.

Do not store credentials as ordinary database text. Separate non-sensitive profile metadata from protected secrets or runtime-managed authentication.

# 14. Implementation phases

Do not implement the entire product in one untested change.

## Phase 0 — Repository and feasibility audit

Before coding:

- Inspect repository structure, build system, current dependencies, target SDK, and existing architecture.
- Verify device/Termux assumptions.
- Check current Antigravity CLI Termux release and OpenCode support.
- Verify ACP specification and each runtime's actual implementation.
- Verify authentication requirements independently for each runtime.
- Verify whether multiple independent profiles are supported.
- Identify Android lifecycle and filesystem constraints.
- Produce a feasibility matrix: supported, unsupported, unverified, and fallback.
- Produce a concise architecture and phased plan.

Do not start by creating fake UI integrations.

## Phase 1 — Native foundation

- App shell and navigation.
- Design system.
- Database.
- Workspace management.
- Runtime registry.
- Basic agent/team models.

## Phase 2 — Termux backend

- Termux detection.
- Setup and permission guidance.
- Bridge installation/initialization.
- Secure local connection.
- Process lifecycle and diagnostics.
- Runtime detection.

## Phase 3 — ACP and first runtimes

- Generic ACP client.
- Antigravity adapter.
- OpenCode adapter.
- Authentication-state handling per runtime.
- Streaming UI.
- Session lifecycle and cancellation.

## Phase 4 — Authentication/profile support

- Runtime-specific login/configuration guidance.
- Optional profile management.
- Independent profile isolation only where verified.
- Reauthentication and health checks.
- Tests proving that sessions use the intended profile.

Do not block OpenCode setup on creating a Nexa account profile if it does not require one.

## Phase 5 — Orchestration

- Coordinator.
- Worker lifecycle.
- Message bus.
- Task creation and dependencies.
- Sequential and parallel execution.
- Supervisor and reviewer workflows.
- Concurrency and loop prevention.

## Phase 6 — Workspace and Git safety

- File explorer.
- Import/export.
- Diff viewer.
- Git integration.
- Worktrees or tested fallback isolation.
- Approval workflow.
- Change integration.

## Phase 7 — Advanced capabilities

- MCP.
- Skills.
- Team templates.
- Usage monitoring.
- Runtime manager improvements.
- Optional remote execution.

Do not advance while critical functionality in the current phase is broken.

# 15. Testing and acceptance criteria

Create unit, integration, and device-level tests.

At minimum, test:

1. Termux detection.
2. Bridge setup and authenticated connection.
3. Runtime detection and version reporting.
4. Antigravity CLI launch using its verified current interface.
5. OpenCode launch using its verified current interface.
6. ACP initialization and capability negotiation.
7. Correct JSON-RPC framing and stdout/stderr separation.
8. Streaming updates in the UI.
9. Session cancellation and process exit reporting.
10. Multiple agent instances.
11. Authentication state correctly reported as required, optional, or not required.
12. OpenCode can be configured without a Nexa-managed account profile when supported.
13. Antigravity login guidance works through its supported flow.
14. Separate Antigravity profiles are isolated only if the runtime supports it; prove this with tests.
15. Coordinator task creation and worker assignment.
16. Message persistence and routing.
17. Task dependencies.
18. Concurrency limits.
19. Prevention of duplicate tasks and uncontrolled loops.
20. File conflict detection.
21. Git change inspection and safe integration.
22. Destructive operations require approval.
23. Recovery after app restart and bridge disconnection.
24. Stop All behavior.

Use a mock ACP server for protocol tests. Clearly distinguish mock tests from real runtime tests.

Test real Antigravity and OpenCode CLI execution on a physical ARM64 Android device with the supported Termux distribution before claiming compatibility.

# 16. Development rules

1. Inspect the repository before editing.
2. Preserve existing working functionality.
3. Verify current official documentation and release behavior.
4. Never invent APIs, flags, or capabilities.
5. Never force account creation/login for a runtime that does not require it.
6. Never claim multi-account support without verified isolation.
7. Never use account rotation to evade quotas or restrictions.
8. Never put credentials in source code or ordinary logs.
9. Never bypass Android permissions.
10. Never silently delete user files.
11. Avoid monolithic classes and tightly coupled UI/runtime logic.
12. Do not leave critical buttons nonfunctional.
13. Clearly label unsupported capabilities.
14. Document external dependencies and licenses.
15. Prefer maintained libraries and minimize unnecessary dependencies.
16. Make processes observable, cancellable, and recoverable.
17. Do not replace a real integration with a hardcoded simulated response and call it complete.
18. If a requested feature is impossible or incompatible, explain the limitation and propose a technically sound alternative.
19. Ask the user only when an essential decision cannot be safely inferred; otherwise make a documented engineering choice.
20. Keep a development log and update the implementation plan as evidence changes.

# 17. Required deliverables

Deliver:

- Complete Android source code.
- Modular project structure.
- Termux bridge source and setup instructions.
- Runtime adapters.
- ACP implementation and protocol tests.
- Database schema and migrations.
- Unit and integration tests.
- Setup and troubleshooting documentation.
- Compatibility/feasibility matrix.
- Security and permission notes.
- Clear list of implemented, partial, unsupported, and future features.

At the end of each phase, report:

- What was implemented.
- What works in the real environment.
- What was tested and how.
- What remains incomplete.
- Known limitations and risks.
- The next recommended phase.

## Final product objective

Build a real, reliable, extensible native Android multi-agent AI workspace.

The user should be able to combine agents from different runtimes, providers, and—where supported—separate accounts, then coordinate them as one collaborative team through a shared workspace.

The product must be closer to a mobile AI development environment than a chat app or terminal emulator.

**Build a real product, not just a UI concept.**
