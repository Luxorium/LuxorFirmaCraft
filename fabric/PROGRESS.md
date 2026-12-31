# LuxorFirmaCraft · 20.9% checklist coverage

Alpha 6 review · **51 implemented** · **156 partial** · **410 open**

[All 617 tasks](checklist.csv) · [Change history](milestones.csv) · [Source audit](port-plan.csv)

Each finding earns one point for an implemented change, half for a working subset and zero otherwise. Reviews measure code coverage of the checklist. The findings overlap and vary in size. The score cannot predict hours remaining, runtime stability or identical worlds. Scores through Alpha 6 are retrospective source reviews.

## Road to 1.0.0

- **Alpha 7** · 0/156 · finish every partial item from Alpha 6.
- **Alpha 8** · 0/410 · implement the remaining Alpha 6 findings.
- **Beta** · Compare worlds at identical seeds, coordinates and settings. Play through progression. Check save and reload, dedicated servers, multiplayer, performance and Vulkan compatibility.
- **Release candidate** · Verify the exact proposed build, fix blockers and repeat the affected checks.
- **1.0.0** · Ship the complete Fabric port with verified behavior, attribution, source and checksums.

## Work by area

| Area | Implemented | Partial | Open | Coverage |
|---|---:|---:|---:|---:|
| Bootstrap & registries | 4 | 20 | 28 | 26.9% |
| Mixins & access | 5 | 3 | 73 | 8.0% |
| Survival & time | 2 | 9 | 56 | 9.7% |
| World generation | 5 | 25 | 13 | 40.7% |
| Client & guide | 2 | 13 | 52 | 12.7% |
| Recipes & data | 18 | 22 | 43 | 34.9% |
| Blocks & crops | 1 | 23 | 26 | 25.0% |
| Entities & tools | 2 | 7 | 45 | 10.2% |
| Devices & metals | 6 | 19 | 54 | 19.6% |
| Networking & integrations | 6 | 15 | 20 | 32.9% |

## Release history

| Tag | Implemented | Partial | Open | Coverage |
|---|---:|---:|---:|---:|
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
