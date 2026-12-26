# Bilingual website validation

The Pages source stays under `website/`. Nothing was deployed. The root serves the English landing page. Both language directories are independently usable. The 404 fallback targets the full project prefix. Before any future authorized deployment, review branch-specific documentation links, crawler policy and the host's root robots file. A project-level robots file cannot enforce access control.

## Reproduce

From the checkout root, run `python3 tools/site_qa.py` for dependency-free checks of entry points, fragments, asset paths, download links and external origins. To preview, run `python3 -m http.server 3000 --bind 127.0.0.1 --directory website` and open `http://127.0.0.1:3000/`. For the exact project prefix and 404 navigation, serve the directory as `NEXVARY-Privacy-Mesh/` under a local HTTP root.

For the browser matrix, install Python Playwright and the three engines with their Linux dependencies. Run `python3 tools/site_qa.py chromium firefox webkit`. Optional CHROMIUM_PATH, FIREFOX_PATH and WEBKIT_PATH variables select installed binaries. The harness starts its own loopback server under the exact project prefix.

## Browser results

| Browser | Arabic RTL | English LTR |
|---|---:|---:|
| Chromium 156.0.8078.79 | 18/18 | 18/18 |
| Firefox 153.0 | 18/18 | 18/18 |
| WebKit 26.5 | 18/18 | 18/18 |

Each language covered light and dark themes at 320, 360, 390, 412, 768, 1024, 1280, 1440 and 1920 CSS pixels. No horizontal page overflow, broken images, failed local responses or uncaught page errors were observed. Language switching, responsive menu visibility, Escape dismissal and theme toggling passed. Reduced motion was requested. A separate Chromium Pixel 5 emulation checked both pages for overflow. This supplies no physical phone or branded Google Chrome evidence.

## Limits and ownership

- HTTP checks returned 200 for the two company sites, GitHub organization and repository, and the old Facebook share URL. Its destination identified Nexvary. The clean Facebook URL returned 200 and replaces the tracked share link. X returned 403 and YouTube returned no HTTP status here. Both retain owner-supplied URLs pending external verification. No test email was sent. Branch links require the new branch to be on GitHub.
- The transparent logo reproduces the Android launcher foreground paths. The shield and data-flow diagrams are illustrations. No approved RC1.4 captures were available. The gallery and phone mockups need synthetic, reviewed images from a disposable `.capture` emulator using the procedure in [BUILDING](../../../BUILDING.md). Keep FLAG_SECURE enabled. Check for QR identifiers, PINs, addresses and filenames before selecting images.
- The existing license reserves publication rights. The review site includes no release binary, tracking, remote fonts or third-party runtime scripts.

## Lighthouse 13.9.1

Mobile simulation against loopback on the shared Linux host. Run Lighthouse on each language directory with headless Chromium and JSON output. Earlier runs on the developing page included concurrent build and browser work. Performance varied enough that the 95-point goal cannot be treated as consistently met. Automated accessibility scores still require manual screen-reader review.

| Page · run | Performance | Accessibility | Best practices | SEO | LCP ms | TBT ms |
|---|---:|---:|---:|---:|---:|---:|
| EN · initial | 100 | 100 | 100 | 100 | 1037 | 0 |
| AR · initial | 79 | 100 | 100 | 100 | 1770 | 828 |
| AR · repeat | 99 | 100 | 100 | 100 | 1158 | 132 |
| AR · Wi-Fi copy | 74 | 100 | 100 | 100 | 1883 | 1173 |
| EN · Wi-Fi copy | 85 | 100 | 100 | 100 | 1058 | 613 |
| AR · final footer | 90 | 100 | 100 | 100 | 991 | 413 |
| EN · final footer | 100 | 100 | 100 | 100 | 980 | 0 |
| AR · local font trial | 91 | 100 | 100 | 100 | 987 | 366 |
| AR · font trial repeat | 100 | 100 | 100 | 100 | 984 | 61 |
| AR · final CSS | 75 | 100 | 100 | 100 | 1753 | 1138 |
| EN · final CSS | 97 | 100 | 100 | 100 | 986 | 210 |

The Arabic page now prefers an installed Arabic font without downloading one. A mobile screenshot exposed low contrast during the initial theme change. Removing foreground transitions restored immediate contrast in both languages. The full browser matrix passed again after these changes.

## Same CSS after compilation

A further local mobile pass with Chromium and Lighthouse, using the same project prefix, scored 100 in all four requested categories in each language. Arabic LCP was 979 ms and English 1026 ms, with zero measured blocking time. The earlier 75 and 97 performance observations remain material. These shared-host runs cannot demonstrate a stable minimum or predict public hosting performance.
