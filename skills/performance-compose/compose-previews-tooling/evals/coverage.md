# Coverage — compose-previews-tooling

One base eval per non-index reference unit; line ranges identify the documented rule or scenario used as the seed. Index README excluded.

| Source reference and line evidence | Rule / scenario | Base eval ID |
|---|---|---:|
| [android-cli-workflow.md](../references/android-cli-workflow.md#L5):5-29,32-47 | Without a device or IDE, render a Compose @Preview and check current Android API versions. Suggest the documented CLI workflow. | 1 |
| [cmp-tooling-matrix.md](../references/cmp-tooling-matrix.md#L10):10-30,52-64,103-115 | Our commonMain iOS/Desktop/wasm project plans Android Studio Layout Inspector, Macrobenchmark and Android @Preview everywhere. What tooling can we use instead? | 2 |
| [performance-profiling.md](../references/performance-profiling.md#L3):3-21,23-45,47-62 | We benchmark scroll jank in a debug build and plan to ship those timings. How should we measure and diagnose Compose performance? | 3 |
| [previews-and-parameters.md](../references/previews-and-parameters.md#L3):3-16,22-42,52-58 | A preview calls a screen requiring a real ViewModel and network. We need themed loading and error examples without dependencies. How should we write it? | 4 |

- Compliant control: 5; off-topic control: 6.
- Informal variant: 7, separate from base 1.
- Boundary: Android-only vs CMP tooling (base 2); debug vs release profiling (base 3). @PreviewWrapper remains unverified.


## Source-to-case provenance (checked)

Each row identifies the source used to construct or adapt the concrete prompt; line numbers refer to the current reference file.

| Base ID | Reference lines | Provenance |
|---:|---|---|
| 1 | [android-cli-workflow.md](../references/android-cli-workflow.md#L5):5-29,43-47 | documented CLI render, docs lookup, device verification commands |
| 2 | [cmp-tooling-matrix.md](../references/cmp-tooling-matrix.md#L10):10-30,52-62,103-115 | adapted preview example and platform availability matrix |
| 3 | [performance-profiling.md](../references/performance-profiling.md#L3):3-20,23-45,47-62 | adapted benchmark build snippet with inverted release/debug settings |
| 4 | [previews-and-parameters.md](../references/previews-and-parameters.md#L3):3-16,22-42,52-58 | adapted UserCardPreview/PreviewParameter example and themed preview |
