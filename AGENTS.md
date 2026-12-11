# Development conventions

## Java readability and line breaks

- Prefer generous blank lines to visually separate logical steps within methods. Separate input validation, local value preparation, account or object population, condition checks, IO, result processing, and returns.
- Separate a local declaration from the following control-flow block, and separate independent `if` blocks with a blank line.
- In longer `for`, `while`, `try`, and `catch` blocks, leave a blank line after the opening brace and separate the inner logical steps. Keep short guard clauses compact when appropriate.
- Keep closely related statements together, such as consecutive setters populating the same object. Do not insert blank lines mechanically between every statement.
- Wrap long or nested method calls and exception messages across multiple lines, following the surrounding indentation, even when a single line would technically fit.
- Preserve the user's deliberate line breaks when editing existing code; do not compact or reformat unrelated code.

## Java instance member access

- Qualify instance field reads and writes with `this`, including `final` instance fields (for example, `this.client`, `this.currencies`, and `return this.accountOperations;`).
- Qualify instance method calls with `this` where applicable.
- Do not use `this` for static members, local variables, or parameters. In constructors, use `this` to distinguish assigned fields from incoming parameters; use the assigned field for subsequent member access when appropriate.
- In record compact constructors, validate and normalize constructor parameters directly because the instance fields are assigned after the constructor body.
- This rule includes final instance fields and supersedes any earlier instruction to omit `this` merely because a field is final.

## Modular implementation

- Prefer small, focused classes, methods, and stored procedures over large action dispatchers.
- Give each database action its own named procedure and keep its transaction boundary explicit.
- Extract shared validation, locking, and persistence steps into focused helpers; helpers must not commit or start nested transactions.
- Favor clear action-specific parameters and call sites over generic action strings with many unused arguments.
- Preserve existing Flyway migration history; use additive migrations when replacing deployed procedures.

## Wallet MySQL engine development migrations

- The wallet MySQL engine is still in development, and its database can be removed and recreated.
- Keep the latest table definitions in `V1_1__init_tables.sql`; add new tables and edit existing `CREATE TABLE` definitions there instead of adding `ALTER TABLE` migrations.
- Keep `sp_create_wallet` in `V1_2__sp_create_wallet.sql` and edit that file when the procedure changes instead of creating another version.
- This development convention overrides the migration-history rule above for the wallet MySQL engine until it is deployed.
