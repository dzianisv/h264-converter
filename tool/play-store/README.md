# Play store assets

The five `store-0*.png` cards are built with the **app-store-screenshots
editor** (growth-design: Play cards section), style **Midnight Glow Pro**
with the beam hue adapted to the brand blue (see tool/growth/brand.md).
Do not hand-roll replacements.

- Editor state: `editor/app-store-screenshots.json` (theme `revid-midnight`,
  Android Phone deck, 5 slides). To rebuild: scaffold the editor from the
  app-store-screenshots skill template, add the `revid-midnight` theme to
  `src/lib/constants.ts` (tokens in brand.md), restore this JSON plus the
  screenshots under `public/screenshots/android/phone/en/`, export the
  Android Phone bundle (1080x1920).
- Captures fed to the editor are the release smoke screenshots, padded to
  the editor frame aspect (1080x2340, edge-color fill) so the frame shows
  the full UI without side-cropping.
- Captions are benefit copy, 5-7 words (growth-aso section 5): promise,
  core interaction, differentiator, queue, trim.
