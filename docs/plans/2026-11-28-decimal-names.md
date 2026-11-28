# Decimals in the compiled graph: a proposal

Status: proposal, 2026-11-28. Revised the same day: section 3.2 now sets out in full an option that keeps negative
scales, section 4 discusses what the recommended option gives up by forbidding them, and section 2 compares
platforms, Rust in particular. It offers the rule that the [roadmap](2026-10-16-pelt-serialization-roadmap.md)'s
item 1 calls for, chosen outside the serialization plans, to meet the
[byte-identity plan](2026-10-15-pelt-byte-identity.md)'s decision 14 for Decimals. Related: that plan's
[section 5](2026-10-15-pelt-byte-identity.md#5-other-details-a-specification-has-to-pin-down) and
[F3](2026-10-15-pelt-byte-identity.md#f3-graph-to-content-rules-for-a-second-compiler), and the draft specification,
`docs/reference/pelt-format.md`, sections 5.1 and 5.3.

## Summary

Decision 14 requires each Float and Decimal in the compiled graph to hold exactly the value its name writes, so that
its file reads back with nothing lost. Decimals with a negative scale break it, and only they do: `1e3d` holds
`1E+3` but is named `1000`, and reads back as `1000`. Either the value or the name has to change. The options:

- **3.1, a scale of zero or more (recommended).** The value changes, and the name stays. The compiler's factory,
  beside Float's rule, gives a Decimal of negative scale the same number at scale 0, so `1e3d` holds `1000`, the
  name it already has. Nothing that serialization writes changes: no name, file, digest, or corpus entry, and no
  scan is needed.
- **3.2, any scale, written with an exponent.** The name changes, and the value stays: `1e3d` keeps `1E+3` and is
  named `1E3`. Only Decimals of negative scale are renamed, and no source checked has one. But no existing version
  can write an exponent, so it takes two new element versions and additions to the specification. It also changes
  what the compiled engine's literals hold, and needs decisions for `toString` and `toRepresentation`.
- **3.3, a number (not recommended).** Both change: `7.50d` becomes `7.5`. It renames every Decimal with a trailing
  zero after its point, changes their files, and drops a scale that sources write and Pure exposes.

Each is stated on numerals, so none depends on a platform's decimal type, and Java keeps `BigDecimal` to hold
values. A compiler in Rust, for example, needs no decimal crate to name Decimals under any of them (section 2.2).

3.1 gives up what a negative scale records (section 4): significance above the units place, which `round` with a
negative scale produces and later results inherit; the compact form of very large magnitudes; and a direct match
with types that keep negative scales, such as Java's `BigDecimal`, Python's `decimal`, and Rust's `bigdecimal`. It
gives up no number, no digit after the point, and no trailing zero. Pure documents no use of what it gives up, and
keeping it costs what 3.2 costs, so 3.1 is recommended. 3.2 is the choice if Pure means Decimals to track
significance, as IEEE 754's decimal formats do.

## 1. The problem

A Decimal instance holds a `BigDecimal` (`SimplePrimitiveCoreInstances.java:51`): an unscaled integer and a scale,
whose value is the unscaled integer times ten to the minus scale. Its name is the value's plain string
(`SimpleDecimalCoreInstance.java:42`), element V1 writes the name (`BaseV1.java:175`), and loading builds a Decimal
from the numeral it reads (`ModelRepositoryPrimitiveValueResolver.java:73`).

For a scale of zero or more, the plain string writes the unscaled digits with exactly as many digits after the point
as the scale, so it reads back as the same unscaled integer and scale. A negative scale has no such numeral without
an exponent, and no existing version can write an exponent. The plain string writes the number with trailing zeros
instead, and that reads back at scale 0 (verified on JDK 25):

| Literal | Held: unscaled, scale | Name | Read back: unscaled, scale |
|---|---|---|---|
| `1e3d` | 1, -3 | `1000` | 1000, 0 |
| `1.5e3d` | 15, -2 | `1500` | 1500, 0 |
| `0e5d` | 0, -5 | `0` | 0, 0 |
| `1.50e1d` | 150, 1 | `15.0` | 150, 1 |
| `7.50d` | 750, 2 | `7.50` | 750, 2 |

`BigDecimal` has no negative zero, so no sign is lost. The Decimals that break decision 14 are therefore exactly
those of negative scale.

They come from two places. A Decimal literal may have an exponent (`M4Fragment.g4:21`), and its scale is the number
of digits after its point less its exponent, which is negative for `1e3d`. No `.pure` file in legend-pure has such a
literal (checked on 2026-11-28), and an earlier review of byte identity found none in legend-engine. And any other
`BigDecimal` given to the factory may have a negative scale: `BigDecimal.valueOf(10000000.0)` is `1.0E+7`, of
scale -6.

So today a model's `1e3d` holds `1E+3` only when it is compiled from source. A graph loaded from files builds it from
its name, and so does the compiled engine (`JavaPurePrimitiveTypeMapping.java:112`); both hold `1000`. The same
model differs according to how its graph was built.

## 2. What platform independence asks of a solution

- **State values and names on numerals.** What a Decimal holds and how it is named must be defined on digit
  strings, with test vectors, not by a type's methods, such as `BigDecimal`'s `toPlainString`,
  `stripTrailingZeros`, and `setScale`, or by its comparisons. A second compiler then needs no decimal arithmetic to
  name a literal: the rules below are operations on digit strings.
- **Fix ranges in the specification, not by platform.** Decimal types differ in what they hold (section 2.1).
  Whatever values the compiled graph may hold, the specification states, and a literal outside them is an error on
  every platform, not wherever one platform's type gives out.
- **Let compilers and engines choose different carriers.** A compiler must hold every value that the graph may hold,
  so it needs an integer of any size, or the numeral itself. An execution engine may choose a bounded type and give
  up range, as the compiled engine gives up Integers outside a Java `long`.
- **Keep Java's carrier.** Java can go on holding Decimals in `BigDecimal`, as the public `DecimalCoreInstance` API
  does, provided the factory admits only the `BigDecimal`s that the rule allows. Platform independence is a
  property of the rule, not of the class that holds the value.

### 2.1 What decimal types hold

A decimal type holds a coefficient and a scale, or an exponent, which is the negated scale. Their ranges differ:

| Type | Coefficient | Scale |
|---|---|---|
| Java `BigDecimal` | any size | a 32-bit integer, which may be negative |
| Python `decimal` | any size | any integer, which may be negative |
| IEEE 754 decimal formats | a fixed number of digits | bounded, and may be negative |
| SQL `DECIMAL(p, s)` | p digits | from 0 to p |
| C# `decimal` | 96 bits | from 0 to 28 |
| Rust `rust_decimal` 1.43 | 96 bits | from 0 to 28 |
| Rust `bigdecimal` 0.4 | any size | a 64-bit integer, which may be negative |

Every type holds a scale of zero or more within its bounds, so 3.1's values fit them all where the coefficient
fits. Negative scales, which 3.2 keeps, fit four of the seven: SQL's, C#'s, and `rust_decimal`'s types have none.
The types differ in three more ways that a rule must not inherit:

- **Equality.** Java's `equals` tells `7.5` from `7.50`, and its `compareTo` does not. Python's `==` compares
  numbers (`Decimal('1e3') == Decimal('1000')` is true, verified), and so does `bigdecimal`'s, whose own tests treat
  `1.1234` and `1.1234000` as equal.
- **Negative zero.** Python's `decimal` and IEEE 754's formats keep one (`Decimal('-0.0')` stays `-0.0`, verified).
  `BigDecimal` cannot hold one.
- **Scales made by formatting.** Java's `BigDecimal.valueOf(double)` takes its digits from `Double.toString`, which
  switches to exponent notation at ten million. So 9999999.0 gets scale 1, 10000000.0 gets scale -6, and 12345678.0
  gets scale 0 (verified). A scale made that way records Java's formatting, not the data.

### 2.2 Rust

Rust is a candidate for a second implementation (byte identity's decision 9), and it meets these differences
directly:

- **Its standard library has no decimal type,** and no integer wider than 128 bits, so a Rust implementation writes
  its own carrier or uses a crate.
- **`rust_decimal`** (read at 1.43.0) is a 96-bit integer with a scale from 0 to 28. Its scale is unsigned, so it
  cannot hold a negative scale, and it keeps trailing zeros ("trailing zeros are preserved"). It has 3.1's model but
  not its range: a Pure Decimal with more than 28 digits after its point, or with a coefficient beyond 96 bits, does
  not fit. It cannot hold the compiled graph's Decimals under any option, though an execution engine could choose it
  and give up range.
- **`bigdecimal`** (read at 0.4.11) is an integer of any size with a 64-bit scale, which "can be negative", so it
  holds the values of every option here. Two of its differences from Java matter. Its `==` compares numbers, so a
  compiler must compare Decimals by their canonical numerals, not with `==`. And its scale range is wider than
  Java's, so under 3.2 the specification's range, not the crate's, decides which literals compile. Its
  `to_plain_string` writes a numeral without an exponent, as Java's `toPlainString` does.
- **Neither crate is needed to compile.** The rules of sections 3 and 6 are operations on digit strings. A Rust
  compiler can hold each Decimal as its canonical numeral, or as an integer of any size, such as the `BigInt` that
  `bigdecimal` builds on, with a scale. Under 3.1 it floors a negative scale. Under 3.2 it writes the coefficient's
  digits, `E`, and the negated scale, and rejects a scale outside the specification's range. Under 3.3 it removes
  trailing zeros first.

## 3. Options

### 3.1 A Decimal is a numeral with a scale of zero or more (recommended)

**The values.** A Decimal in the compiled graph has a sign, an unscaled integer, and a scale of zero or more. Zero
is never negative. Two Decimals hold the same value exactly when they have the same canonical numeral, so `7.5d` and
`7.50d` are different Decimals, as they are today. Whether they are equal as numbers is a question for execution,
which this proposal leaves to each engine.

**The canonical numeral** is `-` if the value is negative, then the integer part without leading zeros (a single `0`
if it is zero), and then, if the scale is more than zero, `.` and exactly as many digits as the scale. As a pattern,
`-?(0|[1-9][0-9]*)(\.[0-9]+)?`, where a numeral whose digits are all zero has no `-`.

**From a literal.** A Decimal literal has a sign, digits before an optional point (possibly none, as in `.5d`),
digits after it, and an optional exponent. Its numeral is made in five steps:

1. Remove the point, keeping the digits in order. The scale is the number of digits that followed the point, less
   the exponent (0 if there is none).
2. If the scale is negative, append that many zeros, and make the scale 0.
3. If the scale is more than zero, put a point before the last that many digits, first adding leading zeros so that
   at least one digit comes before it.
4. Remove leading zeros before the point, or from the whole if there is no point, leaving at least one digit.
5. If every digit is zero, drop the sign.

| Literal | Numeral | | Literal | Numeral |
|---|---|---|---|---|
| `1e3d` | `1000` | | `7.50d` | `7.50` |
| `-1.5e3d` | `-1500` | | `007.50d` | `7.50` |
| `0e5d` | `0` | | `.5d` | `0.5` |
| `1.50e1d` | `15.0` | | `-0.0d` | `0.0` |
| `1.25e-1d` | `0.125` | | `-0e-2d` | `0.00` |
| `123.456e2d` | `12345.6` | | `0.000d` | `0.000` |

Every numeral in the table is the name that Java gives the literal today (verified on JDK 25). Only the first three
literals change what the graph holds. A Python implementation of the five steps agreed with Java's names on 20,000
generated Float and Decimal literals (with section 6's extra step for Floats), and every Decimal read back as the
value it names.

**In Java,** the change is one method on `DecimalCoreInstance`, where Float's is on `FloatCoreInstance`, called by
the factory (`SimplePrimitiveCoreInstances.java:51`, beside Float's at `:56`), through which every Decimal that
`ModelRepository` creates passes (`ModelRepository.java:584`):

```java
static BigDecimal canonicalizeBigDecimal(BigDecimal value)
{
    return (value.scale() < 0) ? value.setScale(0) : value;
}
```

Raising a scale never rounds, so `setScale(0)` is exact here. Names stay the plain string, which for a scale of zero
or more is the canonical numeral. Tests: the vectors above, and a round trip of `1e3d` through a PELT file that
compares the loaded value with the compiled one by `equals`.

**For serialization,** nothing that is written changes. No name changes, so no file, digest, or corpus entry
does. Of the two needs that byte identity's section 5 states, the rule leaves no negative scale, and it renames
nothing, so it needs no scan and can come at once, before or after Phase 3's corpus.

**It needs the recommended option of byte identity's decision 11,** under which the serializable form keeps numerals
as written. Then `7.5d` and `7.50d`, different Decimals under this rule, have different forms. Under decision 11's
alternative, which compares numeric values, they would have equal forms although their graphs differ.

**Beyond the compiled graph,** the same factory makes the interpreted engine's Decimals at run time: for example
`parseDecimal` (through `ParsePrimitive.java:55`), `round` given a negative scale (`RoundWithScale.java:58`), and
values from `NumericUtilities.java:164`. That engine would no longer hold a negative scale at run time either, as it
already holds only canonical Floats. Where a result showed one, as text such as `1E+3` or in the scale of a value
computed from it, the interpreted engine's result changes. The compiled engine needs no change: its literals come
from names, and its run-time Decimals (`CoreHelper.java:1180`) are its own choice. PCT tests should pin the cases
in which the engines could differ.

What this rule gives up is the subject of section 4.

### 3.2 A Decimal is a numeral of any scale, written with an exponent

**The values.** A Decimal in the compiled graph has a sign, an unscaled integer, and a scale from -2,147,483,648 to
2,147,483,647, the range of a Java `int`, so that every literal that Java can parse today stays valid. Zero is never
negative. As in 3.1, two Decimals hold the same value exactly when they have the same canonical numeral. So `1e3d`,
`1.0e3d`, and `1000d` are three different Decimals, (1, -3), (10, -2), and (1000, 0), and all the same number. A
negative scale records that the number's last significant digit lies above the units place (section 4).

**The canonical numeral** is, for a scale of zero or more, the plain numeral of section 3.1, so no such Decimal is
renamed. For a negative scale, it is `-` if the value is negative, then the unscaled integer's digits without leading
zeros (a single `0` if it is zero), then `E`, and then the negated scale in decimal, without a sign or leading zeros.
As a pattern, `-?(0|[1-9][0-9]*)(\.[0-9]+|E[1-9][0-9]*)?`, where zero has no `-`. Every canonical numeral followed by
`d` is a Decimal literal for the value it names (`M4Fragment.g4:21`).

**From a literal,** step 1 of section 3.1 gives the digits and the scale. If the scale is zero or more, steps 3 to 5
follow, as in 3.1. Otherwise, remove the digits' leading zeros, leaving at least one; if every digit is zero, drop
the sign; and write the digits, `E`, and the negated scale.

| Literal | Numeral | | Literal | Numeral |
|---|---|---|---|---|
| `1e3d` | `1E3` | | `1500d` | `1500` |
| `1.5e3d` | `15E2` | | `1.50e1d` | `15.0` |
| `-1.5e3d` | `-15E2` | | `7.50d` | `7.50` |
| `15e2d` | `15E2` | | `1e-3d` | `0.001` |
| `0.15e4d` | `15E2` | | `-0.0d` | `0.0` |
| `1.50e3d` | `150E1` | | `0e5d` | `0E5` |

A Python implementation of these steps agreed with the Java naming below on 20,013 literals, `BigDecimal` read every
name back as the value it names, and no Decimal of scale zero or more was renamed (verified on JDK 25).

**In Java,** the factory is unchanged, since every `BigDecimal` has a scale in range. The name changes
(`SimpleDecimalCoreInstance.java:42`):

```java
BigDecimal value = getValue();
this.name = (value.scale() < 0) ? (value.unscaledValue() + "E" + -(long) value.scale()) : value.toPlainString();
```

The `long` keeps the negated scale exact for the most negative `int`. `BigDecimal` parses every canonical numeral as
the value it names, so `ModelRepository.newDecimalCoreInstance(String)` needs no change, and nor does anything else
that builds a Decimal from its name.

**The format.** No existing element version can write an exponent. Element version 1 leaves the bit `0x04` of its
Float and Decimal codes unused, but its readers ignore that bit (`BaseV1.java:202`), so a file that used it would be
misread by them, not rejected. So 3.2 takes new versions, which come in one change with their specification and
corpus entries (the roadmap's shared rule 3):

- **Element version 3** is element version 1 with one more code, sketched here for the specification to fix:
  `0xBC + n`, a Decimal with an exponent, followed by the unscaled integer's digits and then the negated scale's
  digits, each as a digit string.
- **Element version 4** is element version 3 compressed, as element version 2 compresses version 1, with version 3
  as its uncompressed counterpart (byte identity's F2).
- **The serializable form's decimal numeral gains an optional exponent.** It grows as the specification's section
  5.3 provides for additions: every existing file means "no exponent", encoders of versions 1 and 2 reject a form
  that has one, and the digest and text encodings, both still proposals, give it a new tag and a new key.

**Which version a writer writes.** If version 4 became the default, every element file's header would change, so
every file would change, and earlier readers would reject every module. Instead, a writer writes version 2 unless
an element holds a Decimal of negative scale, and version 4 if it does. The version is then a function of content,
so byte identity holds, and every file without such a Decimal stays as it is: today, every file. An earlier reader
rejects a version 4 file with `Unknown extension: 4` (`ExtensibleSerializer.java:58`), but only when it first loads
that element's content, which loading defers (`ElementLoader.java:184`). To fail before any element loads, as the
roadmap's shared rules 1 and 5 ask, the manifests of the modules that hold such an element would also need a
metadata version that earlier readers reject, written for those modules only.

**What else writes or reads names.** Every user of a Decimal's name sees the exponent:

- **`.par` archives** write names as strings and read them back through `BigDecimal`
  (`BinaryRepositorySerializer.java:168` and `:321`), so they carry exponents with no change.
- **The compiled engine** builds literals from names (`JavaPurePrimitiveTypeMapping.java:112`), so its literals gain
  negative scales: `1e3d * 1.5d` goes from (15000, 1), written `1500.0`, to (15, -2), written `1500` (verified with
  `BigDecimal`). This is 3.1 in reverse: there the interpreted engine comes to agree with the compiled engine, and
  here the compiled engine with the interpreted one compiling from source.
- **The interpreted engine's `toString`** writes a primitive's name (`ToString.java:56`), so it would write `1E3`,
  while the compiled engine's writes the plain string (`CompiledSupport.java:1278`), `1000`. One of them has to
  change, most simply the interpreted engine's, to go on writing plain numerals.
- **`toRepresentation`** writes a Decimal as its `toString` followed by `D` (`toRepresentation.pure:46`), so `1e3d`
  would come out as `1000D`, which reads back as another Decimal. To read back as the same one, it would write the
  canonical numeral: `1E3D`.
- **Equality.** Whether `1e3d == 1000d` holds would then depend on whether each engine's equality looks at scale,
  and PCT would have to pin it. Earlier reviews of byte identity found it false in the interpreted engine compiling
  from source and true in the compiled engine.

**On other platforms,** 3.2's values fit `BigDecimal`, Python's `decimal`, IEEE 754's formats within their bounds,
and `bigdecimal`. SQL's, C#'s, and `rust_decimal`'s types cannot hold a negative scale (section 2.1), so an engine
built on one of them would floor it at run time, as its own choice: the record that 3.2 keeps would then survive in
the graph and in files, and on the platforms that can hold it.

**What it keeps and what it costs.** It keeps everything that 3.1 gives up (section 4). It costs two element
versions, perhaps a metadata version, their specification and corpus entries, and a new rule for choosing versions;
a change in what the compiled engine's exponent literals hold; decisions for `toString` and `toRepresentation`; and
a range that every implementation checks. It is not recommended, unless Pure means Decimals to keep that record.

### 3.3 A Decimal is a number (not recommended)

**The values.** The number alone: `7.5d` and `7.50d` are the same Decimal. Its canonical numeral is the shortest
that writes the number, in one of two forms: with no point for whole numbers (`1000`, `7.5`, `0`), or, like Float's,
with at least one digit after the point (`1000.0`, `7.5`, `0.0`). It is as independent of platform as 3.1. In Java
it is `stripTrailingZeros`, then a floor at scale 0, and for the second form a scale of at least 1.

It meets decision 14, at costs that 3.1 avoids:

- **It renames Decimals.** Every Decimal written with a trailing zero after its point, such as `7.50d`, gets a new
  name, and under the second form so does every whole one, such as `1d`. The files of the elements that hold them
  change, so the rule must follow a scan of existing models (byte identity's Phase 2) and come before Phase 3's
  corpus records Decimal names.
- **It changes what a Decimal is.** A scale that the source writes is lost at compile time, though Pure exposes it:
  in text, through `round` with a scale, and as the SQL type of a literal. Reviews of byte identity's section 5,
  before its 2026-11-24 simplification, counted the PCT and legend-engine expectations that would change.

Choosing 3.1 now does not rule out 3.3 later. If Pure comes to define Decimals as numbers, 3.3 can follow, with its
own scan, and a corpus update for the names it changes.

### 3.4 Other ways considered

| Way | Why not |
|---|---|
| Canonicalizing when writing or loading, not in the compiler | The graph compiled from source still holds `1E+3`, so its file still does not read back as the graph. That is the bug itself. |
| Fidelity up to numeric equality, counting `1E+3` and `1000` as the same | The same: the two graphs still differ, for example in the interpreted engine's text and computed scales. |
| A compile-time error for literals whose scale would be negative | It rejects valid Pure such as `1e3d`, and it does not cover Decimals created in other ways. |

## 4. What 3.1 gives up

Under 3.1, a value of negative scale becomes the same number at scale 0. No number is lost, nor any digit after the
point, nor any trailing zero: every Decimal of scale zero or more stays as it is. What is lost is what a negative
scale records, and the compact form that it allows:

1. **Significance above the units place.** A scale gives the place of a number's last significant digit, and a
   negative scale puts that place above the units: `1.5e3d`, (15, -2), says the number is known to the hundreds, and
   `1500d`, (1500, 0), to the units. IEEE 754 calls ten to the exponent a number's quantum, and keeps apart the
   representations of one number with different quanta, which together it calls a cohort. Python's `decimal` keeps
   them apart too. Under 3.1, no Decimal records a quantum coarser than one.
2. **Rounding above the units place.** `round` with a negative scale sets that scale (`RoundWithScale.java:58`): in
   the interpreted engine today, `1234d->round(-2)` gives (12, -2) (verified with `BigDecimal`). Under 3.1 the same
   call gives 1200 at scale 0: the same number, without the record that it was rounded to hundreds. Pure documents
   `round`'s scale only as "a given number of decimal places" (`round.pure:52`), and both engines' `toString` write
   plain numerals, so the two results print alike.
3. **The scales of later results.** Both engines follow `BigDecimal`'s rules, under which a result's scale comes from
   its operands': a product's scale is the sum of theirs. So a negative scale passes on to what is computed from it,
   and flooring it changes those scales: `1e3d * 1.5d` is (15, -2), written `1500`, if `1e3d` keeps its scale, and
   (15000, 1), written `1500.0`, under 3.1. Today the engines disagree here, since the compiled engine builds `1e3d`
   from its name. 3.1 makes them agree on `1500.0`, and 3.2 on `1500`.
4. **Compact magnitudes.** With a negative scale, a short coefficient holds a number of any magnitude: `BigDecimal`
   and Python's `decimal` both hold `1E+2000000000` (verified). Under 3.1, a Decimal holds its integer part in full,
   so its size grows with its magnitude: `1e100000d` holds an integer of 100,001 digits, and `1e2000000000d` cannot
   be created, since `BigInteger` cannot hold it (verified). Naming such a Decimal costs as much today (section 8,
   item 3), so 3.1 moves the limit from naming to creation rather than adding one. Pure's language reference calls
   Decimal arbitrary precision (`pure-language-reference.md:317`). 3.1 keeps arbitrary precision, but makes
   magnitude cost space.
5. **A direct match with types that keep negative scales.** Values from `BigDecimal`, Python's `decimal`, IEEE 754's
   formats, and `bigdecimal` may have negative scales, and under 3.1 the factory floors them when they become Pure
   Decimals. At compile time, that happens only to literals with exponents, which no source checked has. At run
   time, in the interpreted engine, it happens to values such as those of `BigDecimal.valueOf(double)`, whose
   negative scales often record Java's formatting rather than the data (section 2.1).

Neither option keeps a literal's notation: under 3.2, `1.5e3d`, `15e2d`, and `0.15e4d` are one Decimal, as `007.50d`
and `7.50d` are under both.

**The weighing.** The record that 3.1 drops is one that Pure does not document and its `toString` does not show. At
compile time it arises only from literals that no source checked uses, and at run time it often reflects Java's
formatting. Keeping it, by 3.2, costs new versions and changes to what reads and writes names. So 3.1 is
recommended. 3.2 is the choice if Pure means Decimals to track significance, as IEEE 754's decimal formats do, or
to hold very large magnitudes compactly. The two differ in files only for Decimals of negative scale, so either can
follow the other later, at the cost of renaming those Decimals.

## 5. Comparison

| | 3.1: scale of zero or more | 3.2: any scale | 3.3: a number |
|---|---|---|---|
| What changes | values of negative scale | names of negative scale | values and names with trailing zeros |
| Decimals renamed | none | those of negative scale, none in sources checked | those with a trailing zero after the point, and in one form every whole one |
| Files changed | none | those that hold a renamed Decimal | those that hold a renamed Decimal |
| Format | unchanged | element versions 3 and 4, an addition to the form, perhaps a metadata version | unchanged |
| Scan of existing models | none | to learn which modules earlier readers would reject | before renaming |
| Types in section 2.1 that hold every scale | all | `BigDecimal`, Python, IEEE 754, `bigdecimal` | all |
| Compiled engine | unchanged | exponent literals gain negative scales | literals lose trailing zeros |
| Interpreted engine | no negative scales from the factory | `toString` must keep writing plain numerals | no trailing zeros from the factory |
| `toRepresentation` | unchanged | must write exponents to read back | unchanged |

## 6. Float in the same terms

Floats meet decision 14 today, but their rule is stated only by Java code (`FloatCoreInstance.java:29`). In the same
terms: a Float in the compiled graph is a number, and its canonical numeral is the shortest that writes the number
with at least one digit after the point. Zero is `0.0`, never negative. A Float literal always has a point
(`M4Fragment.g4:19`) and may end in `f`. Its numeral is made by steps 1 to 5 of section 3.1, and then, if it has no
point, by appending `.0`, or otherwise by removing trailing zeros after the point, leaving at least one digit:

| Literal | Numeral | | Literal | Numeral |
|---|---|---|---|---|
| `1.0e3` | `1000.0` | | `-0.0` | `0.0` |
| `7.50` | `7.5` | | `100.00` | `100.0` |
| `007.50` | `7.5` | | `1.25e-1` | `0.125` |
| `.5` | `0.5` | | `-1.50e1` | `-15.0` |

These are the names that `canonicalizeBigDecimal` gives (verified on JDK 25). None of the options changes them.

## 7. What would change in the plans and the specification

Under 3.1:

- **Byte identity, section 5 and Phase 2.** Decimals meet decision 14 by the rule of section 3.1. Since it renames
  nothing, the need for a scan before renaming does not arise, and Phase 2's item to make Decimals meet decision 14
  becomes a code fix with tests that can come at once.
- **Byte identity, F3 and Phase 6.** Sections 3.1 and 6 are the rules for the names of Float and Decimal instances
  that a second compiler must follow.
- **The roadmap, item 1.** Its Decimal bullet is settled once a rule is chosen.
- **The specification** says nothing about naming until its later revision on rules for compilers, which would state
  sections 3.1 and 6. Its note on what Java's compiler writes (section 5.1) stays true: no exponent, no leading zeros
  apart from a single `0` before the point, and no negative zero.

Under 3.2 instead:

- **Byte identity, section 5.** Its need for no negative scales gives way to an exponent in the serializable form,
  and decision 11's numerals gain one.
- **Byte identity, Phase 0 or a later revision of the specification.** Element versions 3 and 4, the exponent in
  the form, its digest and text encodings, the rule for choosing versions, and, if wanted, the metadata version for
  the modules that use them. The note in section 5.1 would no longer hold for Decimals.
- **The roadmap.** The new versions become work of their own, under its shared rules 1, 3, and 5.

## 8. Open points

1. **Which rule:** 3.1 (recommended), 3.2, or 3.3.
2. **Numerals that are not canonical in files.** The specification lets a file hold any numeral, and Java's loader
   builds the canonical value from it (`007.50` loads as `7.50`), so such a file does not survive a round trip from
   file to graph to file. Decision 14 concerns the round trip from graph to file to graph, which holds. Recommended:
   the rules for compilers require canonical numerals, as Java writes, and readers accept any numeral.
3. **Very long numerals.** A literal's exponent has no bound in the grammar, and a plain numeral has no exponent. So
   `1e100000d` is named by a numeral of 100,001 characters under 3.1 and 3.3, as today, and `1e-100000d` by one of
   100,002 characters under every option (verified). Java's own limits then decide which literals can be compiled
   and written: `BigDecimal` rejects a literal whose scale is outside the range of a 32-bit integer, and naming
   `1e2000000000d` runs out of memory (verified with a 512 MB heap). Under 3.1, creating that Decimal fails instead,
   since `BigInteger` cannot hold the number. A bound on exponents in Decimal and Float literals, as a compile-time
   error, would make the set of valid literals independent of platform. Fidelity does not need it, but 3.2 needs a
   range for scales in any case.
4. **If 3.2 is chosen,** whether the modules that hold a version 4 element also get a metadata version that earlier
   readers reject, so that those readers fail before any element loads rather than on first use.
