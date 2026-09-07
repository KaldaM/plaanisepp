# Plaanisepp agent instructions

## Scope and implementation

- Read only the files needed for the current task.
- Make the smallest change that fully satisfies the request.
- Follow existing project patterns and reuse existing dependencies.
- Do not perform unrelated refactors, formatting, or cleanup.
- Preserve user changes already present in the working tree.
- Make reasonable assumptions when they are low-risk; ask only when a choice would materially change the result.

## Model and subagent usage

- Complete small and medium tasks directly with one agent.
- Use subagents only for independent work that can run in parallel and is likely to save time or improve quality.
- Do not delegate overlapping work or let multiple agents edit the same files.
- Give each subagent a narrow objective, relevant file scope, acceptance criteria, and verification command.
- Prefer Luna for focused discovery, mechanical edits, documentation, and isolated tests.
- Prefer Terra for normal implementation and debugging.
- Reserve Sol for architecture, ambiguous failures, risky changes, or final review when the extra capability is justified.
- Do not ask a stronger model to repeat analysis already completed successfully by another agent.

## Verification

- This is a Java 25 multi-module Gradle project. Use the checked-in Gradle wrapper.
- Start with the narrowest relevant test, for example `./gradlew :planner-core:test` or `./gradlew :planner-gui:test`.
- Run `./gradlew test` when a change crosses modules or broader regression coverage is warranted.
- Add or change tests when they meaningfully protect behavior, especially for bug fixes and non-trivial logic.
- Do not repeatedly run unchanged checks. Broaden verification only after failures, further edits, or for high-risk changes.
- Stop when the requested behavior is implemented and the relevant checks pass.

## Communication

- Keep progress updates and final summaries concise.
- In the final response, state what changed, which verification ran, and any unresolved risk.
