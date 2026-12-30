# Personal question-and-answer learning

MUNYAR BRAIN can be taught a reusable answer without requiring a model provider or API key.

## Teaching format

Use either format in the chat:

- `علّمني سؤال: ما عاصمة الأردن؟ جواب: عمّان`
- `علّمني: كم 2 + 2؟ | 4`

The app stores the question, answer, normalized question, source, confidence, and personal scope in its on-device SQLite database. Existing version-3 databases are upgraded additively to schema version 4; previous facts and conversations are retained.

## Retrieval

Question normalization removes Arabic diacritics and common spelling variants, then removes a small set of common question words. Retrieval ranks personal questions using token overlap and edit similarity. This is lexical matching, not semantic embeddings: it handles common rephrasings but does not understand every synonym or implied meaning. Low-confidence matches are not returned.

## Privacy boundary

Learned Q&A is stored locally with `scope=personal`. The shared Supabase knowledge graph remains read-only to the app client. A learned personal answer is not automatically submitted to the shared corpus. Future sharing must be a separate, explicit opt-in flow with review and source attribution.

## Tests

Unit tests cover both teaching formats, Arabic normalization, paraphrase retrieval, unrelated-question rejection, personal/shared scope separation, and incomplete input.
