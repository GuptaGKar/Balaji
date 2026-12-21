# Coverage — compose-quality

One base eval per non-index reference unit; line ranges identify the documented rule or scenario used as the seed. Index README excluded.

| Source reference and line evidence | Rule / scenario | Base eval ID |
|---|---|---:|
| [accessibility-semantics.md](../references/accessibility-semantics.md#L10):10-47 | A swipe-only delete row has a small icon and no TalkBack action. What accessibility changes are needed? | 1 |
| [cmp-ios-accessibility.md](../references/cmp-ios-accessibility.md#L10):10-44,148-167,212-215 | We share Compose UI with iOS and need VoiceOver identifiers and automated accessibility audits on iOS 16 and 17. What is supported? | 2 |
| [cmp-ui-testing.md](../references/cmp-ui-testing.md#L10):10-47,104-120,164-168 | A commonTest imports Android createComposeRule and uses Thread.sleep for async Compose state. Rewrite the testing approach for shared CMP tests. | 3 |
| [ui-testing.md](../references/ui-testing.md#L25):25-49,72-88 | A test uses testTag before trying a visible button label, then cannot find merged children. How should we test this screen? | 4 |

- Compliant control: 5; off-topic control: 6.
- Informal variant: 7, separate from base 1.
- Boundary: iOS 16 semantics vs iOS 17/Xcode 15 audit (base 2).


## Source-to-case provenance (checked)

Each row identifies the source used to construct or adapt the concrete prompt; line numbers refer to the current reference file.

| Base ID | Reference lines | Provenance |
|---:|---|---|
| 1 | [accessibility-semantics.md](../references/accessibility-semantics.md#L10):10-16,34-43 | adapted small clickable icon anti-pattern and customActions example |
| 2 | [cmp-ios-accessibility.md](../references/cmp-ios-accessibility.md#L29):29-41,148-165,212-215 | testTag/XCTest examples and documented iOS/Xcode boundaries |
| 3 | [cmp-ui-testing.md](../references/cmp-ui-testing.md#L10):10-17,25-44,104-116,164-168 | adapted commonTest test and documented waitUntil example |
| 4 | [ui-testing.md](../references/ui-testing.md#L25):25-49,72-88 | adapted semantic finder and unmerged-tree example |
