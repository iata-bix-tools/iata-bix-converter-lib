# Contributing

## Setup
- JDK 21+ and Maven 3.9+.
- `mvn test` must pass before you open a pull request.

## Workflow
1. Branch from `main`; never push directly to `main`.
2. Make focused changes and add or update tests under `src/test/java` for any behavior change.
3. Run `mvn test` and, if you touched the CLI, try it with `samples/bsm.txt` (see README).
4. Commit with a conventional prefix and no scope, for example `feat: add BTM profile` or
   `fix: reject empty composite part`. Allowed prefixes: `feat`, `fix`, `docs`, `test`,
   `refactor`, `chore`.
5. Open a pull request whose title uses the same prefix, and describe what changed and how you
   tested it.

## Code guidelines
- Java 21, Google Java Style: 2-space indent, 100-character lines, braces on all control statements.
- Keep conversion behavior declarative: add mappings in YAML profiles under
  `src/main/resources/config/` and register them in `registry.yaml` rather than changing the engine.
- Never log or echo raw baggage messages or converted payloads; issues carry stable codes
  (`IssueCode`) and diagnostic-only messages.
- Do not commit secrets, credentials or generated output (`target/`).

## Adding a message type or profile
1. Add the profile YAML and reference a bundled schema in `schemaRef`.
2. Declare it, and its default per target format, in `registry.yaml`.
3. Add tests covering a valid message, a missing required segment and a schema-valid result.
4. Update the "Known gaps" section of the README if coverage changes.
