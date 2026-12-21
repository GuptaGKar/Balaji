# Coverage: compose-composition-core

One base eval per non-index reference unit; paths are relative to this skill. Each listed rule is the selected rule for that unit, not every instruction in the reference.

| Source evidence | Selected rule | Eval ID |
|---|---|---|
| [references/component-identity.md:31](../references/component-identity.md#L31) | Stable lazy identity | 1 |
| [references/derived-state.md:70](../references/derived-state.md#L70) | Parameter key for derived state | 2 |
| [references/lazy-layouts.md:6](../references/lazy-layouts.md#L6) | Lazy identity and reuse | 3 |
| [references/snapshot-state-and-recomposition.md:7](../references/snapshot-state-and-recomposition.md#L7) | Remember transient state | 4 |
| [references/stability-and-skipping.md:26](../references/stability-and-skipping.md#L26) | Strong skipping collection boundary | 5 |
| [references/state-optimizations.md:10](../references/state-optimizations.md#L10) | Redundant write before read | 6 |

Controls: 7 compliant; 8 off-topic. Informal variant: 9 (alternate wording of ID 1). Boundary: non-lazy Column in compliant control.

Snippet fidelity: ID 1 adapts the unkeyed todo example (`references/component-identity.md:54`); ID 2 the stale threshold (`references/derived-state.md:70`); ID 3 the lazy-items example (`references/lazy-layouts.md:6`); ID 4 the unremembered counter (`references/snapshot-state-and-recomposition.md:7`); ID 5 the good FeedState example (`references/stability-and-skipping.md:34`); ID 6 the redundant path state (`references/state-optimizations.md:10`).
