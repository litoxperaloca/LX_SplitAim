# Changelog

All notable changes to **LX Split Aim**.

## v1.1.0

### Added

- A profile per player: Off, Soft, Normal, Strong or Custom. Custom uses the sliders and is the default, so nothing changes until you pick another one.
- A notice on screen when ZombieBuddy did not load this mod's Java part. Until now the options were there and did nothing.

### Fixed

- In a horde, the zombie right next to you could be ignored: only the first 400 of the game's list were looked at, and that list is not sorted. The whole list is now checked, and the closest ones win.
- "Max floors up/down" now applies without lock-on too. It was fixed at 3 floors.
- "Recenter resistance" did nothing: the game uses the same variable for where the reticle was and where it goes. It works now, and starts at 0, which is how it felt until now.
- With the master switch off, pushing the right stick no longer raises the weapon.

### Changed

- Line of sight, the most expensive check, now runs only on the zombie that would be picked.
- Player settings are separate in Java. Unused functions are gone: options now go through a single one, `lxsa_set`.
- Other mods can read where the stick points on screen (`lxsa_getStickScreenX/Y`), straight from the game. LX Gunworks Split-Screen uses it.

## v1.0.0

Update to an already published mod. Earlier versions are on the Workshop page.

### Changed in this version

- Russian translation added (EN/ES/AR/RU).

### Included

- Shoot zombies on the ground
- Every player gets their own aim
- B41-style lock-on
- Soft-snap when nothing is locked
- Stays out of the way
