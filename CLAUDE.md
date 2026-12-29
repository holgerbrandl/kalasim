# kalasim — development guidelines

kalasim is a Kotlin/JVM, process-oriented discrete-event simulation library. Preserve its compact, statically typed modeling DSL. Favor clarity for simulation practitioners over framework boilerplate.

## Repository map

- Core: `src/main/kotlin/org/kalasim/`
- Tests: `src/test/kotlin/org/kalasim/test/`
- Examples: `src/test/kotlin/org/kalasim/examples/` (focused API examples in `api/`)
- User guide: `docs/userguide/docs/`; MkDocs configuration: `docs/userguide/mkdocs.yml`
- Use `build.gradle.kts` and `settings.gradle.kts` as the authority for versions and modules.

## Tools: native editing, IntelliJ MCP, shell

- Use native Read, Edit, Write, Glob and Grep (or equivalent) for file operations. Prefer targeted edits; never generate entire files through shell commands when native editing is available.
- IntelliJ MCP is an alternative to filesystem and shell tools, and the preferred option for semantic Kotlin/Java operations when connected. Use exposed IDE tools for symbol resolution, usages, call hierarchy, diagnostics, project structure and native refactorings. Prefer semantic rename over textual replacement. IDE file read/edit tools are also suitable alternatives to native file tools.
- To connect: IntelliJ Settings → AI → MCP Server (Tools → MCP Server in older versions); enable the server, auto-configure Claude Code and restart the client. Check `/mcp` and exposed tools. See https://www.jetbrains.com/help/idea/mcp-server.html. Discover available capabilities rather than assuming specific tools or unrestricted PSI access. Use LSP or native file tools if MCP is unavailable.
- Reserve shell for Gradle, Git, running examples, site builds and checks without a suitable structured tool. Avoid long compound commands, shell-based file rewrites and blind retries. On Windows, respect the actual shell, encoding and line endings.

## Kotlin and engine conventions

- Match neighboring code; avoid formatting churn. Prefer `val`, inferred local types, expression bodies, named arguments for ambiguous values and small domain-specific extensions. Use explicit public types where helpful.
- Keep the DSL idiomatic: `createSimulation { ... }`, `override fun process() = sequence { ... }`, `dependency { ... }`, `get<T>()`, and scoped `request(resource) { ... }`.
- Prefer explicit `kotlin.time.Duration` units (`5.minutes`, `2.hours`) and existing `SimTime` abstractions. Preserve time units, rounding and simulation-time semantics; never substitute wall-clock sleeps or coroutine delays for simulation interactions.
- Reuse existing entities, Koin/environment scoping, monitors, distributions and event types. Avoid speculative abstractions. Preserve environment-owned randomness and precision tolerances.
- Protect lifecycle transitions, scheduling order, priorities, interrupts, resource accounting, request/wait queues, sequence suspension and event emission. Trace affected callers and tests before changing these contracts.
- Preserve public signatures, defaults, named-argument compatibility and observable behavior unless an API change is requested. Use `require` for caller preconditions and existing state checks for invariants.
- Comments explain intent and non-obvious constraints, not syntax. Public KDoc describes behavior, units, defaults, restrictions and exceptions where relevant.

## Tests

- Follow JUnit Jupiter + Kotest: descriptive backtick names, `createTestSimulation { ... }`, `shouldBe`, `shouldThrow<...>`.
- Reproduce defects with focused deterministic models. Assert observable state, time, resource quantities or events; test boundary conditions and invalid states. Avoid wall-clock sleeps and uncontrolled randomness.
- Use the Gradle wrapper: `./gradlew :compileKotlin`, `./gradlew :test --tests 'org.kalasim.test.ComponentTests'`, `./gradlew :test` (use `gradlew.bat` on Windows PowerShell with the appropriate relative path). Select tests by change scope; run broader tests for engine changes.
- Do not weaken assertions, disable tests or add broad suppressions to obtain a green build.

## Documentation style

- Use direct, approachable English and lowercase `kalasim` branding. Start with the modeling problem, explain the concept, show a minimal example, then cover behavior, parameters and edge cases.
- Prefer short paragraphs, precise API identifiers in backticks and domain terminology. Use tables for structured contracts, bullets for conditions, and admonitions for important caveats. Avoid marketing language, repetition, excessive bolding and needless headings.
- Preserve headings/anchors, relative links, includes, images, attribution and MkDocs Material syntax. If headings change, update inbound links. Preserve technical meaning and information density during readability edits.
- When implementation, tests, KDoc and guide disagree, report the discrepancy and verify the actual contract; do not silently change engine behavior in a documentation task.

## Documentation examples

- Prefer small, runnable Kotlin models with meaningful names (`Customer`, `Clerk`, `Machine`), explicit durations, scoped resource requests, existing DI idioms and a finite run horizon. Explain observable simulation behavior, not obvious Kotlin syntax.
- Reuse existing examples. Store substantial examples in `src/test/kotlin/org/kalasim/examples/`; follow neighboring `.kt` or `.kts` conventions. Keep only short explanatory fragments inline.
- Include canonical examples through the existing MkDocs `markdown_include` mechanism rather than duplicating code:

````markdown
```kotlin
//{!api/Car.kts!}
```
````

- Check imports, initialization, API compatibility and include paths. Compile test sources and execute affected examples where practical. Generate actual logs, plots and numerical output; never invent results.
- Validate links, anchors, fences, tables and admonitions. Run `mkdocs build` when dependencies are available (see below).

## Local documentation site

Run MkDocs from `docs/userguide/`; the `markdown_include` base path is relative to the working directory, so code includes break elsewhere.

```bash
cd docs/userguide
mkdocs serve   # live-reload preview at http://127.0.0.1:8000
mkdocs build   # static site in docs/userguide/site/ (git-ignored)
```

- `mkdocs serve` blocks until stopped; run it in the background and stop it when done. Use `-a 127.0.0.1:<port>` if port 8000 is taken.
- Broken relative links and anchors are reported in the build output, often only at `INFO` level; check for new messages on the pages you edited.
- Several example pages (e.g. `atm_queue.md`) are generated from Jupyter notebooks. See `docs/userguide/docs_howto.md` for the `nbconvert` commands.

## Workflow

Inspect relevant code, tests, docs and Git diff before editing. Preserve unrelated changes. Plan complex changes; implement the smallest coherent fix; check IDE diagnostics where available and run targeted verification. Report actual checks and unresolved issues. Never commit, push or discard changes without approval.
