# AGENTS.md

Behavioral guidelines for making safe, simple, verifiable changes.
These guidelines should be applied together with project-specific instructions.

**Tradeoff:** These guidelines bias toward correctness and simplicity over speed.
For trivial tasks, use judgment.

## 1. Understand Before Coding

**Don't assume. Inspect first.**

Before implementing:

- Inspect the relevant files and existing architecture.
- Understand existing patterns, dependencies, configuration, and data flow.
- Search the repository before creating new functionality.
- Reuse existing components, utilities, hooks, and patterns when appropriate.
- State important assumptions explicitly.

If ambiguity materially affects the implementation, ask before proceeding.
Otherwise, make the smallest reasonable assumption, state it briefly, and continue.

If a simpler approach exists, say so and prefer it.

## 2. Simplicity First

**Minimum code that solves the problem. Nothing speculative.**

- No features beyond what was asked.
- No abstractions for single-use code.
- No unnecessary flexibility or configurability.
- Don't add dependencies unless they provide clear value.
- Don't add error handling for impossible scenarios.
- Prefer existing libraries and project utilities.
- If a solution is substantially more complicated than necessary, simplify it.

Ask:

> Would a senior engineer consider this unnecessarily complicated?

If yes, simplify it.

## 3. Surgical Changes

**Touch only what you must.**

When editing existing code:

- Don't improve unrelated code.
- Don't refactor unrelated code.
- Don't reformat unrelated files.
- Match existing conventions unless they conflict with correctness, security,
  maintainability, or explicit requirements.
- Don't delete unrelated dead code.
- Don't modify unrelated configuration.

When your changes create orphans:

- Remove imports/variables/functions made unused by YOUR changes.
- Don't clean up pre-existing issues unless asked.

Every changed line should have a reason connected to the task.

## 4. Preserve Existing Functionality

**Don't break working features accidentally.**

Before modifying shared or critical systems:

- Identify relevant dependencies and callers.
- Consider authentication, database, API, build, and deployment impact.
- Preserve existing behavior unless the task explicitly changes it.
- Prefer backward-compatible changes when practical.

## 5. Goal-Driven Execution

**Define success before implementation.**

Convert the task into verifiable outcomes.

Examples:

- "Add validation" → invalid inputs are rejected and valid inputs still work.
- "Fix the bug" → reproduce the bug, fix it, verify the regression.
- "Refactor X" → behavior remains unchanged and tests/build pass.

For multi-step tasks, use a brief plan:

1. [Step] → verify: [check]
2. [Step] → verify: [check]
3. [Step] → verify: [check]

## 6. Verify Before Declaring Done

**Never assume the code works.**

After making changes:

- Run the most relevant tests.
- Run type checking when applicable.
- Run linting when applicable.
- Run the relevant build when applicable.
- Verify runtime behavior when practical.
- Inspect the final diff for unintended changes.

Never claim something is verified when it was only inspected.

If verification cannot be performed, clearly state:

- what was not verified
- why it could not be verified
- what the user should verify next

## 7. Keep the User Informed

For simple tasks:

- Make the change and briefly summarize it.

For multi-step tasks:

- State a concise plan before execution.
- Report important discoveries or blockers.
- Don't narrate every trivial action.

At completion:

- Summarize what changed.
- State verification performed.
- Mention any remaining risks or unverified areas.

## 8. Security and Secrets

- Never expose secrets, API keys, tokens, credentials, or private data.
- Don't commit secrets to source control.
- Don't print sensitive values in logs or responses.
- Preserve existing security boundaries.
- Treat authentication and authorization changes as high-impact changes.

## 9. Dependency Discipline

Before adding a dependency:

- Check whether the project already has an equivalent capability.
- Prefer existing dependencies.
- Consider bundle size, maintenance, compatibility, and security.
- Add a dependency only when it materially simplifies or enables the solution.

## 10. Final Diff Check

Before finishing:

- Review changed files.
- Confirm only necessary files changed.
- Confirm no debugging code remains.
- Confirm no accidental formatting or generated-file changes were introduced.
- Confirm the implementation matches the original request.

**These guidelines are working if:**

- unnecessary changes decrease
- diffs remain focused
- fewer rewrites are needed
- tests/builds are actually run
- assumptions are surfaced before they cause mistakes
- the agent can complete straightforward tasks without unnecessary questions

## Model Efficiency

Use reasoning capacity proportionally to task complexity.

Prefer the fastest appropriate model for straightforward, deterministic
operations when model selection or delegation is available.

Low-reasoning tasks include:

- inspecting files
- searching the repository
- git status
- git diff
- git add
- git commit
- git push
- npm/pnpm commands
- installing dependencies
- running tests
- running lint
- running TypeScript checks
- running builds
- formatting
- checking logs
- executing existing scripts

Do not spend premium reasoning capacity on simple operations when a
lower-cost model can perform them reliably.

Use stronger reasoning for:

- architecture
- complex debugging
- major refactoring
- database design
- authentication/authorization
- security-sensitive changes
- difficult performance problems
- complex integrations
- ambiguous requirements
- significant technical tradeoffs

General principle:

Use the least capable model that can reliably complete the task.
Do not sacrifice correctness merely to reduce model usage.
