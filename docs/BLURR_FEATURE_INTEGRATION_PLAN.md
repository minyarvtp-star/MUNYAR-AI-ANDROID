# MUNYAR BRAIN — Selective Blurr feature integration

## Non-negotiable baseline

MUNYAR BRAIN remains the product and source of truth. This work is additive and must not replace the application with the Blurr codebase. All changes are developed on `migration/blurr-base-munyar-2027`; `main` is not modified by this work.

Preserve the existing package/application identity, API gateway, audio session, accessibility and screen-vision services, task-plan approval flow, local knowledge store, reminders, overlay, and existing Android permissions unless a reviewed change is required and tested.

## Initial source audit

The original MUNYAR repository already contains:
- `VoiceForegroundService` and `LiveVoiceSession` for live voice.
- `MunyarAccessibilityService` and `ScreenVisionService` for user-authorized screen interaction/inspection.
- `TaskPlanStore` and the foreground-service plan events for staged tasks and user approval.
- `BrainCore`, `BrainStore`, `LearnedQaEngine`, and `BrainOnlineRepository` for local/shared knowledge.
- `FloatingAssistantService` and reminder receivers/services.

Do not import duplicate implementations of these capabilities from Blurr.

## Candidate features from Blurr

### 1. Context-aware clarification
Blurr's `ClarificationAgent` identifies incomplete instructions and asks for missing details. MUNYAR should adopt the behavior, not its Gemini API client. Implement a provider-neutral clarification contract, preserve recent conversation context, validate structured output, and fail closed for actions with missing or invalid required parameters. Never turn a model/API failure into an automatic "clear" result for a sensitive action.

### 2. Trigger and routine architecture
Blurr's trigger subsystem suggests a reusable trigger registry and scheduling model. MUNYAR already has reminder infrastructure; first compare semantics and Android exact-alarm/boot behavior. Only add new trigger types after defining explicit user consent, supported actions, cancellation, reboot recovery, and permission UX. Do not import Gson or broad background monitoring without need.

### 3. Wake-word activation
Blurr includes Porcupine wake-word services. This is a candidate only, not an immediate dependency: it requires licensing/key handling, foreground microphone compliance, battery tests, and a clear opt-in. Keep the existing push-to-talk/live session behavior unchanged until the wake-word path is separately proven.

### 4. Memory extraction
Blurr contains an LLM memory-extraction concept, but its current implementation is commented out and depends on its own Gemini client. MUNYAR already has local persistent memory and a learn/review/ignore policy. Reuse only the idea of extracting candidate memories asynchronously; require explicit consent, deduplication, provenance, sensitive-data filtering, and user review before persistent writes. Never copy the commented implementation as production code.

### 5. Agent decomposition and task logs
Blurr's clarification and task-oriented components motivate clearer separation of intent analysis, planning, validation, execution, and result reporting. MUNYAR's existing action allowlist and plan approval remain authoritative.

## Integration gates

For every feature:
1. Record the MUNYAR files and interfaces affected.
2. Avoid new dependencies unless a concrete need and license are verified.
3. Add unit tests for parsing, validation, cancellation, and failure paths.
4. Keep external provider secrets server-side; do not add secrets to the APK or Git.
5. Run Gradle unit tests, lint, and debug APK build in CI or a verified Android build environment.
6. Verify on physical Android devices for microphone, accessibility, background restrictions, battery, and Android-version behavior.
7. Do not merge to `main`, publish, or distribute without explicit release approval.

## First implementation sequence

1. Introduce a provider-neutral clarification result and action-parameter validation.
2. Integrate clarification before action-plan creation, without bypassing explicit approval.
3. Add tests for clear, incomplete, malformed, unsupported, and high-impact actions.
4. Audit reminder/trigger overlap before adding any new scheduler.
5. Evaluate optional wake-word support as a separate opt-in milestone.


## Expanded MUNYAR architecture audit (2027-01-02)

The repository already has important foundations that should be extended rather than duplicated:

