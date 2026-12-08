# Pixel icons

re:form's monochrome pixel icons supplement visible labels, focus, help, and narration. A glyph never establishes a saved value, runtime effect, permission, or successful operation. Keep essential restrictions and quantities in text.

The [bitmap catalog](../../minecraft-common/src/main/resources/assets/reform/icons/catalog.json) owns the exact pixels. Setting-fact symbols are 8×8; action and source symbols are 12×12. Each `rows` string runs left to right, from the top row down: `1` is a filled pixel and `0` is transparent. Preserve that native size and use integer scaling with nearest-neighbor sampling.

## Setting facts

`ClientEntryFacts.Icon` retains its existing constants and semantics. The native fact widget draws the catalog's 8×8 strokes within an 11-pixel gutter, with a three-pixel gap before the text. The icon starts one logical pixel above the text drawing origin to align with the font. Button icons retain their own centered placement. Very narrow rows can omit the glyph while retaining their text. Theme supporting-text color also colors these strokes; no font or texture lookup is required during drawing.

Reload and Restart have separate designs. Reopen and Next join also have separate designs. Their visible application labels remain authoritative. Server and Dedicated server share a drawing, with “only” retained in the dedicated label. `NONE` draws nothing.

## Reusing action and source artwork

Tintable white-on-transparent PNGs are packaged at `assets/reform/textures/gui/icons/<id>.png`. Their resource locations use the `reform` namespace and the path `textures/gui/icons/<id>.png`. Read the catalog for each texture's actual dimensions; do not stretch a 12×12 symbol into the 8×8 fact gutter. Use the native host's texture drawing and tint facilities, or render the same binary rows through its rectangle primitive.

The action/source set contains `filters`, `favorites`, `favorite-off`, `favorite-on`, `return-all-to-inventory`, `recipe-details`, `read-recipe`, `settings`, `tray`, and `inventory`. These are assets, not registrations or commands. Applications supply their actual actions, labels, availability, selected/disabled states, keyboard focus, and narrator text.

Keep the favorites collection distinct from one item's favorite toggle. Return all to inventory is distinct from Undo; preserve “all” in its label. A source glyph supplements words such as Tray or Tray + inventory, and a missing-item limit keeps its numeral. Item and fluid artwork remains the actual domain artwork rather than a generic setting symbol.

An artifact with the fact API does not necessarily contain these resource paths. Bind a distributed resource reference to an artifact that includes the artwork, or copy a reviewed asset into an application's namespace with its license and provenance. An asset-only copy requires no new Java API or library pin.

## Maintaining the set

Edit the catalog after reviewing exact pixels, then run `python3 tools/icons.py` and the normal Java formatter. `checkIcons` verifies that PNGs and generated native strokes agree with the catalog. Native-classpath tests independently decode all PNGs and rasterize every fact glyph to check dimensions, transparency, and exact pixels. Runtime qualification still belongs to an actual packaged native run; a decoded image alone does not prove its placement, contrast, or action behavior.
