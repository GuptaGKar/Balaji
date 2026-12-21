# Coverage: compose-modifier-system

One base eval per non-index reference unit; paths are relative to this skill. Each listed rule is the selected rule for that unit, not every instruction in the reference.

| Source evidence | Selected rule | Eval ID |
|---|---|---|
| [references/custom-modifier-nodes.md:11](../references/custom-modifier-nodes.md#L11) | Stateful modifier implementation | 1 |
| [references/drawing-phase.md:60](../references/drawing-phase.md#L60) | Cache expensive draw objects | 2 |
| [references/layout-phase.md:53](../references/layout-phase.md#L53) | Viewport impression boundary | 3 |
| [references/modifier-fundamentals.md:28](../references/modifier-fundamentals.md#L28) | Preserve modifier chain | 4 |

Controls: 5 compliant; 6 off-topic. Informal variant: 7 (alternate wording of ID 1). Boundary: visibility fraction and dwell threshold in base ID 3.

Snippet fidelity: ID 1 adapts the composed fade anti-pattern (`references/custom-modifier-nodes.md:11`); ID 2 uses the documented good cached gradient (`SKILL.md:385`) and caching rule (`references/drawing-phase.md:60`); ID 3 uses the documented visibility callback (`references/layout-phase.md:53`); ID 4 uses the broken modifier chain (`references/modifier-fundamentals.md:28`).
