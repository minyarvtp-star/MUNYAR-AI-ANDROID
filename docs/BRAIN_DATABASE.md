# MUNYAR BRAIN shared knowledge database

## Project isolation
The Supabase project already contains unrelated game tables. MUNYAR BRAIN adds only four `brain_*` tables and does not modify or delete existing game data.

## Schema
- `brain_sources`: canonical URL, title, publisher, language, license, attribution and fetch time.
- `brain_concepts`: canonical concepts, descriptions, language, approval state and generated full-text search vector.
- `brain_relations`: graph edges (subject, predicate, object), confidence, approval state, provenance and source.
- `brain_core_identity`: foundational project facts separate from learned knowledge.

Indexes cover full-text search, fuzzy concept-name matching, graph traversal and source foreign keys. The `brain_search` SQL function is SECURITY INVOKER, clamps result count to 1–50, and only returns approved nodes and edges.

## Access model
RLS is enabled on every table. Anonymous/authenticated clients receive SELECT only. Policies expose approved concepts and relations, approved source metadata, and immutable identity. No client role can write to the shared corpus. The service role is reserved for trusted ingestion/moderation services and must never be shipped in the Android app.

## Search and online sources
The Android client first calls `brain_search`. If no shared graph results are returned, it queries the public Wikipedia API in Arabic or English based on the query. Results include publisher, URL and license metadata. The user must explicitly save a result into local memory. Wikipedia content is attributed and identified as CC BY-SA 4.0.

## Seed content
The initial curated Arabic seed includes:
- Solar system contains the Sun.
- Earth is classified as a planet.
- The Sun is classified as a star.
- Earth orbits the Sun.
- The Moon is Earth's natural satellite.

Sources:
- https://science.nasa.gov/solar-system/solar-system-facts/
- https://science.nasa.gov/sun/facts/
- https://science.nasa.gov/earth/facts/
- https://science.nasa.gov/moon/facts/

The NASA site terms apply; the app stores source attribution and does not claim NASA endorsement.

## Growth strategy
Do not dump a huge unreviewed corpus into production. Build imports in subject-specific batches, preserve license and source metadata, deduplicate canonical concepts, validate relations, and stage new material before approval. Full semantic vector search is deferred because the project intentionally has no external embedding-model dependency. PostgreSQL full-text and trigram search are the current no-AI retrieval path.
