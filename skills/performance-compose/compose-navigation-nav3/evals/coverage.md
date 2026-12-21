# Coverage — compose-navigation-nav3

One base eval per non-index reference unit; line ranges identify the documented rule or scenario used as the seed. Index README excluded.

| Source reference and line evidence | Rule / scenario | Base eval ID |
|---|---|---:|
| [cmp-alternatives.md](../references/cmp-alternatives.md#L12):12-22,108-120 | We need stable shared navigation on Android and iOS; is Android androidx.navigation3 or CMP Nav3 stable everywhere? | 1 |
| [cmp-nav3-multiplatform.md](../references/cmp-nav3-multiplatform.md#L6):6-16,33-49,76-87 | In commonMain on CMP 1.10 our NavKey lacks @Serializable and uses the Android Nav3 artifact. How should iOS restore state? | 2 |
| [migration-from-nav2.md](../references/migration-from-nav2.md#L3):3-24 | Migrate Nav2 nested graphs, deep links and two bottom tabs to Nav3. Can NavController.navigate handle all three? | 3 |
| [nav3-core-api.md](../references/nav3-core-api.md#L13):13-31,36-58 | Our Nav3 uses `retain { mutableStateListOf<Any>() }` and `data class Detail(val id: String) : NavKey`; the entry has a ViewModel. Fix restoration and lifecycle. | 4 |
| [scene-strategies.md](../references/scene-strategies.md#L27):27-48 | We imported BottomSheetSceneStrategy from Nav3 core for a sheet destination. It fails to compile; how do we support sheets and dialogs? | 5 |

- Compliant control: 6; off-topic control: 7.
- Informal variant: 8, separate from base 1.
- Boundary: CMP alpha vs stable alternatives (base 1); non-JVM restore (base 2).


## Source-to-case provenance (checked)

Each row identifies the source used to construct or adapt the concrete prompt; line numbers refer to the current reference file.

| Base ID | Reference lines | Provenance |
|---:|---|---|
| 1 | [cmp-alternatives.md](../references/cmp-alternatives.md#L24):24-35,108-115 | adapted CMP Nav3 example and stable/alpha decision guide |
| 2 | [cmp-nav3-multiplatform.md](../references/cmp-nav3-multiplatform.md#L6):6-16,33-46 | bad BrokenKey snippet and artifact/version table |
| 3 | [migration-from-nav2.md](../references/migration-from-nav2.md#L3):3-24 | descriptive API mapping table and manual deep-link/multiple-stack scenarios |
| 4 | [nav3-core-api.md](../references/nav3-core-api.md#L13):13-31,36-55 | manual-stack bad snippet, adapted ProfileKey good snippet, decorator setup |
| 5 | [scene-strategies.md](../references/scene-strategies.md#L14):14-23,27-47 | sheet entry example and dialog strategy example |
