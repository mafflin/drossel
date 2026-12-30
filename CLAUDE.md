# Coding rules

They apply to the app, the camera module and the tests. Code is written for a person who sees it for
the first time. If a rule makes code harder to read, say so instead of working around it.

Based on the [Kotlin conventions](https://kotlinlang.org/docs/coding-conventions.html) and the
[Android style guide](https://developer.android.com/kotlin/style-guide). This file wins if they differ.

## Files and classes

- A file has one theme and at most 300 lines. Its name says what's inside, never `Utils` or `Helpers`.
- A class has one responsibility that fits in a sentence without "and". Otherwise split it.
- A class has at most 5 mutable properties. State that changes together becomes its own class.
- Order in a class: properties and `init`, public functions, private functions, companion object.
  A function comes before the helpers it calls. Overloads stay together.
- Everything is `private` unless used elsewhere. The camera module declares visibility and
  public types explicitly.

## Functions

- At most 40 lines, not counting blank lines and comments. This includes composables.
- A function does one thing, at one level of detail: it either calls named steps or does the work.
- If a part of it needs explaining, it becomes a function with a name.
- At most 6 parameters, 8 for composables. Group related ones in a class, such as timeouts.
- Name the arguments for booleans, numbers, `null`, and neighbours of the same type.
- A loop body has at most 10 lines. Longer ones call named steps.
- No `if`, `when` or `try` inside another one. Return early or extract a function.
  The only exceptions:
  - a one-line exit in a loop: `if (isDone) return`
  - a one-line choice between two values: `if (enabled) 1f else DISABLED_ALPHA`
  - a one-line cleanup in `finally`: `if (!isComplete) delete(file)`
- No multi-line lambdas inside multi-line lambdas, except in composable layouts.
- Use an expression body only for one short expression, one `when`, one layout or one test wrapper
  such as `runBlocking`. Other logic gets a block body.

## Names

- Every name says what the value holds, including lambda parameters. No placeholders like `it`, `item`
  or `old` where something more specific fits: `photos.filter { photo -> photo.isRaw }`.
- Classes and composables are nouns. Functions that change something are verbs: `savePhotos`.
  Functions that only return a value may be nouns: `timeLeft`, `isoText`.
- A function's name reveals its side effects. `find…` and `is…` change nothing.
- Booleans read as a statement: `isLoading`, `hasPhotos`, `canShoot`.
- Different things have different names. Overloads do the same with other input.
- No abbreviations, and no vague words like `Manager`, `data`, `info`, `handle` or `process`.
- Tests are sentences in backticks: `` `keeps saved photos after a lost connection` ``.

## Values and types

- No magic numbers or strings. Each gets a constant whose name explains it: `DISABLED_ALPHA`, not `0.4f`.
  Obvious ones like `0`, `1f` or `size / 2` can stay, and so can simple spacings like `padding(8.dp)`.
- Constants are `UPPER_SNAKE_CASE`, at the top of the file that uses them.
- Text that users see is in `strings.xml`.
- `val` and read-only collections by default. Mutable state is private.
- Related options are an enum or sealed type, not several booleans or nullables.
- `null` has one obvious meaning. No `!!` outside tests; use an early return or `checkNotNull` with a
  message.
- No `Pair` or `Triple` as a return type. Declare a small class.

## Readability

- One step per line. Split dense or chained expressions into named values.
- An `if`/`else` that doesn't fit on one line gets braces. Use `when` for three or more cases.
- A condition with more than two parts gets a name.
- At most one scope function (`let`, `run`, `apply`…) per expression, never nested.
- Blank lines separate the steps of a function.

## Compose

- A composable either holds state or draws. Screens pass values down and events up.
- Decisions and calculations are in plain functions or state classes, not between the layout.
- No composables in local variables. Declare a private composable.
- More than two effects or remembered values in a composable become a `remember…State` function.
- `modifier` is the first optional parameter.

## Coroutines and errors

- Every coroutine has a scope that ends it. No `GlobalScope`.
- Keep `try` blocks small, and catch only exceptions you can handle. Never swallow
  `CancellationException`.
- An empty `catch` says why it's safe.

## Tests

- A test checks one behavior, in three blocks: prepare, act, check.
- Repeated setup becomes a named helper.
- Wait for a condition, not for a fixed time, unless the test is about time passing.

## Comments and docs

- A comment says why, not what. Leave it out if the code already says it.
- Before commenting on a confusing name or block, rename or extract it.
- KDoc is for what the name can't say: limits, units, camera quirks. No `@param` or `@return`.
- Keep comments and docs short, without history or side information.
- `docs/mockup/index.html` is the only mockup. It shows every screen and matches the app.

## Changing code

- Code you touch follows these rules afterwards. Refactoring doesn't change behavior.
- Never raise a limit, suppress a warning or add a baseline to get a check to pass.
- In `android/`, run `./gradlew spotlessCheck detekt` and the tests before saying it's done.
