# MUNYAR BRAIN foundation

## Product direction
Replace external generative-model calls as the primary answer path with a local, persistent, explainable knowledge system. No provider API key and no downloaded language model are required.

## Three learning gates
- **LEARN:** explicit, clear, non-sensitive fact statements. Store subject–predicate–value relations with source and confidence.
- **IGNORE:** abusive, spam-like or clearly irrelevant content. Never promote it into the knowledge graph.
- **REVIEW:** ambiguous, sensitive or unparseable content. Do not promote it to trusted knowledge. Passwords, payment details, API keys and verification codes must not be retained as facts.

The initial gate is heuristic, not a perfect abuse detector or truth verifier. User claims are labelled user_taught and have moderate confidence. Independent corroboration and contradiction resolution are later milestones.

## Memory and identity
SQLite stores facts persistently on the device. A fact is a graph edge with subject, predicate, value, source, confidence and timestamp. Duplicate relations are prevented. The project's name, package identity, architecture, learning policy, provenance and no-provider-key policy are stored separately as foundational identity and are not overwritten by learning.

## UI
Arabic RTL, premium navy surfaces, electric blue and teal accents, MUNYAR mark, icon-led navigation and animated state transitions.

## Limitations
The first parser supports a small set of explicit Arabic/English fact patterns. It is not broad natural-language understanding and does not yet support autonomous web ingestion, semantic embeddings, contradiction resolution or independent truth verification. Knowledge is currently local to one device; export, backup and sync remain future work.
