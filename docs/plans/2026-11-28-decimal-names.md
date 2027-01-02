# Decimals in the compiled graph: a proposal

Status: option 3.2 was chosen on 2026-12-22, implemented the same day, and merged on 2026-12-23 ([#1424], at
`a58237a8d`). Section 3.5 records what was decided with it and what the implementation does. Where a decision differs
from what was proposed, the text now gives the decision. Elsewhere this is still the proposal: "today" means before that
change, and line references are to the code before it, at `eccb6f4b6`. Section 10, on what could be done about extremely
long names later, was added on 2026-12-23.

The proposal, of 2026-11-28, was revised twice the same day, once on 2026-11-29, and once on 2026-11-30. The first
revision set out in full an option that keeps negative scales (section 3.2), discussed what forbidding them gives up
(section 4), and compared platforms, Rust in particular (section 2). The second writes that option's exponents within
element versions 1 and 2, states ranges by Java's permanent limits rather than by memory (section 9, item 3), and so
recommends that option. The third proposes exponents for names that would otherwise need long runs of zeros, in Floats
as well as Decimals (section 7), and corrects a bound that held only on JDK 21 and later (section 3.2). The fourth, from
a review of effects downstream, adds what the options do to equality and to PCT on legend-engine's platforms (section
3.2) and to agreement with legend-engine's own compiler (section 4), and what section 7's exponents do to the
interpreted engine's `format` and `toDecimal` and to the values that Floats hold (section 7), with a recommendation for
that engine's readers of names (section 9, item 6). On 2026-12-14, the byte-identity plan's decision 11 was made, and on
2026-12-18 it was revised: the serializable form holds canonical numerals. What this document says of that decision was
updated each time, and the revision settled section 9's item 2.

