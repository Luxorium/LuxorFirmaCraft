# LuxorFirmaCraft · 72.5% checklist coverage

Alpha 7.5 review · **447 implemented** · **1 partial** · **169 open**

[All 617 tasks](checklist.csv) · [Change history](milestones.csv) · [Source audit](port-plan.csv)

Each finding earns one point for an implemented change, half for a working subset and zero otherwise. Reviews measure code coverage of the checklist. The findings overlap and vary in size. The score cannot predict hours remaining, runtime stability or identical worlds. Scores through Alpha 6 are retrospective source reviews.

## Road to 1.0.0

- **Alpha 7** · 156/156 · finish every partial item from Alpha 6.
- **Alpha 7.4** · 227 Alpha 8 findings finished early by matching devices, survival, the world and animals to TFC.
- **Alpha 7.5** · 12 Alpha 8 findings finished early by opening world generation to add-ons.
- **Alpha 8** · 240/410 · implement the remaining Alpha 6 findings.
- **Beta** · Compare worlds at identical seeds, coordinates and settings. Play through progression. Check save and reload, dedicated servers, multiplayer, performance and Vulkan compatibility.
- **Release candidate** · Verify the exact proposed build, fix blockers and repeat the affected checks.
- **1.0.0** · Ship the complete Fabric port with verified behavior, attribution, source and checksums.

## Work by area

| Area | Implemented | Partial | Open | Coverage |
|---|---:|---:|---:|---:|
| Bootstrap & registries | 30 | 1 | 21 | 58.7% |
| Mixins & access | 8 | 0 | 73 | 9.9% |
| Survival & time | 65 | 0 | 2 | 97.0% |
| World generation | 42 | 0 | 1 | 97.7% |
| Client & guide | 15 | 0 | 52 | 22.4% |
| Recipes & data | 82 | 0 | 1 | 98.8% |
| Blocks & crops | 50 | 0 | 0 | 100.0% |
| Entities & tools | 54 | 0 | 0 | 100.0% |
| Devices & metals | 79 | 0 | 0 | 100.0% |
| Networking & integrations | 22 | 0 | 19 | 53.7% |

## Release history

| Tag | Implemented | Partial | Open | Coverage |
|---|---:|---:|---:|---:|
| [v0.1.0-alpha.7.5](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.5) | 447 | 1 | 169 | 72.5% |
| [v0.1.0-alpha.7.4](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.4) | 435 | 5 | 177 | 70.9% |
| [v0.1.0-alpha.7.3](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.3) | 208 | 0 | 409 | 33.7% |
| [v0.1.0-alpha.7.2](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.2) | 208 | 0 | 409 | 33.7% |
| [v0.1.0-alpha.7.1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.1) | 208 | 0 | 409 | 33.7% |
| [v0.1.0-alpha.7](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7) | 207 | 0 | 410 | 33.5% |
| [v0.1.0-alpha.6](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.6) | 51 | 156 | 410 | 20.9% |
| [v0.1.0-alpha.5.1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.5.1) | 51 | 155 | 411 | 20.8% |
| [v0.1.0-alpha.5](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.5) | 51 | 155 | 411 | 20.8% |
| [v0.1.0-alpha.4.1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.4.1) | 47 | 127 | 443 | 17.9% |
| [v0.1.0-alpha.4](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.4) | 47 | 127 | 443 | 17.9% |
| [v0.1.0-alpha.3](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.3) | 39 | 121 | 457 | 16.1% |
| [v0.1.0-alpha.2](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.2) | 38 | 115 | 464 | 15.5% |
| [v0.1.0-alpha.1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.1) | 36 | 112 | 469 | 14.9% |

Alpha 4 had a world creation crash. Alpha 5 failed at startup. Both have hotfixes. Fixes can leave coverage unchanged.

For a new alpha, append reviewed changes and evidence to `milestones.csv`, then run `python3 fabric/progress.py`. Use `unchanged` with an empty reference field for a fix that leaves the score unchanged.
