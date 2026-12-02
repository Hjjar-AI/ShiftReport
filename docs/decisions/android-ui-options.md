# Optional UI decisions

Unselected; choose IDs/subsets. [Completed](../status/changelog.md) · [Behavior/limits](../status/current-state.md).

| ID | Optional choice |
|---|---|
| O2 | More haptics; border interpolation/chevron/tab motion implemented. |
| O3 | Skeleton cards instead of the labelled spinner; static under reduced motion. |
| O5 | Animate removal; group expansion/collapse height animation implemented. |
| O7 | Desktop attention hero/task progress; Android attention actions applied25 October. |
| O8 | Collapse Add presentation with scrolling; retain a labelled 48dp target. |
| O12 | Tappable earlier report steps retaining review/validation gates. |
| O14 | Undo without initial reversible-delete confirmation; optional per-task draft Undo. |
| O15 | Desktop one-tap priority toggle; Android applied25 October with Undo. |
| O17 | Task/priority swipes with Undo/optional haptics; checkboxes/priority buttons already provide direct actions. |
| O18 | Sunken/raised surfaces; quieter borders applied25 October. |
| O19 | Bundled lab font and/or desktop Tajawal; assess Arabic coverage first. |
| O21 | Optional compact desktop mouse controls. |
| O22 | Dock desktop details/dashboard beside patients on wide windows. |
| O23 | Automated screenshot matrix; production previews are expanded. |
| O24 | Optional keyboard Next and Done for doctor editing, project creation, and patient badge entry. Keep Save, Join, and Add badge explicit. |
| O25 | A5 mixed-text paragraph direction: determine base direction before wrapping and retain it across continuation lines, rather than recalculating each printed line’s alignment. Previously recorded as a proposal in the verification handoff; remains unselected, with no renderer change authorized here. |

The broader mixed-direction cleanup for displayed file sizes, dates, signed IDs, and team-reassignment names is deferred until a display problem is reproduced.

Flask scope confirmed by owner3November2026: no biometric unlock or legacy Excel/VBA import/export; Android can handle the one-time legacy import. Reports are PDF-only, retaining CSV data synchronization. Mixed text/PDF delivery is excluded.

Further report-preview regrouping awaits device review/selection.

[AGENTS.md](../../AGENTS.md) governs approval; O23 needs explicit test authorization. Voice/templates stay in [Roadmap](../status/roadmap.md).
