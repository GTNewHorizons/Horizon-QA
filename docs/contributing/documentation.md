---
title: Writing documentation
description: Decide where a change belongs, write reproducible examples and verify the MkDocs site and AI index.
---

# Writing documentation

Edit `docs/` and the navigation in `mkdocs.yml`. MkDocs generates `site/`. The repository README introduces HQA, and `tools/README.md` travels inside the downloadable ZIP, so its commands must work without the HQA checkout.

## Choose a page by reader need

Use the [Diátaxis framework](https://diataxis.fr/) to decide what the reader is trying to do. Each section has a different job.

| Reader’s question | Location | Include |
|---|---|---|
| Can I get one test to pass? | [Get started](../getting-started/index.md) | A guided exercise, all required files and a visible result |
| How do I test this behavior? | [Guides](../guide/index.md) | Prerequisites, actions, checks and recovery for one task |
| Why does it behave this way? | [Learn](../concepts/index.md) | A concrete scenario, causal explanation and limitations |
| Which value or method do I need? | [Reference](../reference/index.md) | Exact names, types, defaults, valid values, effects and failure cases |

Give each contract one home. Link to it from other pages. For example, the CI guide shows how to select cases, while the [report reference](../reference/reports.md) defines what their statuses mean.

## Write for someone following along

Use the [Google developer guide to procedures](https://developers.google.com/style/procedures) and [code samples](https://developers.google.com/style/code-samples) for details.

1. State the task and the expected result in the opening paragraph. Include a descriptive page title and a short `description` in the Markdown front matter.
2. Say where to work. Distinguish the HQA checkout from a consumer project, the game JVM from Gradle, and integrated clients from dedicated servers.
3. Put prerequisites and warnings before the action they affect. Number steps when order matters. Explain placeholders before a command and keep shell prompts out of copyable blocks.
4. Use a complete class with imports and fixtures for a tutorial. For a method or fragment, identify the surrounding holder, labels and any mod-specific functions the reader must provide. Link the nearest [runnable example](examples-mod.md).
5. Show how to recognize success and diagnose the first likely failure. Verify sample IDs, expected values, file names and status fields against the same run.

## Keep the site and Markdown usable

- Add each new page to `mkdocs.yml` and link it from the relevant section index. Use descriptive relative `.md` links. Preserve existing published paths and frequently linked headings when moving material.
- Give a complete code sample a filename with `title="StructureTests.java"`. Use `hl_lines` to connect a few lines to the explanation. Keep commands copyable and test each shell variant. Use the same `Bash` and `PowerShell` tab labels throughout a tutorial so the reader’s choice carries across pages.
- Keep essential instructions in text, including the point of any diagram. Give Mermaid diagrams an accessible title and description.
- Check [the AI assistant guide](../guide/ai-assistants.md) when a workflow changes. The [Markdown index](../llms.txt) follows the [llms.txt proposal](https://llmstxt.org/). Its links target raw Markdown on `master`. When adding or moving a key page, verify its repository path and update the index.
- Update Javadoc, the relevant reference and the example together for public API changes. The site and generated API are published from `master`. Identify version-specific behavior explicitly.

## Build and review

Use Python 3.13 to match the documentation workflow. From the repository root, create a virtual environment outside the checkout. These commands use a POSIX shell.

```bash
python3.13 -m venv "$HOME/.venvs/horizon-qa-docs"
. "$HOME/.venvs/horizon-qa-docs/bin/activate"
python -m pip install --only-binary=:all: --require-hashes -r requirements.txt
mkdocs build --strict
```

Run `mkdocs serve` to preview locally at `http://127.0.0.1:8000`. Follow the path from the homepage to the changed task. Try searching for a method or property by name. Check commands, tables and diagrams on a narrow screen and in both color schemes. Then read the source Markdown without the theme. Strict mode checks links and navigation. It cannot confirm that a Java snippet compiles, that a selector matches the intended case or that a user can reproduce the result. Test those steps in the documented runtime.
