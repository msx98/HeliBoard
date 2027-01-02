# HeliBoard Personal TODO

## Emoji search and layout

- [x] Keep **ABC** as the only layout switch in emoji search. It returns to normal typing; × returns to the emoji palette.
- [x] Move the existing search field above the results when opening from the docked palette. Results use the suggestion-strip position, and search stays inside the current IME window.
- [x] Match the suggestion strip and emoji results to the measured keyboard row height, including the row gap.
- [x] Run emoji lookup off the UI thread, discard superseded results, and recycle result cells.
- [x] Show a blinking caret in the active emoji search field without changing editor focus.
- [x] Raise the globe and microphone icons within the footer while preserving their size and touch targets.
- [x] Display the app as HeliBoard and ship 16 KiB-aligned native libraries. The bundled glide decoder is available on arm64.
- [ ] Visually verify transition fluidity on a device, including that the key rows and footer stay anchored and that tapping ABC or × returns to the intended view.
- [ ] Compare text/palette height, bottom-row spacing, search-field shape, and the borderless palette controls against `~/aa.txt` and `~/keyboard/layout/` after further layout changes.

## Offline dictation

- [ ] Verify live microphone levels, draft text, spinner animation, and final insertion after a pause or second tap with WhisperIME on an arm64 Android device.

## Obsidian keyboard style

- [x] Add opt-in Obsidian style with a pure-black surface, flat softened key rectangles, an inset-free rounded portrait enclosure and rounded emoji search field. Keep Material, Holo and Rounded unchanged.
- [ ] Visually verify the new style on a device, including letter and symbol layouts, popups, emoji search and both key-border settings.
