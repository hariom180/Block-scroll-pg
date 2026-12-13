# Universal Second Mind: Android UI design

Design-only prototype. No backend, no real API calls. Name and logo are not decided: screens use `[App Name]` and a placeholder mark.

## Screens

| Screen | Dark | Light |
|---|---|---|
| [01 · Vault, rich list](screens/01-vault-list/) | <img src="screens/01-vault-list/dark.png" width="180"> | <img src="screens/01-vault-list/light.png" width="180"> |
| [02 · Vault, bento grid](screens/02-vault-grid/) | <img src="screens/02-vault-grid/dark.png" width="180"> | <img src="screens/02-vault-grid/light.png" width="180"> |
| [03 · Share sheet over a YouTube Short](screens/03-share-youtube-short/) | <img src="screens/03-share-youtube-short/dark.png" width="180"> | <img src="screens/03-share-youtube-short/light.png" width="180"> |
| [04 · Share sheet over an Instagram Reel, with context](screens/04-share-instagram-reel/) | <img src="screens/04-share-instagram-reel/dark.png" width="180"> | <img src="screens/04-share-instagram-reel/light.png" width="180"> |
| [05 · Quick add from the + button](screens/05-quick-add/) | <img src="screens/05-quick-add/dark.png" width="180"> | <img src="screens/05-quick-add/light.png" width="180"> |
| [06 · Search, before typing](screens/06-search-discovery/) | <img src="screens/06-search-discovery/dark.png" width="180"> | <img src="screens/06-search-discovery/light.png" width="180"> |
| [07 · Search, live results](screens/07-search-results/) | <img src="screens/07-search-results/dark.png" width="180"> | <img src="screens/07-search-results/light.png" width="180"> |
| [08 · Card detail, 3 tools in one Reel](screens/08-card-detail-multi-tool/) | <img src="screens/08-card-detail-multi-tool/dark.png" width="180"> | <img src="screens/08-card-detail-multi-tool/light.png" width="180"> |
| [09 · Card detail, verified link](screens/09-card-detail-verified/) | <img src="screens/09-card-detail-verified/dark.png" width="180"> | <img src="screens/09-card-detail-verified/light.png" width="180"> |
| [10 · Settings and AI quota](screens/10-settings/) | <img src="screens/10-settings/dark.png" width="180"> | <img src="screens/10-settings/light.png" width="180"> |
| [11 · Save confirmation toast](screens/11-save-confirmation/) | <img src="screens/11-save-confirmation/dark.png" width="180"> | <img src="screens/11-save-confirmation/light.png" width="180"> |
| [12 · Empty category](screens/12-empty-category/) | <img src="screens/12-empty-category/dark.png" width="180"> | <img src="screens/12-empty-category/light.png" width="180"> |

## What is in this folder

- `screens/`: one folder per screen, with 2x PNGs in dark and light, full-length versions of long screens, and notes.
- `prototype/index.html`: the interactive prototype and Brand Lab. Download the folder and open the file in a browser.
- `brand/`: name options and 6 icon concepts as SVG.
- `design-tokens.json`: colors, radii and fonts.
- `source/`: the original design canvas files. They open in Claude's design editor, not directly in a browser.

## Before building from this

- Light mode uses ink buttons with lime text, as the UI spec describes. The + button stays lime.
- Card content, voice transcripts, summaries and tool descriptions are sample text.
- Buttons that would open links, export or import only show a message in the prototype.
- Headings in the PNGs are drawn in Inter. The prototype loads Plus Jakarta Sans from Google Fonts when online.