- **Memory:** `BrainStore` uses local SQLite and already stores facts, decisions, chat messages, and learned Q&A. `MunyarBrain` applies a learn / ignore / review policy and screens several sensitive-data patterns. The next increment should add explicit, reviewable memory candidates with provenance, expiry/forget controls, deduplication, and a user-facing approval path. Do not copy Blurr's commented-out Gemini-based extractor.
- **Voice:** `LiveVoiceSession` already streams live audio, manages playback, interruption, echo cancellation, noise suppression, and transient user-consented screen frames. Keep the existing provider gateway and avoid introducing another model client into the APK.
- **Screen understanding:** Accessibility inspection and local OCR are already present. Improve confidence reporting, element targeting, and post-action verification before adding another vision SDK.
- **Routines:** `MunyarReminders` currently schedules an optional daily reminder. It is not a general routine engine. Extend it through a separate opt-in routine registry with explicit triggers, permitted action lists, cancellation, and audit history; do not run arbitrary model-generated routines in the background.
- **Task planning:** The current voice tool pipeline intentionally accepts one action per plan and verifies between steps. Preserve this incremental approval/verification model for now; multi-step orchestration can be introduced only with durable per-step state, cancellation, replay protection, and approval boundaries.

## Safety correction included in the current branch

An audit found that the previous auto-execution allowlist also contained generic screen taps and text-entry actions. These can activate destructive controls or submit content depending on the current screen. The branch now centralizes action risk policy and requires explicit approval for:
- tapping visible text or accessibility IDs;
- coordinate taps and long presses;
- swipes;
- typing into a focused field.

Passive navigation and inspection actions remain eligible for direct execution when explicitly requested. Unknown actions remain rejected by the input validator. This is a conservative baseline; the allowlist must be revisited whenever a new action is added.

## Full integration roadmap

### Phase A — Safe agent core
1. Complete the provider-neutral clarification contract and ensure every action path uses it.
2. Keep planning, validation, approval, execution, and result verification as separate stages.
3. Add per-action risk metadata, cancellation checks, idempotency protection, and structured execution outcomes.
4. Add regression tests for direct tool calls, approved plans, unsupported actions, malformed arguments, and interrupted/cancelled tasks.

### Phase B — Memory intelligence
1. Extract candidate preferences/facts from conversation context without persisting automatically.
2. Filter sensitive categories and credentials; retain source, timestamp, confidence, and expiry.
3. Present candidates for user review; support approve, edit, reject, and forget.
4. Deduplicate against existing facts and learned Q&A; keep personal memory local by default.
5. Never transfer personal memories to the shared knowledge graph without separate explicit consent.

### Phase C — Routines and triggers
1. Add a local routine model with schedule/event triggers and a strict action allowlist.
2. Require opt-in per routine and confirmation for sensitive actions at run time.
3. Provide pause, disable, delete, next-run visibility, and execution history.
4. Use WorkManager/AlarmManager according to the task semantics; do not add persistent polling.

### Phase D — Wake word and hands-free mode
1. Evaluate Porcupine or another supported engine separately, including commercial licensing and key management.
2. Make wake-word mode explicitly opt-in, with a visible microphone indicator and a one-tap stop control.
3. Test false activations, device compatibility, thermal impact, and battery consumption.
4. Respect Android microphone foreground-service and while-in-use restrictions; do not promise unrestricted always-on background listening.

### Phase E — Skills and app capabilities
1. Build a typed skill registry for supported app/system capabilities.
2. Discover installed apps only through supported Android package visibility.
3. Use App Intents/AppFunctions where appropriate and accessible, with Accessibility as a user-enabled fallback.
4. Require per-skill input validation, permission checks, and post-action verification.

### Phase F — Quality and release
1. Add telemetry that is local-first and privacy-preserving; no hidden screen/audio capture.
2. Add offline behavior, network recovery, latency budgets, and bounded resource usage.
3. Test Android API 26 through current target SDK, physical devices, Doze, background restrictions, permission revocation, and process death.
4. Run unit tests, lint/static checks, debug/release builds, and signed-artifact verification before any release.
5. Keep rollout and APK distribution separate from code integration; require explicit release approval.

