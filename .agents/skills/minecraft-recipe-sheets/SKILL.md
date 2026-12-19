---
name: minecraft-recipe-sheets
description: Generate uniform Minecraft crafting-recipe infographic sheets from recipe JSONs using real item/block model renders, Minecraft-style slots, and the vanilla bitmap font. Use when adding or changing recipes, refreshing PR assets, or creating recipe images for docs.
---

# Minecraft recipe sheets

Never hand-draw item icons if the real model can be rendered. This skill ships a generator that reads `data/<modid>/recipe/*.json`, resolves real item/block models and textures from the mod + Create + vanilla resource jars, renders isometric icons, and lays out a consistent recipe sheet.

## Quick start

```bash
python3 .agents/skills/minecraft-recipe-sheets/scripts/generate_recipe_sheet.py \
  --mod-id create_pneumatics \
  --output docs/screenshots/05-recipes.png
```

Options: `--recipe-dir <dir>` (default `src/main/resources/data/<modid>/recipe`), `--title`, `--subtitle`. Requirements: Python 3 + Pillow. The script auto-detects the mod's `src/main/resources`, the Create slim jar in the Gradle cache, and the ModDevGradle vanilla resource jar (`build/moddev/artifacts/neoforge-*-client-extra-aka-minecraft-resources.jar`). If those paths move, adjust `default_roots()` in the script.

## What the generator does (keep it this way)

- **Reads the real recipe JSONs**: only `minecraft:crafting_shaped`; patterns, keys, result counts, and ingredients come straight from the data files. Recipes with the same result (e.g. horizontal + vertical pipe) are grouped into one card.
- **Resolves ingredients**: `item` keys resolve to their real item models; `tag` keys resolve from `data/*/tags/item/*.json` with built-in fallbacks (`c:plates/brass` → `create:brass_sheet`, `c:ingots/brass` → `create:brass_ingot`, `c:glass_blocks/colorless` → `minecraft:glass`). Add fallbacks in `resolve_tag()` if a new tag is ambiguous.
- **Renders real models** (`ModelRenderer`): flat `item/generated` sprites and cuboid block/item models (parent resolution, element/face UVs, UV rotation, element rotation, alpha, isometric orthographic projection with face culling/shading) — so pipe panes, shafts, frogports, casings, and machine models match in-game, not fake cubes.
- **Uses the vanilla Minecraft bitmap font** (`assets/minecraft/textures/font/ascii.png` + `font/include/default.json`) for all text, with crisp shadows and variable widths.
- **Uniform layout**: dark slate background (`#14171c`), gold Minecraft-font title, gray subtitle `Minecraft <ver> | NeoForge | Create <ver>`, rounded cards, beveled gray slots, pixel-block arrow, count badge only when result count > 1, and a two-line legend (display name + item/tag id) so long ids never clip.
- Cards: pipe/first result gets a full-width top card showing every pattern variant clearly labeled `Horizontal`/`Vertical`; remaining machines sit in a 3-across row. Grid → arrow → result is centered in each card.

## Rules for future changes

- Keep image width 1620px and consistent filenames (`docs/screenshots/NN-recipes.png`); when recipes change, **rerun the generator** instead of editing PNGs.
- Titles come from the mod lang file (`block.<modid>.<name>` / `item.<modid>.<name>`), so update `en_us.json` if a display name changes.
- Do not add redundant “×1” counts, repeated subtitles, or parenthetical long ids; use the legend's second line.
- Run the `minecraft-visual-review` skill on the generated image (full res + zoomed crops) before posting: check recipe patterns/counts against the JSONs, icon fidelity, clipping, overlap, and readability.
- For new model features not yet supported (e.g. very unusual element rescale modes), extend `ModelRenderer` rather than hand-crafting a fake icon.
