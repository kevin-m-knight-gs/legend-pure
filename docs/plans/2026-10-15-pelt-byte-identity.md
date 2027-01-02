# Plan: byte-identical PELT files

Status: proposal, 2026-10-15. The decision gate chose Option 1, the canonical encoder, with its level-7-like
setting, on 2026-11-20. Phase 0's draft was written the same day, and decision 6 was made with it. The draft's
first two reviews, on 2026-11-21, corrected it, and the first found bugs in the reference ID parser (Phase 0). A
third, on 2026-11-22, corrected it and added test vectors, and decision 14, on Float and Decimal names, was made
the same day and revised on 2026-11-23. On 2026-11-24, it was reframed as a requirement of fidelity: each Float and
Decimal in the compiled graph holds the value its name writes. Canonical Decimal names, by a rule chosen outside
this plan, are the expected way to meet it (section 5). Phase 5 began on 2026-12-09, ahead of the roadmap's order,
and its encoder and the switch of the compressing extensions to it were merged on 2026-12-10 ([#1413]). The
encoder's specification is in Phase 0's document. On 2026-12-14, decisions 10, 11, and 13 were made, on the digest
encoding, on Float and Decimal in the serializable form, and on the text encoding, each as Phase 0's draft had it.
On 2026-12-18, decision 11 was revised: the serializable form holds canonical numerals, and the specification says
so. On 2026-12-22, F2, an uncompressed counterpart for every compressed file, was retired, since the canonical
encoder leaves nothing that needs one. The same day, the rule for Decimal names was chosen, so decision 14 is
settled: a Decimal of negative scale is named with an exponent. That was merged on 2026-12-23 ([#1424]), and the
specification has it. Phase 1's tools were merged the same day ([#1423]). Phase 2 began then too, with the split of
`SerializerV1`, which was merged on 2026-12-26 ([#1426]). Phase 0's document ([#1428]) and the rest of Phase 2
([#1429]), except for the name checks that wait for decision 7, were merged on 2026-12-27. Phase 2's determinism
check found three compiler bugs, which were fixed outside this plan: the fixes for two were merged the same day
([#1430]), and the fix for the third on 2026-12-29 ([#1431]). Phase 3 also began on 2026-12-27, with the text encoding
in Java, which was merged on 2026-12-29 ([#1432]). The same day, decision 8, on where the corpus lives, was made. The
corpus's synthetic cases were merged on 2026-12-30 ([#1435]), and what was left of Phase 3, its packaging and one test,
was written the same day. The test was merged on 2027-01-01 ([#1439]), and the packaging is not yet merged ([#1440]).
The fixes for the bugs in the reference ID parser were merged on 2026-12-30 ([#1434]), along with quoted property names
in reference IDs, which the specification allows since [#1433]. What was left of Phase 5, a tool that checks whether
files are canonical, was merged on 2027-01-01 ([#1441]), which ends that phase. The same day, decision 7, on names that
differ only in case and Windows device names, was deferred until projects downstream of legend-engine have been checked
for them.

## Goal

PELT serialization is meant to be deterministic: every PELT file is a function of its logical content alone (see
[F0](#f0-the-serializable-form)). Two writers that serialize the same content with the same versions produce the
same bytes, whatever the OS, JDK, CPU, zlib build, or programming language. That has always been the intent.
Where it does not hold today, the existing system has a bug, and this plan addresses it. Afterward, other work can
rely on the result as an invariant.

One purpose stands out: a Pure compiler written in a language other than Java can be tested by compiling the same
sources and comparing its binaries with those from the Java compiler. So the rules that turn a compiled graph into
PELT content must be specified as precisely as the encoding itself (see
[F3](#f3-graph-to-content-rules-for-a-second-compiler)).

The main violation was compression ([section 1.2](#12-compressed-bytes-broke-the-invariant)), until Phase 5
replaced zlib with a canonical encoder ([#1413]). There were several ways to fix it, at different costs. A cheaper
alternative, Option 5, would have kept zlib's compression and delivered most of the benefits through a weaker
invariant: files that are identical apart from their compression. It is the baseline for what byte identity costs,
and it would have been the outcome had zlib's compression proved worth more than byte identity. This plan:

- lays out the goals,
- defines a serializable form of each element, which serializers encode and which comparisons and digests can use
  apart from any encoding,
- describes the ways to restore byte identity, and the alternative,
- compares their costs and benefits against that baseline,
- recommends a staged path: measure the cheapest option at once, build the foundations that every option needs,
  and then decide on the encoder, as the gate did on 2026-11-20.

"PELT files" means every file the serialization layer writes: element files (`.pelt`), the module files (`.pmf`,
`.psr`, `.pxr`, `.pbr`, `.pfn`), and any kind added later. Every new kind of PELT file must satisfy the invariant
too (see [Phase 7](#phase-7-keeping-it-true)).

### Goals

| # | Goal | Why it matters |
|---|---|---|
| G1 | Load anywhere | PELTs written in one environment or language load in any other. |
| G2 | Test serializers by byte comparison | A new reader or writer, in any language, is checked against an existing implementation's output. |
| G3 | Digests mean the same everywhere | A digest of a PELT file's content has the same value in every environment, so anything that keys on or compares digests (caches, deduplication, change detection) gives the same answer everywhere. |
| G4 | Generic tools work on raw files | `sha256sum`, `diff`, content-addressed build caches, artifact deduplication, and reproducibility checks work without knowing anything about PELT. |
| G5 | No spurious rewrites | A JDK or zlib change alone does not change output, so write-if-modified (`FileWriteTools.writeIfModified`) leaves existing files untouched, and incremental builds do no needless work. Maven's up-to-date checks, IDE incremental compilers, and legend-engine's build go by file timestamps ([ADR-007](../decisions/ADR-007-write-if-modified-for-generated-output.md)). |
| G6 | Size and load speed | As good as today in raw directories and in jars, or within agreed tolerances (see [section 6](#6-recommendation)). Size matters especially: the largest models produce jars of many gigabytes. |
| G7 | Low cost per new language | Adding a writer in Rust, C, or another language should be cheap. |
| G8 | Forward compatibility | Readers in earlier legend-pure versions can still read new files. |
| G9 | Test a non-Java compiler against Java's | A compiler in another language compiles the same sources, and its binaries are compared with the Java compiler's. |

Every option keeps backward compatibility: new readers keep reading every existing binary.

Non-goals:

- **Byte-identical jars or zip containers.** See [Outside this plan](#outside-this-plan).
- **Fixing compiler nondeterminism.** If the compiled graph turns out to depend on processing order or the
  environment anywhere other than in back-reference properties, that is a compiler bug to fix separately. This
  plan only detects it (Phase 2).

## 1. Where we are

Each file is written by a versioned serializer extension, chosen through the existing extension mechanism.
Compression is internal to the extensions:

- element V2 deflates the V1 payload;
- module metadata V3 deflates the V2 payload.

Nothing above the extensions knows about compression, and this plan keeps it that way.

### 1.1 The uncompressed payloads are nearly canonical already

| Aspect | Where | Status across environments |
|---|---|---|
| Fixed-width integers | `AbstractSimpleBinaryWriter` (big-endian via `ByteBuffer`) | Deterministic. |
| Variable-width integers | `getIntWidth` and similar helpers: always the minimum width | Deterministic. |
| String bytes | UTF-8 via `String.getBytes` (`AbstractBinaryReaderWriter.java:56`, `StringWriterV3.java:135`) | Deterministic for valid Unicode. Java silently wrote `?` for an unpaired surrogate, which a Rust `String` cannot hold, until writers began to reject one ([#1415]). |
| String index order | `StringWriterV3.java:308`: sort by `String.length()`, then `String.compareTo` | Deterministic, but both are defined on UTF-16 code units. Sorting by UTF-8 bytes or code points, the natural order in Rust and C, differs for supplementary characters. Lengths differ too: in UTF-8 bytes for all non-ASCII text, and in code points for supplementary characters. |
| String decomposition | `StringWriterV3.processStrings` splits source paths, import groups, dotted names, package paths, and bracketed strings | A deterministic function of each string, with ASCII delimiters. |
| Module metadata ordering | Sorted by path, name, or ID with `String.compareTo` (`ModuleManifest.java:479`, `ModuleExternalReferenceMetadata.java:177`, `ElementBackReferenceMetadata.java:290`, `ModuleFunctionNameMetadata.java:175`, `ModuleSourceMetadata.java:380`) | Deterministic, with the same UTF-16 caveat. |
| Node order in an element | Breadth-first from the element, properties sorted by name (`getPropertyInfos` in `SerializableConcreteElementGenerator`), values in graph order | Deterministic for a given graph. Back-reference properties, the only ones whose order depends on processing order, are kept out of the element or sorted (`collectInternalReferenceUsages` and `generatePropertyValues` in the same class). |
| Numbers | Float and Decimal as digit strings from the canonical numeral (`BaseV1.java:168`); Integer as a minimum-width long, or a digit string for BigInteger (`BaseV1.java:237`) | Deterministic. No binary floating-point formatting is involved. |
| Element file names | Element path, with each segment truncated past 126 UTF-16 units, extension included, and given a base-32 hash suffix (`FilePathProviderExtensionV1.java:39`) | Deterministic. The hash uses path provider V1's own copy of Eclipse Collections' `SpreadFunctions.longSpreadOne` (`FilePathProviderExtensionV1.java:127`), since [#1414], so it cannot change with Eclipse Collections; a specification must reproduce it exactly (see [section 5](#5-other-details-a-specification-has-to-pin-down)). |

### 1.2 Compressed bytes broke the invariant

Until [#1413], the compressing extensions used `java.util.zip.Deflater` at level 7 in raw mode
(`ConcreteElementSerializerV2.java:37` and `:50`, `ModuleMetadataSerializerV3.java:41` and `:125`, in the code
before it, at `598375053`). `Deflater` delegates to native zlib, so the output depended on:

- **the zlib version:** JDKs bundle different versions and update them in patch releases;
- **the zlib build:** many Linux distributions build OpenJDK against the system zlib, and some substitute zlib-ng,
  which produces different output (Fedora made zlib-ng its system zlib in Fedora 40);
- **hardware-accelerated deflate** on some platforms, such as IBM Z.

No standard compressor promises identical output across versions or builds. Formats such as deflate, zstd,
Brotli, LZ4, and xz specify only what a decoder must accept. They leave the encoder free to choose matches, block
boundaries, and Huffman codes, and libraries change those choices between releases. zlib does not promise
identical output across versions, and zstd documents the same for its output.

In one environment, meaning the same JDK and zlib build, the output *was* repeatable. That was all write-if-modified
needed: `FileSerializer` writes through `FileWriteTools.writeIfModified`, which leaves a file untouched when a later
build produces the same bytes.

Phase 5 fixed this with Option 1. Since [#1413], merged on 2026-12-10, both extensions compress with the canonical
encoder, so a compressed file's bytes depend on its uncompressed payload alone. Files that earlier releases wrote
hold zlib's streams, and they still read, since readers inflate any raw deflate stream. The options, the gate, and
Phase 4's measurements came before that change, so where this plan compares them with today's compression or
today's files, it means zlib's, at level 7.

### 1.3 What PELT-level compression buys today

Earlier measurements found three things:

- **Load time.** PELT-level compression improves it by a similar amount whether loading from a directory or from
  a jar.
- **Size.** It reduces jar size, even though jars compress their entries again.
- **Cost.** It adds serialization time.

These findings are recollections, and this plan records no figures. Phase 4 measures again, under controlled
conditions. Its first results, for platform, legend-pure, and legend-engine, are in
[PELT compression measurements](2026-11-18-pelt-compression-measurements.md). They find no load-time gain, a size
gain in jars under 1%, and the added serialization time.

Load time turned out to depend on the I/O path, not on compression: the readers made a native call for each
primitive they read. Buffering, merged as [#1401], speeds up loading for both formats. Why the earlier measurements
found a gain is not known. They may come from settings that Phase 4 did not measure, such as a cold file cache or
slow disks.

## 2. Foundations every option needs

### F0. The serializable form

The *serializable form* of an element is the element as data: what each serializer extension encodes, and what
each deserializer returns. Each property value becomes a primitive value, an internal reference (an index among
the element's own instances), or an external reference (the reference ID of an instance outside the element).
Indexes and IDs are plain data, and they compare by value rather than by identity. So the serializable form can be
compared as well as serialized: between compile states in one JVM, between JVMs, and between languages. Comparing,
digesting, and projecting it are uses of the same form, not other forms. Most of it exists already:

- **Element files.** Every element extension's deserializer returns a `SerializableConcreteElement`, which was named
  `DeserializedConcreteElement` until Phase 1 ([#1423]): the element's path, its reference ID version, and its
  instances in order. Each instance (`InstanceData`) has its name, classifier, source information, reference ID,
  compile states, and property values, each a primitive value or an internal or external reference.
  `ElementBuilder` builds instances from it (`ElementBuilder.java:40`).
- **Module metadata** has a serializable form already: its extensions serialize `ModuleManifest` and the other
  metadata classes, which hold paths and reference IDs, not instances.

The write side was the gap until [#1426]. `SerializerV1` computed the same form from the graph, but only on its way to
bytes: it kept a list of instances and their internal IDs, and read each value from the graph as it wrote it. Phase 2
separates the two. A *generator*, which belongs to no version, computes an element's serializable form from the
compiled graph and a reference ID provider, by F3's rules. Each element extension then encodes a serializable form and
decodes one, as the module metadata extensions already do. Serializing is generating and encoding, and deserializing
is decoding:

- **Every version encodes the same form, by construction.** Element membership, ordering, stub validation, and
  which instances get reference IDs are decided once, by the generator, rather than by each version.
- **One generation serves every use.** An element's file, its content digest, and the consistency checks' ECD,
  footprint, and referenced elements all come from the same form.
- **Encoding needs no graph.** A file can be encoded again in another version, the corpus tests encoders directly
  (Phase 3), and writers in other languages start from the same form.
- **Extensions need less.** They no longer need `ProcessorSupport` or a reference ID provider, and the header's
  reference ID version comes from the form.

**Rules:**

- **Each uncompressed payload is a function of the serializable form it encodes** (F1), and decoding a file gives
  back that serializable form.
- **The serializable form keeps everything that any encoding keeps,** or files that differ would decode to equal
  serializable forms. Section 5 lists the values for which today's classes fall short.
- **An encoder rejects a serializable form that its version cannot represent.** It never drops any part of it.
  Metadata V1 dropped dependencies until [#1419], and until [#1421], the element versions would have dropped the
  source ID of an instance from a source other than the element's.
- **For files written with the same versions, serializable forms are equal exactly when the files are,** since a
  payload is a function of its form (F1), and its compressed bytes are a function of the payload. Compressed files
  that releases before [#1413] wrote are the exception: their bytes can differ where their forms are equal. Phase 2's
  round-trip tests check the rule.

**The serializable form has no version.** It leaves the process only through encodings that carry their own
versions: file headers, the string index version in payloads, digest prefixes, and the corpus release. Decoding
always produces the current shape, as module metadata V1 to V3 all decode to today's `ModuleManifest`. That shape
seldom changes. Metamodel changes change content, not shape, since properties are data, and F3's rules change
content from release to release, which the corpus and the consistency checks already allow for. When the shape
must grow, for a new kind of value or a new attribute of instances or metadata, it grows by additions only:

- each addition has an "absent" state, which every existing file means;
- an encoder whose version cannot represent the addition rejects any form that uses it (above);
- the digest encoding gives each addition a new tag, a field tag for an attribute and a value tag for a kind of
  value, so no existing digest changes;
- the text encoding gives each addition a new key, left out when absent, so no existing text changes.

The versions plan's
[version records](2026-10-16-pelt-path-provider-and-reference-id-versions.md#version-records-in-the-manifest) grow
the manifest's form this way: an empty list is what metadata V1 to V3 mean, and they refuse to write any other.
Versions of the form itself would need parallel classes and converters between them, duplicating what format
versions already do.

**Back references from other elements, alongside the form.** Back references among an element's own instances are
part of its serializable form, since its file holds them (sorted by internal ID). Back references from other elements
are not: the back-reference files that the referring elements' modules write hold them, and they are never serialized
with the element. Comparisons can pair a serializable form with them:

- Each instance with a reference ID gets its back references from other elements, as sorted `BackReference`
  records. `ElementBuilder` already receives these separately from each instance's data
  (`ElementBuilder.java:42`).
- From files, they come from the back-reference files of every loaded module, merged as `ElementLoader` merges
  them. From a graph, the generator reads them from the instances' back-reference properties.
- The content digest leaves them out.
- In a graph, a back reference can lead to an instance that has no reference ID, such as one whose element was
  removed while the back reference stayed. The generator reports such back references; it neither fails on them
  nor drops them.

**Uses:**

- **Equivalence across format versions.** Two files hold the same content when they decode to equal serializable
  forms, whatever format and string index versions wrote them. Reference IDs are content, so this does not extend
  to reference ID versions (see below).
- **Comparisons without files.** Serializable forms generated from two compiled graphs, or from a graph and a
  file, compare directly, and the structural diff (Phase 1) shows where they differ. With back references from
  other elements, a comparison also covers what other elements contribute.
- **Projections.** A comparison or a digest may set parts of the serializable form aside, such as source
  information. A projection is defined on the serializable form, never on bytes.
- **Content digests,** which agree whatever format versions wrote a file. They are never computed over a file's
  bytes, compressed or not, so they agree even where files are not byte-identical, as with existing binaries.

**The content digest** of an element file is SHA-256 over the ASCII bytes `pelt-content-1`, a zero byte, and the
element's serializable form in the *digest encoding*. The digest encoding is part of the specification (Phase 0).
It writes the element, each instance, and each property as a record: tagged fields in ascending order of tag, with
any absent field left out, and then a zero byte. Strings are UTF-8, each preceded by its length in bytes, and each
value has a tag for its kind. It has no string index and no compression, and it is never written to a file.
A digest of a projection, or of a serializable form together with back references from other elements, uses the
same encoding under its own prefix, and so would a digest of module metadata, once something needs one.

**Why not an existing payload,** such as element V1's:

- **It is fixed only in part.** It starts with a string index that records its own version
  (`StringIndexer.java:46`). That version is chosen apart from the element version: versions 0 to 3 are
  registered, and the newest is the default.
- **It takes two passes,** since its string index comes first.
- **It cannot grow.** It has no room for a new kind of value: all eight of its node-type codes are taken
  (`BaseV1.java:45`).

The digest encoding can grow with the serializable form. A new attribute gets a new field tag, and a new kind of
value a new value tag, so that neither changes an existing digest. Any other change to the encoding changes the
prefix of every digest that uses it. A prefix is hashed into a digest, not stored with it, so anything that stores
digests records which definition produced them, as the consistency checks' digest version does.

**Reference IDs are names.** An external reference holds its target's reference ID, and each instance with an ID
holds its own. Within one reference ID version, IDs are fixed names: the same ID always names the same instance of
the same content, so comparing IDs as strings is exact, and the comparisons and digests above do so. Across
versions, IDs do not compare as strings. Serializable forms written with different reference ID versions are never
equal, since `SerializableConcreteElement.equals` compares the version, and any ID other than a packageable
element's path can differ. Comparisons that cross reference ID versions go by what the IDs name:

- **A graph and a file:** generate the form with the file's reference ID version.
- **Two builds:** load one, and write it again, or generate its forms, with the other's version. Then compare as
  usual.
- **Files alone,** without loading them, for example in a tool written in another language: resolve the IDs. Each
  instance's own ID must resolve back to that instance, and is then set aside. Each external reference compares by
  its target element and the target's index in that element's serializable form. This relies on two rules in the
  [versions plan](2026-10-16-pelt-path-provider-and-reference-id-versions.md#2-rules): a resolver needs only the
  target element's serializable form (R3), and an ID names its target element by itself (R6). R6 holds in every version.
  R3 holds in version 1, but need not in a later one, whose IDs could then need more than that form. Internal indexes
  are names too, given by F3's ordering rules, so this assumes that both sides follow the same release's rules.

Nothing needs the last kind yet. The versions plan tests its first new reference ID version with the second kind
(its Phase 3).

### F1. Canonical uncompressed payloads

Every option needs each extension's uncompressed payload to be a function of the serializable form it encodes (F0)
alone, specified well enough to implement elsewhere. That means:

- the specification (Phase 0);
- the fixes in [section 5](#5-other-details-a-specification-has-to-pin-down);
- the verification in Phase 2, across repeated builds and across environments.

With F1 in place, compression is the only remaining source of difference, and it lives inside the compressing
extensions. Serializable forms do not make F1 unnecessary: generic tools on raw files (G4), builds without
needless rewrites (G5), and byte comparison with other writers (G2) all need the bytes themselves to be canonical.

### F2. Retired: an uncompressed counterpart for every compressed file

Retired on 2026-12-22. It keeps its number, so that F3 keeps its own, and its definition, since the account of the
options and the gate below uses the term.

F2 required each compressing extension to state the *uncompressed counterpart* of each of its files: the file that
a version without compression writes for the same serializable form, as element V1 does for element V2, and metadata
V2 for metadata V3. So every compressed format needed a second version, without compression. Counterparts were for
comparing bytes where compressed bytes depended on the environment: until an encoder was chosen, and permanently
under Option 5. The canonical encoder ([#1413]) makes compressed files comparable themselves, and nothing else needs
counterparts:

- **Files written with the same versions** compare by their bytes.
- **All other files,** such as those written with different versions, or compressed with zlib by earlier releases,
  compare by serializable form or by content digest (F0).
- **Bytes after the end of a deflate stream,** which readers do not notice, show when a file is decoded, encoded
  again, and compared with the original (Phase 2).
- **A writer without the canonical encoder,** if decision 4 allows one, is tested by inflating its payloads and the
  corpus's, and comparing those (Phase 3).

**What stays** is how a compressing extension is specified: its payload before compression, and that a file holds it
as exactly one raw deflate stream (RFC 1951), which ends exactly at the end of the file. For element V2, the payload
is element V1's, and for metadata V3, metadata V2's. A new format, or a new version of one, needs no version without
compression.

### F3. Graph-to-content rules, for a second compiler

A serializer that starts from serializable forms (F0) needs only the encoding rules. A second compiler starts from
source, so for its binaries to match Java's, it must generate the same serializable forms: the compiled graph must
match, and every rule between that graph and the serializable forms must be specified.

**The compiled graph.** It must be identical, and that includes source information. Specifically:

- inferred generic types, resolved function applications, and generated properties (for example for
  milestoning), with values in the same order;
- the names of Float and Decimal instances (section 5 and decision 14);
- source information: line and column numbering, column units for non-ASCII text (UTF-16 code units or code
  points), tab handling, and exactly which positions start and end columns denote.

Apart from back-reference properties, the compiled graph must be a function of the source alone.

**Generation rules,** from graph to serializable form:

- **Element membership.** `SerializableConcreteElementGenerator.isExternal` treats an instance as part of an
  element when the element's source information subsumes the instance's. An instance without source information
  is part of the element unless it is a package, and a reference usage is part of it when its owner is
  (`collectInternalReferenceUsages` in the same class). The source information of a reference usage, if it has any,
  must be in the element's source, since an element file holds one source ID. Any other has been an error since
  [#1421].
- **Ordering.** Breadth-first node order, property order, and the sort order of internally held back-reference
  values.
- **Back-reference properties.** Which properties are back-references
  (`M3PropertyPaths.BACK_REFERENCE_PROPERTY_PATHS`): they are the only properties whose values depend on processing
  order, which is why serialization keeps them out of element order.
- **Stubs.** How stubs are validated and serialized.
- **Compile states.** The compile-state bitset, which depends on the order of the `CompileState` enum.
- **Reference IDs.** The generation rules (`ReferenceIdGenerator`): which key properties are used, and when
  positional indexes are used instead.
- **Module metadata derivation.** The function-name index, back-reference metadata, external references, and
  source metadata.

**Consequences:**

- **The Java compiler is the reference implementation.** Its output at a given legend-pure release is what a
  second compiler must match. The corpus is versioned by release, since that output changes between releases.
- **Compare strictly.** A second compiler passes only by producing the same bytes. Accepting "benign" differences
  would erode the oracle.
- **Diagnose with a structural diff.** A byte diff says only that two files differ. A tool that decodes both and
  reports the first differences by element, node (graph path), property, and value is what makes the oracle usable
  for compiler work.

F3 does not depend on the compression decision. Option 5 serves G9 almost as well as true byte identity, by
comparing serializable forms or uncompressed counterparts.

**When each part is needed.** The compiler's determinism is checked in Phase 2, with the foundations, since every
digest of content that is compared across builds relies on it. The written rules are needed only once a second
compiler is being built, so they come in Phase 6, off the critical path for the invariant.

## 3. Options for compression

Every option keeps compression inside the serializer extensions. Options 1 to 4 restore byte identity. Option 5
stops at equivalence, and it is the baseline: the difference between it and each other option is the price of byte
identity.

### Option 1: a specified canonical deflate encoder

**How it works.** Specify a deflate encoder completely. The compressing extensions use it in place of `Deflater`,
and each language that writes PELTs implements it. The output is plain raw deflate, so every reader keeps its stock
inflater, and nothing above the extensions changes. With F1, compressed bytes become a function of content, which
gives true byte identity.

**The encoder.** Every choice is fixed. The values below were the starting points for the prototype, and its draft
specification, [Canonical deflate encoder](2026-11-20-pelt-canonical-deflate.md), keeps them all. Its matching
settings are zlib's for level 7 ([decision 12](#9-decisions-to-make)), and it is frozen from the first release
that writes with it ([Phase 5](#phase-5-adopting-the-canonical-encoder)).

1. **Input.** The complete uncompressed payload, compressed in one pass. Element files are small, and module
   metadata is written from an object model that is already fully in memory, so buffering its payload as well is
   not a problem.
2. **Matching (LZ77).**
   - 32 KiB window; matches of 3 to 258 bytes.
   - A specified hash of the next three bytes indexes a table of 2^15 chain heads.
   - Candidates are visited from the most recent, at most `chain` per position. A candidate replaces the best
     match only if strictly longer, so the nearest wins ties.
   - Length-3 matches more than 4,096 bytes back are dropped.
   - One-step lazy evaluation with specified thresholds. zlib's level 7 settings (good 8, lazy 32, nice 128,
     chain 256) are a reasonable starting point.
3. **Blocks.** A new block after every 16,384 symbols and at the end of input. Each block uses whichever of stored,
   fixed, or dynamic encoding is smallest in bits, with ties broken in a fixed order.
4. **Huffman codes.**
   - Code lengths come from an optimal length-limited algorithm (package-merge), with ties broken by frequency,
     then symbol.
   - Limits are 15 bits for the literal/length and distance alphabets and 7 bits for the code-length alphabet.
   - Codes are canonical per RFC 1951, so lengths determine them.
   - The specification spells out the rules for blocks that use zero or one distance codes.
   - The code-length sequence is run-length encoded (symbols 16, 17, and 18) by a specified greedy rule, and HLIT,
     HDIST, and HCLEN are trimmed to the minimum.
5. **End.** The final block is flagged, and the padding bits are zero.

**Benefits:**

- True byte identity, standard decoding everywhere, and no format change.
- A slower encoder costs only build time, so a setting can trade build time for a better ratio than level 7's
  (longer match chains, or better parsing). The setting is frozen once a release writes with it
  ([decision 12](#9-decisions-to-make)), so a later one would take a new extension version.

**Costs:**

- **The specification:** a few pages plus test vectors.
- **Java:** an encoder of about 700 lines in the prototype, with tests and fuzzing against stock inflaters.
- **Each language that writes PELTs:** one more encoder of similar size. Readers need nothing.
- **Speed:** with level 7's matching settings, the prototype compresses as fast as zlib through `Deflater`. With
  level 9's, it takes 1.8 to 2.8 times as long. Only builds pay this.

**Risks:**

- The compression ratio might have fallen short of zlib level 7. It does not: with level 7's matching settings,
  the prototype's files are 0.07% to 0.10% smaller than today's
  ([measurements](2026-11-18-pelt-compression-measurements.md#10-the-canonical-encoder)).
- An encoder bug could produce valid deflate that differs from the reference. Byte comparison against the corpus
  catches that immediately.

**The encoder must be frozen.** Files carry no marker saying which encoder wrote them. A better encoder later would
therefore come as a new extension version, so that "canonical" stays well defined for each version.

**Provenance.** Each implementation of the encoder is written from RFC 1951 and the specification, which anyone may
implement. Copyright does not cover algorithms or parameter values, including those borrowed from zlib. Code
adapted from an existing library keeps that library's notice; the likely sources (zlib, libdeflate, Go's
`compress/flate`, and miniz_oxide) are all permissive. The PR that adds an encoder says which applies.

### Option 2: pin a zlib version, bit for bit

**How it works.** The compressing extensions' specification says "zlib x.y.z, raw, level 7, memLevel 8, default
strategy, one call with `Z_FINISH`". Every writer must reproduce that zlib's output exactly.

**Benefits:**

- Ratio and speed equal today's level 7.
- A reference implementation already exists: C, C++, Rust, and Python writers can vendor that zlib and call it.

**Costs:**

- **Java** needs one of two things, both expensive:
  - a bit-exact pure-Java port of zlib's `deflate.c` and `trees.c`, about 3,000 lines of heuristics;
  - JNI with a native library for every supported platform.
- **Languages with their own deflate,** such as Go and JavaScript, need ports or FFI.
- **The specification is effectively C code.** Behavior is frozen at that version for good.
- **Licensing.** A port is a derivative work of zlib. The zlib license allows it and is compatible with Apache 2.0,
  but the ported files must keep zlib's notice and be marked as altered, and the upstream PR calls them out as
  third-party code. Together with the Apache header, that notice exceeds the checkstyle header rule's limit of two
  matching lines, so the ported files need a suppression. Writers in other languages that bundle zlib's source
  keep the same notice; native binaries need none.

**Risks:** port fidelity. Using the JDK's own zlib cannot work, as 1.2 shows.

### Option 3: a compact canonical format without general compression

**How it works.** A new element and metadata extension version that is compact without a general-purpose
compressor. For example:

- per-classifier property layouts, so nodes do not repeat property names and source types;
- variable-length integers;
- source information encoded as deltas from the parent node.

The format is canonical by construction.

**Benefits:**

- True byte identity with no compressor at all.
- Possibly faster loading, since nothing is inflated.
- The simplest path for new languages: no compression code.

**Costs:**

- A new format design, a new reader and writer in Java, and a new specification.
- New versions, which earlier readers cannot read.

**Risk: size is unknown.** It will probably be larger than today's deflated files, and then it would need
compression again, which brings back the choice between Options 1 and 5. A cheap experiment can show whether this
is worth designing: measure where V1's bytes go (string index, node headers, property headers, values, and source
information) and compare V1 with V2 sizes. It pays off only if most of deflate's gain comes from repeated structure
that a better layout removes.

### Option 4: uncompressed PELT files, with compression left to the container

**How it works.** The default extension versions become the existing uncompressed ones, element V1 and metadata
V2, through the existing version selection. Jars compress their entries as usual.

**Benefits:**

- With F1, PELT files are byte-identical immediately.
- No new code, and no new versions, so older readers read the files.

**Costs:**

- Earlier measurements (1.3) suggested this gives up PELT-level compression's load-time gain from both
  directories and jars, and its size gain in jars. Phase 4 found no load-time gain, and a size gain in jars under
  1%.
- Raw directory output is larger: 3.1 to 4.0 times as many bytes, in Phase 4's measurements.

**Open questions,** answered by Phase 4 except for the largest models:

- How large the losses are, especially for the largest models. Without the largest models: none in load time,
  under 1% of size in jars, and 3.1 to 4.0 times the bytes in directories.
- Why the gains survive inside jars. If part of the load-time gain comes from the I/O path rather than from
  compression itself, for example from the number and size of reads, a reader change might recover it. Load time
  came from the number and size of reads, and the reader change, buffering, is merged ([#1401]).
- Which jar settings drive the size difference: compression level and entry method. Both repositories use
  maven-jar-plugin's defaults, which deflate every entry at level 6.

**Kept on the table, and measured first.** It needs no new code, so Phase 4 measures it before any encoder is
built, and the decision follows the numbers.

### Option 5: stock compression, with equivalence by serializable form

**How it works.** The compressing extensions keep using stock deflate. Files are compared by serializable form,
or, where raw bytes are wanted, by their uncompressed counterparts (F2). Each compressing extension also exposes
its decompressed payload, so that `FileSerializer` can compare payloads before rewriting a file.

**Add-ons:**

- **5a. A module index of content digests.** One uncompressed file per module lists every PELT file with the
  versions that wrote it and the content digest of its serializable form, plus a digest over the list. The index
  is byte-identical across environments, so two builds of a module compare with one digest. It is a new file that
  old loaders ignore, so no format change is needed. Module metadata files then need content digests too, which
  the digest encoding gives them under their own prefix (F0).
- **5b. A content digest in each file header.** That needs new extension versions, and 5a gives the same benefit
  without them, so 5b is not recommended.

**Benefits:**

- The lowest cost: stock deflate in every language.
- No format change.
- Size and speed unchanged.

**Costs:**

- **It gives up byte identity.** Raw files still differ between environments, so generic tools see differences
  that do not matter.
- Every comparison needs a PELT-aware step: decoding files, or decompressing them through their extensions.

## 4. Comparison

### What each option achieves

| Goal | 1. Canonical encoder | 2. Pinned zlib | 3. Compact format | 4. Container compression | 5. Stock + serializable form |
|---|---|---|---|---|---|
| G1 Load anywhere | Yes | Yes | Yes | Yes | Yes |
| G2 Test by byte comparison | Yes | Yes | Yes | Yes | Yes, of uncompressed counterparts |
| G3 Digests mean the same | Yes | Yes | Yes | Yes | Yes |
| G4 Generic tools on raw files | Yes | Yes | Yes | Yes | No; with 5a, one index file per module |
| G5 No spurious rewrites | Yes | Yes | Yes | Yes | If `FileSerializer` compares decompressed payloads before rewriting |
| G6 Size and load speed | Measured: 0.07% to 0.10% smaller than today, at the same speed; up to 0.48% smaller for more build time | Same as today | Unknown: likely larger, faster to decode | Measured: within 1% in jars, but 3.1 to 4.0 times as large in directories; loads as fast or faster | Same as today |
| G7 Cost per new language | An encoder of about 700 lines | Vendored zlib through FFI, or a port | No compressor, but a new format | None | None |
| G8 Forward compatibility | Yes | Yes | No | Yes | Yes (5b: no) |
| G9 Test a non-Java compiler | Yes | Yes | Yes | Yes | Yes, of uncompressed counterparts |

### What each option costs

| Option | Specification | Java work | Format change | Ongoing burden | Main risk |
|---|---|---|---|---|---|
| 1. Canonical encoder | A few pages, plus vectors | An encoder, tests, and fuzzing | None | A frozen encoder; each writing language implements it | Ratio or build-time shortfall (the prototype shows neither) |
| 2. Pinned zlib | The version and settings | A bit-exact port, or JNI with native libraries | None | Port fidelity; frozen at one zlib | Port effort and fidelity |
| 3. Compact format | A new format | A new serializer and deserializer | New versions | Two formats during the transition | May not match deflate's size |
| 4. Container compression | None | Switch the default versions | None (existing versions) | None | Size and load regression |
| 5. Stock + serializable form | None beyond the foundations | A default method on two extension interfaces, and its use in `FileSerializer` | None (5b: new versions) | Comparisons need PELT-aware tools | Generic tools see false differences |

### What true byte identity adds over Option 5

- **Generic tools (G4).** Content-addressed caches, artifact deduplication, reproducibility checks, and plain
  `diff` or `sha256sum` work on PELT files directly.
- **One notion of equality** for files written with the same versions. There is no decompression step in tests,
  and a mismatch is visible with standard tools. Decompression remains only as a diagnostic.
- **No version-dependent churn (G5)** without any change to write-if-modified.

Option 5 meets G1 and G3 equally well, and G2 and G9 by comparing uncompressed counterparts rather than files. For
G9, what matters most is F3, not the compression choice. What Option 5 gives up is byte identity itself, and with
it the three benefits above. Whether they are worth more than today's compression is what the gate in
[section 6](#6-recommendation) decides.

## 5. Other details a specification has to pin down

- **String order and length.** Defined on UTF-16 code units, matching `String.compareTo` and `String.length()`.
  Non-Java implementations must convert or compare accordingly. Decided on 2026-11-20 for every existing version
  (the strings document's decision 9).
- **Unpaired surrogates.** Writers reject them with an error naming the element and property (decision 6, made on
  2026-11-20), since [#1415]. Until then, Java wrote `?` and lost the value. The scan before the fix looked at
  sources, since existing binaries already hold `?` in their place: no tracked file in legend-pure, legend-engine,
  legend-sdlc, or legend-shared escapes an unpaired surrogate, apart from Java unit tests of string tools. The
  platform module serializes with the check in place.
- **Values in the serializable form.** It keeps everything that an encoding keeps (F0):
  - **Integers, Floats, and Decimals** are canonical numerals (decision 11). A file holds what the compiler makes
    of a literal, not its source text: `5` and `00005` are one Integer, `7.5` and `007.50` one Float, and `7.50d`
    and `007.50d` one Decimal. The specification's section 5.1 defines the canonical numeral of each kind on
    characters alone, so the definition does not depend on the type that holds a number. Existing files hold no
    other numeral: a scan of the element files in the Legend jars of a local Maven repository (82,888 distinct
    files) found none, and no Integer in a wider encoding than its value needs.
  - **The compiler makes them canonical, and the serializer does not.** Every Integer, Float, and Decimal instance
    of a compiled graph is created through `ModelRepository`, which packs an Integer into the smallest of
    `Integer`, `Long`, and `BigInteger` that fits (`ModelRepository.java:601` to `:678`) and canonicalizes a Float
    (`SimplePrimitiveCoreInstances.java:57`). A Decimal's name is canonical too (below). V1 writes what it is
    given: a Float's or Decimal's digits from its numeral (`BaseV1.java:168`), and an Integer in the encoding that its
    Java type selects (`BaseV1.java:237`). It rejects a number that is not canonical. If it made one canonical itself, a
    file could differ from the graph it was written from, and the compiler bug behind the difference would go
    unseen.
  - **`Value` needs no change.** It holds a Float or Decimal in a `BigDecimal` and compares Integers by Java type
    (`Value.java:319`, `:339`, and `:359`). Different canonical numerals give different `BigDecimal`s (checked on
    300,000 generated literals of each kind), and the deserializer reads each Integer into the type that the compiler
    packs it into (verified by a round trip). One kind of existing file could be an exception, and the scan found none:
    until [#1408], `ModelRepository` made an Integer literal of more than 20 characters a `BigInteger` even when its
    value fits in a `long`, as `000000000000000000001` does, and V1 wrote the big integer encoding. Such a file does
    not conform, and its Integer decodes to a `BigInteger`. Every reader still reads it, and loading packs the Integer
    as the compiler does.
  - **Compile states** are a set of named states. The bitset, which depends on the order of the `CompileState`
    enum, is V1's encoding of that set.
- **Float and Decimal names.** A file holds each Float and Decimal as its instance's name, and loading builds the
  value from that numeral (`ModelRepositoryPrimitiveValueResolver.java:73`). So a file reads back as the graph it
  was written from, with nothing lost, only if each Float and Decimal in the graph holds the value its name writes,
  as decision 14 requires. Floats do. Every Float that `ModelRepository` creates goes through
  `NumberTools.canonicalizePureFloat` (`SimplePrimitiveCoreInstances.java:57`, `NumberTools.java:188`),
  and its name is the result's plain string, with at least one fractional digit and no other trailing zero: it
  writes the value exactly, and equal numbers share one name (verified on JDK 8, 11, 17, 21, and 25). Until
  [#1424], Decimals with a negative scale did not. A Decimal keeps the `BigDecimal` it is given
  (`SimplePrimitiveCoreInstances.java:52`), and its name was that value's plain string, which has no exponent, so
  it lost a negative scale: `1e3d` holds `1E+3`, of scale -3, but was named `1000`, and its file read back as
  `1000`, of scale 0 (verified). The rule that fixed this was chosen on 2026-12-22, outside this plan: option 3.2
  of the [Decimal names proposal](2026-11-28-decimal-names.md). It was merged on 2026-12-23:
  - **A Decimal of negative scale is named with an exponent.** `1e3d` is named `1E3`, and `1.5e3d` is `15E2`: the
    unscaled integer, `E`, and the negated scale. Every other Decimal keeps its name. A scale is any signed 32-bit
    integer, and the name reads back as the same unscaled integer and scale.
  - **Element version 1 writes the exponent** with one encoding that no writer produced before and every earlier
    reader rejects: the code of a Decimal without a point, an empty digit string, and then the unscaled integer's
    digits and the exponent's. So no version is added. An element that holds a Decimal of negative scale gets a new
    file, which an earlier reader fails to load, and no other file changes. The specification defines the encoding
    (its section 6.2), and the canonical numeral of such a Decimal (its section 5.1).
  - **The scan before renaming found nothing to rename.** In the compiled graph, only a Decimal from a literal with
    an exponent has a negative scale, and no `.pure` file in legend-pure or legend-engine had one. Files could not
    show one, since version 1 wrote `1e3d` as it wrote `1000d`.
  - **Other names can still be very long.** The name of a Float, or of a Decimal of positive scale, writes every
    zero that places its point, so that of `1.0e100000` has 100,003 characters. Nothing is lost, and no name in the
    sources checked has more than 15 such zeros, so nothing is planned. [Section 10 of the
    proposal](2026-11-28-decimal-names.md#10-extremely-long-names-at-a-future-point) says how this could be dealt
    with later. Element version 1 has room for it: readers reject the codes that exponents for those names would
    use.
- **File names.** Path segments are ASCII in path provider V1, and serialization reports any other as a build-time
  error (decided on 2026-11-20, the strings document's decision 10). The 126-unit limit applies to each path segment,
  extension included. A longer segment is cut so that the kept part, a 13-character hash suffix, and the extension
  fill exactly 126 units, except that the cut moves back one unit rather than split a surrogate pair. The hash runs
  over the code points of the part cut off. Starting from zero, for each code point, the hash applies Eclipse
  Collections' `SpreadFunctions.longSpreadOne` to the running value and adds the code point. `longSpreadOne` is five
  operations on a 64-bit value: three xor-shifts and two multiplications by constants. Specify it exactly, with test
  vectors, and credit Eclipse Collections (EPL-1.0 and EDL-1.0) as its source; base-32 digits `0-9a-v`
  (`Long.toUnsignedString(x, 32)`); left-padded with `0` to 13 characters. The build-time error for segments outside
  ASCII came with [#1418], and affected no model: every grammar in legend-pure takes element names from M4's
  `ValidString`, which allows only ASCII, module names are lowercase ASCII, and a scan of the PELT files in the Legend
  jars of a local Maven repository found no file name outside ASCII.
- **Keeping the file-name hash.** `SpreadFunctions` does not document its output as stable, so two writers with
  different Eclipse Collections versions could name the same file differently. Since [#1414], a copy of
  `longSpreadOne` in path provider V1's code, with tests that pin its output, removes that risk; only the credit
  remains. Path provider V1 names its files with a `FilePathFormatter` of its own, giving it that hash and stating
  every other setting (126 UTF-16 code units, base 32). `FilePathTools` keeps its own settings and hash for any
  other caller. Specifying a hash of our own was considered instead, and rejected:
  - **Hashed names already exist.** legend-pure's own `platform_dsl_mapping` module has one, for the function
    `propertyMappingByPropertyNameAndTargetIdWithInlineResolution`. A function's element name includes its
    parameter and return types, so any module can produce one.
  - **A new hash would rename those files.** Readers find files by computing their names, and no file records which
    path provider version wrote it, so readers would fail on renamed files partway through loading. With the
    [path provider and reference ID versions plan](2026-10-16-pelt-path-provider-and-reference-id-versions.md),
    new readers would find files on both sides of the change, but every earlier reader would reject each module
    with a hashed name, the mapping DSL among them.
  - **Little would be gained.** `longSpreadOne` is already simple to implement in any language.
- **Reference ID escapes.** The same risk applied to the escapes in reference ID keys. `StringEscape` wrote them
  with commons-lang3's `text.translate` classes, deprecated since 3.6, and each consumer picked the library's
  version: legend-pure pins 3.5, and legend-engine 3.18.0. Nothing had changed, but nothing pinned it either. The
  [strings document](2026-11-06-cross-platform-strings.md#64-reference-id-text) recommended the same remedy as for
  the hash: legend-pure's own code, with no change in behavior, and tests that pin the escape of every code unit.
  [#1402] did that, so the specification (Phase 0, item 5) describes legend-pure's own code, and m4 no longer
  depends on commons-lang3. [Phase 0](#phase-0-specification-of-the-serializable-form-and-the-encoding) lists the
  escapes that readers accept but writers never write, among the bugs of the reference ID parser.
- **Case-only differences.** Element paths that differ only in letter case, such as `a::B` and `a::b`, map to
  colliding file names on case-insensitive file systems, the default on Windows and macOS. When serializing to a
  directory, the later write silently replaces the earlier file. A build-time error on every platform is the
  simplest fix. Such models build today on case-sensitive file systems, so first scan existing models for any that
  the error would break. Phase 4's measurements found one, and Phase 0's check of the corpora confirmed it: in
  legend-engine, `legend-engine-xt-analytics-quality-pure` defines the enumerations `INVALID` and `Invalid`, and
  `invalid1` and `Invalid1`, in one package, as test data for its naming checks (verified). Its jar holds all eight
  of their files, but written to or unpacked onto a case-insensitive file system, four of them are lost without an
  error. The error would need one enumeration of each pair renamed first. On 2027-01-01, a scan of the file names in all
  Legend jars of a local Maven repository, of which 3,965 have PELT files, found no other module with such a pair
  (verified). It covers no project downstream of legend-engine, so decision 7 is deferred until those have been checked.
- **Windows device names.** Windows also reserves device names, compared without regard to case. Which, and where,
  depends on the version. In a path with a directory, Windows 11 build 26300 reserves only `NUL`, and only without
  an extension, so of PELT paths only a directory named `nul` is affected: a package's, or a module's directory of
  element back reference files. Earlier versions reserve `CON`, `PRN`, `AUX`, `NUL`, `COM1` to `COM9`, and `LPT1`
  to `LPT9`, each with or without an extension, so there every name that is one of them collides, whatever it
  becomes: a package's directory, such as `con`, an element file, such as `con.pelt`, the element's back reference
  files, such as `con.pbr`, and a module's metadata files, such as `aux.pmf`, with its directory of element back
  reference files. Of these, a module name can only be `aux`, `con`, `nul`, or `prn`, since a module name has no
  digit before its first underscore (`CodeRepository.java:29`). Whether earlier versions also treat `CONIN$` and
  `CONOUT$` as devices inside a directory, which element names can spell, is not checked. The
  [strings document](2026-11-06-cross-platform-strings.md#65-file-names) puts them under the same build-time error
  as case-only differences, after their own scan, so decision 7 covers both. The scan of 2027-01-01 looked for all of
  these names too, `CONIN$` and `CONOUT$` among them, with and without an extension, and found none (verified).
- **Constants.** File signatures (for example `Long.parseLong("PureManifest", 36)`) and version numbers, listed as
  numbers.
- **Special strings.** The special-string table in `BaseStringIndex` (`SPECIAL_STRING_IDS`), listed in full.
- **Reference IDs.** Both the syntax and the generation rules (`ReferenceIdGenerator`) are normative, because a
  second compiler must generate the same IDs. For a serializer that starts from serializable forms (F0), reference
  IDs are data.
- **Graph-to-content rules and source information.** Normative, as listed in F3.

## 6. Recommendation

**Restore byte identity, after building the foundations that every option needs, through the cheapest option that
measurement confirms. Option 1 is the likely one, but Option 4 is measured first.**

1. **Measure Option 4 at once.** It needs no new code, since its versions already exist. Phase 4 measures it
   against today's level-7 deflate, together with the jar investigation and the byte breakdown that Option 3
   needs. This runs in parallel with the foundations, and if Option 4 is within the tolerances, no encoder is
   built.
2. **Build F0 and F1, and check the compiler's determinism (F3).** They are required whatever the encoder decision.
   Together they meet G1 and G3, and G2 by comparing uncompressed counterparts. That is Option 5 without its one
   addition for G5: the interim state while the encoder was decided, and the baseline that the measurements compare
   against. F2 was part of this step until it was retired. G9 also needs F3's written rules, which follow in Phase 6.
3. **Prototype Option 1 only if Option 4 falls short,** and measure it the same way. Option 4 fell short on size
   in directories, and the prototype is measured: with zlib's level-7 matching settings, its files are smaller
   than today's, in jars and in directories, and it serializes and loads in the same time
   ([results](2026-11-18-pelt-compression-measurements.md#10-the-canonical-encoder)).
4. **Decision gate.** Each option is held to agreed tolerances on size (for example 2%), serialization time, and
   load time, measured against Option 5. Size is the most important of the three, given the multi-gigabyte jars of
   the largest models.
   - **Adopt Option 4** if it is within the tolerances, after any reader changes that the jar investigation points
     to. Earlier measurements suggest it will fall short, but it is checked first because it costs the least:
     adopting it only switches the default versions to element V1 and metadata V2.
   - **Otherwise, adopt Option 1** if it is within the tolerances.
   - **If it falls short,** tune the encoder first. A deterministic encoder can trade build time for ratio, for
     example with longer chains or better parsing.
   - **If it still falls short,** consider Option 2, which matches today's ratio exactly at a high porting cost.
   - **Otherwise, settle at Option 5,** if keeping today's compression is worth more than byte identity, and the
     goals byte identity serves can be met another way: 5a for one-digest comparisons, and a `FileSerializer` that
     compares decompressed payloads before rewriting a file. The invariant then becomes identical uncompressed
     counterparts.

   On 2026-11-20 the gate chose Option 1, with the level-7-like setting: its files are smaller than Option 5's, and
   it costs no measurable time ([decisions 1 and 12](#9-decisions-to-make)).
5. **On adopting Option 1,** the compressing extensions switch encoders (Phase 5), and every Java-produced PELT
   becomes byte-identical across environments. Whether non-Java writers use the encoder from the start, or stock
   deflate until they publish PELTs, is [decision 4](#9-decisions-to-make). They switched on 2026-12-10 ([#1413]).
6. **Option 3** is a separate format project, worth starting only if the measurements show that inflate is a large
   share of load time, or that a structural encoding captures most of deflate's gain.
7. **Option 4 depended on the jar investigation.** Phase 4 found that load time came from the I/O path, not from
   compression, and the reader change it pointed to, buffering, is merged ([#1401]). That speeds up both formats,
   and Option 4 still falls short on size in directories.

## 7. Phases

### Phase 0: specification of the serializable form and the encoding

Write `docs/reference/pelt-format.md` as a normative description of the current versions, as implemented:

1. the serializable forms (F0): of elements, with the value rules in section 5, and of module metadata; how they
   grow; the digest encoding; and a text encoding of each, which the corpus uses (Phase 3),
2. primitives and the string index (V3),
3. each serializer extension: its payload format; whether and how it compresses; and, if it compresses, that a file
   holds exactly one deflate stream, which ends at the end of the file,
4. file layout (path provider V1), including the file-name hash,
5. reference ID syntax (V1), including the escapes in keys
   ([section 5](#5-other-details-a-specification-has-to-pin-down)).

The rest of F3, including how reference IDs are generated, is what a compiler must follow to generate these
serializable forms. It comes in Phase 6.

Exit: someone can write a decoder, an encoder, and the content digest from the document alone. Phase 6 tests that.

**Status (2026-12-27):** done. The document is [PELT Format](../reference/pelt-format.md), merged on 2026-12-27
([#1428]). It was drafted on 2026-11-20, and was then revised after each review, decision, and fix. It has the strings
document's decisions 1 (for serialization), 9, and 10, and this plan's decisions 6, 10, 11, 13, and 14, and its
section 14 is Phase 5's canonical deflate encoder. It describes the files that legend-pure writes from the first
release after 5.116.0, and its section 12 says how the files of earlier releases can differ. [#1433], merged on
2026-12-30, narrowed its ranges of dates and times (Phase 3), and allowed quoted property names in reference IDs
(below). It stands on its own and cites no plan, since the plans may never be merged. It no longer lists the bugs found
while it was a draft, so they are recorded here.

- **Checked against the files.** A reader and writer written in Python from the draft alone decoded every element
  and module metadata file of the 5.112.1 platform and pure jars and of 142 legend-engine jars at 5.3.1-SNAPSHOT,
  re-encoded each payload to the same bytes, and computed each file's path (verified). The compressed files, as
  released or built, passed, and so did their uncompressed counterparts, except four in one engine module that a
  case-only collision lost (section 5). On 2026-12-26, before the specification was made ready to merge, the reader
  and writer gained what they lacked: the text encoding of module metadata, a reader for the text encoding,
  Decimals with exponents, and the canonical encoder, written from section 14 alone. For each file, they wrote its
  form as text, read the text back as the same form, and encoded that to the same payload. That covered every file
  in the 5.112.1 platform and pure jars and in m3-core 5.63.0, which has metadata V1, and one in ten in the engine
  jars. For each of the 1,877 compressed files compared, the canonical encoder wrote the stream that Java's
  prototype or legend-pure had written, and it passed every test vector (verified). None of this found an error in
  the format's rules.
- **Checked against Java.** Java reads the specification's example of an element, which the Python writer produced,
  as the same form. Java's writer produces the specification's file-name hashes and file names, those of element
  back reference files included, and its string index test vectors, three of which it failed on until [#1416]. Its
  tests check those three. The vectors that the third review added, of string ID widths, wider lengths, values, and
  a manifest, were checked against Java in the same way, and against a second reader and writer written from the
  draft alone. So were those for Decimals with exponents: Java reads an element file with such Decimals, which the
  Python writer produced, as the same values, and computes the same content digest for it. Java also writes and
  reads the example of element back references, added on 2026-12-26, as the specification has it.
- **Departures.** While it was a draft, the specification listed ten ways in which the Java implementation departed
  from it, each a bug. The fixes that change no file and add no error could come at once, one per bug, and those
  that add errors waited for a scan of existing models, as did the one for reference usages that tie. All are done:
  - **Unpaired surrogates** were written as `?`. Since [#1415], after its scan, writers reject them.
  - **Strings such as `x[']`** made the string index writer fail. [#1416] fixed it, and changed no file.
  - **Integer literals of more than 20 characters** got the big integer encoding even when their values fit in a
    `long`. [#1408] fixed it (section 5).
  - **Dependencies** were dropped by metadata V1. Since [#1419], after its scan, it rejects a manifest that has
    them.
  - **Source IDs of instances** were not checked by the element versions, which hold only the element's. Since
    [#1421], after its scan, they reject an instance whose source information is in another source.
  - **Reference usages that tie** on owner, property name, and offset kept the order in which they were added.
    Since [#1420], after its scan, they sort by their source information, and no duplicates remain.
  - **Names outside ASCII** in element paths and module names were written as file names. Since [#1418], after its
    scan, writers reject them.
  - **Property names that the syntax of reference IDs does not allow** could be declared. Since [#1422], after its
    scan, the M3 parser rejects a quoted property name, or `::`, where a class or an association declares a
    property. The syntax has allowed such names, quoted, since [#1433] (below).
  - **Source types of back reference properties** were left out of the string index. [#1417] added them, and
    changed no file.
  - **Compression** was the JDK's zlib. [#1413] replaced it with the canonical encoder (Phase 5), which changed
    every compressed file, but no form.

  The draft also had an item on the Java classes for Float, Decimal, and Integer values, which needs no fix since
  decision 11 was revised (section 5). The specification's section 12 keeps what a reader of earlier files needs
  from this list.
- **The reference ID parser.** `GraphPath.parse`, which reads reference IDs (in `ReferenceIdResolverV1`),
  accepts more than the syntax, as the specification allows (its section 9.3). Some of that is by design and stays:
  whitespace and `.p[name='k']`, which its tests pin, `::` for the root package (`GraphPath.java:1085`), quotes around
  property names that need none, and names outside ASCII. The rest were bugs, side effects of how it found a key and
  read an index or an escape, through which a malformed ID read as another instead of failing (verified). [#1434],
  merged on 2026-12-30, fixed all three, one commit each:
  - **Text in brackets that it ignored.** With a quoted key, it read only the key and any key property before an
    `=`, and dropped any other text between the brackets. So `.p[x'k']`, `.p['k'x]`, and even `.p[3]['k']` read as
    `.p['k']`, and `.p[q= x 'k']` read as `.p[q='k']`. Now it accepts only the syntax and whitespace there.
  - **Indexes with a sign, leading zeros, or digits outside ASCII,** which `Integer.parseInt` reads. `.p[+3]` and
    `.p[03]` read as `.p[3]`, `.p[-0]` as `.p[0]`, and an index in Arabic-Indic digits as the same index in ASCII
    digits. Now it accepts an index only as it is written.
  - **Escapes in keys that writers never write,** which `StringEscape.unescape` reads: those listed in item 9 of the
    [strings document's section 8](2026-11-06-cross-platform-strings.md#8-hazards-to-fix-whatever-is-chosen), and
    backslash-u escapes with lowercase hexadecimal digits, which are valid in literals. It also read characters that
    writers always escape, such as U+00E9 or a line feed, when they were not escaped. Now it accepts a key only if
    escaping its value gives the same text again. Literals are read as before, and wait for the strings document.

  The fixes change no file, and none rejects an ID that a writer wrote: legend-engine, legend-sdlc, and legend-shared
  never call `GraphPath.parse`, and the fixed parser reads 1,961,291 reference IDs, from 154 legend-pure and
  legend-engine jars, back unchanged (verified). It also agrees with a pattern written from the syntax on 25.6 million
  short paths (verified).

  **Quoted property names** work since [#1434] too. The parser accepted `.'x y'` before, but kept the quotes in the
  name, so the ID never resolved, and the generator wrote the name without quotes. Both now follow the specification's
  section 9.1, as [#1433] changed it: a property name that is not made only of ASCII letters, ASCII digits, `_`, and
  `$` is quoted, and escaped as keys are. Pure cannot declare such a name since [#1422], but it may again, and
  legend-engine's own grammar still can. This stays version 1. No existing ID changes, and earlier readers fail to
  resolve the new IDs, as they did the unquoted ones.
  A version 2 would instead have changed the ID of every instance that is not a packageable element, by the versions
  plan's rule R4, which was then meant to bind every version, and earlier readers could not load a module that has it at
  all. Only names on the way to an instance matter
  here: a property's own ID has its name as a key, as in `a::B.properties['x y']`, which earlier readers resolve
  (verified in 5.116.0).

### Phase 1: serializable-form tooling (F0)

Phase 2 compares builds with these tools, so they come first. They compare values as `Value` does, which is right for
canonical numerals (section 5), so this phase waits for nothing.

- **Rename `DeserializedConcreteElement` to `SerializableConcreteElement`,** first, so that these tools are
  written against the new name (see section 8). Its javadoc says that it is the form an element is serialized in,
  since the name could be read as a kind of element.
- **A utility** that dispatches on signature and version to decode files and compute content digests. It needs no
  new dependencies.
- **A comparison tool** that takes two directories or jars and reports PELT files that are missing on one side, or
  whose bytes differ. For those, it compares versions and serializable forms, and reports whether the content
  differs or only its encoding.
- **A structural diff** of serializable forms, optionally together with back references from other elements. For
  two files that differ, the tool decodes both and reports the first differences by element, node (graph path),
  property, and value. It needs only the deserializers, so it works on files from the start, and on compiled
  graphs once the generator exists (Phase 2). This is what makes byte comparison useful for debugging a second
  compiler.

Exit: two builds can be compared by serializable form in any environment, whatever format versions wrote them.

**Status (2026-12-23):** done. It was written on 2026-12-18, and merged on 2026-12-23 as one PR ([#1423]). Nothing in
production calls the tools yet.

- **The rename** is done as described. Code already compiled against the old name keeps linking (section 8).
- **`PeltFileReader`** reads any PELT file by its signature, and **`ContentDigest`** computes the content digest of
  a serializable form. It hashes each number's canonical numeral, and rejects a Float that is not canonical, and a
  string that is not well-formed. After [#1424] was merged, it was changed to hash a Decimal's exponent, as the
  specification says. Until then, `1e3d` and `1000d` had one digest. No digest was released before the change.
- **`PeltFileComparer`** compares two directories or jars. It has no command line.
- **`ConcreteElementComparer`** is the structural diff. It finds no difference exactly when two forms are equal.

### Phase 2: the generator, and canonical uncompressed payloads in Java (F0, F1)

- **Split `SerializerV1` into a generator and an encoder** (F0).
  - The generator computes an element's serializable form from the compiled graph and a reference ID provider,
    following F3's rules, and, when asked, its back references from other elements alongside it. It is public, and
    it belongs to no element version, so every version encodes the same serializable form.
  - It returns the classes that the deserializer returns (`SerializableConcreteElement` and the others), so one
    form serves both directions. Module metadata already has its serializable form (`ModuleManifest` and the
    others).
  - The encoder is what the specification describes and what other languages implement. The serialize method of
    `ConcreteElementSerializerExtension` takes a serializable form, as its deserialize method returns one. The
    method that takes an element becomes a deprecated default, retained temporarily, that generates the form and
    encodes it. A default for the new method could only throw, so the new method is abstract instead: only
    `ConcreteElementSerializerV1` and `ConcreteElementSerializerV2` implement the interface, and legend-engine
    neither references it nor registers an implementation. `ConcreteElementSerializer` keeps its methods that take
    an element, and gains methods that take a serializable form.
  - The encoder writes numbers as it is given them, and does not make them canonical (section 5). Since it takes forms
    from any caller, not only from the generator, it rejects a number that is not canonical, as the specification
    requires of a writer: an Integer in a larger Java type than it needs, or a Float or Decimal that differs from what
    its canonical numeral reads back as.
  - The check below, of files against the graph, holds for a Decimal of negative scale only since [#1424], which
    made Decimals meet decision 14. Before it, `1e3d` was `1E+3` in the graph and `1000` in its file.
  - Measure serialization time before and after the split, on Phase 4's module sets. The write side then holds
    each element's serializable form in memory, as the read side already does.
- **Add round-trip tests.** For every file in builds of a fixed set of modules (platform, one DSL module, and
  relational, as in Phase 3), decode, encode again with the same versions, and compare the result with the file.
  This shows that the encoding, compression included, is a function of the serializable form alone, and that nothing
  follows a file's deflate stream, which readers would not notice. For element files, also check that the
  serializable form decoded from each file equals the one generated from the graph.
- **Check the compiler's determinism,** and the encoding's with it. Compare content digests, which depend only on
  the compiled graph, and files written with the default versions, which add the encoding, compression included,
  across two kinds of builds of the same modules. Content digests can be computed in memory, and where they differ,
  the structural diff shows where. Files compare with `sha256sum` and `diff`, and Phase 1's comparison tool tells a
  difference in content from one in encoding alone:
  - *repeated builds in one environment,* which catch run-to-run variation, such as iteration over identity-hashed
    collections;
  - *builds across Linux, Windows, and macOS with JDK 11, 17, 21, and 25,* which catch dependence on the
    environment, such as file listing order.

  Any difference in content is a compiler bug, to fix separately. A difference in encoding alone is a bug
  in a serializer or in the canonical encoder, and is fixed here.
- **Reject unpaired surrogates, path segments outside ASCII, case-only path collisions, and Windows device names,**
  each after its scan of existing models, the last two if decision 7 takes the recommended error (see
  [section 5](#5-other-details-a-specification-has-to-pin-down)). Device names are rejected in module names as
  well as in element paths. Unpaired surrogates have been rejected since 2026-12-10, and path segments outside
  ASCII since 2026-12-11, ahead of the rest of this phase ([#1415], [#1418]).
- **Make Decimals meet decision 14,** by the rule chosen on 2026-12-22: names with exponents for negative scales,
  and the encoding in element version 1 that holds them (see
  [section 5](#5-other-details-a-specification-has-to-pin-down)). Done and merged on 2026-12-23, ahead of the rest
  of this phase ([#1424]), and so before Phase 3's corpus records Decimal names. The specification has the encoding,
  and Phase 1's content digest follows it.
- **Copy `longSpreadOne` into path provider V1,** crediting Eclipse Collections, with tests that pin today's file
  names (see [section 5](#5-other-details-a-specification-has-to-pin-down)). Path provider V1 names its files with
  a `FilePathFormatter`, a general-purpose tool that takes every setting from its caller, the hash function among
  them, so the hash lives with the format that fixes it. No file name changes. Done and merged on 2026-12-10, ahead
  of the rest of this phase ([#1414]).

Exit: serializable forms, and files written with the default versions, are identical across repeated builds and
across the matrix, or every difference is one in content, recorded for a separate fix.

**Status (2027-01-01):** done, except for the name checks that wait for decision 7, which is deferred. Nothing else in
this plan or the others waits for them. Beyond the items marked above as
merged, the split of `SerializerV1` was merged on 2026-12-26 ([#1426]), and the generator's back references and the
round-trip tests on 2026-12-27 ([#1429]).

- **`SerializableConcreteElementGenerator`** is the generator. `SerializerV1` is now only an encoder, and checks a
  whole form before it writes any of it.
- **No file changes.** A build of legend-pure writes the same files, byte for byte, with the split as without it, and
  so does a compile of `core_relational` from source, for the payloads of element V1. Every element file in Phase 4's
  engine modules, 44,057 of them, decodes and encodes again to the payload it holds.
- **Serialization takes about as long as before** for legend-pure's modules, and no longer for `core_relational`, in a
  single run. Both were measured with element V1, and so without compression. The rest of Phase 4's engine modules
  were not measured.
- **Back references from other elements** come from the generator when asked for, apart from the form. A back
  reference that cannot be written, because an instance at one end has no reference ID, is reported to the caller, and
  neither fails the generator nor is dropped in silence.
- **The round-trip tests** cover every file of platform, the mapping and store DSLs, and relational, compiled from
  source, and of m3-core's test modules, two of which have no elements. Each file decodes and encodes again to the same
  bytes. Each element file holds the form generated from the graph, and the element back reference files, from all
  modules together, hold the back references generated from the graph.
- **The compiler was not deterministic,** for three reasons, all in content. None was in the encoding. All three are
  fixed. See [Determinism findings](#determinism-findings).
- **Ties inside elements.** An element file sorts the reference usages among the element's own instances by owner,
  property name, and offset, and leaves those that tie in the graph's order. [#1420] sorted ties by source
  information only in back-reference files. Phase 4's engine modules have seven such ties, in two elements, all
  already in the order of their source information, so sorting them that way would change none of those files. The
  split leaves them as they are, since it changes no file.

#### Determinism findings

Measured on 2026-12-26, with the split of `SerializerV1` and before the fixes below, by building the same modules in
fresh JVMs and comparing the files. Shuffled builds load the source files in a random order. That does change the order
in which the compiler works.

- **legend-pure's nine modules: no difference in 3,501 files.** The builds compared were a repeated one, JDK 11, 17, 21,
  and 25 on Windows, JDK 11 and 25 on Linux, modules compiled together and one at a time, and five shuffled builds.
- **18 of legend-engine's modules: 63 of 49,037 files differ.** The builds compared with the first were a repeat of it
  on JDK 17, one on JDK 25, and two shuffled ones, all on Windows. They differ from it in 9, 41, 38, and 42 files.

Every difference is one in content. Of the 63 files, 55 are element files, and the other 8 are external and back
reference files, which follow from them. All 55 are test functions or test mappings. Three bugs explain them all, and
the first makes the compiler infer a wrong type as well as an unstable one:

1. **Equal relation types with unequal hashes** (41 element files). To find the best common type of several types, the
   compiler first removes duplicates, with a set whose `GenericTypeHashingStrategy` (`Support.java`, in
   `navigation.generictype`) compares relation types by their columns, but hashes them by identity. Two equal relation
   types are then one type only when their identity hashes happen to share a bucket. Otherwise, they count as two
   unrelated types, and the inferred common type is `Nil` in place of the relation type. This happens in lists of
   column functions, such as `~[a: x | $x.p, b: x | $x.q]`, where the type inferred for the list says that the
   functions take a `Nil`.
2. **The order of `primaryKey`** (11 element files), in class mappings with `distinct`.
   `RelationalInstanceSetImplementationProcessor` groups the columns by identity hash, and keeps the order of the
   groups.
3. **The order of `stores`** (3 element files), in class mappings over more than one database. The same class collects
   the stores in a set, also hashed by identity. `RelationalAssociationImplementationProcessor` does the same for
   association mappings, though no file showed it.

These are the only causes in these modules. With an experimental fix of the three, builds on JDK 11, 17, 21, and 25, two
of them shuffled, gave the same 49,037 files. The fix hashes a relation type by its columns' names, and keeps stores
and primary keys in the order of the source. It changes the element files of the test elements above, and could change
others that depend on the inferred type.

The fixes went into legend-pure in two pull requests. The first bug had one of its own ([#1431]), since its fix changes
inferred types and needed testing with legend-engine. It was merged on 2026-12-29, after a legend-engine build with it
succeeded. The other two, which are alike, shared one, which was merged on 2026-12-27 ([#1430]). A build of
legend-engine's 18 modules on JDK 17 with the code of both gives the same files as the experimental fix.

**Builds that are not clean** (found on 2026-12-30). When a module is built again without `clean`, its back references
come out wrong. `PureCompilerBinaryGenerator` loads each module that has a manifest on the class path, and compiles the
rest. In such a build, the module it is asked to write is itself on the class path, in the output of the build before.
So it loads that module, and does so without most back references, since a module that is only depended on does not need
them. Then it writes a back reference index without the elements that lost all of theirs, and the back reference files
of the others with only their properties from associations. Platform's index then has 26 elements where there should be
637. The other files stay as they were, but readers do not look for a file that the index leaves out. For the same
reason, such a build does not pick up changes to the module's Pure sources. Releases are not affected, since they are
built clean: in 24 legend-pure releases from 5.85.0 to 5.116.0, platform's index names every file. In 2 of 19 local
snapshot builds, it did not.

The fix was merged on 2027-01-01 ([#1437]): the modules to write are always compiled, and so are those that depend on
them, even when they could be loaded. With it, a second build of `legend-pure-m3-core` without `clean` gives the same
files as the first, and so do second builds of the path, mapping, and relational modules. For those three, the step that
makes the PAR files had to be skipped: it fails in a build without `clean`, since it finds the module in the earlier
output as well as in the sources. That is a separate problem, and is not fixed.

What the check has not covered:

- **legend-pure's modules on macOS,** and with JDK 17 and 21 on Linux. The round-trip tests run on macOS and Windows in
  the workflow that checks developer platforms, and on Linux in the main build, and they compile the relational modules
  twice and compare the files, but not with files made elsewhere. The corpus's test does that, for the corpus's modules
  alone, since its expected files are fixed. Before it was merged ([#1435]), it passed on Windows with JDK 8, 11, 17,
  21, and 25, on Linux with JDK 8 and 25, and on macOS with JDK 25.
- **legend-engine's other modules.**

### Phase 3: conformance corpus, first version

- **Content:** synthetic edge cases, which are checked in, and real modules, which are in the released zip alone
  ([decision 8](#9-decisions-to-make)). The real modules are legend-pure's own: platform, the DSL modules, and
  relational. The synthetic cases have:
  - non-ASCII and supplementary characters in strings and names,
  - names long enough to trigger file-name hashing,
  - big integers, decimals, with and without exponents, and every date type, but no number whose name is extremely
    long, since how to name those may change (section 5),
  - empty and large collections,
  - string indexes large enough to need 1- and 2-byte IDs, but not 3 or 4, which take 65,449 strings and
    16,777,129. The specification's test vectors (its section 13) cover those,
  - elements with more instances than one byte can count.
- **Versions:** the default versions for every case, and for a few cases, element V1 and metadata V1 and V2 as well.
  Earlier releases wrote those by default, so readers must still read them.
- **Each case provides:**
  - the Pure sources it was compiled from,
  - the compiled files,
  - their serializable forms, in the text encoding (Phase 0),
  - their content digests.
- **Packaging:** a versioned zip, published as the Maven artifact `legend-pure-pelt-conformance` and downloadable for
  non-Maven CI. Versions follow legend-pure releases, since the Java compiler's output changes between releases. It has
  the synthetic cases and the real modules, whose files come from the build that releases them, 12 to 13 MB in all.
- **Licensing:** the corpus redistributes Pure sources and the files compiled from them, so it is licensed under
  Apache 2.0. The zip carries its own LICENSE and NOTICE, since it travels without the POM. It contains only
  Apache-licensed sources; proprietary models never enter it, even when Phase 4 measures them.
- **Tests every implementation runs,** where `dump` is a file's serializable form in the text encoding, `digest` is
  its content digest, and `write` writes a form with the versions that wrote the file:

  | Test | Checks |
  |---|---|
  | `decode(file) == dump` | The reader, decompression included |
  | `contentDigest(dump) == digest` | The digest encoding |
  | `write(dump) == file` | The writer, compression included |

  A writer without the canonical encoder, if decision 4 allows one, runs `inflate(write(dump)) == inflate(file)` in
  place of the last. There, `inflate` gives a file's header and its inflated payload, and fails unless the deflate
  stream ends at the end of the file.

  A compiler additionally runs `generate(compile(sources)) == dump` for every file of each case, and, once it has a
  writer, `compile(sources) == file`, written with the same versions. Platform's own sources are the largest single
  test.

**Status (2027-01-01):** begun on 2026-12-27. The text encoding in Java was merged on 2026-12-29 ([#1432]), the
synthetic cases on 2026-12-30 ([#1435]), and the test of 3- and 4-byte string IDs on 2027-01-01 ([#1439]). The rest, the
packaging, is written, but not yet merged ([#1440]).

- **`PeltTextWriter` and `PeltTextReader`** write and read the content of every kind of PELT file as the text that
  the specification's section 11 defines. The reader accepts any JSON layout and any order of keys, and rejects
  everything else that the writer would write differently, so that a mistake in a corpus file is not corrected in
  silence.
- **Checked against Python.** For 9,607 files, all of those in 11 legend-pure jars at 5.116.1-SNAPSHOT and one in 15
  of those in 122 legend-engine jars at 5.6.1-SNAPSHOT, Java and the Python reader and writer of Phase 0 wrote the
  same text, and Java read each text back as the same content. In about 84,000 random changes to such texts, the
  reader never corrected one in silence (verified).
- **The synthetic cases** are `pelt-corpus` in `legend-pure-m3-core`'s test resources, whose
  [README](../../legend-pure-core/legend-pure-m3-core/src/test/resources/pelt-corpus/README.md) describes them. There
  are nine cases, with 288 forms. One of them has no sources, and holds what no source compiles to. Each case has its
  sources, its files in a zip for each pair of versions (some of the paths are too long for a checkout on Windows), the
  text of every form, and the content digest of each element. `TestPeltCorpus`, one of the module's unit tests, runs the
  three tests above and compiles the sources. `PeltCorpusUpdater` writes the expected files again after a change that is
  meant.
- **The corpus checked against Python.** The Python reader and writer of Phase 0 agree with all 368 files, compression
  included, and with every text and digest.
- **Left out of the synthetic cases,** since the strings document's decisions on coordinates may change their
  positions: sources with unescaped supplementary characters, a byte order mark, or lines that end in CR alone. They
  can be added once those decisions are made.
- **Found:** the specification let the year of a date be any `i32`, but legend-pure's readers reject a year outside
  -999,999,999 to 999,999,999, the range of Java's `Year`. On 2026-12-29, it was decided that the specification takes
  that range, which changes no file: legend-pure has had the limit since before it wrote PELT files. [#1433] made the
  change, and was merged on 2026-12-30. With it, the specification also requires dates and times that exist. It let the
  month, day, hour, minute, and second each be from 0 to 127, while legend-pure's readers have always rejected a date
  such as February 30 and a time such as 24:00.
- **The packaging** is a Maven module without code of its own, `legend-pure-pelt-conformance`. Its zip has the synthetic
  cases, a case for each of the nine real modules, the specification, the LICENSE, the NOTICE, and a README.
  `PeltCorpusModuleWriter`, beside `PeltCorpusUpdater`, writes the real modules' cases from their jars, in the format of
  the synthetic ones, and fails the build if the text of a file does not give the same file. Every build makes the zip,
  so that what breaks it shows before a release. That adds about 10 seconds. The zip takes 12.1 MB, and 221 MB unpacked,
  nearly all of it the text of platform.
- **The zip checked against Python.** The Python reader and writer agree with all 3,501 files of the real modules,
  compression included, and with every text and digest. The files and sources are those of the modules' jars.
- **3- and 4-byte string IDs.** `TestStringIndexerV3` now has the specification's vectors for 65,449, 16,777,128, and
  16,777,129 strings, and passes. The last needs a heap of about 2 GB, so it is skipped when the largest heap allowed is
  under 3 GB.
- **Found:** a build that is not clean writes too few of a module's back references. See
  [Determinism findings](#determinism-findings).

### Phase 4: measurements, encoder prototype, and decision gate

The measurements need no new product code, so they start at once, in parallel with Phase 0. Only the encoder
prototype waits, and it is built only if Option 4 falls short. Results, for platform, legend-pure, and the
legend-engine module set: [PELT compression measurements](2026-11-18-pelt-compression-measurements.md). Option 4
falls short on size in directories, so the encoder prototype followed: a draft specification,
[Canonical deflate encoder](2026-11-20-pelt-canonical-deflate.md), and a Java prototype, measured in
[section 10](2026-11-18-pelt-compression-measurements.md#10-the-canonical-encoder) of the results. At the
level-7-like setting, its files are smaller than today's, at no measurable cost in time, and on 2026-11-20 the
gate chose Option 1 with that setting ([decisions 1 and 12](#9-decisions-to-make)). None of the largest models was
measured, and the gate was decided without them. The product change that the measurements point to, a buffer
after each inflater and before each deflater, is merged ([#1401]). It changes no file, and its reader side speeds
up loading with either encoder.

- **Choose module sets:** platform, the legend-engine module set, and at least one of the largest models. The
  measurements also covered legend-pure, but none of the largest models.
- **Measure today's variants on those sets, in directories and in jars:**

  | Variant | What it represents |
  |---|---|
  | Uncompressed: element V1 and metadata V2 | Option 4 |
  | Level-7 deflate | Today, and Option 5 (the baseline) |

  For each, record size, serialization time, and load time.
- **Use the jar settings that production builds use** (compression level and entry method), and record them.
- **Attribute the gain inside jars.** Find out why PELT-level compression helps when entries are already deflated:
  from the I/O path (number and size of reads, buffering), or from compression itself.
- **For Option 3,** record a breakdown of V1's bytes by category: string index, node headers, property headers,
  values, and source information.
- **Decide on Option 4** according to [section 6](#6-recommendation).
- **Only if Option 4 falls short, prototype the canonical encoder.** Write its specification and a Java prototype.
  Test it with fixed vectors and fuzzing against stock inflaters (Java, zlib, and one non-Java inflater). Vectors:
  empty input, one byte, long runs of a single byte, random data, input longer than the window, and input longer
  than one block. Measure it on the same sets, at a level-7-like setting and at a higher-ratio setting, and decide
  according to section 6.

### Phase 5: adopting the canonical encoder

The gate chose Option 1, with the level-7-like setting, on 2026-11-20.

- **The encoder joins legend-pure,** written from the specification and the prototype, with the prototype's tests
  and fuzzing. Its [specification](2026-11-20-pelt-canonical-deflate.md) moves into Phase 0's document, with the
  level-7-like setting alone, and without this plan's terms: its phases, its options, the gate, and the names of
  the settings. That document cites no plan.
- **Before the first release that writes with it,** check its output with an inflater outside zlib's lineage, such
  as Rust's `miniz_oxide`. Every inflater the prototype was tested with derives from zlib. From that release on,
  the encoder is frozen.
- **The compressing extensions switch encoders.** That covers `ConcreteElementSerializerV2`,
  `ModuleMetadataSerializerV3`, and any other extension that compresses.
- **The corpus's compressed files come from the canonical encoder,** so `write(dump) == file` checks a writer's
  compression too (Phase 3).
- **A canonicality check** decodes a file, encodes its serializable form again, and compares the result with the
  file. That also shows whether anything follows the file's deflate stream.
- **`FileSerializer` keeps comparing bytes** before rewriting a file. The first build after the switch rewrites
  each compressed file once, so output becomes byte-identical without a clean build.

**Status (2027-01-01):** begun on 2026-12-09, ahead of the roadmap's order, since the encoder and the switch wait
for no earlier phase, and both were merged on 2026-12-10 ([#1413]). The first release after 5.116.0 is the first
that writes with the encoder, and from that release on, the encoder is frozen. The corpus's files and
`write(dump) == file` came with Phase 3's synthetic cases ([#1435]). Tests make the canonicality check on the files
that they compile: Phase 2's round-trip tests decode and encode each one again ([#1429]). A tool that makes it on other
files, such as those in a released jar, was merged on 2027-01-01 ([#1441]). Nothing else is left.

- **The encoder** is `CanonicalDeflater`, with the level-7-like setting alone and no settings to choose. It lives
  with the PELT serialization code, in `legend-pure-m3-core`'s `org.finos.legend.pure.m3.serialization.compiler`,
  not among the general-purpose tools, since it exists for serialization alone and must not be changed for other
  purposes. It takes the whole input at once, and besides its input and output, its working memory is fixed: the
  hash table, one window of hash links, and one block of symbols. Its output matches the prototype's byte for byte
  on 3,000 fuzzed inputs and on every uncompressed file of the measurements' corpora: 3,450 from legend-pure and
  95,213 from legend-engine. Its tests carry the specification's test vectors and the prototype's fuzzing.
- **The specification moved** into Phase 0's document as its section 14, with its test vectors in section 13.
  Section 6.3 requires the canonical stream, and section 12 says that the files of earlier releases hold zlib's.
- **The inflater check** passed: 7-Zip 24.09, whose inflater is its own and not zlib's, extracted the
  specification's vectors, 2,000 generated inputs, and the 3,450 legend-pure files above, each wrapped in a zip
  entry with its CRC-32, and every one matched its input. A change to the encoder before its first release needs
  the check again.
- **The compressing extensions switched:** `ConcreteElementSerializerV2` and `ModuleMetadataSerializerV3`, the
  only two. Each buffers its uncompressed payload and compresses it at once. Their tests now compare with the
  canonical encoder.
- **`FileSerializer` needed no change:** it writes through `FileWriteTools.writeIfModified`, which compares bytes.
- **The canonicality check** is `PeltFileCanonicalityChecker`, which checks the files of a directory or jar, and needs
  no compiled graph. For each file that is not canonical, it says whether the file cannot be read, holds content that
  cannot be written, has bytes after its content, or differs in its compression alone or in its encoding. Compression is
  apart because every compressed file of 5.116.0 and earlier is expected to differ in it, which would hide anything
  else.
- **Checked with it:** legend-pure's own modules at 5.116.1-SNAPSHOT, with the canonical encoder, are all canonical, in
  3,501 files. So are the 2,247 files of platform at 5.63.0, which are not compressed. Of the 6,607 files of
  legend-pure's modules at 5.85.0 and 5.116.0, and the 93,944 in 145 legend-engine jars at 5.6.1-SNAPSHOT, all but 127
  differ from the canonical ones, and only in compression (verified). That agrees with what the specification's section
  12 says of earlier releases.

### Phase 6: rules for compilers, and a second implementation

This phase starts the non-Java work, and can be scheduled with it once Phase 3's corpus exists. It is not on the
critical path for the invariant.

- **Rules for compilers.** Extend Phase 0's document with the rest of F3, all normative:
  - reference IDs: the generation rules;
  - graph-to-content rules: element membership, ordering, back-reference properties, stubs, and compile states;
  - module metadata derivation;
  - source information;
  - which Floats and Decimals a compiler accepts, and how it names them, which is when to settle what to do about
    extremely long names (section 5).

  Exit: the document says exactly what a compiler must produce.
- **A second implementation.** Write a reader and a writer in one non-Java language; Rust is a good first choice.
  It passes the corpus. Under Option 1, [decision 4](#9-decisions-to-make) settles whether it starts with the
  canonical encoder or with stock deflate.
- Cross-check in CI: each implementation loads the other's files.
- Spec gaps go back into Phase 0's document.
- A non-Java compiler, when one exists, builds on this reader and writer, and on the rules above. It is tested by
  compiling the corpus sources and comparing its serializable forms with the corpus's, and its binaries with the
  expected files, using the structural diff to locate differences.

### Phase 7: keeping it true

- **The invariant holds from here on:** byte identity, since the gate chose Option 1. A change that breaks it is a
  bug, and the checks below catch it.
- **Any format change, new version, or new kind of PELT file** comes with its specification, the serializable form
  it encodes or any additions to it, and its corpus entries, in the same PR. Under byte identity, a new compressing
  extension uses a specified, frozen encoder, as in Option 1, and needs no version without compression (F2).
- **The Java build runs the corpus tests,** and the determinism checks keep running.

## 8. Backward compatibility

- **Every option** keeps reading existing binaries. They can be compared with new files by serializable form.
- **Options 1, 2, 4, and 5** change no file format, so earlier readers read new files. Option 5a adds a new file
  that they ignore.
- **Options 3 and 5b** need new extension versions, which earlier readers cannot read.
- **The element extension interface changes shape** (Phase 2). Its serialize method takes a serializable form, and
  the method that takes an element becomes a deprecated default that generates the form and encodes it. That would
  break an implementation outside legend-pure, but there is none: only `ConcreteElementSerializerV1` and
  `ConcreteElementSerializerV2` implement the interface, and legend-engine neither references it nor registers an
  implementation. Callers of `ConcreteElementSerializer` are unaffected.
- **The serializable form** reuses the classes that the deserializers already returned, with
  `DeserializedConcreteElement` renamed `SerializableConcreteElement` ([#1423]). legend-engine's sources do not use
  that class. Generated code names it only in an erased `Supplier<? extends SerializableConcreteElement>` constructor
  parameter, which it passes straight to its superclass (`ClassPeltImplProcessor.java:416`,
  `M3LazyCoreInstanceGenerator.java:483`), so code that was generated and compiled before the rename keeps linking.
  `InstanceData` keeps its name, since it appears unerased in generated constructors
  (`ClassPeltImplProcessor.java:438`).
- **`Value`** does not change (section 5).
- **Decimal names with exponents** ([#1424]), by which Decimals meet decision 14, added one encoding to element
  version 1, and so to version 2, which compresses its payload. Only an element that holds a Decimal of negative
  scale uses it. Earlier readers read every other file, and fail on such an element when they load its content
  (section 5).
- **Comparisons by serializable form, and content digests,** change no file.
- **Option 5's method for decompressed payloads,** added only if the plan settles there, has a default, so the
  interfaces stay compatible.
- **The file-name hash does not change,** so no file name changes. The copy of `longSpreadOne` in path provider V1
  is tested to give today's names (see [section 5](#5-other-details-a-specification-has-to-pin-down)).
  `FilePathTools` keeps its methods and their behavior, through a `FilePathFormatter` with its own settings, except
  that a name that must be cut to nothing and starts with an unpaired low surrogate no longer throws ([#1414]).
- **Rejecting unpaired surrogates** ([#1415]) changes no file. A model without one is written as before, and one
  with one fails to serialize instead of losing the value. The scan found no such model (section 5).
- **Adding back reference source types to the string index** ([#1417]) changes no file. Any element that could be
  serialized before already had the string.
- **Rejecting names outside ASCII** ([#1418]) changes no file. Readers still find no file for such a name, as
  before, and the scan found no such model (section 5).
- **Rejecting dependencies in metadata V1** ([#1419]) changes no file. V1 writes every manifest that it can hold
  as before, and nothing outside tests writes it. The files that legend-pure 5.63.0, which predates dependencies,
  wrote with it read as before, and V1 writes each back with the same bytes.
- **Rejecting instances from other sources** ([#1421]) changes no file. Only a reference usage could be such an
  instance, since it is part of an element whenever its owner is (F3), and legend-pure gives a reference usage no
  source information, or that of the reference as written, which is inside its owner. Files cannot show the source
  of an instance, but one from another source would almost always lie outside the element's lines and columns, and
  a scan of the PELT files in the Legend jars of a local Maven repository found no instance that does.
- **Ordering reference usages that tie** ([#1420]) can change only an element back reference file that holds such a
  tie in another order, or a duplicate that a tie kept. The same scan found 7,854 such ties, all already in the new
  order, and no such duplicate. Readers read both orders.
- **Rejecting quoted property names** ([#1422]) changes no file of a model that still compiles. Pure code that
  declares a quoted property name, or one named `::`, in a class or an association no longer compiles. The code that
  this parser reads in legend-pure, legend-engine, legend-sdlc, and legend-shared declares none, apart from the
  legend-pure tests that did. Readers are unchanged, so any existing file that holds such a name reads as before.
- **Quoting property names in reference IDs, and rejecting malformed IDs** ([#1434]) change no file of a model that
  compiles, since no property in one has a name that needs quotes. The files of earlier releases read as before: the
  only IDs in them that the syntax does not allow are those of instances reached through such a property, and none of
  those ever resolved to its instance (Phase 0).
- **If a Phase 2 fix changes an uncompressed format,** it gets a new version through the existing extension
  mechanism, and readers keep the old version.
- **Builds** place no new requirement on dependencies, under any option.

## 9. Decisions to make

1. **The outcome:** decided on 2026-11-20: restore byte identity with Option 1, the canonical encoder. Option 4
   fell short on size in directories, and Option 1 is within the gate in section 6
   ([measurements](2026-11-18-pelt-compression-measurements.md#10-the-canonical-encoder)).
2. **Gate tolerances:** how much size, serialization time, and load time byte identity is worth, measured against
   Option 5. Size is the most important of the three. It counts in directories as well as in jars (decided
   2026-11-19): in some larger projects, directory size is itself a problem, and PELT files are used outside jars
   too. No other tolerance was needed: at the level-7-like setting, Option 1's files are smaller than Option 5's,
   and it costs no measurable time.
3. **Marking canonical files with a new extension version:** not done. Decision 1 settled this in effect, since
   Phase 5 switched the existing extensions' encoders. Canonicality can be checked by re-encoding, for files
   written from Phase 5's release on, and avoiding a new version keeps forward compatibility. The price is that the
   encoder is frozen, and any revision comes with a new version.
4. **Non-Java writers under Option 1:** require the canonical encoder from the start, or allow stock deflate until
   they publish PELTs.
5. **The module index of content digests (5a):** moot since decision 1. It was needed only if the plan settled at
   Option 5. Once Phase 5 restores byte identity, raw files work with generic tools, and until then, comparisons by
   serializable form (Phase 1) serve instead.
6. **Unpaired surrogates:** decided on 2026-11-20: writers reject them, as the strings document's decision 1
   requires of serialization. Encoding them, for example as WTF-8, would have been a format change. legend-pure's
   writers have rejected them since [#1415].
7. **Case-only path collisions and Windows device names:** a build-time error (recommended), or file-name escaping
   in a new path provider version. The error for case-only collisions would break one legend-engine module until it
   renames two test enumerations (section 5).
   Escaping renames every file it applies to, which depending on the scheme could be nearly all of them, and neither
   earlier nor later readers would find those files across the change: readers compute file names with the default
   path provider version, and nothing records which version wrote a module. The
   [path provider and reference ID versions plan](2026-10-16-pelt-path-provider-and-reference-id-versions.md)
   fixes this for later readers. Earlier readers would then reject each renamed module when they load its
   manifest. Until this is decided, the specification says that writers need not reject either kind of name, as
   legend-pure does not (its section 8.2), so the error would come with a change to it. Deferred on 2027-01-01: the one
   module is the only one found in legend-pure and legend-engine, and no device name was (section 5), but projects
   downstream of them have yet to be checked. They are not available here, and checking them will take some time.
8. **Where the corpus lives,** and its size budget: decided on 2026-12-29. Only the synthetic cases are checked in, in
   `legend-pure-m3-core`'s test resources, and they may take at most 10 MB, and 1 MB compressed. The first version,
   merged on 2026-12-30 ([#1435]), takes 4.3 MB, and 0.3 MB compressed. They can move to a Maven module of their own
   once the zip is published. The
   zip of each release adds the real modules, and has no limit yet. The price is that legend-pure's own tests compare
   no real module with fixed files: the real modules' files come from the build that releases them, so they test other
   implementations. The round-trip tests of Phase 2 cover part of that. The alternatives, with sizes from legend-pure's
   nine modules at 5.116.1-SNAPSHOT:
   - **Also check in the content digests of the real modules' elements,** about 0.3 MB. They would show any change in
     an element's content, but would have to be written again whenever Pure sources or the compiler change, as they did
     in 36 of the 181 commits from July to December 2026.
   - **Also check in the real modules' files,** 5.2 MB, with about 210 MB of text. Each time they were written again,
     that would add up to 5 MB to the repository's history, and the text besides. The whole history takes 29 MB today.
9. **Which non-Java language comes first.**
10. **The digest encoding:** decided on 2026-12-14: a small encoding defined on the serializable form, as the
    specification has it. The alternative was an existing payload, such as element V1's with its string index
    version pinned, which takes two passes and cannot grow (F0).
11. **Float and Decimal in the serializable form:** decided on 2026-12-14, and revised on 2026-12-18: the canonical
    numeral. What is serialized is what the compiler makes of a literal, not the literal's text, so a numeral matters
    only in its canonical form. The same holds for Integers. The options:
    - **The canonical numeral (chosen).** Its definition is on characters alone (the specification's section 5.1), so
      it does not depend on the type that holds a number. It loses nothing that the compiler writes. An unscaled
      integer and a scale determine it, so the `BigDecimal` in today's `Value` is enough, and so is any such type in
      another language.
    - **The numeral, as written,** leading zeros and the sign of a negative zero included, which was the choice of
      2026-12-14. It differs from the first only for numerals that no compiler output holds, and it would make `Value`,
      and every other implementation, keep text to tell them apart.
    - **The number alone.** It loses a Decimal's trailing zeros, and with them the difference between `7.5d` and
      `7.50d`, which are different Decimals today and under sections 3.1 and 3.2 of the
      [Decimal names proposal](2026-11-28-decimal-names.md). Under 3.2, it would also lose the difference between
      `1E3` and `1000`.

    The first served every rule in the proposal, so it did not wait for the choice among them: each rule says which
    numerals are canonical, and the specification's definition for Decimals follows the rule chosen. That is 3.2
    (decision 14), by which names gain exponents. The rule says which values are written with one, so each value
    still has one canonical numeral. The form holds the exponent as part of it, so the digest and text encodings
    need no new tag or key, and no existing digest changes, since no form held an exponent before.
12. **The canonical encoder's setting:** decided on 2026-11-20: the level-7-like setting. The encoder is frozen
    with one setting, and changing it later takes a new extension version. The prototype measured two
    ([results](2026-11-18-pelt-compression-measurements.md#10-the-canonical-encoder)):
    - **Level-7-like (chosen):** zlib's matching settings for level 7. Its files are 0.07% to 0.10% smaller than
      today's, and it compresses and serializes in the same time.
    - **Level-9-like:** zlib's matching settings for level 9. Its files are 0.21% to 0.48% smaller than today's,
      for 1.8 to 2.8 times the compression time. A clean write of `core_relational` takes about 11 seconds
      more, a fifth more than with the level-7-like setting.

    Settings between the two were not measured.
13. **The text encoding,** in which the corpus holds forms (Phase 3): decided on 2026-12-14: JSON in one fixed,
    indented layout, which people can read and diff, as the specification has it. The alternative was JSON
    canonicalized by RFC 8785, an existing scheme, which puts each form on one line with its keys sorted. Either
    way, equal forms have equal text.
14. **Float and Decimal names:** decided on 2026-11-22, revised on 2026-11-23, reframed on 2026-11-24 as a
    requirement of fidelity, and settled on 2026-12-22: each Float and Decimal in the compiled graph holds exactly
    the value its name writes, so that its file reads back with nothing lost. Floats already met it (section 5).
    Decimals meet it by the rule chosen on 2026-12-22, option 3.2 of the
    [Decimal names proposal](2026-11-28-decimal-names.md): the value stays as it is, and a negative scale is
    written in the name with an exponent. The compiler creates every Decimal with that rule, whether or not the
    parser creates it. Merged on 2026-12-23 ([#1424]). What the rule means for execution, such as what `toString`
    writes, is outside this plan, and the proposal records it. So is a shorter form for extremely long names, which
    the proposal's section 10 leaves for later.

## Outside this plan

- **Fixing compiler nondeterminism.** Phase 2 detects any. Fixes are made separately.
- **Double compression in jars.** Unless the packaging tool is configured otherwise, PELT entries are deflated a
  second time when packaged, for little gain. Storing them uncompressed (`STORED`) in jars would avoid that work at
  build and load time. Measure before changing. Phase 4 measured it with readers from before [#1401]: storing
  today's files saves almost no space, changing sizes by -0.05% to +0.42%, and platform's files read 17% slower,
  while legend-pure's read as fast and legend-engine's two repetitions disagree. Stored entries have not been
  measured with readers since then.
- **Byte-identical jars across environments** are out of reach from the PELT side alone. Jar bytes also depend on
  the JDK through compiled class files and the jar's own entry compression. PELT-level identity is the realistic
  scope.
- **`.par` archives** hold the older binary format and are not PELT files.
  [ADR-007](../decisions/ADR-007-write-if-modified-for-generated-output.md) made them repeatable in one environment
  by fixing their entry timestamps, but the JDK's zlib still compresses their entries, so what
  [section 1.2](#12-compressed-bytes-broke-the-invariant) says of zlib applies to them.
- **Other uses of the serializable form.** Tests that compare compiled states could compare serializable forms
  instead, together with back references from other elements. For example, `RuntimeVerifier`'s stability check
  compares instance counts and the length of the serialized repository (`RuntimeVerifier.java:267`). Diffs of
  serializable forms between legend-pure releases could also help review compiler changes, going by what reference
  IDs name if a release changes the reference ID version (F0).

[#1401]: https://github.com/finos/legend-pure/pull/1401
[#1402]: https://github.com/finos/legend-pure/pull/1402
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
[#1437]: https://github.com/finos/legend-pure/pull/1437
[#1439]: https://github.com/finos/legend-pure/pull/1439
[#1440]: https://github.com/finos/legend-pure/pull/1440
[#1441]: https://github.com/finos/legend-pure/pull/1441
