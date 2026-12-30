---
title: Clean-room policy
description: Source restrictions for the independent Horizon-QA implementation and its contributors.
---

# Clean-room policy

Horizon-QA is an independent implementation for Minecraft 1.7.10, Forge and GT New Horizons. Its API names and annotations draw on public descriptions of modern GameTest so that familiar concepts are easy to recognize.

!!! danger "No decompiled modern Minecraft code"

    Do not consult, decompile or copy modern Minecraft source when working on HQA. Contributions containing proprietary Mojang code will be rejected.

## What contributors can use

- Use public documentation, talks, videos and observations of behavior to understand a feature.
- Write the implementation independently for the 1.7.10, Forge and GTNH environment.
- Explain the observable behavior in [the documentation](documentation.md), Javadoc and focused examples.

If you are unsure whether a source is appropriate, [open an issue](https://github.com/GTNewHorizons/Horizon-QA/issues) before using it. HQA is distributed under the [MIT license](https://github.com/GTNewHorizons/Horizon-QA/blob/master/LICENSE).
