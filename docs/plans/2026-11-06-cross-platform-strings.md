# Strings across platforms and languages: options

Status: options for decision, 2026-11-06. Options for file names outside ASCII added 2026-11-16 (section 6.5), for
consideration. `StringEscape` added 2026-11-19 (section 6.4, and section 8's item 9). Also on 2026-11-19,
section 8's item 2 and the first step of its item 9 went into review, and section 1.7 was corrected: under a
Turkish default locale, `/` parses with the wrong precedence rather than failing to compile. Both are merged:
[#1402] on 2026-11-19 and [#1403] on 2026-11-20. Decision 11 was made on 2026-11-20: `Locale.ROOT` wherever a
locale is required. [#1404] carried it out in legend-pure the same day. The default-charset fixes for legend-pure
(section 8, item 1) went into review on 2026-11-20 as [#1405], which was merged on 2026-12-02. Decisions 9 and 10
were also made on 2026-11-20, and decision 1 for serialization: PELT files hold well-formed UTF-8, existing
versions keep the UTF-16 orders (O1), and path provider V1 allows only ASCII path segments. The PELT specification,
`docs/reference/pelt-format.md`, from the byte-identity plan's Phase 0, states them. On 2026-11-23, section 6.5
gained Windows device names outside ASCII. On 2026-12-01, sections 3 and 6.4 noted that `StringEscape` also writes
the strings in `toRepresentation`'s text since [#1410]. On 2026-12-10, sections 1.6, 6.4, and 6.5 noted that path
provider V1 has named its files with a `FilePathFormatter` and a copy of the hash of its own since [#1414], and
sections 1.6, 3, 6.2, 9, and 11 noted that PELT writers have rejected unpaired surrogates since [#1415]. On
2026-12-11, sections 6.5, 9, and 11, and decision 10, noted that they have rejected path segments outside ASCII
since [#1418]. On 2026-12-18, sections 1.2, 1.6, and 9 noted that classes and associations have not been able to
declare quoted property names since [#1422]. On 2026-12-30, sections 1.6 and 6.4 noted that reference IDs quote and
escape property names that need it, and that their parser accepts keys only as writers write them, since [#1434], and
sections 9 and 11 that the byte-identity plan's corpus has its first cases since [#1435]. On 2027-01-01, section 11
noted that the scans for case-only collisions and device names are done for legend-pure and legend-engine, and that the
byte-identity plan's decision 7 waits for those of downstream projects. Related: [byte-identical PELT
files](2026-10-15-pelt-byte-identity.md), [PELT consistency checks](2026-10-15-pelt-consistency-checks.md), [path
provider and reference ID versions](2026-10-16-pelt-path-provider-and-reference-id-versions.md), and the
[roadmap](2026-10-16-pelt-serialization-roadmap.md) for how they fit together.

## Purpose

The [byte-identity plan](2026-10-15-pelt-byte-identity.md) defines string order and length in UTF-16 code units
(its [section 5](2026-10-15-pelt-byte-identity.md#5-other-details-a-specification-has-to-pin-down)), and left
three string questions open: unpaired surrogates (its
[decision 6](2026-10-15-pelt-byte-identity.md#9-decisions-to-make)), case-only path collisions (its decision 7),
and the column units of source information (its
[F3](2026-10-15-pelt-byte-identity.md#f3-graph-to-content-rules-for-a-second-compiler)). Decision 1 here has since
settled its decision 6 for serialization, but the language-wide parts of these questions cannot be settled for
PELT alone. Column units belong to every parser and to every tool that shows a position. String lengths
belong to the Pure language, which runs in two Java engines, in generated Java, and in databases, and may one day
run in other languages. This document:

- describes how Legend handles strings today, in terms that do not depend on Java (section 1);
- sets out options for the string value, for source coordinates, for the language's string functions, and for
  serialization, and assesses a mixed approach (sections 3 to 7);
- lists hazards that do not depend on those choices, such as platform-default charsets and locales (section 8);
- says what the recommended combination changes in legend-shared, legend-pure, legend-engine, legend-sdlc, and the
  front ends (section 9);
- recommends, and proposes an order of work (sections 10 to 12).

Nothing in the byte-identity plan waits for these decisions except the text of its specification (its Phase 0) and
its rules for compilers (its Phase 6).

Statements marked *verified* were checked on 2026-11-06 at legend-pure `234ae818c`, legend-engine `c6aa1602956`,
legend-sdlc `ebf1f204`, and legend-shared `f9b8089`, by reading the code or by running small programs against
Temurin JDK 11.0.32, 17.0.21, 21.0.12, and 25.0.5 on Windows 11, legend-pure's generated M3 lexer, H2 2.1.214, and
DuckDB 1.4.5. Statements added to section 6.5 on 2026-11-16 were checked at legend-pure `3b5117ffb`, with small
programs on Temurin JDK 25.0.5, by reading the OpenJDK jdk17u, jdk21u, and jdk25u sources, and by scanning the jars
in a local Maven repository. Statements added or corrected on 2026-11-19 were checked at legend-pure `6352a7942`,
by tests on Temurin JDK 25.0.5, and by small programs on JDK 11, 17, and 25. Statements updated on 2026-11-20,
after those fixes merged, were checked at legend-pure `bfc29ad40` and legend-engine `cb5d33f4c65`, by reading the
code and with small programs on Temurin JDK 25.0.5. Statements corrected on 2026-11-22 were checked at legend-pure
`a67907c83`, legend-engine `cb5d33f4c65`, and legend-shared `f9b8089`, by reading the code. The legend-pure line
references in sections 1.3 and 1.4 are to `598375053`. Statements updated on 2026-12-02, after [#1405] was merged,
were checked at legend-pure `b17d33644`, by reading the change and scanning the sources. Statements updated on
2026-12-10, after [#1414] was merged, were checked at legend-pure `83946c6a1`, by reading the code, and those
updated after [#1415] was merged, with the line references outside sections 1.3 and 1.4 that it moved, at
`7566aec6b`. The reference to `SerializerV1` in section 1.6 is to `a7a6fe085`. Statements updated on 2026-12-18,
after [#1422] was merged, were checked at `eccb6f4b6`, by reading the change. The references to `CompiledSupport`
outside sections 1.3 and 1.4 are to `a58237a8d`.

## Terms

| Term | Meaning |
|---|---|
| Code point | A number from U+0000 to U+10FFFF. |
| Surrogate | A code point from U+D800 to U+DFFF. Reserved for UTF-16; never a character. |
| Unicode scalar value | A code point that is not a surrogate. What UTF-8 can encode, and what Rust's `char` holds. |
| Supplementary character | A scalar value from U+10000 up: most emoji, many CJK ideographs, and historic scripts. |
| UTF-16 code unit | A 16-bit value. A scalar value below U+10000 takes one, and a supplementary character takes two, a surrogate pair. Java's `char` is one, and `String.length()` counts them. |
| Unpaired surrogate | A code unit from U+D800 to U+DFFF that is not part of a pair. Java and JavaScript strings may hold one; UTF-8 cannot encode it. |
| UTF-8 byte | A scalar value takes one byte (ASCII), two (up to U+07FF), three (up to U+FFFF), or four (supplementary). |
| Grapheme cluster | What a reader sees as one character, such as a letter with combining marks, or a flag. Defined by Unicode Standard Annex 29, whose rules change between Unicode versions. |

| | U+0061 (a) | U+00E9 (e acute) | U+4E2D (a CJK ideograph) | U+1F600 (an emoji) |
|---|---|---|---|---|
| Code points | 1 | 1 | 1 | 1 |
| UTF-16 code units | 1 | 1 | 1 | 2 |
| UTF-8 bytes | 1 | 2 | 3 | 4 |

Three facts carry most of what follows:

1. UTF-16 code units and code points differ only for supplementary characters.
2. UTF-8 bytes and code points differ for every character outside ASCII.
3. Comparing UTF-8 bytes gives code point order. Comparing UTF-16 code units gives the same order except in one
   case: a supplementary character sorts before U+E000 to U+FFFF, since its first unit is a surrogate (U+D800 to
   U+DBFF).

How other environments count:

| Environment | Native unit |
|---|---|
| Java, JavaScript, C# | UTF-16 code units; unpaired surrogates allowed |
| Python | Code points; unpaired surrogates allowed |
| Rust | `str::len` counts UTF-8 bytes, and `chars` yields scalar values; a `String` cannot hold an unpaired surrogate |
| Go | `len` counts bytes; a `rune` is a code point |
| C | `char` strings are bytes; `wchar_t` is 16 bits (UTF-16) on Windows, and 32 bits (UTF-32) on Linux and macOS |
| Swift | `String.count` counts grapheme clusters |
| Monaco and VS Code | Columns in UTF-16 code units |
| Language Server Protocol (LSP) | UTF-16 by default; since 3.17, UTF-8 or UTF-32 if client and server agree |
| ANTLR | `ANTLRInputStream`, deprecated since 4.7, counts UTF-16 code units; `CharStreams` counts code points |

## 1. Where we are

In platform-independent terms, Legend today:

- treats a string as a sequence of UTF-16 code units, which may be ill-formed (1.1);
- counts, indexes, slices, and orders strings in UTF-16 code units (1.4 and 1.6), except where it relies on ANTLR's
  code point streams (all of legend-engine's parsers and three of legend-pure's, 1.3), on databases, most of which
  count code points (1.5), or on Java helpers that work in code points (`reverseString` and `split`, 1.4);
- reads source text as UTF-8, leniently, and stores strings as UTF-8 framed by byte counts, silently replacing what
  UTF-8 cannot hold (1.2 and 1.6);
- takes case mapping, and some conversions between text and bytes, from the JVM's default locale and charset, and
  character classes from the JDK's Unicode tables (1.7).

### 1.1 The string value

A Pure `String` is a Java `String`: a sequence of UTF-16 code units, which may include unpaired surrogates. Several
paths create them:

- **Literals.** The lexers accept a backslash-u escape with up to four hex digits (`M4Fragment.g4:50`), and
  `StringEscape` decodes each escape to a single code unit (`StringEscape.java:310`), so `'\uD800'` holds an
  unpaired surrogate. A supplementary character can only be escaped as a pair, such as `\uD83D\uDE00` for U+1F600.
  Section 8's item 9 lists the other escapes it accepts.
- **Functions.** `substring` can cut a pair in half (verified: the first unit of U+1F600 is a lone high surrogate).
  legend-engine's `char` casts its argument to a 16-bit `char` (`FunctionsHelper.java:290`), so 0xD800 gives an
  unpaired surrogate, and 0x1F600 gives U+F600 (verified).
- **Stores.** H2 slices in code units: `SUBSTRING(s, 3, 1)` of `a`, U+1F600, `b` returns the low surrogate U+DE00
  alone (verified).

Strings are never normalized (to NFC or otherwise), and two strings are equal when their code units are.

### 1.2 Source text

| Aspect | Today |
|---|---|
| Encoding | UTF-8, named explicitly (`FSCodeStorage.java:168`, `ClassLoaderFileNode.java:40`). Decoding is lenient: malformed bytes become U+FFFD without an error. |
| Byte order mark | Kept. The M3 lexer rejects U+FEFF with a token recognition error at 1:1 (verified), so a file saved with a BOM, as some Windows editors do, fails to parse. |
| Line terminators | The lexers start a new line at LF only, as ANTLR does; CR is whitespace and takes a column. Multi-line literals and documentation treat LF, CRLF, and CR as terminators and normalize them to LF (`MultilineTextLayout.java:50`), and single-line literals cannot contain CR or LF (`M4Fragment.g4:7`). So a CRLF checkout gives the same lines, token columns, and string values as an LF checkout (token positions verified). A lone CR ends a line in a multi-line literal and in editors, but not in line numbers. |
| Tabs | One column. |
| Identifiers | legend-pure: ASCII letters, digits, `_`, and `$` (`M4Fragment.g4:27`), except that column names may be quoted strings (`M3CoreParser.g4:495`), and so may a property's name where it is used (`M3CoreParser.g4:104`). Where a class or an association declares a property, the same grammar rule accepts a quoted name, but the parser has rejected it since [#1422]. legend-engine: any identifier may be a quoted string (`M3ParserGrammar.g4:8`), including package and element names (`CoreParserGrammar.g4:3`), so element names can hold any text. legend-sdlc: entity paths allow only ASCII letters, digits, `_`, and `$` (`EntityPaths.java`). |
| Composed text | legend-engine's grammar composer escapes string literals with `escapeJava` (`PureGrammarComposerUtility.java:123`, and `:106` for double-quoted strings), which writes each non-ASCII character as backslash-u escapes of its UTF-16 code units. Text it composes, including legend-sdlc's `.pure` entity files, is therefore ASCII, except where it writes strings unescaped: `convertString` escapes only when its caller asks, and `renderObject` never does (`PureGrammarComposerUtility.java:200` to `:204`), as for file generation configuration values. |
| In practice | 162 `.pure` files in legend-pure, and 233 in legend-engine, contain non-ASCII text, mostly punctuation in documentation. No `.pure` file in the four repositories contains a supplementary character, written literally or escaped (verified). |
| Line endings in git | None of the four repositories has a `.gitattributes` file, so Windows checkouts with `core.autocrlf=true` get CRLF. |

### 1.3 Source coordinates

m4's `SourceInformation` holds a source ID and 1-based start, main, and end positions. An end column is inclusive:
it is the column of the last character. Columns come from ANTLR's `charPositionInLine`, whose unit is the char
stream's:

| Parsers | Char stream | Start columns | End columns |
|---|---|---|---|
| legend-pure: M3 (`M3AntlrParser.java:701`), M4, diagram, graph, path, relational, aggregation-aware, enumeration mapping, and relation mapping | `ANTLRInputStream` | UTF-16 code units | Start plus the token text's UTF-16 length (`AntlrSourceInformation.java:86`): consistent |
| legend-pure: sections (`TopParser.java:57`), mapping (`MappingParser.java:191`), and operation (`OperationParser.java:158`) | `CharStreams.fromString` | Code points | Start plus the token text's UTF-16 length: mixed |
| legend-engine: every grammar parser, in 48 files (for example `PureGrammarParser.java:115`) | `CharStreams.fromString` | Code points | Start plus the token text's UTF-16 length (`ParseTreeWalkerSourceInformation.java:111`): mixed |

The section parser passes only line offsets to the parsers it calls (`TopGraphBuilder.java:91`), so its unit does
not reach the graph. Where the units are mixed, a token that contains a supplementary character gets an end column
past its last character. Lexing `let x = '<U+10B00>'; let y = 1;` with legend-pure's M3 lexer, where `<U+10B00>`
stands for that one character (verified):

| Token | Columns with `ANTLRInputStream` | Columns with `CharStreams` |
|---|---|---|
| The string literal | 9 to 12 | 9 to 12, though it ends at 11 |
| The first `;` | 13 | 12 |
| `y` | 19 | 18 |

So the same source gets different columns from legend-pure and from legend-engine whenever a supplementary
character precedes a position on its line, and legend-engine's end columns can overlap the next token.

The columns reach:

- error messages, and the many tests that expect them;
- Pure code, through `meta::pure::functions::meta::sourceInformation`, which returns lines and columns;
- PELT, which stores six integers per node and records no unit (`SerializerV1.java:313`), and element membership,
  which compares positions (`SerializerV1.isExternal`);
- legend-pure's language server, which turns them into LSP positions by subtracting one (`SourceInfoUtil.java:30`)
  without negotiating a position encoding, and so relies on UTF-16 columns, LSP's default. Twelve of its files use
  columns, including semantic tokens, whose lengths are in the same encoding, and the debug adapter; the MCP server
  reports columns too (`PureTools.java`);
- Studio and the Pure IDE, whose Monaco editors count UTF-16 code units. Unless they convert, which this review did
  not check since legend-studio is outside it, their markers already start one unit early for each supplementary
  character earlier on the line, because legend-engine's columns count code points.

### 1.4 The language's string functions

The functions' documentation speaks of characters without defining them. In both Java engines:

| Function | Unit or rule | Code |
|---|---|---|
| `length` | UTF-16 code units | `CompiledSupport.java:1699`; interpreted `Length.java:49` |
| `substring`, `substr` | UTF-16 indexes; can split a pair | `CompiledSupport.java:1676`; `SubString.java:56` |
| `indexOf`, `lastIndexOf`, `idxOf` | UTF-16 indexes | `CompiledSupport.java:1661` |
| `reverseString` | Code points: `StringBuilder.reverse` keeps pairs together (verified) | `CoreHelper.java:1229`; `ReverseString.java:51` |
| `toUpper`, `toLower` | Java's full case mapping in the root locale (the JVM's default locale before [#1404]; the Java platform binding's generated code still uses the default, 1.7); the length can change (U+00DF uppercases to `SS`) | `CoreHelper.java:1234` and `:1239`; `ToUpper.java:52` |
| `trim` | Removes code points up to U+0020 (`String.trim`) | `CoreHelper.java:1244`; `Trim.java:51` |
| `ltrim`, `rtrim` | Remove Java whitespace (`StringUtils.stripStart` and `stripEnd`), so they disagree with `trim`: only `trim` removes U+0001, and only `ltrim` and `rtrim` remove U+2003 (verified) | `CoreHelper.java:1249`; `LTrim.java:52` |
| `split` | `StringTokenizer`: the separator is a set of code points, and empty pieces are dropped, though the documentation says the separator is matched literally. `'ab'->split('ba')` returns an empty collection (verified). | `CompiledSupport.java:210`; `Split.java:54` |
| `compare`, `sort`, `<` | UTF-16 code unit order (`String.compareTo`) | `CompiledSupport.java:605` |
| `ascii` (legend-engine) | The first UTF-16 code unit | `FunctionsHelper.java:285` |
| `char` (legend-engine) | The argument cut to 16 bits | `FunctionsHelper.java:290` |
| `encodeBase64`, `decodeBase64`, `encrypt`, `decrypt` (legend-engine) | UTF-8 in compiled mode; the platform default charset in interpreted mode | `FunctionsHelper.java:249`; `EncodeBase64.java:52`; `Cipher.java:56` |

The Java platform binding generates the same Java: `length` becomes `(long) s.length()`, and `substring` becomes
`s.substring(...)` (`stringLibraryTests.pure:98` and `:61`).

### 1.5 Pushed-down execution

Relational dialects map `length` to their own functions. For the string `a`, U+1F600, `b`:

| Where | Function | Result |
|---|---|---|
| Java engines, and the Java platform binding | `String.length()` | 4 |
| H2 2.1.214, a default PCT store (`h2Extension2_1_214.pure:237`) | `char_length` | 4 (verified); `SUBSTRING(s, 3, 1)` returns an unpaired surrogate |
| DuckDB 1.4.5, a default PCT store (`duckdbExtension.pure:254`) | `length` | 3 (verified); `substring(s, 3, 1)` returns `b` |
| DB2 (`db2Extension.pure:165`) | `CHARACTER_LENGTH(s, CODEUNITS32)`: code points, by request | 3 |
| Snowflake, BigQuery, Databricks, and Trino | Functions their vendors document as counting characters | 3 expected; not verified |
| SQL Server (`sqlServerExtension.pure:141`) | `len`, documented to count UTF-16 code units unless the collation supports supplementary characters, and to ignore trailing spaces | 4 expected; not verified |
| ClickHouse (`clickHouseExtension.pure:118`) | `length`, documented to count bytes (`lengthUTF8` counts code points) | 6 expected; not verified |

The two default PCT stores disagree with each other, and Java agrees with H2. No PCT test uses a supplementary
character, so nothing reports it.

### 1.6 Serialization

| Aspect | Today |
|---|---|
| String bytes | UTF-8 (`StringWriterV3.java:135`, `AbstractBinaryReaderWriter.java:56`). An unpaired surrogate was written as `?` (0x3F) without an error (verified) until [#1415]. Since then, element version 1 rejects a String value or instance name that holds one, saying where it is, and every string index version rejects any string that holds one. Readers decode leniently: malformed UTF-8 becomes U+FFFD. |
| Length prefixes | UTF-8 byte counts, in the string index and in m4's `writeString`. |
| String index order | UTF-16 length, then UTF-16 code unit order (`StringWriterV3.java:308`). |
| Other orders | Module metadata (`String.compareTo`, at the five sites that the byte-identity plan lists in its section 1.1), node properties by name (`SerializerV1.java:598`), and candidate paths in reference ID generation, by UTF-16 length and then code unit order (`ReferenceIdGenerator.java:412`). The last is a generation rule: it decides content, not only its encoding. |
| Reference ID text | Keys are escaped by `StringEscape.escape` (`GraphPath.java:902`). It puts a backslash before `'` and `\`, writes `\b`, `\t`, `\n`, `\f`, and `\r` for those five control characters, and writes every other code unit outside U+0020 to U+007F as a backslash-u escape with four uppercase hex digits (`StringEscape.java:150` to `:156`). Since [#1434], a property name that is not made only of ASCII letters, ASCII digits, `_`, and `$` is quoted and escaped in the same way (`GraphPath.java:493`). So IDs are ASCII, with UTF-16 escapes. Until then, such a name was written as it is, and could have put other text in an ID (`pelt-format.md`, section 12), though Pure source has not been able to declare one since [#1422]. legend-pure's own code has done the work since [#1402]; a third-party library did before (6.4). |
| Source information | Six integers per node, in the unit of whichever parser produced them. No unit is recorded. |
| File names | Each path segment, extension included, is limited to 126 UTF-16 code units, to fit 255 bytes of UTF-16 (`FilePathProviderExtensionV1.java:39`, since [#1414]). The overflow hash runs over code points (`FilePathProviderExtensionV1.java:116`). Linux file systems such as ext4 limit a name to 255 bytes, which 126 characters from U+0800 to U+FFFF exceed in UTF-8 (378 bytes). This cannot happen today, since legend-pure's grammar allows only ASCII element names. Section 6.5 has options for names outside ASCII. |

### 1.7 Platform dependencies outside Unicode

- **Default charset.** On the Windows 11 machine used for this review, JDK 17's default charset is windows-1252,
  and JDK 25's is UTF-8 (verified); JDK 18 made UTF-8 the default everywhere. Before JDK 18, Linux takes the
  default from the locale, which in minimal containers is often the C locale, and so ASCII. legend-engine builds on
  JDK 17, and legend-pure supports JDK 11 to 25. Code that uses the default charset therefore behaves differently
  with the OS, the locale, and the JDK:
  - legend-pure, until [#1405] (the line references are to the code before it, at `a67907c83`): the output that the
    test runner captured from each test (`TestRunner.java:173` to `:190`), service URL arguments
    (`PurePattern.java:108`), CSV files (`CsvReader.java:72`), and Java sources that javac finds on the class path
    (`MemoryFileManager.java:60`), each verified by a test that fails under a windows-1252 default charset; skipping
    a CSV file's start lines, which compared the separator's bytes with characters cut to their low byte, so that
    U+010D before a line feed passed for a carriage return whatever the charset (`CsvReader.java:111`, verified);
    and the `.par` indexes (`PureRepositoryJarBuilder.java:126` and `:155`, `PureRepositoryJarMetadata.java:96` to
    `:124`), which hold element paths, ASCII today because the grammars allow only ASCII names. Pure source IDs are
    ASCII too (`CodeStorageTools.java:29`), so the code coverage files, which hold only source IDs and numbers,
    never depended on the charset. A scan of the compiled classes for default-charset calls found these, and many in
    tests. [#1405] fixed them all (section 8, item 1), and a scan of the sources at `b17d33644`, tests included,
    found none left;
  - legend-engine: the interpreted `encodeBase64`, `encrypt`, and `decrypt` (`EncodeBase64.java:52`,
    `Cipher.java:56`, and `Decipher.java:56` and `:63`), whose compiled counterparts use UTF-8, so the two modes
    disagree for non-ASCII text on Windows with JDK 17; JSON property encryption
    (`JsonPropertySerialization.java:105` and `:121`); and the Pure IDE server's responses (`PureSession.java:185`,
    `Suggestion.java`);
  - legend-shared: the basic authentication header (`BasicAuthenticationProvider.java:36`), and the static server's
    copy of its configuration (`Server.java:56` to `:64`).
- **Default locale.** `String.toLowerCase()` and `toUpperCase()` use the JVM's default locale. In Turkish and
  Azerbaijani, `I` lowercases to U+0131 (dotless i), and `i` uppercases to U+0130; Lithuanian has rules of its own.
  In legend-pure, [#1403] fixed every site below except Pure's `toUpper` and `toLower`, which [#1404] fixed
  (section 8, item 2). The legend-pure line references below are to the code before [#1403], at `6352a7942`.
  - The M3 parser derived function names, and the names it compares to decide precedence, from operator enum
    names this way (`AntlrContextToM3CoreInstance.java:641`, `:653`, `:1802`, and `:1917`). With a `tr-TR` default
    locale, `MINUS` and `TIMES` became `m\u0131nus` and `t\u0131mes` (verified), so any source that used `-` or `*`
    named functions that do not exist and failed to compile. `/` failed silently instead: its function is always
    named `divide`, but the precedence check compared `d\u0131v\u0131de`, which names no operator, so `1 + 6 / 3`
    parsed as `(1 + 6) / 3`, and `1 < 6 / 3` as `(1 < 6) / 3` (verified). An earlier version of this section said
    that `/` would fail to compile.
  - Pure's `toUpper` and `toLower` followed the server's locale until [#1404]. The Java that legend-engine's Java
    platform binding generates for them still does (`stringLibraryTests.pure:69` and `:71`), and its relational
    bindings upper-case column labels the same way (`relationalClassResult.pure:334`, and
    `graphFetchRelational.pure:373` and `:827`) (verified).
  - legend-sdlc derives Maven artifact IDs from enum names the same way (`MavenProjectStructure.java:387`,
    `MultiModuleMavenProjectStructure.java:519`).
  - So did build-time generators (`M3ToJavaGenerator.java:1070`, `:2367`, and `:2753`, and
    `M3LazyCoreInstanceGenerator.java:878` through the default-locale overloads in `TextTools.java:386`). With a
    `tr-TR` default locale, their output referred to Java names that do not exist, such as
    `STR\u0130NG_TO_COREINSTANCE_FN`, so it did not compile (verified).
  - Fixing these found more: the relational grammar rejected column and join types such as `integer`, `bigint`,
    and `(inner)`, and case-insensitive searches missed matches, both of sources and file names and in the
    language server's completion and workspace symbols (verified).
- **Unicode tables.** Character properties come from the JDK. The compiler uses them in the multi-line layout
  (`Character.isWhitespace`) and in graph path validation (`Character.isLetterOrDigit`, `GraphPath.java:1136`).
  Java's whitespace set is the same on JDK 11, 17, 21, and 25 (verified): U+0009 to U+000D, U+001C to U+0020,
  U+1680, U+2000 to U+2006, U+2008 to U+200A, U+2028, U+2029, U+205F, and U+3000. It is not Unicode's `White_Space`
  property, which Rust's `char::is_whitespace` follows: that adds U+0085, U+00A0, U+2007, and U+202F, and leaves
  out U+001C to U+001F.
- **File systems.** Windows and macOS are case-insensitive by default, both for PELT directories (the byte-identity
  plan's decision 7) and for legend-sdlc's entity files. Windows also reserves device names. On the Windows 11
  machine used for this review, `aux`, `con`, and `lpt1` work as directory names, but `nul` does not: creating it
  does nothing, and writing `nul/x.pelt` fails (verified). On the same machine, Windows 11 build 26300,
  `RtlIsDosDeviceName_U`, which classifies a path without opening it, finds only `NUL` without an extension to be a
  device name once a path has a directory, so `NUL.pelt` and `CON.pelt` are ordinary file names there (verified).
  Earlier Windows versions reserve `CON`, `PRN`, `AUX`, `NUL`, `COM1` to `COM9`, and `LPT1` to `LPT9`, with or
  without an extension.
- **Numbers as text.** Pure renders Floats with `DecimalFormat` and English symbols (`CompiledSupport.java:138`),
  which does not depend on the locale, and gave the same output on JDK 17 and 25 for 200,008 doubles (verified).
  `Double.toString` changed in JDK 19: 2,695 of 1,000,008 doubles print differently on JDK 17 and 25, such as
  `2.0E23`, which JDK 17 prints as `1.9999999999999998E23` (verified). Anything that renders Floats with
  `Double.toString` depends on the JDK. `String.format` and `printf` take their digits from the default locale:
  `%d` writes Arabic-Indic or Persian digits under `ar-EG`, `ar-SA`, and `fa-IR` (verified on JDK 11, 17, and 25).
  The interpreted engine's code coverage files were written this way until [#1403] (section 8, item 2), and
  legend-pure's progress messages, logs, test reports, and some error messages until [#1404], where a German default
  locale also wrote `1,50` for 1.5 (verified).

## 2. Requirements

| # | Requirement |
|---|---|
| R1 | The same sources compile to the same graph and the same PELT files on Linux, Windows, and macOS, with any supported JDK, default locale, default charset, and line-ending convention. |
| R2 | A non-Java implementation can follow every rule with ordinary library support. |
| R3 | Positions shown in editors (Studio, the Pure IDE, and LSP clients) point at the intended characters. |
| R4 | A Pure function gives the same answer in Java as in every store it is pushed down to, or the difference is documented for that store. |
| R5 | No string changes silently: encoding, decoding, and slicing never replace or drop characters. |
| R6 | Existing binaries keep loading, and format changes follow the roadmap's shared rules. |

Today, R3 and R4 fail after supplementary characters, and R5 fails for unpaired surrogates and malformed input. R1
failed on the default locale, in legend-pure's parsers and generators, until [#1403]. It still fails on
case-insensitive file systems for modules whose element paths differ only in case (the byte-identity plan's
decision 7): unpacked on Windows, legend-engine's `core_analytics_quality` loses four of its files.

## 3. The string value

- **V1. Sequences of UTF-16 code units** (today). Unpaired surrogates exist in memory, but PELT rejects them (it
  turned them into `?` until [#1415]), and UTF-8 text such as JSON, Rust strings, and most databases cannot hold
  them. A second implementation would need an encoding such as WTF-8 only to represent them.
- **V2. Sequences of Unicode scalar values,** that is, well-formed text. This is what UTF-8, Rust, protobuf, and
  I-JSON (RFC 7493) require. Java keeps using `String`, and the rule is enforced where strings are created or
  enter.
- **V3. Sequences of code points, surrogates included** (Python's model). The same storage problem as V1.

**Recommendation: V2.** It removes the one kind of string that cannot cross a language or format boundary, and with
it the question of how to store one. Enforcement points:

- **Literals:** an unpaired surrogate escape is a parse error, with its position (legend-pure's `StringEscape`, and
  legend-engine's `PureGrammarParserUtility.fromGrammarString`). A pair of escapes stays valid. A code point
  escape, such as `\u{1F600}`, would let a supplementary character be written as one escape (decision 12).
  `toRepresentation` writes an unpaired surrogate as such an escape (6.4), so its text for a string that holds one
  would not read back until the points below leave no such string.
- **Functions that create strings:** `substring` and its relatives under UTF-16 indexes, which cannot split a
  character under code point indexes (section 5); legend-engine's `char`, which should reject surrogates and values
  above U+10FFFF; and decoding functions such as `decodeBase64`, which should decode strictly.
- **Data from outside** (stores, JSON, and files): reject it, or replace with U+FFFD and say so (decision 2).
- **PELT writers:** reject, as the byte-identity plan's decision 6 requires, decided on 2026-11-20, and as they
  have since [#1415]. Under V2 this is a backstop.

The byte-identity plan's Phase 2 scanned for unpaired surrogates before writers rejected them: no tracked file in
legend-pure, legend-engine, legend-sdlc, or legend-shared escapes one, apart from Java unit tests of string tools.
The same scan informs the rule for literals.

## 4. Source coordinates

| | C1. UTF-16 code units | C2. Code points | C3. UTF-8 bytes |
|---|---|---|---|
| Used today by | legend-pure's M3 parser and most of its DSL parsers | legend-engine's start columns, and three legend-pure parsers | Nothing |
| Matches | Monaco, VS Code, LSP's default, Java, JavaScript, and C# | Python, Rust's `chars`, LSP's `utf-32`, ANTLR's `CharStreams`, and the language under L2 | Byte offsets in Rust, C, and Go; tree-sitter; LSP's `utf-8` |
| Columns it changes in these repositories | legend-engine's, after a supplementary character: none in practice, since their sources have none | legend-engine's end columns, where they are wrong today | Every column after a non-ASCII character on its line, which documentation makes common |
| ANTLR support | `ANTLRInputStream`, deprecated since ANTLR 4.7 | `CharStreams`, the supported API | A custom char stream |
| What an emoji counts as | Two | One | Four |
| Conversion for UTF-16 editors | None | Per line, from the line's text | Per line, from the line's text |

Two more options are rejected. Grapheme clusters and display widths depend on the Unicode version or the font, so
they cannot be reproduced. Offsets from the start of the file, in place of lines and columns, would change m4's
`SourceInformation`, the metamodel, PELT, and every consumer for no gain over C2.

Every option is cheap in any language, since a lexer can count all three units at once. The choice is about
meaning, alignment, and conversions.

**Rules that hold whichever unit is chosen,** to be written into the byte-identity plan's rules for compilers (its
Phase 6):

- Lines end at LF, CRLF, or CR, as LSP and the Java Language Specification define them, or at LF only, as today
  (decision 4). Terminators never take a column, so a CRLF file and an LF file have the same coordinates. A lexer
  can get this by normalizing terminators in the char stream it reads, so that token text and indexes stay
  consistent.
- A leading U+FEFF is not part of the text. It is dropped before lexing and takes no column (decision 5).
- A tab is one unit.
- Columns are 1-based. An end column is the column of the last character, in the same unit as the start column,
  computed from the token's stop index rather than from the length of its Java text.
- A position inside an island, such as a `#...#` block or a section, adds the island's offset in the same unit.

**Recommendation: C2.**

- legend-engine already counts start columns in code points. C1 would change how every legend-engine parser
  computes columns, either by moving its 48 files to a deprecated stream type or by converting every position; C2
  moves nine legend-pure parser setups to the supported stream type.
- It changes no column in legend-pure's sources or legend-engine's, or in any source without supplementary
  characters, so test expectations and PELT bytes stay as they are. Only positions after a supplementary character
  on the same line change.
- It counts what a reader counts, apart from combining sequences.
- It agrees with the language under L2 (section 5), so Pure code that combines `sourceInformation` columns with
  `substring` stays consistent.
- Code that takes text through the char stream (`getText(Interval)`), as nearly all the grammar code in both
  repositories does, is unaffected. Code that indexes the Java string with token indexes must change; the one case
  found is `FunctionDescriptor.java:275`, which already mixes the two, since it uses a code point stream.
- The cost is conversion where an editor counts UTF-16 code units: the language server converts with the document's
  text, or uses `utf-32` where a client offers it, and Studio and the Pure IDE convert in the browser. Studio needs
  that conversion for legend-engine's columns already.

**PELT.** No format change: files record no unit, and the change alters only positions after a supplementary
character on the same line. Files built before the change keep UTF-16 columns on such lines, and nothing needs to
detect that: the consistency checks ignore source information, and the byte-identity plan's corpus is versioned by
release. The release notes say from which release columns count code points.

## 5. Counting in the language

- **L1. UTF-16 code units** (today, but written down). Nothing changes, and `length` stays O(1) in Java. But
  `substring` can split a pair, which V2 rules out, so slices would have to reject cuts inside pairs. An emoji
  counts as two, and most stores disagree.
- **L2. Code points.** Agrees with V2, since no slice can split a character; with most stores; with Python and
  Rust; with `reverseString` already; and with C2. The costs:
  - Results change for strings with supplementary characters: rare in models, but possible in data, such as emoji
    in free text.
  - Speed in Java: `codePointCount` returns at once for Latin-1 strings and scans the others, and
    `offsetByCodePoints` always scans (verified in JDK 17's sources). A helper that uses UTF-16 indexes directly
    when `codePointCount` equals `length` keeps ASCII and Latin-1 text as fast as today.
  - Stores: H2 needs a code point formulation or a PCT exclusion; ClickHouse needs its UTF-8 functions
    (`lengthUTF8`, `substringUTF8`, and `positionUTF8`); and SQL Server needs a formulation that counts a pair once
    and keeps trailing spaces.
  - The Java platform binding's generated code changes, and so do the tests that expect its code.
- **L3. UTF-8 bytes.** Matches only byte-counting functions, such as ClickHouse's `length`, and surprises users.
  Rejected.
- **L4. Grapheme clusters.** Depend on the Unicode version and cost a segmentation per call, and few stores can
  compute them. Rejected as the default, though a separate function could offer them.

Functions that do not count, such as `contains`, `startsWith`, `endsWith`, `replace`, and equality, give the same
results under L1 and L2 for well-formed strings.

**Recommendation: L2, as a language decision** (decision 6). It changes what Pure functions return, so it needs its
own decision and release note. PELT content does not depend on it, so the byte-identity work does not wait for it.
legend-pure and legend-engine change together, with PCT tests that use supplementary characters on every store, and
the functions' documentation says that a character is a Unicode scalar value. `trim` and `split` are settled at the
same time (decisions 7 and 8).

## 6. Serialization

### 6.1 Length prefixes

UTF-8 byte counts, as today. A reader can skip or allocate without decoding, and every language has the count at
hand. The specification says so in its section 2.2: "A length that precedes UTF-8 bytes counts the bytes." Its
digest encoding (section 10.1), which the consistency checks also use for paths, writes a `u32` count of UTF-8
bytes.

### 6.2 Well-formed UTF-8

Files hold well-formed UTF-8, and writers reject unpaired surrogates (section 3). Decided on 2026-11-20, as
decision 1's part for serialization, and carried out in legend-pure by [#1415]. Loaders may keep decoding
leniently, for speed. The conformance tools and the corpus tests decode strictly, so a malformed file fails where it
is checked.

### 6.3 Orders

| | O1. UTF-16 (today) | O2. Code points | O3. UTF-8 bytes |
|---|---|---|---|
| Sort key | Code units; the string index puts the UTF-16 length first | Code points; the string index puts the code point count first | Bytes; the string index puts the byte length first |
| Existing files that change | None | Those with a supplementary character in a sorted string | Those with any non-ASCII sorted string, such as documentation |
| Java | Built in | A comparator and a count | The writer has the bytes anyway |
| Rust | `encode_utf16().count()`, and comparing `encode_utf16()` iterators | `chars().count()`, and `cmp`, since byte order is code point order | `len()` and `cmp` |
| C | A short loop | A short loop | `memcmp` |

**Decided on 2026-11-20 (decision 9):** O1 for every existing version, specified exactly, with test vectors that
put supplementary characters next to U+E000 to U+FFFF. It is cheap in any language, and it changes nothing.
Reference ID generation keeps its order until a new reference ID version (see the
[versions plan](2026-10-16-pelt-path-provider-and-reference-id-versions.md)), since that order decides content.

**Recommended for later versions:** a string index, metadata, or element version created later for another reason
uses O3, as the specification allows (its section 2.3). Decision 9 covers existing versions only.

### 6.4 Reference ID text

Keep the backslash-u escapes of UTF-16 code units. They are an encoding rule, ASCII, and easy to produce anywhere
(Rust has `encode_utf16`). The specification states them (the byte-identity plan's Phase 0, item 5).

**Own the code that writes them.** `StringEscape` was built from commons-lang3's `text.translate` classes, so a
third-party library defined this part of the format, and each consumer picked the library's version: legend-pure
pins 3.5, and legend-engine 3.18.0. That package has been deprecated since 3.6, in favor of commons-text, and it was
m4's only use of commons-lang3. Nothing had changed: on nine versions from 3.5 to 3.20.0, `escape` writes the same
text for every code unit, for a sample of supplementary characters, and for unpaired surrogates, and `unescape`
gives the same results on 45 edge cases (verified). [#1402], the first step of section 8's item 9, replaced the
library with legend-pure's own code, with no change in behavior, and with tests that pin the escape of every code
unit and what `unescape` accepts. m4 no longer depends on commons-lang3. The byte-identity plan's section 5 does the
same for the file-name hash, for the same reason, and [#1414] did it. Since [#1410], `escape` also writes the
strings in the text of `toRepresentation` and of `format`'s `%r`, in both engines, so that the text reads back as
the same string, and a change to what it writes changes that text as well.

**Readers of reference IDs accept only the escapes that writers write.** `GraphPath.parse` reads a key with
`StringEscape.unescape`, which also accepts the escapes that section 8's item 9 lists, except those with fewer than four
hex digits. Since [#1434], the parser rejects them all, by checking that `escape` gives the same text again, so keys did
not wait for item 9's fixes or for decision 14. The byte-identity plan's Phase 0 records that among the reference ID
parser's bugs. Rejecting those escapes in literals cannot reject a reference ID, since `escape` writes none of them.

### 6.5 File names

- legend-pure's grammar allows only ASCII element names, so path provider V1 says so (decision 10, made on
  2026-11-20), and since [#1418], after a scan of existing models found none, serialization reports any other path
  segment as a build-time error. Two more checks belong with it, as build-time errors on every platform, if the
  byte-identity plan's decision 7 takes the recommended error: case-only collisions, and Windows device names, in
  element paths and module names, compared without regard to case (`NUL` at least; all of them, for earlier Windows
  versions).
- If element names outside ASCII are ever needed, for example if legend-engine models with quoted identifiers
  become PELTs, a new path provider version has to name their files. The rest of this section sets out options for
  that version, to consider when it is needed. None is chosen (decision 13). Such a version also has to avoid
  device names outside ASCII: Microsoft's naming documentation reserves `COM` and `LPT` followed by a superscript one,
  two, or three (U+00B9, U+00B2, and U+00B3) in every directory, without saying which Windows versions do
  ([Naming Files, Paths, and Namespaces](https://learn.microsoft.com/en-us/windows/win32/fileio/naming-a-file)).
  Windows 11 build 26300 does not reserve them inside a directory (verified).

**What a name has to fit.** File systems limit the length of each name, in one of two units:

| Limit | File systems |
|---|---|
| 255 bytes | ext4, XFS, Btrfs, and ZFS |
| 255 UTF-16 code units | NTFS, exFAT, FAT long names, ReFS, and HFS+ |
| 143 bytes | eCryptfs with encrypted file names, as in older Ubuntu encrypted home directories |
| 255, in an undocumented unit | APFS. Apple documents no limit, and recommends creating a file and handling the failure. Reports differ on whether the limit counts UTF-8 bytes or UTF-16 code units. |

- **UTF-8 bytes are the stricter count.** A character never takes fewer UTF-8 bytes than UTF-16 code units (1 and
  1, 2 and 1, 3 and 1, or 4 and 2), so a limit in UTF-8 bytes also limits UTF-16 code units. V1 counts code units,
  the smaller of the two, so 126 CJK ideographs (378 bytes) pass it.
- **Normalization changes lengths.** HFS+ stores names decomposed (NFD). JDK 17's file API on macOS also converts
  any name outside ASCII to NFD before passing it to the OS, on any volume; JDK 21 and 25 do so only when
  `jdk.nio.path.useNormalizationFormD` is set (verified, in each version's `MacOSXFileSystem`). NFD can give a name
  up to 1.5 UTF-16 code units per UTF-8 byte of the original (U+01D5), and up to 3 UTF-8 bytes per byte of the
  original (U+0390, and every Hangul syllable with a final consonant) (verified).
- **Locale.** On Linux, the JDK encodes file names in the locale's charset (`sun.jnu.encoding`), which JDK 18's
  move to UTF-8 did not change. Under the C locale, it cannot write a name outside ASCII at all.
- **Case.** Case-insensitive file systems fold letters outside ASCII too, so the case-only collision check would
  have to fold them as well.

**What a new version has to do.**

- **Give V1's names to every name that exists today.** Identifiers allow only ASCII letters, digits, `_`, and `$`
  (`M4Fragment.g4:27`), and module names only lowercase letters, digits, and `_` (`CodeRepository.java:29`). The
  98,287 module and element files in the newest local copy of 134 Legend jars use nothing else, apart from the `.`
  of their extensions (verified). Under the versions plan's lowest-version rule, every existing module then keeps
  recording V1, and keeps its bytes. Only a module with a name outside ASCII records the new version, and earlier
  readers reject it at its manifest.
- **Keep a margin.** V1's limit of 126 is conservative on purpose, for two reasons. The limits are uncertain, as
  the table shows. And Legend neither turns names into bytes nor controls who does or how: the JDK does it when it
  writes a file, in the locale's charset and, on macOS, sometimes in NFD; the archiver does it when it packages the
  files into a jar; and whatever later unpacks, copies, or reads them, in Java or another language, does it again
  in its own way, for file systems with their own limits. A margin covers encodings and limits that cannot be
  listed in advance.
- **Stay fast.** Readers compute file names as well as writers.
- **Not depend on the JDK's Unicode tables.** Readers on different JDKs have to compute the same name for the same
  element.

**Options.**

- **N1. 255 bytes of UTF-8, with names in NFC.** This section's earlier suggestion.
  - It renames existing files. V1 hashes every segment over 126 code units; N1 writes those up to 255 whole, and
    cuts longer ones at another point. Every module with a hashed name, the mapping DSL among them, would record
    the new version.
  - It fails eCryptfs, and HFS+ for decomposable text: after NFD, 254 bytes of U+01D5 take 381 UTF-16 code units
    (verified).
- **N2. 126 bytes of UTF-8, with names in NFC.** V1's rule, counting UTF-8 bytes instead of code units, and cutting
  at a code point boundary, which covers V1's rule against splitting a surrogate pair.
  - For ASCII, bytes equal code units, so the threshold, the cut, and the hash are V1's. A prototype matched
    `FilePathTools` on two million random ASCII paths, about two-thirds of them with a hashed segment, and on every
    segment length from 1 to 300 with each extension (verified).
  - As written, a name fits every limit in the table, eCryptfs included. After NFD, it still fits HFS+, at no more
    than 189 UTF-16 code units.
  - One gap: if APFS counts UTF-8 bytes, a name written through JDK 17 on macOS can exceed the limit after NFD. A
    hashed segment of 36 Korean syllables, the 13-character suffix, and `.pelt` is 126 bytes as written and 342 in
    NFD (verified). Closing the gap inside a length rule would need either NFD lengths, which depend on the Unicode
    tables, or a weight of 3 for every byte outside ASCII.
  - Names stay readable. The locale and case issues remain.
  - A segment of 40 code units or fewer cannot exceed 120 bytes and needs no scan; a longer one takes one pass.
  - `FilePathFormatter` ([#1414]) can count UTF-8 bytes this way, with that shortcut, so N2's length rule needs no
    new code. It does not normalize, so NFC stays the path provider's to apply.
- **N3. Escape to ASCII, then apply V1's rule unchanged.** Replace each UTF-16 code unit outside the characters
  that existing names use (ASCII letters, digits, `_`, and `$`) with `-` and four lowercase hex digits, the unit
  that reference ID escapes use (6.4). The hash then runs over the escaped text.
  - The result is ASCII, so bytes, code units, and code points coincide, and no file system or JDK normalizes or
    re-encodes it. V1's cut and hash apply as they are, and the result fits every limit in the table, whatever
    APFS counts. The locale and case issues go too, and names need no normalization form for the file systems'
    sake.
  - No existing name changes, since none has a character that N3 escapes.
  - Names outside ASCII become unreadable. Each escaped code unit takes five characters, so about 21 fit before
    the hash cut.
  - Every character of every segment is scanned, even in short names.

**Before choosing.** N3 is the only option that holds whatever APFS counts, and whatever the JDK and the locale.
N2 keeps names readable, and holds unless APFS counts UTF-8 bytes. Both keep V1's margin. N1 renames existing
files, and leaves no margin at the most common limit. Two checks would inform the choice:

1. On a Mac with JDK 17, write a hashed N2 name of Korean text to an APFS volume, and see whether it fails.
2. Measure N2's and N3's checks against V1's with JMH. A rough first run suggested that both are cheap, N3 more
   than N2.

### 6.6 Source information

No format change (section 4).

## 7. The mixed approach

The approach in question uses code points for source coordinates and string lengths, and UTF-8 lengths for
serialization.

- **It is coherent.** The numbers people see (columns, lengths, and indexes) count characters, and the numbers
  formats use (length prefixes) count bytes. The two never meet: no serialized length is visible to a user, and
  columns are stored as plain integers whatever they count.
- **Its serialization half is already in place.** Length prefixes are UTF-8 byte counts today. What the approach
  adds is C2 and L2.
- **What it leaves in UTF-16:** the existing orders, the file-name limit, and the escapes in reference IDs. They
  stay as specified encoding rules of existing versions (O1), which every language can follow cheaply, and later
  versions use UTF-8 throughout (O3). UTF-16 then survives only inside format rules, never in a number that a
  person or a Pure program sees.
- **The alternatives do worse:**
  - code points in length prefixes too: readers could not skip or allocate without decoding, and Rust and C would
    count twice, for no benefit;
  - UTF-8 bytes for columns and lengths too: natural for byte-oriented tools, but strange to users, a change to
    existing output wherever non-ASCII text precedes a position, and a conversion in every editor;
  - UTF-16 everywhere, written down: no change now, but it writes Java's representation into the language and its
    coordinates, keeps unpaired surrogates, and leaves legend-engine and the stores out of line.

**Recommendation:** the mixed approach, with V2, and with O1 for existing versions.

## 8. Hazards to fix whatever is chosen

Each is a small, separate fix that can start now:

1. **Default charset.** Name UTF-8 at the sites in 1.7, and add a build rule that forbids default-charset APIs. In
   legend-pure, [#1405] made the fixes: one commit per bug, each with a test that fails without its fix under a
   windows-1252 default charset (`-Dfile.encoding=windows-1252`, which JDK 25 honors), one commit for the sites with
   no effect today, and one for tests. The build rule remains to be added. For it, use the forbidden-apis Maven
   plugin's `check` and `testCheck` goals with signatures for the default-charset APIs alone, since its bundled
   `jdk-unsafe` signatures also forbid every `String.format` without a locale, even where the output cannot depend
   on one (item 2), and the default time zone. Whether its current version runs on JDK 25, which the build uses, is
   not yet checked. The rule cannot see a `null` charset argument (`MemoryFileManager` passed one until [#1405]),
   defaults inside other libraries, or the Java that the compiled engine generates and compiles at run time.
   Elsewhere, legend-engine's and legend-shared's sites in 1.7 remain.
2. **Default locale.** Use `Locale.ROOT` for anything that becomes an identifier: the M3 parser's operator names,
   legend-sdlc's artifact IDs, the generators, and the default overloads in `TextTools`. In legend-pure, [#1403]
   made these fixes, one commit per bug: the sites in 1.7 except Pure's `toUpper` and `toLower`, the sites found
   while fixing them, the code coverage files' digits, and the test runner that skips tests of unsupported APIs,
   each with a test that fails without its fix under a Turkish or Arabic default locale; and tests that themselves
   changed case in the default locale. `TextTools`' default overloads are public, so their change is a change in
   m4's behavior; only legend-pure calls them.

   Decision 11, made on 2026-11-20, extends the rule to everything that needs a locale. [#1404] applied it in
   legend-pure, one commit per bug, each with a test that fails without its fix under a Turkish, Azerbaijani,
   German, or Arabic default locale: Pure's `toUpper` and `toLower` in both engines, whose results change only where
   the default locale is Turkish, Azerbaijani, or Lithuanian; and numbers formatted with `String.format`, `printf`,
   `Formatter`, or `NumberFormat` in the default locale for messages, logs, and reports (1.7), including the public
   `PureLogger`'s. Formats whose output cannot depend on the locale, such as `%s` of a string or `%x`, were left
   alone. `PureJavaCompileException` includes javac's diagnostics, which javac writes in the default locale's
   language. Elsewhere, legend-sdlc's artifact IDs and legend-engine's sites in 1.7 remain.
3. **Byte order marks.** Drop one leading U+FEFF when reading source text: in legend-pure's code storages, in
   legend-sdlc's text entity files, and at legend-engine's grammar entry points.
4. **Malformed UTF-8 in sources.** Report an error that names the file and byte offset, instead of substituting
   U+FFFD.
5. **Line endings.** Add a `.gitattributes` file (`* text=auto`, and `*.pure text eol=lf`) to each of the four
   repositories. Include a CRLF checkout in the byte-identity plan's Phase 2 matrix, and CRLF and CR-only sources
   in its corpus.
6. **End columns.** Compute them from the token's stop index, in the stream's unit: legend-pure's
   `AntlrSourceInformation.java:86`, `:124`, and `:146`, legend-engine's
   `ParseTreeWalkerSourceInformation.java:111`, and any other place that adds a token text's Java length to a
   column.
7. **`split` and `trim`.** Make each function's implementation and documentation agree (decisions 7 and 8).
8. **Continuous integration.** Run the compiler and PCT suites once with `-Duser.language=tr -Duser.country=TR`, and
   once with a default charset other than UTF-8: on Windows with JDK 17, where it is windows-1252, or, more cheaply,
   on any JDK with `-Dfile.encoding=ISO-8859-1` for the test JVMs. Most of item 1's tests can fail only under such a
   charset, so without such a run they would not notice a fix being undone.
9. **`StringEscape`.** First, replace commons-lang3 with legend-pure's own code, with no change in behavior (6.4),
   which [#1402] did. Then fix what literals inherit from the library. The grammar names `\b`, `\t`, `\n`, `\f`,
   `\r`, `\"`, `\'`, `\\`, and backslash-u escapes (`M4Fragment.g4:41`), but these get past the lexers too, and
   `unescape` accepts all of them except fewer than four hex digits (verified):
   - **A sign, or digits outside ASCII, in a backslash-u escape,** since the four characters go to
     `Integer.parseInt`: `'\u-123'` holds U+FEDD. `parseInt` also takes any Unicode decimal digit and the fullwidth
     Latin letters, so a backslash and `u` followed by U+0660, U+0660, U+0664, and U+0661 (Arabic-Indic digits)
     read as `A`. The lexers end a backslash-u escape at the first character that is not an ASCII hex digit, so
     these characters pass through them as ordinary text.
   - **`\u+0041` and `\uuuu0041`,** each read as `A`.
   - **Fewer than four hex digits.** The lexers accept them (`M4Fragment.g4:50`), and `unescape` then rejects them
     with an error of its own (`StringEscape.java:297` and `:308`), reported at the literal rather than at the
     escape.
   - **Octal escapes,** from `\0` to `\377`, although the grammar calls a backslash before any other character an
     invalid escape (`M4Fragment.g4:43`). `\400` is a space followed by `0`.
   - **A backslash before any other character,** which is dropped: `\q` is `q`.

   Make the first three parse errors at the escape (recommended), together with the unpaired surrogate escapes of
   section 3. Octal escapes and dropped backslashes may be in use, so keeping them is decision 14, after a scan of
   existing models. legend-engine's `PureGrammarParserUtility.fromGrammarString` uses commons-text's `unescapeJava`,
   which gives the same results on all 47 cases checked, and also reads digits outside ASCII (verified with
   commons-text 1.9; legend-engine pins 1.10.0), so it needs the same changes.

## 9. Scope by project

For the recommended combination. Items marked *now* are the hazards of section 8.

### legend-shared

- It handles no source information and no Pure strings.
- Now: name UTF-8 in `BasicAuthenticationProvider.java:36` (the only charset RFC 7617 names for basic
  authentication), and in the static server's copy of its configuration (`Server.java:56` and `:64`).
  `LegendSecurityLogic.java:212` lowercases a user agent with the default locale, which is harmless for the text it
  looks for, but `Locale.ROOT` is the rule.
- Optionally, the same build rule against default-charset and default-locale APIs.

### legend-pure

- **Parsers:** move the nine `ANTLRInputStream` setups to `CharStreams.fromString` (C2); compute end columns from
  stop indexes; drop a leading BOM; apply the line terminator rule; and fix `FunctionDescriptor.java:275`.
- **Literals:** `StringEscape` is legend-pure's own code ([#1402]). Next, reject unpaired surrogate escapes and the
  malformed escapes of section 8's item 9, and optionally add a code point escape.
- **Code storages:** decode UTF-8 strictly, with a clear error (`FSCodeStorage.java:168`,
  `ClassLoaderFileNode.java:40`, and the others).
- **Language server and MCP server:** convert code point columns into the client's position encoding using the
  document's text, or negotiate `utf-32`; that covers the twelve language server files that use columns, semantic
  token lengths and the debug adapter among them, and `PureTools.java`.
- **String functions (L2):** `length`, `substring`, `indexOf`, and `lastIndexOf` in both engines
  (`CompiledSupport.java:1669` to `:1710`, and the interpreted natives), through a shared helper for code point
  offsets; PCT tests with supplementary characters; documentation that defines a character; and `split` and `trim`
  as decided.
- **Serialization:** writers reject unpaired surrogates, as they have since [#1415], and path segments outside
  ASCII, as they have since [#1418]; case-only collisions and Windows device names, in element paths and module
  names, are build-time errors too if the byte-identity plan's decision 7 takes the recommended error, each after
  its scan.
- **Specification:** `pelt-format.md` (the byte-identity plan's Phase 0) states UTF-8 byte lengths, the O1 orders
  with test vectors, the reference ID escapes, and the file-name rules. The rules for compilers (its Phase 6) state
  the coordinate rules of section 4.
- **Corpus** (its Phase 3): supplementary characters in strings, in quoted column names, and before tokens on the
  same line; U+E000 to U+FFFF beside supplementary characters, for order; and sources with CRLF, CR only, and a
  BOM. Its first cases, merged on 2026-12-30 ([#1435]), have all but unescaped supplementary characters, CR only, and a
  BOM, which wait for decisions 3 to 5, since those may change positions.
- **Now:** add the build rule and the continuous integration run that keep the default-charset and default-locale
  fixes from being undone (section 8's items 1 and 8). The fixes are done ([#1403], [#1404], and [#1405]).
- **One home for the rules:** m4's tools package, for example an extension of `TextTools`, holding code point
  length and slicing, the O1 and O3 comparators, strict decoding, BOM removal, line terminators, and conversion
  between code point and UTF-16 columns. legend-engine and the language server then use the same code.

### legend-engine

- **Grammar:** end columns (`ParseTreeWalkerSourceInformation.java:111`, and any other place that adds a token
  text's length to a column); island offsets in code points; drop a leading BOM at the grammar entry points; and
  reject unpaired surrogate escapes in `PureGrammarParserUtility.fromGrammarString`, along with the escapes that
  legend-pure rejects (section 8, item 9).
- **Protocol:** document that `SourceInformation` columns count code points. No schema change.
- **Pure functions:** `ascii` returns the first code point, and `char` accepts only scalar values
  (`FunctionsHelper.java:285` and `:290`, and the interpreted `ASCII` and `Char`). Now: name the charset in the
  interpreted `encodeBase64`, `encrypt`, and `decrypt`, and in `JsonPropertySerialization`; and generate
  `Locale.ROOT` case conversions in the Java platform binding, for `toUpper` and `toLower` and for the relational
  bindings' column labels (1.7, decision 11).
- **Java platform binding (L2):** generated code for `length`, `substring`, `indexOf`, and their relatives uses
  code point helpers, and the tests that expect its code change.
- **Relational dialects (L2):** code point functions for length, slicing, and position in each dialect; PCT tests
  with supplementary characters on every store, the cloud profile included; and manifest exclusions where a store
  cannot comply.
- **Pure IDE server:** now, name the charset of its responses.

### legend-sdlc

- Entity paths are ASCII already (`EntityPaths.java`).
- Reject an entity path that differs from an existing one only in case. GitLab accepts both, but Windows and macOS
  working copies, legend-sdlc-local's among them, cannot hold both files.
- Now: `Locale.ROOT` for artifact IDs (`MavenProjectStructure.java:387`,
  `MultiModuleMavenProjectStructure.java:519`).
- Text entity files (`.pure`): drop a leading BOM before parsing, and keep naming UTF-8, as `PureEntitySerializer`
  does.
- Test generation budgets class names in mixed units: a name's UTF-8 bytes against a limit computed from UTF-16
  byte lengths that include byte order marks (`AbstractTestClassGenerator.java:36` and `:79`). It is harmless, but
  counting UTF-8 bytes against one limit would be simpler; 6.5 lists the file systems' limits.

### Outside these four repositories (not reviewed)

- **legend-studio:** convert code point columns into Monaco's UTF-16 columns using each line's text, for Studio's
  error markers and for the Pure IDE front end.
- **legend-depot,** and anything else that stores entity paths as file names: check how paths that differ only in
  case are handled.

## 10. Recommendation

1. **The value:** strings are sequences of Unicode scalar values (V2), enforced where they are created or enter.
   PELT writers reject unpaired surrogates, which settles the byte-identity plan's decision 6. This part was
   decided on 2026-11-20.
2. **Coordinates:** columns count code points (C2), under the rules in section 4.
3. **The language:** string functions count code points (L2), as a separate language decision.
4. **Serialization:** the mixed approach. UTF-8 with byte-count prefixes, as today; existing orders and escapes
   specified as UTF-16 rules (O1, decided on 2026-11-20); and UTF-8 throughout in later versions (O3).
5. **Hazards:** fix those in section 8 now.

In one table:

| Where | Today | Recommended |
|---|---|---|
| The string value | UTF-16 code units, possibly ill-formed | Unicode scalar values (V2) |
| Source columns | UTF-16 code units in legend-pure; code points, with mixed end columns, in legend-engine | Code points (C2) |
| Lengths, indexes, and slices in Pure | UTF-16 code units | Code points (L2) |
| PELT length prefixes | UTF-8 bytes | UTF-8 bytes, unchanged |
| PELT orders | Code units; the string index puts the UTF-16 length first | Unchanged in existing versions (O1); UTF-8 bytes in later ones (O3) |
| Reference ID escapes | UTF-16 code units, written by legend-pure's own code ([#1402]) | Unchanged |
| PELT file-name limit | 126 UTF-16 code units per segment | ASCII path segments; for other names, a later path provider version, by an option in 6.5 not yet chosen |
| Editor positions (LSP, Monaco) | UTF-16 code units | Converted from code points where they are shown |

## 11. Order of work

1. **Now, independently:** the fixes in section 8, one per bug, of which item 2 and the first step of item 9 are done
   ([#1403], [#1404], and [#1402]), and item 1 is done in legend-pure ([#1405]) except for its build rule; the scans
   (escapes in literals, and case-only collisions and device names in projects downstream of legend-engine, for which
   the byte-identity plan's decision 7 waits; the ones for case-only collisions and device names in legend-pure and
   legend-engine are done, and so are those for unpaired surrogates and non-ASCII path segments, which [#1415] and
   [#1418] followed); and PCT tests that record each store's current results
   for supplementary characters, with exclusions where needed, so that the differences are visible before L2 changes
   them.
2. **With the byte-identity plan's Phases 0 and 3:** the string rules of this document's 6.1 to 6.5 in
   `pelt-format.md` (its sections 2, 8, and 9), and the corpus cases. Done, except for the corpus cases that wait for
   decisions 3 to 5 (section 9): the specification states the rules, and the corpus has the other cases ([#1435]).
3. **After the rest of decision 1 (literals, function results, and outside data), and decisions 3, 4, and 5:** V2
   enforcement, C2 in legend-pure's parsers and language server, legend-engine's end columns, and the front ends'
   conversions, under one release note.
4. **After decision 6:** L2 in both Java engines, the Java platform binding, and the relational dialects, with PCT
   on every store.
5. **Only with a version made for another reason:** O3.

## 12. Decisions to make

1. **The string value:** V2 (recommended), or V1. Decided on 2026-11-20 for serialization, at least: PELT files
   hold well-formed UTF-8, and writers reject unpaired surrogates (6.2). That settles the byte-identity plan's
   decision 6. Whether V2 also binds the language, for literals, function results, and data from outside, is open.
2. **Unpaired surrogates arriving at run time** from stores, JSON, or files: reject them, or replace them with
   U+FFFD.
3. **The column unit:** C2 (recommended), C1, or C3.
4. **Line terminators:** LF, CRLF, and CR (recommended, as in LSP), or LF only (today).
5. **A leading byte order mark:** drop it (recommended), or reject it with a clear message.
6. **Counting in the language:** L2 (recommended), or L1 written down.
7. **`trim`:** for all three functions, either Java whitespace, as `ltrim` and `rtrim` use today, or code points up
   to U+0020, as `trim` uses today.
8. **`split`:** a literal separator, as documented, or a set of characters, as implemented.
9. **Orders in existing versions:** decided on 2026-11-20: O1, written down in `pelt-format.md`, section 2.3.
10. **Path segments in path provider V1:** decided on 2026-11-20: ASCII only, with any other segment a build-time
    error (`pelt-format.md`, section 8.2). Done in legend-pure ([#1418]). Names outside ASCII wait for a later
    path provider version (decision 13).
11. **Case mapping:** decided on 2026-11-20: `Locale.ROOT` everywhere a locale is required, for case mapping and for
    formatting alike, with any locale-aware variants as separate functions. Done in legend-pure ([#1404]).
12. **A code point escape in literals,** such as `\u{1F600}`: add it, or not.
13. **File names outside ASCII,** for the path provider version that would allow them: N1, N2, or N3 (6.5). Open,
    with no recommendation yet; nothing waits for it until names outside ASCII are wanted.
14. **Octal escapes and dropped backslashes in literals** (section 8, item 9): keep them and document them, or make
    them parse errors. Open until a scan of existing models shows how much uses them.

## Outside this document

- Collation (language-aware ordering), normalization of user data, and grapheme-aware functions.
- Regular expressions: `regexpLike`, `regexpReplace`, and the other regular expression functions use
  `java.util.regex` (`FunctionsHelper.java:315`), whose dialect a non-Java runtime would have to match.
- Number formatting, beyond the note in 1.7.

[#1402]: https://github.com/finos/legend-pure/pull/1402
[#1403]: https://github.com/finos/legend-pure/pull/1403
[#1404]: https://github.com/finos/legend-pure/pull/1404
[#1405]: https://github.com/finos/legend-pure/pull/1405
[#1410]: https://github.com/finos/legend-pure/pull/1410
[#1414]: https://github.com/finos/legend-pure/pull/1414
[#1415]: https://github.com/finos/legend-pure/pull/1415
[#1418]: https://github.com/finos/legend-pure/pull/1418
[#1422]: https://github.com/finos/legend-pure/pull/1422
[#1434]: https://github.com/finos/legend-pure/pull/1434
[#1435]: https://github.com/finos/legend-pure/pull/1435
