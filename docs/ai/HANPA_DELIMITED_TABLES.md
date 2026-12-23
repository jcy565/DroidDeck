# Offline two-column language tables

For loose CSV and TSV, use a language filename such as locales/en/dialogue.csv. In the existing Unity SerializedFile adapter, an extensionless TextAsset such as dialogue_en can now be recognized by its exact first line. The inferred suffix is for review and parsing only. The stored Unity name is unchanged.

The supported header is lowercase key and value separated by a comma or tab. Either header field and stable ASCII keys may be double-quoted. A quoted value can contain a comma and doubled quotation marks. The full UTF-8 table must pass the existing size, key, row, replacement and placeholder checks. Only translated value spans change. The scanner leaves a BOM, CRLF, header, key spelling and existing Korean intact.

Multi-language columns, embedded line breaks, duplicate keys, conflicting names and unknown formats are outside this extension. No asset extraction or new container format is enabled. Use 한패 만들기, review the proposed changes and approve the backup and installation separately. Synthetic fixtures cover round trips, not retail compatibility.

## Unity Localization English CSV exports

The [Unity Localization 1.5 CSV documentation](https://docs.unity3d.com/Packages/com.unity.localization@1.5/manual/CSV.html)
defines per-locale columns with optional comments. The offline reader accepts the
following exact single-locale headers in a language-named CSV or a supported
Unity TextAsset, including extensionless names such as `dialogue_en`.

- `Key,Id,English(en)`
- `Key,Id,Shared Comments,English(en)`
- `Key,Id,English(en),English(en) Comments`
- `Key,Id,Shared Comments,English(en),English(en) Comments`

Only the English value is offered for translation. Applying the reviewed patch
replaces that cell in the English table. It does not add a locale, import an
editor project or translate compiled Unity StringTable objects. Keys and positive
decimal signed-64-bit IDs must each be unique. A draft uses both for identity
and checks the source fingerprint. Empty cells stay empty. Comments stay out
of model input and review. CSV quotes, commas and doubled quotes are supported
on a single line. Multiple locales, extra fields and multiline records remain
unsupported. The normal language filename, size, placeholder, approval, backup
and stale-content checks still apply. Fixtures are synthetic.
