# Decimals in the compiled graph: a proposal

Status: proposal, 2026-11-28. It offers the rule that the [roadmap](2026-10-16-pelt-serialization-roadmap.md)'s
item 1 calls for, chosen outside the serialization plans, to meet the
[byte-identity plan](2026-10-15-pelt-byte-identity.md)'s decision 14 for Decimals. Related: that plan's
[section 5](2026-10-15-pelt-byte-identity.md#5-other-details-a-specification-has-to-pin-down) and
[F3](2026-10-15-pelt-byte-identity.md#f3-graph-to-content-rules-for-a-second-compiler), and section 5.1 of the draft
specification, `docs/reference/pelt-format.md`.

## Summary

Decision 14 requires each Float and Decimal in the compiled graph to hold exactly the value its name writes, so that
its file reads back with nothing lost. Decimals with a negative scale break it, and only they do. This proposal
meets it by fixing which values a Decimal may hold, not by renaming Decimals:

- **A Decimal is a numeral.** In the compiled graph, a Decimal has a sign, an unscaled integer, and a scale of zero
  or more, the number of digits after its point. Its name writes exactly those, with no exponent. The rule is stated
  on numerals, so it depends on no platform's decimal type. Java keeps `BigDecimal` to hold the value.
- **Negative scales become zero.** The compiler's factory, beside Float's rule, gives a Decimal of negative scale
  the same number at scale 0: `1e3d` holds `1000`, the name it already has.
- **Nothing that serialization writes changes.** No name changes, so no file, digest, or corpus entry does, and no
  scan is needed. A graph compiled from source comes to hold what a graph loaded from files, and the compiled
  engine's literals, already hold.

The alternative, a number-only rule like Float's, also meets decision 14. It is not recommended: it renames every
Decimal written with a trailing zero, changes their files, and drops a scale that sources write and Pure exposes.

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
of digits after its point less its exponent, which is negative for `1e3d`. And any other `BigDecimal` given to the
factory may have a negative scale: `BigDecimal.valueOf(10000000.0)` is `1.0E+7`, of scale -6.

So today a model's `1e3d` holds `1E+3` only when it is compiled from source. A graph loaded from files builds it from
its name, and so does the compiled engine (`JavaPurePrimitiveTypeMapping.java:112`); both hold `1000`. The same
model differs according to how its graph was built.

## 2. What platform independence asks of a solution

- **State values and names on numerals.** What a Decimal holds and how it is named must be defined on digit
  strings, with test vectors, not by `BigDecimal`'s methods (`toPlainString`, `stripTrailingZeros`, `setScale`) or
  its comparisons (`equals` tells `7.5` from `7.50`; `compareTo` does not). A second compiler then needs no decimal
  arithmetic to name a literal: the rules below are operations on digit strings.
- **Hold only values that decimal types commonly hold.** An integer of any size with a scale of zero or more is the
  usual model: SQL's `DECIMAL(p, s)` has a scale from 0 to p, and C#'s `decimal` from 0 to 28. A negative scale, a
  coefficient with a positive exponent, belongs to some types only, such as `BigDecimal`, Python's `decimal`, and
  IEEE 754's decimal formats. The last two also keep a negative zero, which a second implementation built on them
  would have to drop, as `BigDecimal` does.
- **Keep Java's carrier.** Java can go on holding Decimals in `BigDecimal`, as the public `DecimalCoreInstance` API
  does, provided the factory admits only the `BigDecimal`s that the rule allows. Platform independence is a
  property of the rule, not of the class that holds the value.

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
literals change what the graph holds.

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

### 3.2 A Decimal is a number (not recommended)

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

Choosing 3.1 now does not rule out 3.2 later. If Pure comes to define Decimals as numbers, 3.2 can follow, with its
own scan, and a corpus update for the names it changes.

### 3.3 Other ways considered

| Way | Why not |
|---|---|
| An exponent in files: a new element version whose numerals may carry one, so that `1E+3` reads back | It needs a new version, which earlier readers reject. It keeps values that common decimal types cannot hold (section 2), tying the graph to `BigDecimal`'s model. |
| Canonicalizing when writing or loading, not in the compiler | The graph compiled from source still holds `1E+3`, so its file still does not read back as the graph. That is the bug itself. |
| Fidelity up to numeric equality, counting `1E+3` and `1000` as the same | The same: the two graphs still differ, for example in the interpreted engine's text and computed scales. |
| A compile-time error for literals whose scale would be negative | It rejects valid Pure such as `1e3d`, and it does not cover Decimals created in other ways. |

## 4. Float in the same terms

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

These are the names that `canonicalizeBigDecimal` gives (verified on JDK 25).

## 5. What would change in the plans and the specification

- **Byte identity, section 5 and Phase 2.** Decimals meet decision 14 by the rule of section 3.1. Since it renames
  nothing, the need for a scan before renaming does not arise, and Phase 2's item to make Decimals meet decision 14
  becomes a code fix with tests that can come at once.
- **Byte identity, F3 and Phase 6.** Sections 3.1 and 4 are the rules for the names of Float and Decimal instances
  that a second compiler must follow.
- **The roadmap, item 1.** Its Decimal bullet is settled once a rule is chosen.
- **The specification** says nothing about naming until its later revision on rules for compilers, which would state
  sections 3.1 and 4. Its note on what Java's compiler writes (section 5.1) stays true: no exponent, no leading zeros
  apart from a single `0` before the point, and no negative zero.

## 6. Open points

1. **Which rule:** 3.1 (recommended) or 3.2.
2. **Numerals that are not canonical in files.** The specification lets a file hold any numeral, and Java's loader
   builds the canonical value from it (`007.50` loads as `7.50`), so such a file does not survive a round trip from
   file to graph to file. Decision 14 concerns the round trip from graph to file to graph, which holds. Recommended:
   the rules for compilers require canonical numerals, as Java writes, and readers accept any numeral.
3. **Very long numerals.** A literal's exponent has no bound in the grammar, and a numeral has no exponent, so
   `1e100000d` is named by a numeral of 100,001 characters, today and under either rule (verified). Java's own
   limits then decide which literals can be compiled and written: `BigDecimal` rejects a literal whose scale is
   outside the range of a 32-bit integer, and naming `1e2000000000d` runs out of memory (verified with a 512 MB
   heap). Under 3.1, creating that Decimal fails instead, since `BigInteger` cannot hold the number. A bound on
   exponents in Decimal and Float literals, as a compile-time error, would make the set of valid literals
   independent of platform. Fidelity does not need it.
