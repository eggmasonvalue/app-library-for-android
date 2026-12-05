# Agents

App Library for Android: automatic, LLM-categorised app folders as native home-screen widgets on Android 17, tested on Pixel 10. Only document what can't be quickly recovered from the code.

## Guardrails

- Don't commit directly to the default branch; work on a branch.
- Keep changes scoped to the task.
- Agree on a design with the owner before writing product code.
- Verify behaviour (on the device where relevant) before documenting a claim.
- Platform claims cite official docs or device evidence, never secondary news sites.

## Read routing

- `context/MAP.md` before changing layout or data flow.
- `context/DECISIONS.md` before changing a recorded tradeoff or the product scope.
- `context/CONVENTIONS.md` while writing code.
- `todo list` at task start; `todo claim <id>` before editing an orchestrated todo.

## Write triggers

- `context/MAP.md`: modules or data flow changed.
- `context/DECISIONS.md`: only for choices that pass the decision-log bar.
- `context/CONVENTIONS.md`: a new repeatable rule.
- `README.md`: user-facing setup or usage changed.

## Decision-log bar

`context/DECISIONS.md` is a curated ADR file, not a worklog. Append only for durable choices about architecture, public behaviour, data shape, dependency ownership or expensive migrations, where a future agent would plausibly choose otherwise without the rationale. Amend or supersede an existing entry before adding a new one.

Excluded: bug fixes, cleanup, dead-code removal, renames, mechanical refactors, one-feature implementation tactics, routine test/lint chores, changelogs, status lists and obvious code behaviour.

## Conventions vs decisions

Conventions are terse imperatives with no rationale. Rationale goes in `context/DECISIONS.md`, and only if it passes the bar.

## Todos and decisions

Todos hold live working context. Before closing a todo, move its rationale into `context/DECISIONS.md` if it passes the bar.

## Definition of done

Code, checks (`spotlessCheck`, `markdownlint-cli2`) and durable docs agree. A choice that passes the decision-log bar but isn't recorded means the task isn't done.
