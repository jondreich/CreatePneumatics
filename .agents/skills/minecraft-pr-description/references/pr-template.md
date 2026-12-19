# PR title: Add <feature list>: <short hook>

## What this adds

<One-sentence overview.>

| Block / item | Role |
|---|---|
| **<Block/Item>** | <What it does, how it attaches/connects.> |

## Mechanics / design

- <Player loop in one arrow chain: `A → B → C`>.
- <Core rule + point to the single constants/tuning file.>
- <Crafting/recipe summary pointer to the recipe sheet.>
- Deeper notes: [`docs/<design>.md`](docs/<design>.md).

## Screenshots (<how captured, e.g. superflat demo via HeadlessMc>)

![Overview](https://github.com/<owner>/<repo>/blob/<branch-or-main>/docs/screenshots/01-overview.png?raw=true)
*<What the overview shows.>*

![<Feature>](https://github.com/<owner>/<repo>/blob/<branch-or-main>/docs/screenshots/02-<feature>.png?raw=true)
*<What is visible / what it proves.>*

![Crafting Recipes](https://github.com/<owner>/<repo>/blob/<branch-or-main>/docs/screenshots/05-recipes.png?raw=true)
*Crafting recipes for <blocks> (from `data/<modid>/recipe/`).*

## Tests

`bash scripts/run-gametests.sh` → **<N>/N required tests passed**:
- <Area 1>: <coverage>
- <Area 2>: <coverage>
- <Area 3>: <coverage>

Headless GameTests do not cover client rendering; screenshots cover visual checks.

## Implementation notes / caveats

- <Known limits and design trade-offs.>
- <Review fixes and removed/renamed features.>
- <Compatibility / runtime notes.>
