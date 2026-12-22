# Offline two-column language tables

For loose CSV and TSV, use a language filename such as locales/en/dialogue.csv. In the existing Unity SerializedFile adapter, an extensionless TextAsset such as dialogue_en can now be recognized by its exact first line. The inferred suffix is for review and parsing only. The stored Unity name is unchanged.

The supported header is lowercase key and value separated by a comma or tab. Either header field and stable ASCII keys may be double-quoted. A quoted value can contain a comma and doubled quotation marks. The full UTF-8 table must pass the existing size, key, row, replacement and placeholder checks. Only translated value spans change. The scanner leaves a BOM, CRLF, header, key spelling and existing Korean intact.

Multi-language columns, embedded line breaks, duplicate keys, conflicting names and unknown formats are outside this extension. No asset extraction or new container format is enabled. Use 한패 만들기, review the proposed changes and approve the backup and installation separately. Synthetic fixtures cover round trips, not retail compatibility.
