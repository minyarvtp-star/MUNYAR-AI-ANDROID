# MUNYAR BRAIN — Android

MUNYAR BRAIN is a local-first knowledge assistant with a premium Arabic-first chat interface. It combines persistent on-device memory, a shared PostgreSQL knowledge graph, and online open-reference lookup. Its core answer path is deterministic and does not require a generative AI provider, model download, or provider API key.

## Experience
- ChatGPT-inspired conversation layout, navigation drawer, new-chat action, message composer, and source cards.
- Arabic RTL-friendly Material 3 interface with a custom MUNYAR identity.
- Memory, learning filters, knowledge map, and immutable project identity screens.
- Online search can be enabled or disabled from the top bar.

## Knowledge architecture
- Local SQLite memory retains user-taught facts between launches.
- Supabase/PostgreSQL stores shared concepts, subject-predicate-object relations, and source attribution.
- Full-text search and trigram indexing power the shared graph lookup.
- If local and shared memory cannot answer, the app searches Wikipedia's public API and shows source links.
- Users explicitly choose whether to save a found result into local memory; source URL, publisher, and license are retained in its provenance string.
- Every candidate still passes the LEARN / IGNORE / REVIEW gate.
- The project identity is stored separately from acquired knowledge.

## Shared database
The current Supabase project is shared with another app. MUNYAR BRAIN uses additive `brain_*` tables only and does not alter existing game tables:
- `brain_sources`
- `brain_concepts`
- `brain_relations`
- `brain_core_identity`

All tables have RLS enabled. Public clients can read approved knowledge and fixed identity only. Client-side writes to the shared corpus are denied; shared facts require trusted curation. See [database architecture](docs/BRAIN_DATABASE.md).

The first curated seed includes Arabic astronomy facts attributed to NASA pages. The shared database is deliberately not filled with unreviewed bulk data. It can grow incrementally through attributed and reviewed imports.

## Build
- Android min SDK 26, target SDK 35, JDK 17.
- `gradle testDebugUnitTest`
- `gradle assembleDebug`

The CI Debug APK is automatically debug-signed for installation/testing; it is not a Play Store release signature.

## Honest current limits
This is not a general-purpose language model and does not yet match ChatGPT's generative reasoning, coding, image understanding, or broad conversation abilities. Online lookup currently uses the shared knowledge graph and Wikipedia API. The shared graph search is lexical/full-text, not semantic embedding search. User learning remains on-device; cloud submission/moderation, conversation sync, richer source ingestion, contradiction resolution, and broad Arabic language understanding are future milestones.