The proposal offers the rule that the [roadmap](2026-10-16-pelt-serialization-roadmap.md) called for, chosen outside
the serialization plans, to meet the [byte-identity plan](2026-10-15-pelt-byte-identity.md)'s decision 14 for
Decimals. Related: that plan's
[section 5](2026-10-15-pelt-byte-identity.md#5-other-details-a-specification-has-to-pin-down) and
[F3](2026-10-15-pelt-byte-identity.md#f3-graph-to-content-rules-for-a-second-compiler), and the PELT specification,
`docs/reference/pelt-format.md`, sections 5.1 and 5.3.

## Summary

Decision 14 requires each Float and Decimal in the compiled graph to hold exactly the value its name writes, so that
its file reads back with nothing lost. Decimals with a negative scale break it, and only they do: `1e3d` holds
`1E+3` but is named `1000`, and reads back as `1000`. Either the value or the name has to change. The options:

- **3.1, a scale of zero or more.** The value changes, and the name stays. The compiler's factory, beside Float's
  rule, gives a Decimal of negative scale the same number at scale 0, so `1e3d` holds `1000`, the name it already
  has. Nothing that serialization writes changes: no name, file, digest, or corpus entry, and no scan is needed. But
  a Decimal then holds its integer part in full, so the specification must bound magnitudes, and Java's
  `BigInteger` sets the bound.
- **3.2, any scale, written with an exponent (chosen).** The name changes, and the value stays: `1e3d` keeps
  `1E+3` and is named `1E3`. Only Decimals of negative scale are renamed, and no source checked has one. Element
  versions 1 and 2 can write the exponent with one added encoding, which no writer produces today and every
  released reader rejects, so no version is added, and no other file changes. It also changes what the compiled engine's
  exponent literals hold, so that `1e3d == 1000d` is false in both engines, and `print` and `toRepresentation` write the
  exponent. `toString` writes plain numerals, as before.
- **3.3, a number (not recommended).** Both change: `7.50d` becomes `7.5`. It renames Decimals with trailing zeros
  after their points, changes their files, and drops a scale that sources write and Pure exposes.

Each is stated on numerals, so none depends on a platform's decimal type, and Java keeps `BigDecimal` to hold
values. A compiler in Rust, for example, needs no decimal crate to name Decimals under any of them (section 2.2).

3.1 gives up what a negative scale records (section 4): significance above the units place, which `round` with a
negative scale produces and later results inherit; the compact form of very large magnitudes, and with it every
magnitude beyond what Java's `BigInteger` can hold; a direct match with types that keep negative scales, such as Java's
`BigDecimal`, Python's `decimal`, and Rust's `bigdecimal`; and agreement with legend-engine's own compiler, which holds
`1e3d` as 3.2 does when it compiles Pure text. It gives up no number, no digit after the point, and no trailing zero.
3.2 keeps all of it, and what 3.2 changes touches only Decimals of negative scale, which no source checked has as
literals, so 3.2 was recommended, and chosen on 2026-12-22 (section 3.5). 3.1 would have been the choice if Pure meant a
Decimal's scale never to be negative, accepting a bound on magnitude that Java sets.

Whichever is chosen, a name without an exponent writes every zero that places the point, so its length grows with the
magnitude of its number: `1.0e100000` is named by a numeral of 100,003 characters today, and Java's permanent limits put
some Floats out of reach. Section 7 proposes exponents beyond a fixed number, K, of such zeros, for Floats
(`1.0E100000`) and for Decimals of scale more than zero (`1E-100000`), written with an encoding like 3.2's. Any K of 15
or more renames nothing in the sources checked. Beyond K, a Float also holds a different `BigDecimal` in Java, and the
interpreted engine's `toString`, `format`, and `toDecimal`, which read names, give new results unless they read plain
numerals instead (section 9, item 6). They have not been adopted (section 9, item 5). Section 10 says why they can wait,
and how extremely long names could be dealt with later, by these exponents or in another way.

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
of digits after its point less its exponent, which is negative for `1e3d`. No `.pure` file in legend-pure or
legend-engine has such a literal (both checked on 2026-11-28, legend-engine at `87300aee9cf`), and files cannot show
one, since element version 1 writes `1e3d` as it writes `1000d`. legend-engine has 8,402 `.pure` files, of which
legend-pure compiles the 2,957 in Pure code repositories; nearly all the others are test models in legend-engine's own
grammar (section 4, item 6). And any other `BigDecimal` given to the factory may have a negative scale:
`BigDecimal.valueOf(10000000.0)` is `1.0E+7`, of scale -6.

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
  every platform, not wherever one platform's type gives out. A range may follow from a limit that a platform fixes
  for every run, such as the length of a Java `String`, but not from the memory of a particular run.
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
| Python `decimal` | any size | from -999,999,999,999,999,999 to 1,999,999,999,999,999,997 in CPython's 64-bit builds |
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

Rust is byte identity's suggested first language for a second implementation (its Phase 6, with the choice left to
its decision 9), and it meets these differences directly:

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
- **Neither crate is needed to compile.** The rules of sections 3, 6, and 7 are operations on digit strings. A Rust
  compiler can hold each Decimal as its canonical numeral, or as an integer of any size, such as the `BigInt` that
  `bigdecimal` builds on, with a scale. Under 3.1 it floors a negative scale. Under 3.2 it writes the coefficient's
  digits, `E`, and the negated scale. Under 3.3 it removes trailing zeros first. Under each, it rejects a value outside
  the specification's range.

## 3. Options

### 3.1 A Decimal is a numeral with a scale of zero or more

**The values.** A Decimal in the compiled graph has a sign, an unscaled integer, and a scale of zero or more. Zero
is never negative. Two Decimals hold the same value exactly when they have the same canonical numeral, so `7.5d` and
`7.50d` are different Decimals, as they are today. Whether they are equal as numbers is a question for execution,
which this proposal leaves to each engine.

**The canonical numeral** is `-` if the value is negative, then the integer part without leading zeros (a single `0`
if it is zero), and then, if the scale is more than zero, `.` and exactly as many digits as the scale. As a pattern,
`-?(0|[1-9][0-9]*)(\.[0-9]+)?`, where a numeral whose digits are all zero has no `-`.

**From a literal.** A Decimal literal has an optional sign, `+` or `-` (`M3CoreParser.g4:438`), digits before an
optional point (possibly none, as in `.5d`), digits after it, an optional exponent, and a final `d` or `D`. Its
numeral is made in five steps:

1. Remove the point, keeping the digits in order. The scale is the number of digits that followed the point, less
   the exponent (0 if there is none).
2. If the scale is negative, append that many zeros, and make the scale 0.
3. If the scale is more than zero, put a point before the last that many digits, first adding leading zeros so that
   at least one digit comes before it.
4. Remove leading zeros before the point, or from the whole if there is no point, leaving at least one digit.
5. Put `-` in front if the sign is `-` and some digit is not zero. A `+` is never written.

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
`ModelRepository` creates passes (`ModelRepository.java:585`):

```java
static BigDecimal canonicalizeBigDecimal(BigDecimal value)
{
    return (value.scale() < 0) ? value.setScale(0) : value;
}
```

Raising a scale never rounds, so `setScale(0)` is exact here. Names stay the plain string, which for a scale of zero
or more is the canonical numeral. Tests: the vectors above, and a round trip of `1e3d` through a PELT file that
compares the loaded value with the compiled one by `equals`.

**Its range.** A Decimal holds its integer part in full, so Java bounds its magnitude: `setScale(0)` makes a
`BigInteger`, which can hold the integer of `1e646456992d` but not that of `1e646456993d` (section 4, item 4). So
the specification bounds magnitudes, within that limit, as well as scales, which every option must bound
(section 9, item 3).

**For serialization,** nothing that is written changes. No name changes, so no file, digest, or corpus entry
does. Of the two needs that byte identity's section 5 states, the rule leaves no negative scale, and it renames
nothing, so it needs no scan and can come at once, before or after Phase 3's corpus.

**It fits byte identity's decision 11,** by which the serializable form holds canonical numerals. This rule's
canonical numerals are the ones that the draft of the PELT specification defined for Decimals before 3.2 was chosen
(its section 5.1), so `7.5d` and `7.50d`, different Decimals under this rule, have different forms.

**Beyond the compiled graph,** the same factory makes the interpreted engine's Decimals at run time: for example
`parseDecimal` (through `ParsePrimitive.java:55`), `round` given a negative scale (`RoundWithScale.java:58`), and values
from `NumericUtilities.java:164`, which, with section 7's exponents, would include `toDecimal` of a Float beyond K
(section 7). That engine would no longer hold a negative scale at run time either, as it already holds only canonical
Floats. Where a result showed one, as text such as `1E+3` or in the scale of a value computed from it, the interpreted
engine's result changes. The compiled engine needs no change: its literals come from names, and its run-time Decimals
(`CoreHelper.java:1189`) are its own choice. PCT tests should pin the cases in which the engines could differ.

What this rule gives up is the subject of section 4.

### 3.2 A Decimal is a numeral of any scale, written with an exponent (chosen)

**The values.** A Decimal in the compiled graph has a sign, an unscaled integer, and a scale. The scale is any signed
32-bit integer, from -2,147,483,648 to 2,147,483,647, which is what `BigDecimal` holds (section 9, item 3). A scale near
the greatest has no plain name that fits in a Java `String`, though section 7 would give it a short one. Zero is never
negative. As in 3.1, two Decimals hold the same value exactly when they have the same canonical numeral. So `1e3d`,
`1.0e3d`, and `1000d` are three different Decimals, (1, -3), (10, -2), and (1000, 0), and all the same number. A
negative scale records that the number's last significant digit lies above the units place (section 4).

**The canonical numeral** is, for a scale of zero or more, the plain numeral of section 3.1, so no such Decimal is
renamed. For a negative scale, it is `-` if the value is negative, then the unscaled integer's digits without leading
zeros (a single `0` if it is zero), then `E`, and then the negated scale in decimal, without a sign or leading zeros.
As a pattern, `-?(0|[1-9][0-9]*)(\.[0-9]+|E[1-9][0-9]*)?`, where zero has no `-`. Every canonical numeral followed by
`d` is a Decimal literal for the value it names (`M4Fragment.g4:21`).

**From a literal,** step 1 of section 3.1 gives the digits and the scale. If the scale is zero or more, steps 3 to 5
follow, as in 3.1. Otherwise, remove the digits' leading zeros, leaving at least one, and write `-` if the sign is
`-` and some digit is not zero, then the digits, `E`, and the negated scale.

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

**In Java,** the factory is unchanged. The name changes (`SimpleDecimalCoreInstance.java:42`), and is now what
`NumberTools.toCanonicalPureDecimal` gives:

```java
public static String toCanonicalPureDecimal(BigDecimal value)
{
    int scale = value.scale();
    return (scale < 0) ? (value.unscaledValue() + "E" + -((long) scale)) : value.toPlainString();
}
```

Float's rule moves beside it, as `NumberTools.canonicalizePureFloat`. `FloatCoreInstance.canonicalizeBigDecimal` stays
for backward compatibility, deprecated, and calls it.

The scale is negated as a `long`, since -2,147,483,648 has no negation in an `int`. That scale needs one more thing.
Before JDK 21, `BigDecimal` rejects a numeral whose exponent is outside the range of an `int`, as in `1E2147483648`,
even though its scale is within it. So everything that builds a Decimal from a numeral, a literal or a name, uses a
parser of our own, `NumberTools.parsePureDecimal`, in place of `BigDecimal`'s. It accepts a numeral exactly when its
scale is a signed 32-bit integer, on every JDK, and gives the value that `BigDecimal` gives wherever that accepts the
numeral.

**The format.** Element version 1 writes no exponent today, and the bit `0x04` that its Float and Decimal codes
leave unused cannot mark one: its readers ignore that bit (`BaseV1.java:202`), so they would misread a file that
used it. But version 1 has an encoding that no writer produces and every released reader rejects: a Decimal code
without the point bit, followed by an empty digit string. Java never writes it, since every Decimal name has a digit
before any point, and the specification rules it out (its sections 3.3 and 5.1). Given it, a released reader builds
an empty numeral, or `-` alone, and `Value.newDecimalValue` (`Value.java:114`) throws
`StringIndexOutOfBoundsException` or `NumberFormatException`, which the file deserializer reports as an error in
deserializing that element (`FileDeserializer.java:110` and `:191`). This was verified by running legend-pure's
classes, whose code for it has not changed since PELT serialization was added, on JDKs 8, 11, 17, 21, and 25. So
3.2 needs no new version:

- **Element version 1 gains one encoding,** sketched here for the specification to fix: a Decimal of negative scale
  is the code `0xB8 + n`, the empty digit string `0x80`, and then the unscaled integer's digits and the negated
  scale's digits, each as a digit string. `1e3d` is `B8 80 40 31 40 33`. Element version 2 compresses version 1's
  payload, so it gains the encoding too.
- **Nearby encodings would be misread, not rejected.** With the point bit, a released reader reads `BA 80 40 35` as
  `.5`, which is (5, 1), and an empty fraction after `10` as `10.`, which is (10, 0) (verified). And no bytes at
  all let a released reader produce a negative scale: `E` can enter the numeral it builds only as the whole of a
  digit string of one character, or of one character repeated, or as the unpaired last character of one written in
  pairs, so no digit follows it, and `BigDecimal` accepts no exponent across a point. A released reader can only
  fail or misread, and this encoding makes it fail.
- **The serializable form holds the exponent in the Decimal's canonical numeral.** The specification defines that
  numeral apart from a Float's (its section 5.1), so Floats are unaffected. The digest and text encodings write a
  Decimal as its canonical numeral, so they need no new tag or key. No existing digest or text changes, since no form
  held an exponent before.

**Writers and earlier readers.** No version is added, so writers keep the versions they write now, and only an
element that holds a Decimal of negative scale uses the new encoding. Every file without one stays byte for byte as
it is: today, every file. An earlier reader fails on such an element when it first loads the element's content,
which loading defers (`ElementLoader.java:184`), and the error's cause is one of the exceptions above, not an
unknown version. A new version would fail at the same moment, with `Unknown extension`
(`ExtensibleSerializer.java:58`). To fail before any element loads, as the roadmap's shared rules 1 and 5 ask, the
manifest of a module that holds such an element needs something that earlier readers reject. The version records
that the [versions plan](2026-10-16-pelt-path-provider-and-reference-id-versions.md#version-records-in-the-manifest)
proposes would serve: they let a later addition that readers must know up front add a name, and a manifest with
records uses a metadata version that earlier readers reject. Without them, it takes a metadata version written for
those modules only.

**It fits byte identity's decision 11,** as 3.1 does, once the specification's definition of a Decimal's canonical
numeral (its section 5.1) gains the exponent. So `1.5e3d` and `1.50e3d`, named `15E2` and `150E1`, have different forms,
as `7.5d` and `7.50d` do.

**What else writes or reads names.** Every user of a Decimal's name sees the exponent:

- **`.par` archives** write names as strings and read them back through `ModelRepository`
  (`BinaryRepositorySerializer.java:168` and `:321`), so they carry exponents with no change.
- **The compiled engine** builds literals from names (`JavaPurePrimitiveTypeMapping.java:112`), so its literals gain
  negative scales: `1e3d * 1.5d` goes from (15000, 1) to (15, -2), and so its `toString` from `1500.0` to `1500`, which
  is what the interpreted engine's already was (verified against release 5.116.0). This is 3.1 in reverse: there the
  interpreted engine comes to agree with the compiled engine, and here the compiled engine with the interpreted one
  compiling from source. For a negative scale, the generated code gives `BigDecimal` the unscaled integer and the scale
  rather than a numeral, so that it runs on every JDK. Other code that rebuilds a value from its name uses the new
  parser (`GraphSerializer.java:85`, `ReflectiveCoreInstance.java:631`, `ValCoreInstance.java:248`,
  `PrimitiveUtilities.java:106`).
- **`toString`** writes a plain numeral in both engines, as before, so `1e3d->toString()` is `1000`, the same as for
  `1000d` (section 9, item 6). The compiled engine's writes the plain string (`CompiledSupport.java:1399`), and does not
  change. The interpreted engine's writes a primitive's name (`ToString.java:58`), so for a Decimal it now writes the
  plain string of the value instead. In the compiled engine, the `toString` of a quantity and the output writer use
  `BigDecimal.toString`, which writes a negative scale with an exponent, `1E+3`. Such scales did not reach them from
  literals before, and now do, so for those they write the plain string.
- **`toRepresentation`** writes a Decimal as its canonical numeral followed by `D` (`ToRepresentation.java:91`,
  `CompiledSupport.java:1298`). So `1e3d`, which came out as `1000D`, comes out as `1E3D`, which reads back as the same
  Decimal.
- **`id`** gives a Decimal's name in the interpreted engine, so `1E3` for `1e3d`, and the compiled engine's now gives
  the same.
- **`print`** writes a Decimal as its canonical numeral, in both engines. The interpreted engine's writes the name. The
  compiled engine's wrote what `BigDecimal.toString` gives, which would be `1E+3` for `1e3d` and is `1E-10` for
  `1e-10d`, and Floats as `Double.toString` gives them, `1.0E10` for `1.0e10`, where the interpreted engine prints
  `10000000000.0`. It now prints both as the interpreted engine does. Quantities, times, and empty values, and
  enumeration values and strings with line breaks in collections, which the engines also printed differently, now print
  alike too. Instances of classes still differ in layout, but not in how they write a Decimal.
- **Arithmetic** in each engine lost a negative scale in one place, by starting from zero, whose scale is 0: the
  interpreted engine's negation, which made `-1e3d` (-1000, 0), and the compiled engine's addition, which made
  `1e3d + 2e3d` (3000, 0). Both now keep it, as the other engine did, giving `-1E3` and `3E3`.
- **`format`** follows `toString` for `%s`, and `toRepresentation` for `%r`. Its `%f` and `%.Nf` work on the text around
  the point, so they need a plain numeral. The compiled engine's take a Decimal, and format its `toString`
  (`PureStringFormat.java:136` and `:156`), which is one, so they do not change. The interpreted engine's take only
  Floats.
- **`round`, `floor`, and `ceiling`** in the interpreted engine work on the digits of a number's name
  (`AbstractRoundFunction.java:62`), so for a Decimal they now read its plain string.
- **Equality.** Both engines' equality compares Decimals by `equals` (`EqualityUtilities.java:71`,
  `CompiledSupport.java:1032`), which for `BigDecimal` looks at scale. Today `1e3d == 1000d` is false in the interpreted
  engine compiling from source, where `1e3d` holds (1, -3), and true in the compiled engine, which builds `1e3d` from
  its name, `1000`. Under 3.2 both engines hold (1, -3), and it is false in both, while under 3.1 and 3.3 it is true in
  both. So every option makes the engines agree, and PCT would pin the result.
- **PCT on legend-engine's platforms.** legend-pure's PCT tests also run on legend-engine's platforms. A test that
  expects a Decimal of negative scale can pass on the relational ones only if it compares numbers: SQL's `DECIMAL` has
  no negative scale (section 2.1), those platforms turn a result into a Decimal with `toDecimal`
  (`pct_relational.pure:175`), which keeps its scale, and equality looks at scale. Otherwise the test needs an expected
  failure on each relational platform. So the tests of negative scales are ordinary tests, not PCT tests.
- **legend-engine's generated text.** legend-engine writes a Decimal into SQL as its `toString`
  (`extensionDefaults.pure:136`), which is why `toString` keeps writing plain numerals (section 3.5). In standard SQL,
  `1E3` is an approximate numeric literal, where `1000` is an exact one. No source checked has a Decimal of negative
  scale as a literal, but a computed one could reach SQL.

**On other platforms,** 3.2's values fit `BigDecimal`, Python's `decimal`, IEEE 754's formats within their bounds,
and `bigdecimal`. SQL's, C#'s, and `rust_decimal`'s types cannot hold a negative scale (section 2.1), so an engine
built on one of them would floor it at run time, as its own choice: the record that 3.2 keeps would then survive in
the graph and in files, and on the platforms that can hold it.

**What it keeps and what it costs.** It keeps everything that 3.1 gives up (section 4), and it needs no bound on
magnitude beyond `BigDecimal`'s own. It costs one encoding added to element version 1, with its specification and a
corpus entry, and perhaps a mark in manifests; a change in what the compiled engine's exponent literals hold, and with
it in equality; exponents in what `print`, `toRepresentation`, and `id` write; and expected failures on
legend-engine's relational platforms for PCT tests that expect a negative scale. Each concerns only Decimals of negative
scale, which no source checked has as literals. It was recommended, and chosen.

### 3.3 A Decimal is a number (not recommended)

**The values.** The number alone: `7.5d` and `7.50d` are the same Decimal. Its canonical numeral is the shortest
that writes the number, in one of two forms: with no point for whole numbers (`1000`, `7.5`, `0`), or, like Float's,
with at least one digit after the point (`1000.0`, `7.5`, `0.0`). It is as independent of platform as 3.1. In Java
it is `stripTrailingZeros`, then a floor at scale 0, and for the second form a scale of at least 1. Since it floors
negative scales, it shares 3.1's bound on magnitude.

It meets decision 14, at costs that 3.1 and 3.2 avoid:

- **It renames Decimals.** Under the first form, every Decimal whose name ends in a zero after its point gets a new
  name: `7.50d` becomes `7.5`, and `1.0d` becomes `1`. Under the second, so does every Decimal whose name has more
  than one digit after its point and ends in a zero, such as `7.50d`, and every whole one, such as `1d`, which
  becomes `1.0`, while `1.0d` keeps its name. The files of the elements that hold them change, so the rule must
  follow a scan of existing models (byte identity's Phase 2) and come before Phase 3's corpus records Decimal names.
- **It changes what a Decimal is.** A scale that the source writes is lost at compile time, though Pure exposes it:
  in text, through `round` with a scale, and as the SQL type of a literal. Reviews of byte identity's section 5,
  before its 2026-11-24 simplification, counted the PCT and legend-engine expectations that would change.

Choosing 3.2 or 3.1 now does not rule out 3.3 later. If Pure comes to define Decimals as numbers, 3.3 can follow,
with its own scan, and a corpus update for the names it changes.

### 3.4 Other ways considered

| Way | Why not |
|---|---|
| Canonicalizing when writing or loading, not in the compiler | The graph compiled from source still holds `1E+3`, so its file still does not read back as the graph. That is the bug itself. |
| Fidelity up to numeric equality, counting `1E+3` and `1000` as the same | The same: the two graphs still differ, for example in the interpreted engine's text and computed scales. |
| A compile-time error for literals whose scale would be negative | It rejects valid Pure such as `1e3d`, and it does not cover Decimals created in other ways. |

### 3.5 What was chosen

Option 3.2, on 2026-12-22, with these decisions:

- **`toString` writes a plain numeral,** `1000` for both `1e3d` and `1000d`, as before. It was first decided that it
  would write the canonical numeral, and that was reversed the same day, so as not to risk changing the SQL that
  legend-engine generates. This settles section 9's item 6 for Decimals, as recommended there. `toRepresentation` tells
  the two apart, as `1E3D` and `1000D`.
- **`print` writes the same in both engines,** for Decimals, whose canonical numerals it writes, and for every other
  value that is not an instance of a class.
- **A Decimal's scale is any signed 32-bit integer.** This settles section 9's item 3 for Decimals.

The implementation, merged on 2026-12-23 ([#1424]), is that of section 3.2: names, the encoding in element version 1 and
its reader, the parser, `toRepresentation`, `print`, `id`, plain numerals wherever a name or `BigDecimal.toString` would
have changed what `toString` writes, and the arithmetic that lost scales, with tests in both engines. Readers from
before it fail on the encoding as section 3.2 describes, and manifests carry no mark (section 9, item 4). Section 7's
exponents are not part of it (section 9, item 5), but the reader rejects the codes that they would use, so that they can
come later (section 10.3). The first release after 5.116.0 is the first with these names.

Two things that follow from it were done the same day:

- **The specification,** merged on 2026-12-27 ([#1428]), has the encoding, the canonical numeral of a Decimal with an
  exponent, and test vectors.
- **The content digest** of byte identity's Phase 1 ([#1423], merged on 2026-12-23) now hashes a Decimal's canonical
  numeral. Until then, on its branch, it hashed the plain string, which gave `1e3d` and `1000d` one digest.

The conformance corpus of byte identity's Phase 3, merged on 2026-12-30 ([#1435]), has Decimals with exponents in two of
its cases, `numbers` and `forms`.

**Still to do:**

- Wherever the compiled engine makes a Decimal from a Float, a large Float gives a negative scale, since the engine
  reads what `Double.toString` writes: `10000000.0->toDecimal()` is (10, -6) (`CoreHelper.java:609`). The interpreted
  engine gives (100000000, 1). The difference is not new, and `toString` shows it as before: `10000000` in the compiled
  engine, and `10000000.0` in the interpreted one. But the compiled engine's `toRepresentation` and `id` of it now have
  an exponent, `10E6D` and `10E6`. Which result the engines share is open.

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
   `round`'s scale only as "a given number of decimal places" (`round.pure:52`). Under 3.2, `toRepresentation` shows
   the difference: the first is `12E2D`, and the second `1200D`.
3. **The scales of later results.** Both engines follow `BigDecimal`'s rules, under which a result's scale comes from
   its operands': a product's scale is the sum of theirs. So a negative scale passes on to what is computed from it,
   and flooring it changes those scales: `1e3d * 1.5d` is (15, -2), named `15E2`, if `1e3d` keeps its scale, and
   (15000, 1), named `1500.0`, under 3.1. Today the engines disagree here, since the compiled engine builds `1e3d`
   from its name. 3.1 makes them agree on `1500.0`, and 3.2 on `15E2`.
4. **Compact magnitudes.** With a negative scale, a short coefficient holds a number of very large magnitude:
   `BigDecimal` and Python's `decimal` both hold `1E+2000000000` (verified). Under 3.1, a Decimal holds its integer
   part in full, so its size grows with its magnitude, as `1e100000d` holds an integer of 100,001 digits, and Java
   bounds it. A `BigInteger`'s bit length is an `int`, so it can hold the integer of `1e646456992d` but not that of
   `1e646456993d`, and the factory's `setScale(0)` throws `ArithmeticException` beyond that: JDK 25 refuses
   `1e715827883d` at once, and `1e2000000000d` cannot be created (both verified). So under 3.1 the specification
   must bound magnitudes, and `BigInteger` sets the bound. Today's names meet a looser limit: a plain numeral must
   fit in a `String`, whose length is also an `int`, and the numeral of `1e2000000000d`, of 2,000,000,001
   characters, does. So 3.1 adds a limit rather than moving one. Under 3.2, the same Decimals keep short names:
   `1e2147483647d` is (1, -2,147,483,647), named `1E2147483647`. Pure's language reference calls Decimal arbitrary
   precision (`pure-language-reference.md:317`). 3.1 keeps arbitrary precision, but bounds magnitude.
5. **A direct match with types that keep negative scales.** Values from `BigDecimal`, Python's `decimal`, IEEE 754's
   formats, and `bigdecimal` may have negative scales, and under 3.1 the factory floors them when they become Pure
   Decimals. At compile time, that happens only to literals with exponents, which no source checked has. At run
   time, in the interpreted engine, it happens to values such as those of `BigDecimal.valueOf(double)`, whose
   negative scales often record Java's formatting rather than the data (section 2.1).
6. **Agreement with legend-engine's compiler.** legend-engine compiles models with a compiler of its own, whose grammar
   reads Float and Decimal literals as legend-pure's does (`CoreFragmentGrammar.g4:76` and `:78`, the same as
   `M4Fragment.g4:19` and `:21`), so every canonical numeral of 3.2 and section 7 is a literal there too. Compiling Pure
   text, it holds a Decimal literal as `BigDecimal` reads it (`DomainParseTreeWalker.java:1207`,
   `ValueSpecificationBuilder.java:751`), so `1e3d` is (1, -3), as under 3.2, and its composer writes it back as `1E+3D`
   (`HelperValueSpecificationGrammarComposer.java:234`), though the one for model-store data writes plain strings
   (`ModelStoreDataGrammarComposer.java:239`). Under 3.1, legend-pure's compiler would hold (1000, 0) for the same
   literal, and under 3.3, the number 1000. From JSON, in which SDLC projects store models, legend-engine reads a
   Decimal with a point or an exponent through a `double`: `1e3d`, which it writes as `1E+3`, reads back as (10000, 1),
   `7.50d` as (75, 1), and digits beyond a `double`'s are lost (verified with legend-engine's classes and Jackson
   2.21.8). So under 3.2 the two compilers agree where legend-engine compiles text, and no option agrees with its
   reading of JSON.

Neither option keeps a literal's notation: under 3.2, `1.5e3d`, `15e2d`, and `0.15e4d` are one Decimal, as `007.50d`
and `7.50d` are under both.

**The weighing.** The record that 3.1 drops is one that Pure, before 3.2, did not document or show in `toString`. At
compile time it arises only from literals that no source checked uses, and at run time it often reflects Java's
formatting. But dropping it is not free: holding every integer part in full lets Java's `BigInteger` bound the
magnitudes that Pure can write (item 4), and legend-engine's compiler keeps the record when it compiles text (item 6).
Keeping it, by 3.2, takes no new version (section 3.2), and what 3.2 changes, in names, `print`, `toRepresentation`,
equality, the compiled engine's exponent literals, and PCT's expectations on relational platforms, touches only Decimals
of negative scale. So 3.2 was recommended, and chosen (section 3.5). 3.1 would have been the choice if Pure meant a
Decimal's scale never to be negative, accepting a bound on magnitude that Java sets. The two differ in files only for
Decimals of negative scale, so either can follow the other later, at the cost of renaming those Decimals.

## 5. Comparison

| | 3.1: scale of zero or more | 3.2: any scale | 3.3: a number |
|---|---|---|---|
| What changes | values of negative scale | names of negative scale | values and names with trailing zeros |
| Decimals renamed | none | those of negative scale, none in sources checked | those whose names end in a zero after the point (in the second, Float-like form, other than a lone `.0`), and in that form every whole one |
| Files changed | none | those that hold a renamed Decimal | those that hold a renamed Decimal |
| Format | unchanged | one encoding added to element version 1, and so to version 2; exponents in the canonical numerals of Decimals; perhaps a mark in manifests | unchanged |
| Scan of existing models | none | to learn which elements earlier readers would reject | before renaming |
| Bounds to state | the scale's upper bound, and magnitude, within `BigInteger`'s range | the scale: any signed 32-bit integer | as 3.1 |
| Types in section 2.1 that hold its scales, within their bounds | all | `BigDecimal`, Python, IEEE 754, `bigdecimal` | all |
| Compiled engine | unchanged | exponent literals gain negative scales | literals lose trailing zeros, and in the Float-like form whole ones gain `.0` |
| Interpreted engine | no negative scales from the factory | unchanged, apart from its text (next rows) | no trailing zeros from the factory, apart from the Float-like form's `.0` |
| `toRepresentation` | unchanged | writes exponents, so that it reads back | unchanged |
| `toString` | unchanged | writes plain numerals, as before | writes no trailing zeros |
| `print` | unchanged | writes exponents | writes no trailing zeros |
| `1e3d == 1000d` | true in both engines | false in both engines | true in both engines |
| legend-engine's compiler, given text | differs in negative scales | agrees | differs in negative scales and trailing zeros |

The table leaves out section 7's exponents, which can join any of the three.

## 6. Float in the same terms

Floats meet decision 14 today, but their rule is stated only by Java code (`FloatCoreInstance.java:29`). In the same
terms: a Float in the compiled graph is a number, and its canonical numeral is the shortest that writes the number
with at least one digit after the point. Zero is `0.0`, never negative. A Float literal always has a point
(`M4Fragment.g4:19`) and may end in `f` or `F`. Its numeral is made by steps 1 to 5 of section 3.1, and then, if it
has no point, by appending `.0`, or otherwise by removing trailing zeros after the point, leaving at least one digit:

| Literal | Numeral | | Literal | Numeral |
|---|---|---|---|---|
| `1.0e3` | `1000.0` | | `-0.0` | `0.0` |
| `7.50` | `7.5` | | `100.00` | `100.0` |
| `007.50` | `7.5` | | `1.25e-1` | `0.125` |
| `.5` | `0.5` | | `-1.50e1` | `-15.0` |

These are the names that `canonicalizeBigDecimal` gives (verified on JDK 25). None of the options changes them, though
section 7 would give an exponent to those that need long runs of zeros.

## 7. Names that need long runs of zeros

A plain numeral writes every zero that places the point, so its length grows with the magnitude of its number, not with
the digits that the number has. Float names are plain today, and so are Decimal names under every option, apart from
3.2's names for negative scales. `1.0e100000` is named by a numeral of 100,003 characters, and `1.0e-100000` and
`1e-100000d` by numerals of 100,002 (verified on JDK 25), and the files that hold them grow alike. Java's permanent
limits also put some Floats out of reach. The factory builds every Float from its plain numeral
(`FloatCoreInstance.java:29`), so JDK 25 can never create `1.0e-2147483643`, whose numeral would have 2,147,483,646
characters: whatever the heap, building it fails with "Requested array size exceeds VM limit" (verified with a 64 MB
heap). And a Float holds its integer part in full, `1.0eN` as an unscaled integer of N + 2 digits at scale 1, so
`BigInteger` bounds the magnitudes of Floats as it would bound those of Decimals under 3.1 (section 4, item 4). Section
10 asks when the longest of these names will need a remedy, and what else could serve as one.

3.2 writes an exponent in place of the zeros that a negative scale would need. The same remedy serves here, if short
names stay plain: an exponent wherever a name has a zero that only places the point would rename `10.0` to `1.0E1`, and
a great many Floats with it. So this section proposes exponents only beyond a fixed number of such zeros, whichever of
3.1, 3.2, and 3.3 is chosen.

**The rule.** A name's padding zeros are those that it writes only to place the point. In a Float's name, they are the
zeros between its last significant digit and the point, or between the point and its first significant digit: `1000.0`
has three, `0.05` one, and `7.5` none. In a Decimal's name, they are the zeros between the point and the first digit of
the unscaled integer, so only a Decimal of scale more than zero has any: `0.050d`, which is (50, 3), has one, and
`1000d` has none. A name with at most K padding zeros, a limit that the specification fixes, stays as it is. Beyond K:

- **A Float** is named with an exponent: `-` if it is negative, its first significant digit, `.`, its other significant
  digits, or `0` if it has none, `E`, and the exponent of its first significant digit, with `-` if that is negative. So
  `1.0e100000` is named `1.0E100000`, `1.5e-100000` is named `1.5E-100000`, and `-2.50e100000` is named `-2.5E100000`.
  As a pattern, `-?[1-9]\.([0-9]*[1-9]|0)E-?[1-9][0-9]*`. Each such name is a Float literal (`M4Fragment.g4:19`) for the
  number it names, and in Java the Float holds what `BigDecimal` reads from its name, rather than its integer part in
  full: `1.0E100000` is (10, -99,999).
- **A Decimal** is named as 3.2 names one of negative scale, with `-` before the exponent: `-` if it is negative, the
  unscaled integer's digits, `E-`, and the scale. So `1e-100000d` is named `1E-100000`, and `1.25e-100000d`, which is
  (125, 100,002), is named `125E-100002`. Each such name, followed by `d`, is a Decimal literal for the same unscaled
  integer and scale, so no Decimal's value changes. Under 3.2, the pattern of canonical numerals becomes
  `-?(0|[1-9][0-9]*)(\.[0-9]+|E-?[1-9][0-9]*)?`. Under 3.3, whose Decimals are numbers, as Floats are, Float's rule
  would suit them better.

**From a literal,** a compiler can count padding zeros without writing the plain numeral. Step 1 of section 3.1 gives
the digits and the scale. For a Decimal of scale more than zero, remove the digits' leading zeros, leaving at least one:
the padding zeros number the scale, less the count of digits left, or none if that is negative. For a Float, call the
digits without their leading and trailing zeros its significant digits. If there are none, the Float is zero, named
`0.0`. Otherwise the exponent of the first significant digit is their count, less one, plus the number of trailing
zeros, less the scale. If that exponent is zero or more, the padding zeros number it, plus one, less the count of
significant digits, or none if that is negative; otherwise, they number its magnitude, less one. A Python implementation
of these steps agreed with a Java implementation of the rule on 52,000 generated Float and Decimal literals, with
exponents of up to 100,010 in magnitude, for K of 0, 15, and 30, and for Decimals under 3.1 and 3.2. Every name matched
the patterns above and was a literal for the value it names, and read back as that value. With K of 15, every Float kept
its name and value unless its name needed more than 15 padding zeros (verified on JDKs 8 and 25).

**In Java,** Float's rule in the factory (`FloatCoreInstance.java:29`) counts padding zeros from the precision and scale
of the value without its trailing zeros, rather than by building the plain string. Beyond K it keeps that value, with a
zero appended to a lone digit, so that the Float holds what its name reads back as, and the name is built from the
value's digits and scale. The Decimal name of section 3.2 gains one condition:

```java
int scale = value.scale();
return ((scale < 0) || (scale - value.precision() > K)) ?
       (value.unscaledValue() + "E" + -((long) scale)) :
       value.toPlainString();
```

**Choosing K.** In the sources checked, no name needs more than 15 padding zeros. The Float `0.0000000000000001` in
legend-pure (`assertEqWithinTolerance.pure:76`) needs 15, no Float literal in legend-engine needs more than 14, and no
Decimal literal in either needs more than 2, which `0.000d` needs (`parseDecimal.pure:41`). Nor does any `.pure` file in
either repository hold a plain numeral with more than 15, in code or in a string (all checked on 2026-11-29,
legend-engine at `87300aee9cf`). In legend-engine, the checks cover all 8,402 `.pure` files, not only the 2,957 that
legend-pure compiles (section 1). So any K of 15 or more renames nothing in them. K cannot change later without
renaming, so it is fixed once. One K for both types names `0.0000000000000001` and `0.0000000000000001d` alike. A larger
K renames fewer names in models that were not checked, and a smaller one keeps plain names shorter. Section 10.4 gives a
reason for a K of 323 or more.

**The format.** Element version 1 writes Floats as it writes Decimals (`BaseV1.java:175`), and 3.2's escape works for
them too: given a Float code without the point bit, followed by an empty digit string, released readers throw, as they
do for Decimals (`Value.java:127`). An exponent here may be negative, and the bit `0x04` can mark that. Released readers
ignore the bit, which is why it cannot mark an exponent by itself (section 3.2), but given the escape they throw
whatever it holds (all verified with legend-pure's classes on JDKs 8, 11, 17, 21, and 25). So, as a sketch for the
specification to fix, a value with an exponent is its code without the point bit, plus `0x04` if the exponent is
negative, then `0x80`, and then two digit strings: the digits before the `E`, without the point, for a Float, or the
unscaled integer's digits, for a Decimal, and then the exponent's magnitude. `1.5E-100000` is `B4 80` followed by `15`
and `100000` as digit strings, and 3.2's `1e3d` stays `B8 80 40 31 40 33`. The serializable form gains a Float with an
exponent, beside 3.2's Decimal with an exponent, and both carry the exponent's sign. Under 3.1 and 3.3, the form and the
format gain the Decimal with an exponent as well, which they otherwise do without.

**What else changes.** Every user of a name sees the exponent, as under 3.2, and the values that Floats hold change
beyond K:

- **`.par` archives** carry the exponent with no change.
- **The compiled engine** builds Float literals from names (`JavaPurePrimitiveTypeMapping.java:108`), and Java reads a
  numeral with an exponent as the same `double` as the plain numeral of the same number, so it is unaffected.
- **The interpreted engine's `toString`** writes names (`ToString.java:58`), while the compiled engine writes a Float as
  a `double` without an exponent (`CompiledSupport.java:1394`), so beyond K the two would differ for Floats. So would
  their `print`. For Decimals, both engines' `toString` writes the plain numeral, and their `print` the canonical one
  (section 3.5), so beyond K only `print` of these would change, and alike in both. `toRepresentation` writes a Float as
  its `toString` (`ToRepresentation.java:87`, `CompiledSupport.java:1307`), and a name with an exponent is a Float
  literal, so either way the result reads back as the same Float.
- **The interpreted engine's `format`** hands a Float's name to `FormatTools.appendFloatString` for `%f` and `%.Nf`
  (`Format.java:159` and `:179`), which works on the text around the point. Given an exponent, `%f` writes the name, and
  `%.Nf` gives wrong results or errors: `%.0f` gives `1` both for `1.0e100`, rather than a one followed by 100 zeros,
  and for `1.0e-100`, rather than `0`; and `%.2f` throws for both (verified with `FormatTools`). The compiled engine
  formats the plain string of a `double` (`PureStringFormat.java:136` and `:156`), and is unaffected. `FormatTools`
  already fails on the exponents that its own rounding writes: today both engines format `0.00000001234567` with `%.10f`
  as `1.23E-800000` (`FormatTools.java:222`, verified).
- **The interpreted engine's `toDecimal`** makes a Decimal from a Float's name (`ToDecimal.java:64`, through
  `PrimitiveUtilities.java:106`), so for `1.0e100` it would give (10, -99) rather than an unscaled integer of 102 digits
  at scale 1, and for `1.0e-100`, (10, 101) rather than (1, 100). The first is a negative scale at run time, which 3.1's
  factory would floor and 3.2 would name `10E99`. Both are what the compiled engine gives today, since it makes a
  Decimal from `Double.toString` (`CoreHelper.java:609`).
- **The values that Floats hold** change in the same way: beyond K a Float holds what its name reads back as, so
  `1.0e100` holds (10, -99) and `1.0e-100` holds (10, 101). legend-engine's interpreted `toVariant` writes a Float's
  `BigDecimal` as Jackson writes it (`ToVariant.java:111`), so `1.0e100` would come out as `1.0E+100` rather than its
  plain numeral, and `1.0e-100` as `1.0E-100` rather than `1E-100` (verified with Jackson 2.21.8). Its `toJson` writes
  Floats as `double`s (`ToJson.java:93`), and is unaffected.

No literal or string in the sources checked needs more than 15 padding zeros, so for a K of 15 or more, only values
computed beyond K could show these changes.

**What it gains and what it costs.** Names and files grow with the digits that a value has, not with its magnitude: a
name has at most K padding zeros, and beyond them an exponent. Neither the length of a `String` nor `BigInteger`'s range
then bounds Floats, which only the specification's bounds and `BigDecimal`'s `int` scale do, and a Decimal's scale needs
no bound below the greatest `int` for its name to fit. The costs are one more encoding in element version 1, with a mark
for negative exponents, and the Float with an exponent in the form; a constant, K, fixed for good; the renaming of
Floats and Decimals beyond K, which the sources checked do not have, after the scan that renaming needs; and, beyond K,
new results from the interpreted engine's `toString`, `format`, and `toDecimal`, unless they read plain numerals instead
(section 9, item 6), and new JSON text from legend-engine's `toVariant`.

**The alternative** is to keep plain names and state bounds tight enough to keep them short (section 9, item 3). Any
bound that keeps names to a reasonable length is far tighter than Java's limits, and bounds at those limits allow names
of billions of characters.

## 8. What changes in the plans and the specification

Under 3.2, as chosen:

- **Byte identity, section 5 and Phase 2.** Its need for no negative scales gives way to a Decimal with an exponent in
  the serializable form. The rule renames only Decimals of negative scale, so the scan before renaming looked for
  Decimal literals with exponents, which legend-pure and legend-engine do not have (section 1), and Phase 2's item to
  make Decimals meet decision 14 became the change of section 3.2, with tests. That plan was updated on 2026-12-22, and
  again when the change was merged.
- **Byte identity, F3 and Phase 6.** Sections 3.2 and 6, with the bounds of section 9, item 3, are the rules for the
  names of Float and Decimal instances that a second compiler must follow.
- **Byte identity, Phase 0.** Done on 2026-12-23. The specification has the encoding added to element version 1 (its
  section 6.2). Its statement that `0x80` never begins a digit string in a conforming file (section 3.3) gained this
  exception, and its definition of a Decimal's canonical numeral (section 5.1) gained the exponent, which the digest and
  text encodings follow. The mark in the manifests of the modules that use the encoding would be added there too, if
  wanted.
- **The roadmap.** The Decimal bullet of its item 1 was settled on 2026-12-22, and the merge finished it. The encoding's
  corpus entry, which the roadmap's shared rule 3 asks for, came with the corpus ([#1435]), and the mark falls under its
  shared rules 1 and 5.
- **The versions plan,** if its version records carry the mark: a name for the encoding.

Under 3.1, it would have been instead:

- **Byte identity, section 5 and Phase 2.** Decimals meet decision 14 by the rule of section 3.1. Since it renames
  nothing, the need for a scan before renaming does not arise, and Phase 2's item to make Decimals meet decision 14
  becomes a code fix with tests that can come at once.
- **Byte identity, F3 and Phase 6.** Sections 3.1 and 6, with the bounds of section 9, item 3, are the rules for the
  names of Float and Decimal instances that a second compiler must follow.
- **The roadmap, item 1.** Its Decimal bullet is settled once a rule is chosen.
- **The specification** says nothing about naming until its later revision on rules for compilers, which would state
  sections 3.1 and 6 and the bounds. Its definition of a Decimal's canonical numeral (section 5.1) stays as it is: no
  exponent, no leading zeros apart from a single `0` before the point, and no negative zero.

If section 7's exponents are adopted too, under either rule:

- **Byte identity, section 5 and Phase 2.** Floats still meet decision 14, but those beyond K are renamed, and so are
  Decimals beyond K. The scan before renaming looks for both, though the sources checked have none, so under 3.1 a scan
  is needed after all, and Phase 2 gains the change to Float names, with tests.
- **Byte identity, F3 and Phase 6.** Section 7, with K, joins the rules for names that a second compiler must follow.
- **Byte identity, a later revision of the specification.** The escape for Floats, and the mark for negative exponents
  (its section 6.2). Its definitions of canonical numerals (section 5.1) would gain exponents beyond K, and the digest
  and text encodings would follow them. Under 3.1, the Decimal with an exponent would have come too, and the exception
  that 3.2 brought to section 3.3.
- **The roadmap.** Its item 3 lists them as work for when it is wanted, and they would come with their specification and
  corpus entries, as its shared rule 3 asks.

## 9. Open points

1. **Which rule:** settled on 2026-12-22: 3.2 (section 3.5). Byte identity's decision 11 serves all three, since each
   says which numerals are canonical.
2. **Numerals that are not canonical in files:** settled on 2026-12-18, by the revision of byte identity's decision 11.
   Only canonical numerals conform, as Java writes, and readers need not check. Java's loader builds the canonical value
   from any other (`007.50` loads as `7.50`), so such a file does not survive a round trip from file to graph to file.
   Decision 14 concerns the round trip from graph to file to graph.
3. **Ranges:** settled for Decimals on 2026-12-22, and open for Floats. A Decimal's scale is any signed 32-bit integer,
   and a literal whose scale is outside that range is a compile-time error. So the set of valid literals does not depend
   on the platform or, with the new parser (section 3.2), on the JDK: `BigDecimal` rejects a numeral whose scale is
   outside the range of an `int`, and, before JDK 21, one whose exponent is outside it, even when the scale fits. JDKs
   8, 11, and 17 reject `1e2147483648d`, which JDKs 21 and 25 parse at scale -2,147,483,648 (all verified). What is
   left:
   - **Names near the upper bound.** A plain numeral has at least two more characters than its scale, and a `String`'s
     length is an `int`, so a scale near the greatest `int` has no plain name: `1e-2147483646d` is a valid literal, but
     Java cannot name it, whatever the heap (JDK 25 throws `OutOfMemoryError`, "too large to fit in a String", verified
     with a 64 MB heap). The error comes when the name is first built (`SimpleDecimalCoreInstance.java:42`). Section 7
     would name it `1E-2147483646`.
   - **Long names.** Without section 7's exponents, `1e-100000d` is named by a numeral of 100,002 characters (verified).
     Section 10 discusses what to do about these.
   - **Floats.** `BigDecimal` holds the unscaled integer in a `BigInteger`, whose bit length is an `int`, which bounds
     the magnitudes of Floats, since a Float holds its integer part in full (section 7), as it would have bounded those
     of Decimals under 3.1 and 3.3 (section 4, item 4). The specification should state the bounds of Floats too.
   - **Errors without a source.** Unsigned Decimal literals that are out of range give parser errors with their source
     (`AntlrContextToM3CoreInstance.java:928`), but signed ones in instances, default values, and type variable values,
     and those in units, do not (`:1433`, `:1593`).
4. **The mark in manifests,** open: whether a module that holds a value written with an exponent also marks its
   manifest, so that earlier readers fail before any element loads rather than on first use: with a name in the versions
   plan's version records, if they come first, or otherwise with a metadata version written for those modules only.
   [#1424] writes no mark.
5. **Exponents for long runs of zeros** (section 7), not adopted with 3.2, and open: whether to adopt them, for Floats
   and for Decimals of scale more than zero, and the limit K, which must be at least 15 for nothing in the sources
   checked to be renamed, and which cannot change later without renaming. Without them, only bounds tighter than those
   of item 3 would keep names to a reasonable length. Section 10 recommends leaving this open for now, says what would
   call for a decision, and suggests a K of at least 323.
6. **Readers of names in the engines:** settled for Decimals on 2026-12-22, and open for Floats if section 7 is adopted.
   `toString` writes a Decimal's plain numeral, as the proposal recommended, and `toRepresentation`, `print`, and `id`
   the canonical one (section 3.5). `format`'s `%f` and `%.Nf`, and the interpreted engine's `round`, `floor`, and
   `ceiling`, take a Decimal's plain numeral. Whether `toString` should come to write the canonical numeral can be taken
   up again with what legend-engine writes into SQL. With section 7's exponents, the interpreted engine's natives
   that make a result from a Float's name would see exponents: `toString` (`ToString.java:58`), `format`'s `%f` and
   `%.Nf` (`Format.java:159` and `:179`), and `toDecimal` (`ToDecimal.java:64`, through `PrimitiveUtilities.java:106`).
   `format` would need the plain numeral. For `toDecimal`, reading names would bring the interpreted engine's results
   beyond K, though not below it, to the compiled engine's (section 7). Which results the engines share is for PCT to
   pin.

## 10. Extremely long names, at a future point

This section was added on 2026-12-23, after 3.2 was merged. Nothing needs it now, and nothing else in these plans waits
for it. It says why extremely long names can wait, what keeps a remedy possible, and what one would take.

### 10.1 The problem

With 3.2, the name of a Decimal of negative scale is short however large the number is. Two kinds of names can still be
far longer than the literals that they come from: a Float's, when its magnitude is very large or very small, and a
Decimal's, when its scale is very large. Their length is in the zeros that place the point (section 7), so a literal of
a dozen characters can have a name of any length, up to Java's limits. Measured with legend-pure's classes at
`a58237a8d`, on JDKs 11 and 25:

| Literal | Characters in its name | Bytes in element version 1 | The same bytes, deflated | Time to create and name it |
|---|---|---|---|---|
| `1.0e300` | 303 | 157 | 12 | under 0.001 seconds |
| `1.0e100000` | 100,003 | 50,009 | 78 | 0.13 to 0.17 seconds |
| `1.0e1000000` | 1,000,003 | 500,009 | 513 | 11 to 12 seconds |
| `1.0e-1000000` | 1,000,002 | 500,008 | 512 | about 0.02 seconds or less |
| `1e-1000000d` | 1,000,002 | 500,008 | 512 | about 0.02 seconds or less |
| `1e1000000d` | 9 | 10 | 12 | under 0.001 seconds |

- **Time is the first cost to show.** A Float holds its integer part in full, and `BigDecimal` reads a numeral in time
  that grows with about the square of its significant length. Loading such a Float from a file reads the numeral again,
  so it costs as much each time.
- **Files grow little.** Element version 2, the default, compresses runs of zeros to almost nothing. Only version 1, and
  whatever holds the numeral as text, such as a corpus dump, holds it in full.
- **At the extreme, there is no name.** Java cannot build one of more than about two billion characters, and fails with
  an `OutOfMemoryError` that names no source (section 7, and section 9, item 3).

A name can also be long because its number has many digits. Such a name is about as long as its literal, every digit in
it says something, and no notation would shorten it much. It is like a long String, and so is the name of a long
Integer, whose literal cannot have an exponent. This section leaves those aside.

### 10.2 Why it can wait

- **No source checked comes near it.** No name needs more than 15 padding zeros in a Float, or 2 in a Decimal (section
  7).
- **The compiled engine cannot use such a Float.** It writes a Float literal into Java as its name
  (`JavaPurePrimitiveTypeMapping.java:108`), and `javac` rejects a literal that is too large or too small for a `double`
  (verified on JDKs 11 and 25). The names of the Floats that it accepts need at most 323 padding zeros, as that of
  `4.9e-324` does. Only the interpreted engine can run a model with a longer one.
- **Nothing is lost meanwhile.** A long name is exact, and reads back as the value that it names, as decision 14
  requires.

### 10.3 What keeps a remedy possible

- **The encoding has room.** Readers since [#1424] reject the mark of an exponent after a Float's code, and after a code
  with the bit `0x04` (`BaseV1.java:231` at `a58237a8d`), and earlier readers fail on it whatever follows (section 7).
  So element version 1 can gain section 7's encodings at any time, as it gained 3.2's, without a new version, and no
  released reader would misread them. The specification keeps both codes free for this (its section 6.2).
- **The form, the digest encoding, and the text encoding need nothing new.** Each holds a number as its canonical
  numeral, so only the definition of that numeral would change (the specification's section 5.1).
- **Renaming gets harder with time.** If a value's name changes, so do its element's file and content digest, though its
  source has not changed, and every other compiler has to change with Java's. A file with the old name would still load,
  as the same number, but would no longer conform. All this touches only names longer than the limit chosen, and none is
  known.

### 10.4 Options

- **Leave them.** Only a model with such a literal pays for it.
- **Bound them.** The compiler rejects a literal whose name would need more than a fixed number of padding zeros, with
  an error that gives its source. This is the simplest remedy, and it gives Floats the bounds that section 9's item 3
  asks for. It rejects literals that compile today, so it follows a scan. For Decimals, it would narrow the range of
  scales chosen on 2026-12-22 (section 3.5). Since no name beyond the bound would then exist, exponents could still come
  later without renaming anything.
- **Write exponents beyond K padding zeros,** as section 7 proposes. No number is rejected, and a Float beyond K no
  longer holds its integer part in full, so its cost in time goes too. The price is what section 7 lists: one more
  encoding, and readers of names in the interpreted engine that must expect exponents.
- **Shorten them only in files,** with an encoding for runs of zeros in element version 1. Names, forms, and digests
  would stay as they are. But version 2's compression already does this, and the cost in time would remain. Not worth
  doing.

**The limit.** Section 7 finds that any K of 15 or more renames nothing in the sources checked, but if only extremely
long names are to change, K can be much larger. With a K of 323 or more, every Float whose magnitude a `double` can hold
keeps its name, and with it every result that section 7 says would change. A name would then have at most a few hundred
characters more than its number has digits. The same limit suits a bound.

### 10.5 When to take it up, and what it takes

One of two things would call for it:

- **A model that has such a number,** or that pays for one in time.
- **Rules for compilers** (byte identity's Phase 6). They have to say which Floats a compiler accepts and how each is
  named, and a second implementation then relies on the answer. So this is the time to settle at least the bounds of
  Floats, and the last time that a renaming is Java's concern alone.

Until then, the conformance corpus of byte identity's Phase 3 should have no such numbers, so that it does not fix their
names. Its first version has none: its longest numeral, that of `4.9e-324`, has 327 characters.

The work would be:

1. Choose between a bound and exponents, and choose the limit.
2. Scan existing models for names beyond it. Files show them, since they hold names, and so do sources.
3. Change what Java creates and names (section 7), or what it rejects. For exponents, also change element version 1's
   writer and reader, and the interpreted engine's readers of Float names (section 9, item 6).
4. In the same change, revise the specification's sections 5.1 and 6.2, with test vectors and entries in the corpus (the
   roadmap's shared rule 3).

**Recommended:** leave these names as they are for now. If only the rules for compilers call for a decision, bound
Floats, with the limit above. If a model needs such numbers, write exponents, with a K of at least 323.

[#1423]: https://github.com/finos/legend-pure/pull/1423
[#1424]: https://github.com/finos/legend-pure/pull/1424
[#1428]: https://github.com/finos/legend-pure/pull/1428
[#1435]: https://github.com/finos/legend-pure/pull/1435
