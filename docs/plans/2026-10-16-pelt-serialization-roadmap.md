# PELT serialization plans: roadmap

Status: 2026-10-16, last updated 2027-01-01.

Three plans change PELT serialization. A fourth document sets out options for handling strings across platforms
and languages: some of its decisions become rules in the byte-identity specification, and the rest reach beyond
PELT into the Pure language and the other Legend repositories. Each stands on its own. This document records only
how they depend on each other, the rules they share, and the order to do them in.

| Plan | What it does | When |
|---|---|---|
| [Byte-identical PELT files](2026-10-15-pelt-byte-identity.md) | Defines a serializable form of each element, makes every PELT file a function of its content alone, and specifies the format | Now |
| [PELT consistency checks](2026-10-15-pelt-consistency-checks.md) | Finds, before any element loads, modules built against other versions of their dependencies | Digests now; the rest after the versions plan's Phase 2 |
| [More than one path provider or reference ID version](2026-10-16-pelt-path-provider-and-reference-id-versions.md) (the versions plan) | Lets modules written with different versions of either extension load together | Phase 1 done; Phase 2 now; Phase 3 when a new version is wanted |
| [Strings across platforms and languages](2026-11-06-cross-platform-strings.md) (the strings document) | Sets out options for the string value, source coordinates, the language's string functions, and the format's string rules, and lists hazards to fix whatever is chosen | Hazard fixes now; format decisions with the byte-identity plan's Phase 0, coordinate decisions before its Phase 6, and language decisions separately |

## Dependencies

- **Byte identity depends on neither of the other plans.** It keeps today's file-name hash and recommends a
  build-time error for case-only path collisions and Windows device names. Only the alternative to that error,
  escaping, would need a new path provider version.
