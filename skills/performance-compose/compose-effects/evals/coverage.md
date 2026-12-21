# Coverage: compose-effects

One base eval per non-index reference unit; paths are relative to this skill. Each listed rule is the selected rule for that unit, not every instruction in the reference.

| Source evidence | Selected rule | Eval ID |
|---|---|---|
| [references/effects-performance.md:9](../references/effects-performance.md#L9) | Version-aware synchronous effect | 1 |
| [references/side-effects-catalog.md:17](../references/side-effects-catalog.md#L17) | Effect keys for changing input | 2 |
| [references/snapshot-flow-and-derived-state.md:3](../references/snapshot-flow-and-derived-state.md#L3) | Scroll analytics side channel | 3 |

Controls: 4 compliant; 5 off-topic. Informal variant: 6 (alternate wording of ID 1). Boundary: pre-1.12 SideEffect in base ID 1.

Snippet fidelity: ID 1 uses the non-suspending analytics anti-pattern (`references/effects-performance.md:9`); ID 2 adapts the incorrect Unit key (`references/side-effects-catalog.md:17`); ID 3 uses the body-read FAB (`references/snapshot-flow-and-derived-state.md:26`).
