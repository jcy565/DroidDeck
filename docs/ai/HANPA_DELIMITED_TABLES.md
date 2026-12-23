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
of model input and review. For these Unity headers only, quoted English and comment cells may contain
CRLF or LF, following [RFC 4180 section 2](https://www.rfc-editor.org/rfc/rfc4180#section-2)
with LF also accepted. For this single-locale layout, extra fields, bare CR and malformed
quotes remain unsupported.

Each nonempty physical English line is a separate review entry keyed by its
zero-based position, numeric Id and Key. Counts therefore refer to lines for
multiline cells. Empty lines retain their positions. The original separators,
outer quotes and comment cells remain outside the edit spans. Doubled quotes
are decoded for review and re-escaped on output. Each line must preserve its
own markers. Existing single-line keys stay unchanged. The decoded English
cell remains limited to 4096 characters and the 2048-entry budget includes
blank line positions. The reader still caps the table at 262144 characters. The normal language filename, size, placeholder, approval, backup
and stale-content checks still apply. Fixtures are synthetic.

## Unity CSV with a Korean destination

The same [Unity locale-column convention](https://docs.unity3d.com/Packages/com.unity.localization@1.5/manual/CSV.html#locale-columns)
allows several languages in one export. A supported example is
`Key,Id,Shared Comments,English(en),English(en) Comments,French(fr),Korean(ko)`.
After Key and Id, shared comments are optional. English(en) and Korean(ko)
must each occur once. French(fr), German(de), Spanish(es) and Japanese(ja)
are optional, in any locale order. A matching Comments column may immediately
follow each language. Duplicate, regional, custom or misplaced columns fail closed.

Only a nonempty single-line English source with an empty Korean destination
is offered for review. A multiline English source requiring translation rejects
the table. Metadata may span quoted lines. Counts cover eligible gaps.
Even whitespace in the Korean cell protects it from replacement. The draft
uses a distinct unityKo key with Id, Key and the English fingerprint.
Approval fills only selected empty Korean cells, then verifies all target values
by reparsing. Loose CSV and supported Unity TextAssets retain their respective
backup and restore flows. No locale is created or activated in the game.

CSV exports saved by spreadsheets may wrap each recognized header field in
double quotes, independently of other columns. The same exact layout is
required after removing one outer pair per field. Quoting cannot introduce
extra locale names, commas or embedded quotes in a header. An empty last
Korean cell is supported even when the file ends immediately after the comma.
