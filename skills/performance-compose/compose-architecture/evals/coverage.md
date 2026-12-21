# Coverage: compose-architecture

One base eval per non-index reference unit; paths are relative to this skill. Each listed rule is the selected rule for that unit, not every instruction in the reference.

| Source evidence | Selected rule | Eval ID |
|---|---|---|
| [references/clean-architecture-layers.md:31](../references/clean-architecture-layers.md#L31) | Screen content boundary | 1 |
| [references/cmp-architecture-boundary.md:10](../references/cmp-architecture-boundary.md#L10) | CMP lifecycle version boundary | 2 |
| [references/conventions.md:18](../references/conventions.md#L18) | Component modifier convention | 3 |
| [references/mvvm-patterns.md:3](../references/mvvm-patterns.md#L3) | ViewModel state exposure | 4 |

Controls: 5 compliant; 6 off-topic. Informal variant: 7 (alternate wording of ID 1). Boundary: pre-2.8 commonMain lifecycle collection in base ID 2.

Snippet fidelity: ID 1 adapts the child ViewModel anti-pattern (`SKILL.md:164`) and the Screen/Content example (`references/clean-architecture-layers.md:31`); ID 2 adapts the lifecycle gate and fallback (`references/cmp-architecture-boundary.md:10`); ID 3 adapts Badge (`references/conventions.md:18`); ID 4 adapts ViewModel state exposure and Android collection (`references/mvvm-patterns.md:3`, `:16`).