- **The consistency checks depend on byte identity through its Phase 3:** the specification, including the
  serializable form and its digest encoding (Phase 0), the serializable-form tooling (Phase 1), the generator,
  the encoders that take serializable forms, canonical uncompressed payloads, and the check of the compiler's
  determinism (Phase 2), and the conformance corpus, which their file joins (Phase 3). All of that is merged, and
  they do not need the rest of Phase 3, mostly the corpus's packaging. They also depend on the compiler fixes that
  the determinism check called for, which were made apart from byte identity and are merged
  ([#1430], [#1431]). Without them, a dependency rebuilt from unchanged sources could get different ECDs, which
  fails the referenced-element check of every module that refers to an element whose ECD changed, and two
  compilations of `core_relational` did differ ([measurements, section
  7](2026-11-18-pelt-compression-measurements.md#7-other-findings)). ECDs are digests of the generator's
  serializable forms, so they do not depend on compression. Their file's details are compressed as module
  metadata is, with the canonical encoder that byte identity's Phase 5 adopted ([#1413]). They also depend on the
  versions plan's Phase 2 (below).
- **The versions plan:** Phase 1, now done, depended on nothing. Phase 2 adds to byte identity's specification, which
  was merged on 2026-12-27 ([#1428]). Phase 3 needs one new metadata version. It needed two until 2026-12-22, when byte
  identity retired its F2, under which every compressed format also had a version without compression.
- **The strings document depends on none of the plans, and they wait for it only in text.** It agrees with byte
  identity's decisions 6 and 7, and decision 7 now covers Windows device names as it recommends. Its decision 10,
  made on 2026-11-20, makes path segments outside ASCII a build-time error in path provider V1. Byte identity's
  specification (Phase 0) writes down the format rules it recommends: well-formed UTF-8, lengths in bytes, today's
  UTF-16 orders and reference ID escapes, and ASCII path segments. Byte identity's rules for compilers (Phase 6)
  write down the strings document's coordinate rules. Counting columns in code points changes no format, and the
  consistency checks do not see it, since ECDs leave source information out. Departing from what the format does
  today takes new versions: a new path provider version for path segments outside ASCII (the strings document's
  section 6.5 lists options for it, none chosen), and a new reference ID version for another order in reference ID
  generation (the versions plan's Phase 3). UTF-8 orders elsewhere come only with versions made for other reasons.
- **Where the consistency checks and the versions plan meet:**
  - ECDs include reference IDs, so a dependency rebuilt with another reference ID version changes its ECDs. The
    consistency checks report that before any element loads, naming the version change. The versions plan's
    back-reference check is the backstop for modules without consistency data.
  - The consistency checks find the element that each external reference points into through the versions plan's
    R6, which its Phase 2 adds, so they work with any reference ID version.
  - The consistency file is found like the module's other files: under the path provider version the module
    records, once modules can record one.
  - Both rely on every PELT loader going through `ElementLoader`, `PureCompilerLoader`, or `MetadataPelt`. The
    consistency checks plan audits legend-engine's PELT users to confirm it.

## Shared rules

1. **Where new data goes.** Data that earlier readers may safely ignore goes in a file they skip, not in the
   manifest: a manifest that holds it needs a metadata version they reject. Data that earlier readers must not
   ignore goes in the manifest, under a metadata version they reject, and only for the modules that need it, so
   other modules are written as before. Either way, extend an existing kind of file rather than add one where
   possible: serialization already writes a great many files.
2. **Lookups.** On a classpath, a lookup searches the jars in turn, and one that finds nothing searches all of
   them. A new lookup per module on every load needs a reason. The consistency file has one, since every module
   carries it. Version records do not, since most modules have none, so they go in the manifest, which readers
   read anyway.
3. **New versions and new kinds of file** come with their specification, the serializable form they encode or any
   additions to it, and their conformance-corpus entries, in the same PR, and keep the byte-identity invariant (byte
   identity's Phase 7). A format that compresses needs no version without compression.
4. **Phase the code, not the format.** Binaries outlive the release that wrote them, so a format's first release
   writes every field the plan needs, even fields that nothing reads yet. Checks and readers can come in phases.
5. **Fail early, in a fixed order.** When modules load:
   1. at each manifest: an unknown metadata version, or a version record the reader lacks (the versions plan);
   2. before any element loads: the consistency check;
   3. as each element loads, as a backstop: its header against its manifest, and its back-reference files against
      its reference ID version (the versions plan).
6. **Serializable forms, not bytes.** Comparisons and digests of content are defined on serializable forms (byte
   identity's F0), never on a file's bytes, compressed or not. Serializable forms compare across format versions
   and languages, and between compiled graphs and files. Reference IDs are content, so forms written with
   different reference ID versions compare only through what their IDs name (byte identity's F0). Files written
   with the same versions compare by bytes once byte identity holds.

## Order

The versions plan's Phase 1, which fixed latent bugs, is done. So is the buffering that byte identity's Phase 4
measurements recommended ([#1401]), which changes no file. So are three of the strings document's hazard fixes, in
legend-pure: the default-locale fixes ([#1403], and [#1404] for its decision 11), the default-charset fixes
([#1405]), and the first step for `StringEscape` ([#1402]), after which legend-pure's own code writes the reference
ID escapes that byte identity's Phase 0 specifies. So is byte identity's decision gate, at the end of its Phase 4:
Option 4 fell short on size in directories, a prototype of the canonical encoder wrote files smaller than zlib's at
level 7, at the same speed ([PELT compression measurements](2026-11-18-pelt-compression-measurements.md)), and on
2026-11-20 the gate chose Option 1, the canonical encoder, with its level-7-like setting. None of the largest
models was measured, and the gate was decided without them.

Also done are the fixes for all ten departures of the Java implementation that the draft of byte identity's
specification listed, which that plan's Phase 0 records. Those that add errors came after scans that found no model
that they break:

- An Integer literal of more than 20 characters whose value fits in a `long` no longer gets the big integer
  encoding ([#1408]), which changes only files that hold such a literal. None of the files checked for byte
  identity's Phase 0 holds one.
- The compressing extensions compress with the canonical encoder in place of the JDK's zlib ([#1413]), so the bytes
  of compressed files no longer depend on the environment that wrote them. That is most of byte identity's Phase 5,
  begun ahead of this order since it waited for nothing. The first release after 5.116.0 is the first that writes
  with the encoder, and freezes it.
- PELT writers reject unpaired surrogates, which they used to write as `?` ([#1415]).
- The string index writer no longer fails on strings such as `x[']` ([#1416]), and element V1 gives the string
  index the source types of back reference properties ([#1417]). Neither changed a file.
- PELT writers reject names outside ASCII in element paths and module names ([#1418]), metadata V1 rejects a
  manifest with dependencies, which it used to drop ([#1419]), and the element versions reject an instance whose
  source information is in a source other than the element's, the only one whose ID an element file holds
  ([#1421]).
- Reference usages that tie on owner, property name, and offset sort by their source information ([#1420]), which
  changes none of the files scanned, and the M3 parser rejects quoted property names in classes and associations
  ([#1422]), which the syntax of reference IDs did not allow then. It has allowed them, quoted, since [#1433].

The bugs in the reference ID parser that the first review of that draft found are fixed too, as byte identity's Phase 0
records ([#1434], merged on 2026-12-30). The fixes reject no ID that a writer wrote. The same pull request made quoted
property names work in graph paths and in reference IDs of version 1, by the change that [#1433] made to the
specification. [#1433] also narrowed the specification's ranges of dates and times to those that legend-pure can hold.
No file changed.

One of byte identity's Phase 2 items is done too, also ahead of this order ([#1414]): path provider V1 names its
files with a copy of the file-name hash of its own, so file names no longer depend on the version of Eclipse
Collections. No file name changed.

The rule for Decimal names that byte identity's decision 14 needs is done too, with that item of its Phase 2
([#1424], merged on 2026-12-23). It was chosen on 2026-12-22, outside these plans: option 3.2 of the
[Decimal names proposal](2026-11-28-decimal-names.md). Decision 14 requires each Float and Decimal in the compiled
graph to hold the value its name writes, so that files read back with nothing lost, and a Decimal with a negative
scale, such as `1e3d`, did not. Such a Decimal is now named with an exponent, `1E3`, which element version 1 writes
with an added encoding that earlier readers reject. The specification has the encoding, as the shared rule 3 asks,
and so does the corpus ([#1435]). No model checked had such a Decimal before the tests that came with that change.

Byte identity's first four phases are done as well, except for parts of Phases 2 and 3:

- **Phase 0,** the [specification](../reference/pelt-format.md) of the serializable form and the encoding, merged on
  2026-12-27 ([#1428]). It has the strings document's decisions on the format, made on 2026-11-20: well-formed UTF-8
  in files (its decision 1, for serialization), the UTF-16 orders in existing versions (9), and ASCII path segments
  in path provider V1 (10). It also has byte identity's decisions 10, 11, and 13, on the digest encoding, on Float and
  Decimal in the serializable form, and on the text encoding, which were made on 2026-12-14. Decision 11 was revised
  on 2026-12-18.
- **Phase 1,** tools that read any PELT file, compute content digests, and compare the files of two builds and the
  serializable forms of two elements, merged on 2026-12-23 ([#1423]).
- **Phase 2,** the split of the element serializer into a generator and an encoder, merged on 2026-12-26 ([#1426]),
  and back references from the generator and round-trip tests, merged on 2026-12-27 ([#1429]). Its check of the
  compiler's determinism found three compiler bugs
  ([determinism findings](2026-10-15-pelt-byte-identity.md#determinism-findings)). The fixes for two were merged on
  2026-12-27 ([#1430]), and the fix for the third, which also made the compiler infer a wrong type, on 2026-12-29
  ([#1431]). The name checks remain. They wait for its decision 7, which was deferred on 2027-01-01.
- **Phase 3,** the conformance corpus. The text encoding in Java was merged on 2026-12-29 ([#1432]), and the synthetic
  cases, with the code that runs them, on 2026-12-30 ([#1435]). By its decision 8, made on 2026-12-29, only those are
  checked in, and the zip of each release adds the real modules. The packaging and the one test that remained are
  written, but not yet merged ([#1440] and [#1439]).

1. **Now, in parallel:**
   - the versions plan's Phase 2, which adds to the specification, and is all that the consistency checks still wait
     for. It is written, but not yet merged ([#1436]). That plan's decisions 5 and 8, which it writes down, were made on
     2026-12-30: a back-reference file uses its target's reference ID version, and of the rules for reference IDs, only
     R5 and R6 bind every later version;
   - the rest of byte identity's Phase 3: the corpus's packaging, and a Java test of the specification's vectors for 3-
     and 4-byte string IDs. Both are written, but not yet merged ([#1440] and [#1439]);
   - the rest of byte identity's Phase 5, which adopted the canonical encoder: a tool that checks whether the files of a
     directory or jar are canonical, as the tests do for the files that they compile. It is written, but not yet merged
     ([#1441]). The encoder, which the specification now specifies, and the switch of the compressing extensions to it
     were merged on 2026-12-10 ([#1413]), and the corpus's compressed files on 2026-12-30 ([#1435]);
   - the digests of elements and modules from the consistency checks' Phase 1, which need nothing that is not merged,
     and are written, but not yet merged, and then a measurement with them of how coarse the checks would be;
   - the fix for builds that are not clean, which write too few of a module's back references
     ([determinism findings](2026-10-15-pelt-byte-identity.md#determinism-findings)). It is written, but not yet merged
     ([#1437]);
   - the strings document's remaining hazard fixes (its section 8), one per bug, beginning with two checks that
     keep legend-pure's fixes from being undone: the build rule against default-charset calls (its item 1), and
     test runs under another charset and another locale (its item 8); and its scans of existing models.
2. **Next:** the rest of the consistency checks, with Phases 1 and 2 in one release, once the versions plan's Phase 2 is
   merged.
3. **Once decided:** the name checks left from byte identity's Phase 2. Its decision 7 was deferred on 2027-01-01, until
   projects downstream of legend-engine have been checked for names that differ only in case. Nothing else waits for it.
4. **When wanted:** byte identity's Phase 6, rules for compilers and a second implementation, with the non-Java
   work, once the strings document's decisions on coordinates (its decisions 3 to 5) are made; the versions plan's
   Phase 3, with the first new version of either extension; and a remedy for extremely long Float and Decimal
   names, such as that of `1.0e100000`, which has 100,003 characters. No model checked has one, and element version
   1 has room for shorter names, so this can wait until a model needs it, or until byte identity's Phase 6 has to
   say how other compilers name such numbers ([section 10 of the
   proposal](2026-11-28-decimal-names.md#10-extremely-long-names-at-a-future-point)).
5. **Separately:** the strings document's decisions on the Pure language and its string functions, which no PELT
   work waits for. Decision 11, `Locale.ROOT` wherever a locale is required, was made on 2026-11-20, and [#1404]
   carried it out in legend-pure; its fixes in the other repositories join the hazard fixes in item 1.

[#1401]: https://github.com/finos/legend-pure/pull/1401
[#1402]: https://github.com/finos/legend-pure/pull/1402
[#1403]: https://github.com/finos/legend-pure/pull/1403
[#1404]: https://github.com/finos/legend-pure/pull/1404
[#1405]: https://github.com/finos/legend-pure/pull/1405
[#1408]: https://github.com/finos/legend-pure/pull/1408
[#1413]: https://github.com/finos/legend-pure/pull/1413
[#1414]: https://github.com/finos/legend-pure/pull/1414
[#1415]: https://github.com/finos/legend-pure/pull/1415
[#1416]: https://github.com/finos/legend-pure/pull/1416
[#1417]: https://github.com/finos/legend-pure/pull/1417
[#1418]: https://github.com/finos/legend-pure/pull/1418
[#1419]: https://github.com/finos/legend-pure/pull/1419
[#1420]: https://github.com/finos/legend-pure/pull/1420
[#1421]: https://github.com/finos/legend-pure/pull/1421
[#1422]: https://github.com/finos/legend-pure/pull/1422
[#1423]: https://github.com/finos/legend-pure/pull/1423
[#1424]: https://github.com/finos/legend-pure/pull/1424
[#1426]: https://github.com/finos/legend-pure/pull/1426
[#1428]: https://github.com/finos/legend-pure/pull/1428
[#1429]: https://github.com/finos/legend-pure/pull/1429
[#1430]: https://github.com/finos/legend-pure/pull/1430
[#1431]: https://github.com/finos/legend-pure/pull/1431
[#1432]: https://github.com/finos/legend-pure/pull/1432
[#1433]: https://github.com/finos/legend-pure/pull/1433
[#1434]: https://github.com/finos/legend-pure/pull/1434
[#1435]: https://github.com/finos/legend-pure/pull/1435
[#1436]: https://github.com/finos/legend-pure/pull/1436
[#1437]: https://github.com/finos/legend-pure/pull/1437
[#1439]: https://github.com/finos/legend-pure/pull/1439
[#1440]: https://github.com/finos/legend-pure/pull/1440
[#1441]: https://github.com/finos/legend-pure/pull/1441
