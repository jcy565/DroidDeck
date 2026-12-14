# 한글 패치 제작 (Korean Patch Studio)

## Product scope
Replace the planned automatic/live translation menu with **한글 패치 제작**. The goal is to produce a reusable, installable Korean localization patch for a user-selected game, not translate screen pixels or modify dialogue during gameplay.

## User flow
1. Select an installed game, then select 한글 패치 제작.
2. Detect supported engine, game version and localization format. Show what can be extracted and what cannot be supported.
3. Extract translatable strings into an isolated project with stable identifiers and source hashes.
4. Show string count, estimated API cost (only if model pricing is known), and let the user approve transmission of selected text. Never upload entire game files, secrets or saves.
5. Translate in resumable batches with a glossary, context, and placeholder protection. Allow editing and selective regeneration.
6. Validate placeholders, format, encoding, duplicates, Korean font coverage and required files. Unsupported formats must fail safely; never guess an engine-specific binary layout.
7. Generate a versioned patch package containing only permitted changed localization data or deltas, a manifest, target version/fingerprints, and instructions.
8. Preview changes, back up original files, and install only with user approval. Restore safely and refuse overwriting external changes without explicit resolution.
9. On game updates, compare source hashes/IDs, reuse unchanged translations, flag conflicts, retranslate changed strings after approval, validate and build a new patch.

## Implementation boundaries
- First milestone: read-only detection and export/import for one documented, fixture-tested text format; a separate project model and progress persistence.
- Engine-specific adapters behind a stable interface; expand to other formats only after tests and real-game validation. No universal compatibility claim.
- Keep patch project data outside original game files. Do not touch saved games. No root, DRM bypass, or redistribution of copyrighted original game assets. Patch sharing only where permitted by the relevant rights.
- Build, installation, rollback, font rendering and game update behavior require verification before release.
- Distinguish implemented, tested, and planned functionality in the UI and release notes.
