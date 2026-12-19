---
name: minecraft-visual-review
description: Grade Minecraft mod screenshots for rendering, model, texture, lighting, consistency, and presentation quality. Use after capturing client screenshots of mod blocks, items, entities, or UI to catch visual bugs and decide whether the shots are PR-ready.
---

# Minecraft visual review

Review the images, not the intended design. For capture or client automation, use `.agents/skills/minecraft-testing/SKILL.md`; this skill starts once screenshots exist. For Create Pneumatics, current PR shots are normally in `docs/screenshots/` and cover `pneumatic_compressor`, `pneumatic_funnel`, `pneumatic_terminal`, `pneumatic_gauge`, and straight `pressurized_fluid_pipe`.

## 1. Inspect every image

1. List all requested screenshots and `read` **every one at full resolution**. Do not approve a set from one representative image or thumbnails.
2. Zoom suspicious geometry, text, icons, seams, and transparent regions. Save temporary crops outside the repo, then `read` them. Preserve pixels when enlarging:

```bash
python3 - <<'PY'
from PIL import Image
im = Image.open('docs/screenshots/01-overview.png')
print(im.size)  # record native dimensions and use native-pixel coordinates
crop = im.crop((400, 500, 1000, 850))
crop.resize((crop.width * 3, crop.height * 3), Image.Resampling.NEAREST).save('/tmp/review-crop.png')
PY
```

3. Check the whole frame as well as the named subject. Compare views of the same block for changing seams, rotations, scale, and lighting. Use a second crop or request another angle when occlusion prevents a conclusion; never invent detail hidden in the shot.

## 2. Clean-shot hygiene

- No HUD, hotbar, crosshair, chat or chat text, toasts, pause menu, debug/F3 overlays, selection artifacts, or unrelated UI.
- Verify the intended camera and subject: filename/caption match what is visible; the subject is large enough, unobstructed, in focus, and fully inside the frame. Flag accidental edge clipping, excessive empty sky/ground, and nearby duplicate test rigs that distract.
- Prefer a clean superflat backdrop with even daylight and no stray blocks, holes, lighting oddities, or unrelated machinery. Cropping may improve presentation, but must not conceal a defect.
- For UI shots, also check clipping, text contrast, slot alignment, and consistent naming/tooltips/recipes. A screenshot cannot establish correctness of hidden states; say what it does and does not demonstrate.

## 3. Rendering and model QA

Look for concrete visual evidence of:

- **Textures/UVs:** black-and-magenta (or purple) missing-texture placeholders; stretched, mirrored, misaligned, or missing UVs; unexpected transparent pixels; noisy or unintended mipmapping.
- **Geometry:** z-fighting/coplanar flicker or stripes; X-ray/inside-out faces; wrong culling or ambient occlusion; dark seams, open caps, gaps, or overlaps at junctions; coplanar block-entity renderer and block-model surfaces.
- **Placement:** incorrect blockstate rotation/facing. Where relevant, compare all six directions and every horizontal facing. Check floating/sunken parts and scale against the 16-pixel block grid and neighboring vanilla blocks.
- **Lighting:** shadows/AO that disagree with adjacent blocks or world light, unexpectedly glowing/dark faces, and transparency-order artifacts in fluid/window overlays.
- **Attachments and renderers:** pipes/tubes meeting machine ports without unexplained gaps or interpenetration; shafts, cogwheels, and motors aligned; funnels and terminals connected sensibly; filter/slot items centered and legible rather than floating or clipping; particles and entities appropriately scaled. Check package size against the tube interior and whether it visibly travels inside rather than through rails/walls.

Only call a defect when the pixels support it. “Verify cullface/UVs” is appropriate when the cause is uncertain; a guessed implementation cause is not evidence.

## 4. Minecraft / Create consistency

Compare with nearby vanilla and Create materials, not an abstract realism standard:

- Match the 16px visual language, pixel density, palette, shading, and silhouette. Flag HD/noisy textures, smooth realism, tiny detail that turns to noise, or materials inconsistent with Create's andesite/brass/glass vocabulary.
- Check that machine casings do not read as unrelated chests/packagers, and that terminals, insertion/extraction funnels, and gauges are distinguishable at gameplay distance. Important signals—gauge needle, filter icon, flow state—must remain readable.
- Check that visible shape agrees with the block's collision/hitbox role and connection direction. UI should follow Create's spacing, typography, colors, slots, and icon language.
- Treat taste separately from defects: an unusual but coherent palette is a stylistic nit, while missing textures, holes, or broken rotations are implementation bugs.

## 5. Scene and functional readability

Verify that the arrangement explains the feature: pipes meet ports, power sources connect to shafts/cogwheels, and no accidental gaps or overlaps exist. A claimed active scene should show observable state where possible—a package in transit, a nonzero gauge needle, connected moving machinery—not merely a powered redstone block. Use an uncluttered test rig and compose each close-up around its named subject. If functionality is not visually knowable, report that limitation rather than inferring it.

## 6. Grade and report

Score each category **A/B/C/D**: **Cleanliness**, **Model/Render**, **Minecraft consistency**, **Scene/Readability**. A = clean/release quality; B = minor issues; C = noticeable issues needing work; D = broken, misleading, or unusable. Give an overall grade (not an arithmetic average; severe blockers dominate) and `verdict: PR-ready` or `verdict: retake required` **per image**. A model/asset fix normally requires a replacement screenshot even if the camera work was good.

Use this compact format:

```text
01-overview.png — C (Cleanliness A | Model/Render D | Minecraft consistency C | Scene/Readability B)
verdict: retake required — one-line reason
```

Then provide one prioritized findings table for the set:

| Severity | Where | Evidence | Suggested fix |
|---|---|---|---|
| ⛔ | file + native-pixel region | observed defect and visible evidence | **Model/asset:** exact geometry/texture/renderer change to investigate |
| ⚠️ | file + native-pixel region | observed clarity/consistency problem | **Capture:** retake/crop/reposition, or **Model/asset:** change |
| ℹ️ | file + native-pixel region | optional polish, clearly subjective | **Style:** restrained improvement |

⛔ means broken rendering or a missing/obscured essential subject; ⚠️ means a material quality/readability problem; ℹ️ means optional polish. Keep findings deduplicated and actionable, cite precise regions, and explicitly classify each as **model/asset bug**, **capture/composition**, or **stylistic nit**. Do not pad the report, flag preferences as blockers, or invent problems. End with the files reviewed and any angles/states still needed for confidence.
