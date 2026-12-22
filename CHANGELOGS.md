## Version 4.1.1
- Fixed crash when pressing Ctrl + V with non-text or empty clipboard contents

## Version 4.1.0
- Changed the `EFF` filter and sort to use vanilla's Flux/damage (lower is better) instead of damage/flux
- Added Fighter Speed filter (0 to 600 by default, configurable max) and Speed sort option
- Reworked weapon and fighter search:
  + Supports mod name, mod ID, design type, "Vanilla", and weapon/fighter roles and tags (such as PD, EMP, Beam, Strike)
  + Improved short-query matching, acronyms, multi-word queries, and typo tolerance while cutting false positives
  + Fixed whitespace-only queries hiding all items and respected the Design Type setting in search sorting
- Fixed picker border alignment on empty slots and fighter pickers, and matched the sort divider to vanilla's
- Fixed holding or pressing Ctrl (and other modifier/non-printing keys) playing the buzz sound in pickers

## Version 4.0.1
- Changed the LazyLib dependency in `mod_info.json` from 3.1.0 to 3.0.0.

## Version 4.0.0
- Rebuilt on StarUILib, now requires StarUILib, PatchLib and LazyLib
- Hooks the weapon and fighter pickers directly instead of checking every frame, so the filters are there the moment the picker opens
- Added a Sort row under the filters
  + Weapons by Name, OP, Range, Damage, DPS or Flux Efficiency
  + Fighters by Name, OP, Range, Refit Time or Wing Size
  + Click the active one again to reverse it
- The slider can filter more than range: click its label to switch
  + Weapons: Range, DPS, Damage per shot, Flux Efficiency
  + Fighters: Range, Refit Time, Wing Size
  + Every limit you set applies at once, Reset Filters clears them all
- New settings: default sort, sort order and slider for weapons and fighters, the slider's max for each stat, and the Sort row on or off
- Removed the min range setting, the slider starts at 0
- Updated for 0.98.5a-RC6

## Version 3.1.3
- Fixed memory leak

## Version 3.1.2
- Updated filter thresholds to be more strict for fuzzy matching

## Version 3.1.1
- Pinned down and fixed CTD on some machines. *Thanks ANU (anulackk) on Discord!*

## Version 3.1.0
- Added support for Fighter Wings
- Fixed Height position issues

## Version 3.0.1
- Fixed CTRL weapon compare bug with CTD in codex 

## Version 3.0.0
- 0.98 Compatibility
- Rewrote then entire mod again, using my new experience with Starsector UI.
- Added 2 new filters, Ammo and Non-Ammo
- Added the ability to change the range slider ranges arbitrarily
- Added the ability to change the order of the filters, and the ability to disable 2 of them

## Version 2.0.0
- NOT SAVE COMPATIBLE WITH 1.X.X
- Rewrote entire mod, now works off of the UI directly in the refit weapon panel
- Re-Added Utility Mod tag

## Version 1.1.1
- One string change to fix the jar not loading

## Version 1.1.0
- Updated to 0.97

## Version 1.0.1
- Fixed Conflict with Vanilla "Field Repairs" skill
- Fixed Deco/System/BuiltIn weapons being caught in the blacklist
- Fixed Log Spam
- Removed Utility Mod tag

## Version 1.0.0
- Initial Release
