Redesigns the favourites grid card so the cover is clean and the title sits below the image, matching the library card treatment.

## Changes
- Title renders below the cover, limited to two lines with ellipsis.
- Covers no longer use a gradient scrim, overlaid title, or unread badge.
- Missing or failed covers show a monogram (first letter of the title) on a tinted background.
- Removed pin, progress, badge, and icon overlays from the grid card.

## Verification
- `./gradlew :app:assembleDebug` passes in CI (Build & Verify).
