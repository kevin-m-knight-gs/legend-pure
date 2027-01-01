# Plan: more than one path provider or reference ID version

Status: proposal, 2026-10-16, revised 2026-12-30. This plan merges two earlier ones, on path provider versions
(2026-10-15) and on reference ID versions (2026-10-16), which shared their mechanism. Phase 1 is done: its four
fixes are merged ([#1371], [#1372], [#1373], and [#1398]). Phase 2 adds to the PELT specification, which
was merged on 2026-12-27 ([#1428]). [Decisions 5 and 8](#11-decisions-to-make), which it needed, were made on
2026-12-30, and it was written the same day, but is not yet merged ([#1436]). Phase 3 waits until a second version of
either extension is wanted.
Related: [byte-identical PELT files](2026-10-15-pelt-byte-identity.md),
[PELT consistency checks](2026-10-15-pelt-consistency-checks.md), and the
[roadmap](2026-10-16-pelt-serialization-roadmap.md) for how the plans fit together.

## Goal

Two serializer extensions decide things that a reader must know before it reads a module's files. Only version 1
of each exists, and the code assumes it in places:

- A **path provider** maps an element or a module to the names of its PELT files. Readers and writers both compute
  file names with the default version, and nothing records which version wrote a module. So a second version that
  names any file differently would leave readers unable to find those files across the change, in either
  direction.
- A **reference ID** names an instance so that other elements, other modules, and generated code can refer to it.
  IDs come from a versioned `ReferenceIdExtension`, whose provider generates them and whose resolver turns them
  back into instances. Most files that hold IDs record which version produced them, but readers use the recorded
  version only for element files and virtual packages' back references, and several paths assume version 1 or the
  default. If a second version shipped, some back references would be resolved with the wrong version, and others
  would be dropped without any error.

This plan makes several versions of each safe. It records each module's versions in its manifest, sets the rules
that every later version must keep, and fixes the places where today's code would break them.

**Nothing needs a second version yet.** The [byte-identity plan](2026-10-15-pelt-byte-identity.md) keeps today's
file-name hash, and recommends a build-time error for case-only path collisions, so neither needs a new path
provider version. No second reference ID version is proposed either. One could bring IDs that depend less on
position, since a positional ID can resolve to a different instance without error when the element it points into
changes, or IDs that are simpler for a second compiler to generate. So the plan is phased:

- **Phase 1** fixes what is wrong whatever happens. It is done: all four of its fixes are merged.
- **Phase 2** writes the rules that every later version must keep into the PELT specification.
- **Phase 3** records versions and honors them. It ships with the first new version of either extension.

Waiting costs no compatibility. Earlier readers already reject a manifest written with a metadata version they do
not know, cleanly and at the manifest (`ExtensibleSerializer.java:58`, `FileDeserializer.java:275`). Shipping
Phase 3's reading side ahead of a new version would only improve that error message.

Two facts about reference IDs shape the design:

- **Resolution walks the graph.** The V1 resolver parses an ID as a graph path and follows it from the named
  element (`ReferenceIdResolverV1.resolveReference`). So whether an ID resolves depends only on having the right
  resolver, not on which version wrote the target element's file.
- **Back references match IDs as strings.** An element's instances are given their back references by looking up
  each instance's stored ID among the keys of the back-reference files (`AbstractLazyConcreteElement.java:122` and
  `:184`). Those files are written by other modules. If they used a different version than the element's file, the
  keys would not match, and the back references would be dropped without any error.

### Goals

| # | Goal |
|---|---|
| G1 | New readers read every existing binary. |
| G2 | Modules written with different versions load together, from one classpath or one directory, and every ID resolves to the instance its writer meant. |
| G3 | A version mismatch fails with an error. It never drops a back reference silently or resolves an ID to the wrong instance. |
| G4 | Earlier readers keep reading every module that needs no new version. A reader that lacks a module's version fails as soon as it loads the module's manifest, not partway through loading its elements. |
| G5 | No new files. PELT serialization already writes a great many files, and this plan should not add to them. |
| G6 | No extra lookups when loading. |
| G7 | Every module that needs no new version is written byte for byte as today. |
| G8 | Every loader gets this right without having to opt in. |

G4 matters because elements load lazily. `ElementLoader` reads an element's file when the element is first
requested (`ElementLoader.java:126`), so a missing file, or a version the reader lacks, could otherwise surface
long after startup, partway through execution.

## 1. Where we are

### Path providers

- **Every name comes from the default version.** Like every extensible serializer, `FilePathProvider` defaults to
  its newest loaded extension (`ExtensibleSerializer.java:142`), and `FileSerializer` and `FileDeserializer` use
  that default. `FileDeserializer` has overloads that take a version (for example, `FileDeserializer.java:93`), but
  no loader passes one.
- **Only path provider V1 exists,** so every existing binary was written with it.
- **Readers start from the manifest.** Loaders know module names, compute each manifest's location, and read the
  manifest before any other file of the module: `PureCompilerLoader` (`PureCompilerLoader.java:303`) and
  `MetadataPelt` (`MetadataPelt.java:299` and `:300`). legend-engine loads through `MetadataPelt`.
  `MetadataIndex` already maps each element to its module (`getElementModuleName`, `MetadataIndex.java:238`),
  although `ElementLoader` reads element files by path alone today (`ElementLoader.java:368` and `:393`).
  Back-reference lookups already take a module name, which `ElementLoader` gets from
  `MetadataIndex.getBackReferenceModuleNames` (`ElementLoader.java:233` and `:283`).
- **The manifest has no room for another field.** Metadata V2's manifest holds a string index, the module name,
  the dependencies, and the elements (`ModuleMetadataSerializerV2.java:68`), and V3 deflates it. Each metadata
  file's header carries its own version, so a writer can choose the version file by file.
- **An unknown metadata version fails cleanly.** `ExtensibleSerializer.getExtension` rejects it
  (`ExtensibleSerializer.java:58`), and `FileDeserializer` reports the module and the file
  (`FileDeserializer.java:275`).
- **A manifest's presence means "already compiled".** `PureCompilerBinaryGenerator` skips any repository whose
  manifest is on the classpath (`PureCompilerBinaryGenerator.java:143`).

### Reference IDs

| Where | What the IDs name | Version recorded | How readers use it |
|---|---|---|---|
| Element files (`.pelt`) | Instances outside the element that it refers to, and each of its own instances | In the header (`ConcreteElementSerializer.java:88`) | Picks the element's resolver (`AbstractLazyConcreteElement.java:117`) |
| Per-element back-reference files (`.pbr`) | Keys: instances of the target element. Values: instances in the writing module's elements, such as function applications, reference usages, and specializations | In the file | For a concrete element, ignored: `ElementLoader` merges every module's file for the element into one map and drops the versions (`ElementLoader.java:225`). For a virtual package, `ElementLoader` keeps the back references apart by version, and the package resolves each version's with that version's resolver (`ElementLoader.java:273`) |
| External-reference files (`.pxr`) | Instances in other modules that the module's elements refer to | In the file | No loader reads these files |
| Generated Java (compiled mode) | Classes, enumerations, and other instances that generated code looks up, as string literals, for example `getMetadataAccessor().getClass("...")` (`GenericTypeSerializationInCode.java:59`); lambdas, keyed by ID | Not recorded: `IdBuilder` always uses V1 (`ReferenceIdV1IdBuilder.java:59`) | `MetadataPelt` resolves them with version 1 (`MetadataPelt.java:69`); `MetadataEager` indexes instances by V1 IDs computed at run time (`MetadataEager.java:125`) |

Manifests, source metadata, function-name metadata, and the back-reference index hold element paths, not reference
IDs.

**What is wrong or missing:**

- **Elements resolve back-reference values with the wrong resolver.** A concrete element resolves the back
  references from every module's file with its own resolver (`AbstractLazyConcreteElement.java:117` and `:122`),
  which is not the version of the file the values came from. Elements get the right resolver once back-reference
  files follow their targets ([section 5](#5-matching-back-references)).
- **Few tests load modules written with different versions together.** The only one, from [#1398], loads a
  virtual package whose back-reference files come from modules written with two versions. Phase 3 adds the rest.

**Fixed by Phase 1** ([section 9](#9-phases)):

- **Virtual packages resolved back references with the default version.** A virtual package has no element file,
  and so no version of its own, and `ElementLoader` dropped the versions that back-reference files record. It now
  keeps a package's back references apart by version, and the package resolves each version's with that version's
  resolver, so a package can take back references from modules written with different versions ([#1398]).
- **The writer picked a version twice.** The element serializer and the module-metadata generator each defaulted
  to the newest loaded version, independently, so nothing tied a module's element files and its metadata to the
  same version. `PureCompilerSerializer` now writes element files with the module-metadata generator's version
  ([#1373]).
- **`MetadataPelt`'s pin did two jobs.** It set the default for the whole `ElementLoader`, not only for the IDs in
  generated code that `MetadataPelt.getInstance` resolves. It now resolves those IDs with version 1 explicitly,
  and leaves the loader's default alone ([#1372]).
- **`ReferenceIds` picked the wrong extension manager.** It compared the number of versions with `max - min`
  instead of `max - min + 1`. A contiguous set of versions fell through to the general manager, which works. A set
  with one gap, such as {1, 3}, threw `ArrayIndexOutOfBoundsException` while building ([#1371]).

## 2. Rules

### Finding a module's files

One rule is never versioned: where a module's manifest lives. It stays `org/finos/legend/pure/module/<module>.pmf`,
as path provider V1 computes it today (`FilePathProviderExtensionV1.java:56`), for every future version. That
includes V1's file-name hash, for a module name too long to fit. The hash is safe to freeze: the byte-identity plan
specifies it, and since [#1414], path provider V1 has a copy of its own, so that it cannot change with Eclipse
Collections.

Everything else about a module's layout follows the path provider version recorded at the place that rule leads
to. File formats usually start this way, from something at a known place that never changes, such as a PELT
file's signature and version at the start of the file. Loaders already treat the manifest's location this way, so
freezing it changes no behavior.

A missing record means version 1. That handles existing binaries: none of them record a version, and all of them
were written with V1.

### Reference IDs

R1 and R2 bind every reader, and R5 and R6 every version. R3 and R4 are true of version 1, but do not bind later
versions: each later version decides whether to keep them ([decision 8](#11-decisions-to-make)).

- **R1. Resolve an ID with the version recorded with it.** Never with the default, and never with the version of
  some other file.
- **R2. Compare IDs as strings only within one version.** Where IDs from one module are matched with IDs from
  another, both sides use the same version.
- **R3. Resolution walks the target element.** A resolver computes its answer from the element an ID points into,
  never from IDs stored in files, and that element's serializable form, without back references from other
  elements, is all it needs. Then the version's IDs resolve against elements written with any version, and can be
  resolved from files without a compiled graph (see the byte-identity plan's
  [F0](2026-10-15-pelt-byte-identity.md#f0-the-serializable-form)). V1 already works this way: its IDs never leave
  their element or follow back-reference properties, and each step of a V1 ID (a to-one property, or a to-many
  property by index or by string key) can be followed in a serializable form. A later version that works another way
  has to say how two things resolve that rely on this rule: references from its modules to elements written with other
  versions, and the values of back-reference files in its version ([section 5](#5-matching-back-references)).
- **R4. No ID means different things in different versions.** A version that keeps this rule rejects every other
  version's IDs, except those of packageable elements (R5). So a misrouted ID fails as invalid instead of resolving to
  another instance.
  - **What keeping it costs:** a later version could not extend an earlier one and keep its IDs. It would have to
    change the ID of every instance that is not a packageable element.
  - **What dropping it costs:** the rule is a second line of defense for G3. Without it, only R1 and the checks of
    [section 7](#7-reading) keep a misrouted ID from resolving to the wrong instance without an error, so they must
    cover every way that an ID reaches a resolver.
  - **A middle way,** which a later version can weigh: an ID that is valid in two versions names the same instance in
    both. That allows a version that extends an earlier one, and still keeps an ID from resolving to a wrong instance.
- **R5. A packageable element's ID is its path, in every version.** V1 already does this
  (`ReferenceIdGenerator.java:171`). Element roots, including virtual packages, then match across versions, and so
  do generated-code lookups of classes and other types.
- **R6. An ID names its target element by itself.** Every version can tell, from an ID alone, which element it
  points into, and its resolver reports that element's path. Resolution already depends on this, since a resolver
  finds the element before walking it, and so do checks that run before any element loads, such as the
  [consistency checks'](2026-10-15-pelt-consistency-checks.md) referenced-element check. A V1 ID starts with its
  element's path (`GraphPath.getStartNodePath`), and so does an ID of the test-only version once its prefix is
  removed.

## 3. Recording versions in the manifest

### Version records in the manifest

**How it works:**

- `ModuleManifest` gains a list of version records, each an extension name and a version, sorted by name. Only
  versions other than 1 are listed, so for most modules the list is empty. Two names are defined: one for the path
  provider, and one for reference IDs.
- A new metadata serializer version writes the list as part of the manifest, which it compresses as V3 does.
  Metadata V1 to V3 cannot hold the list: they write a manifest only if its list is empty, and reading any of them
  gives an empty list. For the other kinds of metadata file, the new version is the same as V3, and writers do not
  use it.
- A manifest uses the new metadata version only when its list is not empty. Otherwise, it is written exactly as
  today.
- Readers read the manifest at the frozen location, then follow its records: the path provider version for the
  module's other files, and the reference ID version for its IDs ([section 7](#7-reading)).
- A reader that finds a name or a version it does not know rejects the module, with an error naming the module,
  the extension, and the version. Every record is one that readers must not ignore. Data that readers may safely
  ignore goes elsewhere (see the [roadmap](2026-10-16-pelt-serialization-roadmap.md)).

A list, rather than a field per extension, lets a later extension whose version readers must know up front add a
name instead of another metadata version.

**Benefits:**

- No new files, and no extra lookups, since readers read the manifest first anyway.
- The records cannot be separated from the module. The manifest is the module's entry point, so nothing can drop
  the records without dropping the module.
- Earlier readers fail at the manifest, with an error naming the module, the file, and the unknown metadata
  version. They fail only on modules that need a new version, which they could not read correctly anyway.
- Every module that needs no new version is written byte for byte as today, so earlier readers read it, and byte
  identity holds.

**Costs:**

- **A metadata version that manifests use only sometimes.** The usual rule, that writers use the default version,
  no longer holds for manifests: a writer uses the default metadata version unless the manifest has records, and
  then the lowest version at or above the default that can hold them. A caller that asks for an older version than
  the manifest needs gets an error. The new version must never become the default, as it would today as soon as it
  is loaded ([Phase 3](#phase-3-record-versions-and-honor-them)).
- **Coupling.** The metadata format now carries values that belong to other extensions. It holds them as opaque
  names and numbers, so the coupling is small.

**If another plan needs a new metadata version for manifests first,** that version carries the list from the
start, empty for every module, and its readers reject any record they do not know. Then Phase 3 needs no further
version.

### A separate file next to the manifest

**How it works.** A small file at the manifest's location, under a new extension, holds a signature and the path
provider version. It is written only when the version is not 1, under the same lowest-version rule
([section 4](#4-what-a-module-records)), and a missing file means version 1.

**Benefits:**

- No change to any existing format.
- Earlier readers ignore the file.

**Costs:**

- **A new kind of PELT file.** It is written only for modules that need it, but like any new kind, it needs a
  signature, a specification, a serializable form, and conformance-corpus entries.
- **One more lookup per module,** which in the common case finds nothing. On a classpath, a lookup that finds
  nothing has to check every jar. `FileDeserializer` already makes such lookups for optional back-reference files
  (`FileDeserializer.java:840`), so the added cost is modest, but it is not zero.
- **The record can be separated from the module.** Packaging that selects files by extension, or a partial copy,
  can drop it without notice. A reader then assumes version 1 and fails to find the renamed files.
- **Earlier readers do not fail at load.** They read the module's manifest and every file whose name did not
  change, and fail only when they reach a renamed file. With lazy loading, that can be long after startup.

### Probing

**How it works.** For each file, a reader computes the file's name under every version it knows and reads
whichever exists. No version is recorded.

**Benefits:**

- No new files, and no format change.
- No extra lookups for names that every version computes the same way.

**Costs:**

- **Ambiguity.** An incremental build that switches versions leaves files with the old names behind, and a reader
  may read them.
- **No detection of unknown versions.** A reader cannot tell a missing file from one written with a version it
  does not know.
- **Earlier readers** behave as with a separate file.

### The version in the manifest's file name

**How it works.** Each version names the manifest differently, for example with a version suffix, and readers
try each name they know.

**Costs:**

- **It versions the one rule that must stay fixed.** Every check for a manifest has to try every name, including
  `PureCompilerBinaryGenerator`'s check for repositories that are already compiled.
- **Earlier readers see a renamed module as missing.** An earlier generator would compile the module again
  instead of reporting an error.

### Not pursued: manifests that list every file name

Readers would no longer compute names at all. But every manifest would grow by one name per file, to solve a
problem that one number solves, and writers would still compute the names.

### Not pursued: reference ID versions taken from element headers

Writers could take each dependency element's version from its header as it loads, and keep a map of them. That
works, but it adds state to every loader that feeds a writer, and it gives up G4.

### Comparison

For the path provider version:

| | Manifest records | Separate file | Probing | Manifest name |
|---|---|---|---|---|
| New files | None | One per module that needs it | None | None |
| Format change | A new metadata version, used only when needed | A new kind of file | None | None |
| Extra lookups | None | One per module | Only for names that differ | Up to one per known version, per module |
| Record can go missing | No | Yes | Nothing is recorded | No |
| Earlier readers, on a renamed module | Fail at the manifest | Fail at the first renamed file | Fail at the first renamed file | See the module as missing |
| Unknown version detected | Yes | Yes | No | No |
| Stale files from a previous version | Ignored | Ignored | May be read | Stale manifests may be read |

### Recommendation

**Version records in the manifest,** for both extensions. They are the only option that adds no files and no
lookups and keeps the records inseparable from the module. Their cost, a metadata version that manifests use only
when a module needs a new version, falls exactly where earlier readers would fail anyway. They also turn a failure
partway through lazy loading into a clear one at the manifest. A separate file is the fallback for the path
provider version, if a change to the manifest format proves unacceptable.

## 4. What a module records

### The lowest path provider version that works

A writer could simply record the version it wrote with. Recording the lowest version that names all of the
module's files the same way is better:

- **Modules whose names do not change stay untouched:** the same manifest, the same metadata version, and the
  same bytes. Earlier readers read them.
- **Only modules with renamed files pay the compatibility cost.**
- **The record depends only on the file names,** not on the writer's configuration. Two writers with different
  default versions write the same manifest whenever they write the same file names, so byte identity holds across
  them.

The writer computes the module's file names under each version, from version 1 up, and records the first version
whose names all match. That covers every file the module writes: element files, module metadata files,
per-element back-reference files, and any kind added later, such as the consistency checks plan's file. It takes
string computation only.

### One reference ID version per module

A module's reference ID version is the version of its element files and its external-reference file. A writer
uses one provider for all of them. Back-reference files follow their targets instead
([section 5](#5-matching-back-references)).

A lowest-version rule would not help with a version that keeps R4, since it gives different IDs to every instance
except packageable elements. It could help with one that extends an earlier version and gives the same IDs wherever the
earlier one can: a module would record the earlier version unless it needs the later one, as for the path provider.
That is for such a version to settle.

## 5. Matching back references

Module M writes back references for element E, which belongs to another module. Their keys name E's instances and
are computed by M's provider. E's file stores IDs computed by E's writer. When the two versions differ, the keys
do not match.

Translating the keys at load time does not work. Resolving a key means walking into E, which needs E initialized,
and initializing E needs its back references.

### A back-reference file uses its target's version

M writes its back-reference file for E entirely in E's version: keys and values.

- **No format change.** A back-reference file already records one version.
- **The values still resolve,** as long as E's version keeps R3, as V1 does. They name instances in M's elements,
  which were written with M's version, but then E's version resolves its IDs against any element.
- **The writer needs E's version.** For a module loaded from binaries, it comes from that module's manifest
  ([section 8](#8-writing)). For a module compiled in the same run, it is the writer's own version.
- **The writer needs E's provider,** which it has: a `ReferenceIdExtension` supplies both a provider and a
  resolver, and the writer could not have loaded E without that version's resolver.
- **Today's resolution becomes right for elements:** they resolve back references with their own resolver, which
  is then the file's version.
- **Virtual packages are the exception.** A virtual package has no element file, and so no version for M to
  follow: M writes its back-reference file for a package in M's own version. Since [#1398], the package resolves
  the back references from each file with that file's version (R1), and its ID is its path in every version (R5),
  so the keys match whatever version wrote them.

### Two versions per back-reference file

Keys in E's version, values in M's. It needs a new metadata version for back-reference files, and it gains nothing
over using the target's version while E's version keeps R3. For a version that does not, it is the way to go: the
values, in M's version, resolve against M's elements whatever E's version is.

### One version for a whole dependency closure

A module must use its dependencies' version. That is simple, but it forces every published jar to change version
in lockstep. Using the target's version is its targeted form: only the files where one module's IDs meet another's
follow the other module.

### Version-independent keys

For example, an instance's position in its element's serializable form. Every back-reference file would then
depend on the order of its target's nodes, which shifts whenever the target changes, even where the instances that
its back references name do not. It would also need a new format for back-reference files, which using the
target's version does not.

### Recommendation

**A back-reference file uses its target's version** (decided on 2026-12-30, decision 5). The specification has this as
a rule of metadata versions 1 to 3, which record one version per file, so a later metadata version can still hold two.
The loader also checks that every back-reference file for E records E's version, and rejects a mismatch with an error
naming both modules (G3).

**When that check runs.** The back-reference index holds only element paths (`ModuleBackReferenceIndex`), so the
check runs when an element's back-reference files are read, as the element loads. That is later than G4 asks of
other failures. But a mismatch arises only when a dependency was rebuilt with another version after its
dependents were built. That is version skew, which the
[consistency checks](2026-10-15-pelt-consistency-checks.md) find before any element loads, and name as a version
change, since they record each dependency's reference ID version. This check is the backstop for modules built
without consistency data. Recording each target's version in the back-reference index would move the check to
load time, at the cost of a new metadata version for the index.

## 6. Generated Java code

IDs in generated code carry no version.

### Freeze generated code at V1

`IdBuilder` keeps using V1 for good, and every `Metadata` implementation resolves generated-code IDs with V1.

- No change to generated code, or to the runtime calls it makes, which legend-engine's generated code also uses.
- Generated code from every release keeps working. V1 keeps R3, so its IDs resolve against elements written with any
  version.
- V1 must stay available for good, which existing binaries require anyway.
- Whatever a later version improves does not reach compiled-mode lookups.

### Record the version in generated code

Generated calls pass a version, or each generated class declares one, and the current calls keep meaning V1. This
changes the contract between generated code and the runtime.

### Rely on self-describing IDs

If every version kept R4, a resolver that dispatches on syntax could serve generated code from any version. But R4 does
not bind later versions (decision 8), so an ID does not show its version.

### Recommendation

**Freeze generated code at V1.** `MetadataPelt` already resolves generated-code IDs with V1 explicitly ([#1372]).
If a later version ever has to reach generated code, that code can record the version.

## 7. Reading

- **Manifests by the frozen rule.** `FilePathProvider` computes manifest locations itself, never through an
  extension. Its manifest methods that take a version are deprecated, and they ignore the version.
- **The rest by the manifest's records.** `FileDeserializer` gains module-scoped reading: given a manifest, it
  reads that module's files with the path provider version the manifest records. The loaders use it:
  - `PureCompilerLoader` for source metadata, function names, and the back-reference index;
  - `MetadataPelt` for the back-reference index;
  - `ElementLoader` for element files and per-element back-reference files, finding each element's manifest
    through `MetadataIndex`.

  Every PELT loader in legend-pure goes through these three classes, so no other loader has to opt in. The
  [consistency checks plan](2026-10-15-pelt-consistency-checks.md) audits legend-engine's PELT users to confirm
  that they do too.
- **Reference ID checks:**
  - when the manifest loads, the reader must have the module's reference ID version (G4);
  - as each element loads, its header must record the manifest's version, which catches a module whose files
    disagree;
  - each back-reference file for a concrete element must record the element's version
    ([section 5](#5-matching-back-references)).
- **Callers that still use the default path provider version** are right for a module when the default gives the
  names that the module's own version gives: the version it records, or version 1 if it records none (section 4).
  While the default is version 1, that is every module that records none. Once a later version is the default
  (decision 10), it is every module that records that version, and every other module whose names the two versions
  give alike.
- **Stale files.** An incremental build that changes a module's recorded path provider version leaves files with
  the old names behind. That is not new: an incremental build already leaves the file of a removed element behind.
  Readers never look for such files, since they compute names only for the elements a manifest lists, with the
  version it records.

## 8. Writing

- `FileSerializer` computes the recorded path provider version ([section 4](#4-what-a-module-records)) when it
  writes a module's manifest. It writes the manifest in the default metadata version unless the manifest has
  records, and then in the lowest version at or above the default that can hold them. It takes which metadata
  versions can hold records from a fixed table, as the builder takes the versions it refuses as defaults
  ([Phase 3](#phase-3-record-versions-and-honor-them)):
  `ModuleMetadataSerializerExtension` declares only methods that serialize and deserialize
  (`ModuleMetadataSerializerExtension.java:27` to `:59`), and no interface gains a method.
- `ModuleMetadataGenerator` builds manifests without records, as now. `FileSerializer` adds them as it writes.
- A writer uses one reference ID version for a module's element files and its module metadata, as
  `PureCompilerSerializer` has done since [#1373], and writes each back-reference file in its target's version,
  or in the module's own version for a virtual package.
- **A dependency's reference ID version** comes from its manifest, which loaders already hold in `MetadataIndex`.
  For a module compiled in the same run, it is the writer's own version.

Nothing changes until a new version exists. Until then, every module records nothing, and every manifest is
written as today.

## 9. Phases

### Phase 1: fix what is wrong regardless of versions

Done. The four fixes are merged, along with a test-only reference ID version:

- **`ReferenceIds` picks its extension manager correctly** ([#1371]). The tests cover {1}, contiguous sets, sets
  missing one version or several, and explicit and unknown default versions.
- **One reference ID version per module on the write side** ([#1373]). `PureCompilerSerializer` writes element
  files with the module-metadata generator's version.
- **`MetadataPelt` resolves generated-code IDs with V1 explicitly** ([#1372]), instead of pinning the
  `ElementLoader` default.
- **A test-only reference ID version that keeps R3 to R5** ([#1373]). `PrefixedReferenceIdExtension`, in m3-core's
  test sources, gives each packageable element its path, as V1 does, and every other instance its V1 ID with a
  prefix that V1 rejects. Its version number is -1: real versions count up from 1, so it can never be mistaken for
  one or collide with one. It is not registered as a service.
- **R1 for virtual packages' back references** ([#1398]). For a virtual package, `ElementLoader` keeps each
  back-reference file's version, and the package resolves the back references from that file with it. A new
  interface, `BackReferencesByVersion`, groups them by version, and the virtual-package classes take it instead of
  a `BackReferenceProvider` ([section 10](#10-compatibility)). The package is its only instance, and its ID is its
  path in every version (R5), so its path finds its back references in files of every version. The tests, with
  the test-only version, load a package whose back-reference files have a version other than the loader's
  default, and a package with back-reference files of two versions. Concrete elements are unchanged:
  `ElementLoader` still merges their back references, and Phase 3 makes every back-reference file for an element
  use the element's version ([section 5](#5-matching-back-references)).

Output does not change.

### Phase 2: rules for every later version

This adds to the PELT specification, from the byte-identity plan's Phase 0, which was merged on 2026-12-27 ([#1428]).
It writes down what two of the [decisions](#11-decisions-to-make) settle: which version a back-reference file uses
(decision 5), and which rules bind every later version (decision 8).

- The specification states the frozen manifest location (its section 8.3), and what the IDs of version 1 name, which
  is how version 1 keeps R3 (its section 9.4). Until then, it had only their syntax.
- For every version, it states R5 and R6, and with R1 and R2, that an ID goes with the version recorded for it (its
  section 9.5). It says outright that nothing else is common to all versions, and that one string can be an ID of
  different instances in two of them.
- It states which reference ID version each kind of file uses, in metadata versions 1 to 3: the module's own version for
  element files and external-reference metadata, and for back-reference files, the target's version, or the writing
  module's own version when the target is a virtual package.
- `ReferenceIdResolver` gains a method, `getElementPath`, that returns the path of the element an ID points into (R6).
  V1 and the test-only version implement it, with tests, and the consistency checks use it to reduce external
  references to elements.
- `AbstractReferenceIdExtensionTest`, which the tests of each version extend, checks R5 and R6 for every instance that
  has an ID. A version that keeps R3 or R4 comes with tests of that too. For the test-only version and V1,
  `TestPrefixedReferenceIdExtension` checks that each rejects the other's IDs, except for those of packageable
  elements. A version that does not keep R3 says how its IDs resolve across versions, and comes with tests of that.

Output does not change.

**Status (2026-12-30):** written, but not yet merged ([#1436]). What the
specification says of version 1's IDs was checked against files alone, with the Python reader of the byte-identity
plan's Phase 0. Every ID in a quarter of the element files of 151 jars from legend-pure and legend-engine, 1,399,525 of
them, begins with its element's path, and leads to its own instance in the element's form (verified). In legend-pure's
own jars, so does every ID that one element's file has for an instance of another (verified).

### Phase 3: record versions, and honor them

This starts when a new version of either extension is wanted, and ships with that version, or before it.

- A new reference ID version says whether it keeps R3 and R4 ([section 2](#2-rules)). If it does not keep R3, it brings
  what its IDs need to resolve across versions, such as back-reference files that hold two versions
  ([section 5](#5-matching-back-references)). The rest of this phase is for a version that keeps R3.
- `ModuleManifest` gains the list of version records. A new metadata version carries it, and comes with its
  specification, the records' addition to the manifest's serializable form, and conformance-corpus entries, as the
  byte-identity plan requires of every new version. Metadata V1 to V3 refuse to write a manifest with records.
- The new metadata version never becomes the default of a serializer that also holds an earlier version. A
  serializer built without a default takes the newest loaded version (`ExtensibleSerializer.java:142`), and no
  writer sets one: `PureCompilerBinaryGenerator.java:313`, `FSPeltPureGraphCache.java:92`,
  `FSPeltGraphLoaderHybridPureGraphCache.java:134`, `JavaStandaloneLibraryGenerator.java:190`, and
  `JavaCodeGeneration.java:457`, which `legend-pure-maven-generation-java` runs. Once loaded, the new version would
  then write every metadata file, and earlier readers would reject every module. So `ModuleMetadataSerializer`'s
  builder never takes the new version as its default while it holds an earlier one. It checks in
  `build(Iterable, int)` (`ModuleMetadataSerializer.java:329`), which sees every extension the builder holds, since
  `build()` is final (`ExtensibleSerializer.java:136`) and a caller may set the default before adding extensions.
  That method receives only the resolved version, and `AbstractBuilder` keeps whether one was set in a private
  field (`ExtensibleSerializer.java:100`), so the builder records that itself, in overrides of `setDefaultVersion`,
  which `withDefaultVersion` calls (`ModuleMetadataSerializer.java:316` to `:318`), and `clearDefaultVersion`
  (`ExtensibleSerializer.java:126` and `:131`). When it holds an earlier version, it refuses the new version set
  as the default, and when no default is set, it takes the newest loaded version other than the new one, version 3
  when all are loaded. A builder that holds only the new version, as its own tests build, takes it, so that those
  tests can extend `AbstractTestModuleMetadataSerializerExtension`, which expects a builder's one extension
  to be its default (`AbstractTestModuleMetadataSerializerExtension.java:46`). `TestModuleMetadataSerializer`,
  which expects the newest loaded version to be the default (`TestModuleMetadataSerializer.java:74`), then expects
  version 3. The choice stays in the builder: the extensions cannot decline to be the default themselves, since
  `SerializerExtension` declares only `version()` (`SerializerExtension.java:19`), and no interface gains a method
  ([section 10](#10-compatibility)). A writer that wants version 2 sets it as the default, and gets the new
  version for a manifest with records; one that passes version 2 to `serializeManifest`
  (`ModuleMetadataSerializer.java:53`) gets an error. The tests below run with the new version loaded, and with
  default metadata versions 2 and 3.
- Reference ID providers default to the newest loaded version too (`ReferenceIds.java:275`), as path providers do
  ([section 1](#1-where-we-are)). So a new version of either, once loaded, is what every writer above uses. Every
  module would then record a new reference ID version, and every module whose file names change, a new path
  provider version; earlier readers would reject them all. Whether a new version is adopted that way, or only where
  a writer chooses it, is decision 10.
- `FilePathProvider` computes manifest locations by the frozen rule. `FileSerializer` computes the recorded path
  provider version and picks the manifest's metadata version.
- `FileDeserializer` gains module-scoped reading, and `PureCompilerLoader`, `MetadataPelt`, and `ElementLoader` use
  it.
- Writers write each back-reference file in its target's version, or in the module's own version for a virtual
  package.
  `ModuleBackReferenceMetadata` holds one version for all of a module's back-reference files
  (`ModuleBackReferenceMetadata.java:185`). It gains a version per target, keeping the module-level version as the
  default.
- Loaders check, when the manifest loads, that the reader has the module's versions; and, as elements load, that
  element headers match the manifest and that each back-reference file for a concrete element records the
  element's version.
- Tests, with the test-only reference ID version from Phase 1, and a test-only path provider version that renames
  some files. Each test-only version is numbered outside the range of real versions. The path provider's must be
  above that range, such as `Integer.MAX_VALUE`, since the lowest-version rule
  ([section 4](#4-what-a-module-records)) tries versions from 1 up. Neither test-only version is registered as a
  service: the path provider's, numbered above every real version, would otherwise become the default wherever it
  is loaded. The tests check that:
  - modules written with V1 and with the test version of each extension load together, from a classpath and from
    a directory, and back references across a reference ID boundary attach in both directions;
  - modules built with V1, loaded, and written again with the test reference ID version give the same files as the
    same modules built with the test version, and the reverse. This compares across a reference ID boundary
    through a graph, as the byte-identity plan's F0 describes, and shows that every ID resolved to the instance
    its writer meant;
  - a module whose names the test path provider does not change records nothing, and its files are byte-identical
    to V1's output;
  - a reader limited to metadata V3 rejects each module that records a version, at its manifest, and reads the
    rest;
  - a reader rejects a record whose name or version it does not know;
  - a back-reference file for a concrete element in the wrong version is rejected;
  - generated code with V1 IDs resolves against elements written with the test reference ID version;
  - files left behind by an earlier path provider version are ignored;
  - once the consistency checks exist, a dependency rebuilt with the test reference ID version fails its
    dependents before any element loads, with a message naming the version change.

Exit: a new version of either extension can ship.

## 10. Compatibility

- **New readers** read every existing binary. Existing binaries record nothing, which means version 1 of both
  extensions, and all of them were written with V1 of each.
- **Until a new version ships,** output does not change.
- **After it ships,** every module that needs no new version is written as today, and earlier readers read it.
  Every module that records a version has a manifest in the new metadata version, and earlier readers reject it at
  the manifest. They could not read it anyway: they would not find its renamed files, or would lack its resolver.
- **A V1 module that depends on a V2 module** has V2 back-reference files for that module's elements. A reader that
  lacks reference ID V2 rejects the V2 module at its manifest, before it needs those files.
- **External-reference files** keep the version of their module's element files. Anything that reads them later
  must compare their IDs with those of other versions by resolving them, not as strings (R2).
- **Phase 1's API changes.** Two new `FileSerializer.serializeElement` overloads take only a reference ID
  version, and `ModuleMetadataGenerator.getReferenceIdVersion` is public ([#1373]). A new interface,
  `BackReferencesByVersion`, groups back references by version ([#1398]). `ElementBuilder.buildVirtualPackage`, the
  constructors of the virtual-package base classes, the `initialize` method of generated virtual-package classes, and
  the `collectBackReferences` helper that those call take it in place of a `BackReferenceProvider` or a list of back
  references. Only `Package` has virtual instances, so only legend-pure's own build generates those classes.
  legend-engine uses none of them.
- **Phase 2's API change.** `ReferenceIdResolver` gains a method, `getElementPath`, that returns the path of an ID's
  element (R6). It has no default. One that read the path from a V1 ID could misread the IDs of a version that does not
  keep R4, and R6 asks every version for its own answer. legend-engine and legend-sdlc neither implement nor use the
  interface, and an implementation compiled before the change keeps working until something calls the new method.
- **Phase 3's API changes are additive:** the list of version records on `ModuleManifest`, module-scoped methods on
  `FileDeserializer`, and per-target versions on `ModuleBackReferenceMetadata`, with its module-level version kept
  as the default. Phase 3 also deprecates `FilePathProvider`'s manifest methods that take a version
  ([section 7](#7-reading)), and `ModuleMetadataSerializer`'s builder refuses the new version as its default when it
  holds an earlier one, which no caller in legend-pure or legend-engine meets, since none sets a default metadata
  version. No interface gains a method.

## 11. Decisions to make

1. **Where versions live:** records in the manifest (recommended); for the path provider, a separate file or
   probing; for reference IDs, taken from element headers, without the check at the manifest.
2. **The records:** a list of named records (recommended), or one field per extension.
3. **What a module records for the path provider:** the lowest version that gives the same names (recommended), or
   the version it was written with.
4. **New metadata versions:** settled on 2026-12-22: one, which compresses as V3 does
   ([section 3](#3-recording-versions-in-the-manifest)). Until then there were to be two, the other without
   compression, because the byte-identity plan's F2, now retired, required it.
5. **Back-reference files:** decided on 2026-12-30: in their target's version. The alternatives were two versions per
   file, and one version per dependency closure. For a target whose version does not keep R3, two versions per file
   would be needed after all ([section 5](#5-matching-back-references)).
6. **When the back-reference check runs:** as elements load, with the consistency checks finding version skew
   before then (recommended), or when modules load, with each target's version in the back-reference index.
7. **Generated code:** frozen at V1 (recommended), or with the version recorded. Relying on self-describing IDs was a
   third option until decision 8, since they need R4 in every version.
8. **R3 to R6:** decided on 2026-12-30: R5 and R6 bind every later version. R3 and R4 do not, and are decided version by
   version ([section 2](#2-rules)). Binding all four was recommended. But R3 fixes how the IDs of every later version
   resolve, and R4 keeps every later version from extending an earlier one.
9. **When Phase 3 ships:** with the first new version (recommended), or ahead of it.
10. **When a new version of either extension is adopted:** as soon as it is loaded, since the newest loaded version
    is the default, as for every extensible serializer today; or only where a writer chooses it, until a later
    release makes it the default ([Phase 3](#phase-3-record-versions-and-honor-them)). The first needs no setting,
    but from the version's first release on, earlier readers reject every module that it changes. The second lets
    readers that know the version spread before any module needs them. It needs, in two more builders,
    `FilePathProvider`'s (`FilePathProvider.java:326`, `:361`, and `:368`) and `ReferenceIds`' (`ReferenceIds.java:256`,
    `:261`, `:266`, and `:275`), the default that Phase 3 gives the metadata serializer when none is set, the newest
    loaded version other than the new one, but not its refusal, since a writer chooses the new version by setting it as
    the default; a setting in each writer; and a later release that moves the default; from that release on, readers
    that have not upgraded reject every module that it changes.

[#1371]: https://github.com/finos/legend-pure/pull/1371
[#1372]: https://github.com/finos/legend-pure/pull/1372
[#1373]: https://github.com/finos/legend-pure/pull/1373
[#1398]: https://github.com/finos/legend-pure/pull/1398
[#1414]: https://github.com/finos/legend-pure/pull/1414
[#1428]: https://github.com/finos/legend-pure/pull/1428
[#1436]: https://github.com/finos/legend-pure/pull/1436
