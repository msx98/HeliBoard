# HeliBoard Personal TODO

## Emoji search and layout

- [x] Keep an **ABC** key in the emoji-search keyboard; it exits to normal typing. The search field's × returns to the emoji palette.
- [x] Move the existing search field above the results when opening from the docked palette. Results use the suggestion-strip position, and search stays inside the current IME window.
- [x] Increase the suggestion strip to roughly a key-row height (52 dp on portrait phones, 44 dp in landscape, with tablet-specific sizes).
- [ ] Visually verify transition fluidity on a device, including that the key rows and footer stay anchored and that tapping ABC or × returns to the intended view.
- [ ] Compare text/palette height, bottom-row spacing, search-field shape, and the borderless palette controls against `~/aa.txt` and `~/keyboard/layout/` after further layout changes.
