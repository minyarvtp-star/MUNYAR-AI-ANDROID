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
