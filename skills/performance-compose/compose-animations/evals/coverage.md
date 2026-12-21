# Coverage: compose-animations

One base eval per non-index reference unit; paths are relative to this skill. Each listed rule is the selected rule for that unit, not every instruction in the reference.

| Source evidence | Selected rule | Eval ID |
|---|---|---|
| [references/animation-apis.md:3](../references/animation-apis.md#L3) | Choose coordinated animation API | 1 |
| [references/graphics-layer-performance.md:3](../references/graphics-layer-performance.md#L3) | Draw-phase translation | 2 |
| [references/phase-deferral-and-shared-transitions.md:39](../references/phase-deferral-and-shared-transitions.md#L39) | Visible shared transitions | 3 |

Controls: 4 compliant; 5 off-topic. Informal variant: 6 (alternate wording of ID 1). Boundary: visual-only translation does not alter sibling layout in base ID 2.

Snippet fidelity: ID 1 uses the documented good coordinated transition (`SKILL.md:335`) with the selection rule (`references/animation-apis.md:3`); ID 2 uses the value-offset example (`references/graphics-layer-performance.md:3`); ID 3 adapts the documented good visibility gate (`references/phase-deferral-and-shared-transitions.md:39`).