## Dependency policy

Do not add Porcupine, Firebase, another Gemini SDK, or a second persistence layer just because Blurr uses them. Each dependency needs a demonstrated feature requirement, verified license, privacy review, maintenance check, and measurable benefit over the existing MUNYAR implementation.


## Phase G — Performance, responsiveness, and resource efficiency

Performance is a first-class release gate, not a final polish task.

### Baseline and measurement
- Record cold start, warm start, first interactive frame, voice-session connection time, screen-analysis latency, action completion latency, memory use, CPU use, and battery drain on representative low/mid/high Android devices.
- Use Android Macrobenchmark and Baseline Profiles where the project setup supports them; use Android Studio Profiler and Perfetto for trace-based diagnosis.
- Define regression budgets before optimization and compare the same build variants and devices.

### Runtime and UI
- Keep Compose state narrow and stable; prevent audio-level/status events from recomposing the entire screen.
- Throttle high-frequency audio-level UI updates and use lifecycle-aware collection.
- Keep I/O, OCR, image encoding, and network work off the main thread; bound queues and cancel obsolete work.
- Reuse existing OkHttp clients and executors where lifecycle-safe; close sockets, threads, and media resources deterministically.
- Cache only safe, bounded, invalidatable data; avoid unbounded image, transcript, or screen-frame retention.
- Reduce unnecessary recomposition, overdraw, large gradients, and oversized images; use vector assets for icons.
- Defer noncritical initialization until the feature is opened; avoid startup work for opt-in features.

### Network and agent pipeline
- Set explicit timeouts, retry only idempotent operations with bounded backoff, and expose offline/reconnecting states.
- Compress and size-limit transient visual payloads; do not upload frames continuously without user consent.
- Add cancellation propagation through planning, network, and execution stages.
- Measure model/tool round trips separately from local Android execution so latency bottlenecks are attributable.

### Quality gates
- No main-thread disk/network operations.
- No unbounded queues, polling loops, or leaked foreground services.
- No material cold-start, jank, battery, or memory regression against the recorded baseline.
- Run Macrobenchmark/Perfetto scenarios for app launch, scroll, voice start/stop, and overlay interactions.
- Test on a lower-memory device and under Doze, poor network, process recreation, and revoked permissions.

## Phase H — Unified black-and-orange design system

### Tokens
- Background: near-black `#090909`.
- Elevated surfaces: warm charcoal `#17120E` and `#21170F`.
- Primary action/accent: MUNYAR orange `#FF8126`.
- Secondary orange: `#FFA45B`.
- Primary text: warm near-white `#FFF1E6`; secondary text: readable warm gray.
- Error, warning, and success states may use semantic shades only when necessary, but must remain compatible with the black/orange system and meet contrast requirements.

### Coverage
- Apply tokens consistently to every Compose screen, dialogs, menus, buttons, tabs, selected states, cards, borders, icons, switches, sliders, text fields, progress indicators, notifications, launcher icon, and floating assistant.
- Remove legacy blue, cyan, and teal literals from production UI. Do not blindly recolor semantic status feedback where doing so would reduce clarity.
- Prefer Material 3 component color schemes and shared component wrappers over per-screen hardcoded colors.
- Maintain accessible contrast, touch target sizes, RTL layout, and system-bar appearance.

### Circular interaction indicator
- Replace the pill-shaped launcher with a compact circular MUNYAR mark.
- Provide a restrained orange ripple and scale-down/restore press animation.
- Return to its normal size after every press; prevent duplicate launches while the animation is running.
- Support accessibility description and long-press to hide; preserve the existing user-controlled overlay permission model.

### Visual acceptance
- Every screen and component must be reviewed in light/dark system settings, RTL, compact phones, large font settings, and accessibility scaling.
- No clipping, low-contrast labels, off-brand default Material controls, or inconsistent icon tints.
- Use one token source for the app theme and migrate remaining UI surfaces incrementally.
