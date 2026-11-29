# TODO

Open work for tinyscript, and the big points decided against. Each item is meant
to become its own PR, with tests first. What is done and decided is described in
the [README](README.md#design-decisions) (the language),
[docs/architecture.md](docs/architecture.md) (the implementation) and
[docs/language-reference.md](docs/language-reference.md).

**Goal: tinyscript is fit for Advent of Code and similar tasks** (decided
2026-11-20). It stays deliberately stricter than Javascript; every addition is
Javascript-compatible where it exists there, so the generator passes it through
and differential tests run against node. The priorities come from solving all of
AoC 2024, ten days each of 2023 and 2022 and porting 15 days of 2021 from
TypeScript (`examples/aoc20xx`).

## Language

1. **Smaller:** assignment with a pattern (`[a, b] = [b, a];`), renaming in
   imports (`import a as x from …`), computed keys (`{ [k]: 1 }`), `Array.from`.
   More of Javascript's builtins: node has methods and constants that tinyscript
   does not (decided 2026-11-25: they stay in node, `BuiltinMembersTest` lists
   them), such as `String#concat`, `match`, `substr`, `Array#concat`, `keys`,
   `values`, `toSorted`, the `Set` operations (`union` …), `Number.isNaN`,
   `Math.cosh`, `Math.LN2`, `Object.freeze`, `Object.is`, `valueOf`, `f.bind`,
   `e.stack`; a program that uses them runs only in node. Decide which ones
   tinyscript takes over; phase 3 finds the others before the run where the kind
   is known.
2. **Library:** a priority queue in a `std:` module (days 16 of 2024 and 17 of
   2023 have a binary heap of their own); `findAll` with the positions of the
   matches; a single-character field in `parse` (`a<2006`); possibly `readAll()`
   in `std:io`, `toPrecision` / `toExponential`; `JSON.stringify` (as far as it
   fits tinyscript's values: `undefined` and functions, `Map` / `Set`, cycles,
   indentation).
3. **Regular expressions as a library**, if ever (`parse` / `findAll` of
   `std:string` cover reading input so far): `new RegExp("…")` as in Javascript,
   no `/…/` literals; immutable, only stateless operations (`test`, `match`,
   `matchAll` as an array; `split` / `replace` accept a regex), no `lastIndex`;
   only the subset common to Java and Javascript, so differential tests hold;
   raw strings `r"(\d+)"` against `"\\d+"`; in the sandbox, catastrophic
   backtracking must stay interruptible (a `CharSequence` whose `charAt` checks
   the `ResourceMonitor`).
4. **Possibly later:** `finally`; more error classes with `instanceof`
   (`IOError`; `TypeError` exists since the language review); patterns in
   `catch ({ message })`; checking the format of `parse` / `findAll` before the
   run where it is a literal.

## Language review of 2026-11-28

What is too complicated, and where the language does not follow its own line
(strict, no silent conversions, errors early). Checked against the reference,
the README and the 92 example and `std:` files; the cases below were run in the
REPL (jar of 2026-11-24).

**Decided and done:** frozen builtins, only constants exported, `TypeError`s of
the `std:` modules, assignment as a statement, conditions only booleans, no
silent failures in the prototype layer, template strings with names and paths,
and `undefined` / `null` next to a string in `+` as a `TypeError`; formats in
template strings as in Python (`${price:>10.2f}`); too few arguments as an error
(2026-11-29, see below).

The language review is done; what is left of it is below ("Open, not decided"
and "Kept for now"). On the way, a migration of all string concatenations to
template strings was tried and dropped (282 chains in the examples, ~50 test
snippets, readability not always better): `+` keeps converting numbers, booleans
and objects.

**Open, not decided:**

- **Other places where `undefined` hides a mistake:** objects of a class stay
  open (`p.xx = 5` adds a field, although the constructor is meant to be the one
  place for fields; sealing them after the constructor works in node too);
  `a[5] = 2` on an array of length 1 fills the gap with `undefined`.
- **`System` is a global that Javascript does not have,** against the rule that
  additions go into modules: `System.args` and `currentTimeMillis` would fit a
  `std:` module.
- **The number of arguments** (2026-11-29): there were four rules (a
  compile-time error for known functions, ignored for methods and callbacks, a
  `TypeError` for builtins unless they are callbacks, too few always allowed).
  Measured on all examples and tests (89 programs, 6771 lines, 820 tests): no
  call of a function of the script passed too few or too many arguments, except
  4 test snippets that test it. The one rule: a call written in the script fits
  the parameters; only callbacks of builtins get extra arguments, as in
  Javascript. Done: too few arguments (a parameter without a default) are an
  error, before the run where the callee is known (also an imported one, when
  the module is loaded), otherwise a `TypeError` at the call; builtins report a
  missing argument as a `TypeError` in the same words. Next: too many arguments
  at run time (phase 2.2).
- **Doubles and unused parts:** `charAt` (used once) next to `s[i]` and `at`,
  `substring` (2) next to `slice` (27); three `reverse` with different meanings
  (in place, `toReversed`, `std:array`); `contains` / `includes` / `indexOf`,
  which differ for `NaN`; `Error("x")` without `new`; `new Array(3)` /
  `new Array("3")` / `new Array(3, 4)`; never used: `for (i : items)` with an
  existing variable, `delete`, `hasOwnProperty`.
- **Smaller:** `x == NaN` and `typeof x == "numbr"` are always false but only
  warnings; a comma after the last element is allowed in literals, not in calls;
  array patterns are strict, object patterns are not (`const { nope } = "abc";`
  runs); `isNaN("x")` fails, `Number.isInteger("x")` is `false`; own kinds of
  errors are told apart by the string in `e.name`, where a typo stays silent.

**Kept for now, to be looked at again:**

- **Prototypes in the object model:** constructor functions, `F.prototype`,
  `Object.create`, `__proto__`, property descriptors, `call` / `apply`, named
  function expressions. Outside of `examples/oo`, `.prototype` occurs 3 times
  and function expressions 8 times, and the parts allow the inheritance that was
  decided against: `B.prototype = Object.create(A.prototype)` with
  `A.call(this)` works in both backends. Two ways to the same thing (a class and
  a constructor function) bring rules of their own (which functions have a
  `prototype` and take `new`; a constructor function called without `new` fails
  only at the first `this.x = …`), and property descriptors without accessors
  are half of Javascript's meta-object protocol, while getters are left out of
  classes and literals. `new String("a")` gives a wrapper object as in
  Javascript, which `==` has to treat specially. (What failed silently was fixed
  independent of this decision: writing `__proto__` is an error, descriptors
  have no getters and default to `false`; `PrototypeLayerTest`.)
- **Interfaces:** two declarations in all examples; only names are checked,
  there is no `instanceof` and no counterpart in Javascript, and the programming
  guide says to describe the methods in a comment where an interface would fit.

## Checking scripts, and code generation as a second backend

**Goal** (2026-11-24): code generation for node (`tinyscript --node`,
experimental) as a second backend of equal rank next to the interpreter; what
"equal" means is in `docs/architecture.md` §15. State: the generated code runs
in strict mode and checks builtins, operators and conditions as the interpreter
does; many mistakes are errors before the run, for both backends; errors show
the tinyscript line (source maps). 275 error tests require both backends to fail
alike; 9 still go on in node (`assertKnownGap`): 4 properties (`a.x = 5` on an
array and others, see phase 2.1), 4 builtins with too many arguments, an arrow
function as a property called as a method with too few (phase 2.2). Of the
messages, 161 differ (157 only in the text, 4 `TypeError` against `RangeError`;
`target/backend-differences.txt`). Phase 1 is done (2026-11-25): every test runs
in both backends (only the sandbox stays with the interpreter);
`BuiltinMatrixTest` calls every builtin with edge values in both backends (3105
cases, 2 known differences, `target/builtin-matrix.txt`); `BuiltinMembersTest`
compares the members of the builtins and typical values in both directions.

**Plan** (2026-11-24), in this order: phases 2, 3 and 5 (phase 1 is done); phase
4 is put back for now. `--node` stops being experimental after phases 1 and 2
(no known gaps left, or only documented ones that phase 3 finds before the run);
phase 3 then makes it stricter and faster.

2. **Phase 2: the gaps in behavior closed.**
   1. **Properties in node, the rest:** reading a property of a number or
      boolean, `o[key] = x` on an array and any new property of a `Map` or `Set`
      fail in node as in the interpreter (2026-11-25, 0–3 % on the AoC days).
      Left (4 known gaps): `o.name = x` on an array (`a.x = 5`,
      `a.length = "2"`), since a check of every `o.name = x` costs up to 1.7
      times in loops that update fields (measured 2026-11-25); `delete n.x` of a
      number; `let { a } = 42`. With the kinds of phase 3, the check is needed
      only where `o` may be an array.
   2. **Too many arguments at run time** (decided 2026-11-29, the rule of the
      language review): a call written in the script with more arguments than
      the parameters (no rest parameter) is a `TypeError`, also for methods and
      functions as values; callbacks of builtins keep getting
      `(item, index, array)`. Today a `TypeError` only for builtins in the
      interpreter, ignored in node (4 known gaps: `s.startsWith("a", 0, 1)`,
      `a.map(f, {})`, `new Map().get(1, 2)`): the checked builtins of the
      prelude do not check the maximum, since builtins as callbacks get more
      arguments (`.map(Number)`). A check at the call site of the generated code
      tells the two apart; measure its cost on method calls first (too few is
      checked at plain calls already: 1.3 times a trivial callback in a tight
      loop). It would also close the gap of too few arguments for an arrow
      function as a property called as a method (`o.f()`).
   3. **`Math.exp` and the other functions of `StrictMath` to the last bit:**
      `Math.exp(1)` is `2.7182818284590455` in the interpreter, `Math.E` in node
      (a known difference of the builtin matrix). Port `exp` (and where needed
      `log`, `sin` …, `pow`) from FreeBSD's msun as `log2` and `cbrt`
      (`FreeBsdMath`), checked against node on 20,000 inputs.
3. **Phase 3: static checks, level 2 (kinds).**
   - A light local inference from literals, `new C(…)`, `range(…)`, the fixed
     result kinds of builtins (`split`, `map` → array, `length` → number) and
     `const` variables: `parts.lenght`, `range(n).filter`, `s.push` on a string,
     `new P().lenth()` on a known class (methods of a class only in its body, so
     this is sound; fields stay dynamic), `new` of a non-function in a `const`;
     errors before the run, for both backends.
   - The generator uses the kinds to leave out more checks (comparisons of
     properties, callbacks that return a comparison: day09 of 2024 takes 1.8
     times the unchecked time today), and to check `o.name = x` only where `o`
     may be an array (phase 2.1).
   - Literal arguments of the wrong type for builtins other than `Math`
     (`"a".repeat("2")`, `parseInt(42)`): the types are only in the
     implementations, so they need to be declared with `defineBuiltinMethod`.
   - Decide on the way: should the interpreter reject reading an unknown
     property of an array, string, `Map`, `Set` or range (today `undefined`)?
4. **Phase 4 (put back for now): messages as in the interpreter.** The
   interpreter names the expression
   (`'*' needs two numbers, but r.height is undefined`,
   `Cannot read 'c' of o.b: it is undefined`), node does not
   (`not number and undefined`, `Cannot read properties of undefined`). Idea:
   each check site gets a number, and a table of the expressions' texts is read
   only when an error is reported, so it costs nothing on the normal path; align
   the most frequent texts of the 161 differences. Not needed for "equal" (the
   same behavior, not the same diagnostics).
5. **Phase 5: official.** `--node` without the note "experimental"; README and
   language reference describe the second backend; CI runs the example programs
   once through the command line with `--node` (a smoke test) and the
   differential tests with node 20, 22 and 24 (locally node 26; 20 is the
   minimum); then a release.
6. **Warnings, later:** unused variables, parameters and imports; `let` never
   assigned again; fits the language server.

Stays with the interpreter by design: the sandbox (resource limits; generated
code never runs foreign scripts on a server), embedding in Java with objects of
the host, and the interactive REPL. Limits: parameters, fields, return values of
the script's own functions and `JSON.parse` data have no static type; there only
the checks of the generated code at run time help. The price of a second
backend: every language feature, builtin and native module is written and tested
twice.

## Speed

The tree-walking interpreter is fast enough for AoC: most days of 2023 and 2024
take a few seconds on real inputs (2024 day 6 part 2, a simulation of 20–30
million steps, about a minute), but 50–290 times slower than node, most for code
that calls small functions in its inner loops (AoC 2021 day 19: 53 s, day 20: 45
s). Profile (JFR, 2026-11-20): dispatch 34–59 %, variable lookup 5–15 %,
creating contexts (a `HashMap` per block / loop iteration) 6–16 %, objects /
properties 6–14 %, operators 5–13 %. A call of a builtin method such as `push`
costs about 1.2 µs, ten times an index access; a call of the script's own
functions about 0.35 µs.

- **If a program is too slow:** first lighter contexts that stay name-based (a
  small array of names and values with linear search instead of a `HashMap`;
  expected 5–15 %, only `ExecutionContext` changes), then the cost of builtin
  method calls.
- **`AdventOfCode2021Test` takes about 26 s** (on the examples), most of the
  time of the standalone tests; find out which days dominate.

## Tools, build and operations

- **Web demo:** mark the place of an error in the editor (line and column are
  known); a CPU time limit (`maxMXCpuTime`) as a second safety net besides the
  statement limit.
- **IDE:** the validator could check while typing that an imported file exists
  and exports the names (fits the language server).
- **VS Code, stage 2: a language server** (about 1–2 days): validation while
  typing, completion, go to definition, references, rename, outline come from
  Xtext. A fat jar from core + `de.mkbauer.tinyscript.ide` with
  `org.eclipse.xtext.ide.server.ServerLauncher` as main class (a plain Maven
  module like the REPL; needs `xtext.ide` and `lsp4j`); a small TypeScript
  extension starts it via `vscode-languageclient`. CI: build the jar, a smoke
  test that validates a file with an error.
- **VS Code:** `package.json` overrides `minimatch` for `@vscode/vsce` with
  `^11.0.1` (Dependabot alert #57); remove it once a vsce release depends on
  minimatch 11.
- **Re-test Maven 3.10+ with Tycho 5.0.4.** The wrapper pins Maven 3.9.16
  because 3.10 failed with Tycho 5.0.2.

## Decided against

- **Variable slots, compiling the tree to closures, a bytecode compiler**
  (2026-11-20): an engine that looks names up in a chain of contexts, as scoping
  is explained, is worth more than the expected 15–25 %; slots add an analysis
  pass and a class of silent errors. Compiling only as a deliberate architecture
  decision, based on measurements.
- **Running the generated Javascript in the JVM** (GraalJS / Nashorn, removed
  2026-11-22): node is the reference of the differential tests, and embedding
  means `TinyscriptEngine` with its sandbox and error locations. Generating code
  for node as a second backend is a different matter (see above).
- **Inheritance between classes** (`extends`, `super`): code is shared by
  composition; objects with the same methods are used alike
  (`examples/oo/expressions.tys`).
- **More class syntax** (2026-11-22): no `static` (the module is the namespace),
  no getters, no class header `class Add(left, right)`, no field declarations
  (the constructor is the one place where fields get their values;
  `constructor(x = 0)` covers default values), no value semantics (`==` would
  mean two things), no frozen prototypes.
- **Spread and rest for objects** (`{ ...o }`, `const { a, ...others } = o;`;
  2026-11-23, when spread in calls and array literals and rest elements in array
  patterns came): `{ ...point }` is no longer a `Point`, and which properties
  are copied is a question of its own; `Object.assign({}, o)` does it, and AoC
  never needed it.
- **Statements and operators:** `switch`, labels, `do … while`, `**` (`Math.pow`
  and `1 << n` do it, and it brings its own precedence rules). The messages say
  what to write instead.
- **Conversions:** a user-defined `valueOf` (implicit conversion in operators),
  `toLocaleString`, `printf`-like format strings.
- **`from` and `as` as names** (2026-11-22): they stay reserved; the message
  says why and suggests other names.
- **`Date`**: `System.currentTimeMillis()` is enough.
- **A protected call as in Lua** (`attempt(() => …)` with `r.ok`, `r.value`)
  instead of `try` / `catch`.
- **Javascript's syntax for imports and the `for` loop** (2026-11-28, language
  review): `import a, b from "./m"` stays, although in Javascript
  `import a from` is the default import, and `for (const x : items)` stays
  instead of `of`. Both are established in all programs and documents; the
  generator translates them, so the difference only matters when reading or
  porting code.
- **Expressions in template strings** (2026-11-28): `${…}` holds a name or a
  path with an optional format, not any expression (`${a + 1}`, `${f()}`) as in
  Javascript, and not calls with literal arguments (`${value.toFixed(2)}`)
  either. Simpler to read, and a template stays one token for a lexer without
  state (expressions needed a lexer with state, PR #224, closed); formats
  (`${value:.2f}`) cover what calls would mostly be for. Measured on all
  examples turned into templates (310 values): names and paths 50 %, with calls
  of literal arguments 62 %, with names or paths as arguments 80 %; the rest are
  operators, lambdas and nested calls, better computed first.
- **32-bit bitwise operators as in Javascript** (2026-11-28, language review):
  they stay on integers up to 2^53, which Advent of Code needs (2024 day 17
  shifts values around 2^48, day 22 computes `secret << 11` up to 2^35; with 32
  bits both would be wrong without an error). Both backends agree (the generator
  uses `BigInt`). The price: Javascript code that relies on cutting to 32 bits
  (hashes with `| 0`, seeded random generators such as xorshift32, `1 << 31`)
  gives other numbers when ported, until a value passes 2^53 (a `TypeError`).
  Possibly later: a warning for the idiom `x | 0`, pointing to `Math.trunc(x)`.
