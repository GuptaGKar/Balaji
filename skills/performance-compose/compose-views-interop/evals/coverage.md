# Coverage — compose-views-interop

One base eval per non-index reference unit; line ranges identify the documented rule or scenario used as the seed. Index README excluded.

| Source reference and line evidence | Rule / scenario | Base eval ID |
|---|---|---:|
| [android-view-in-compose.md](../references/android-view-in-compose.md#L17):17-61,71-77 | A LazyColumn creates an AndroidView per row without a reuse callback and recreates the View on updates. How should interop be structured? | 1 |
| [compose-view-in-views.md](../references/compose-view-in-views.md#L8):8-32,53-60 | A Fragment returns a ComposeView with default disposal, and its layout contains two ComposeViews without IDs. Fix lifecycle and restoration. | 2 |
| [custom-view-wrappers.md](../references/custom-view-wrappers.md#L3):3-35,38-51 | A legacy chart wrapped in AndroidView calls setData every recomposition even when data.version is unchanged. Improve the temporary wrapper. | 3 |
| [dialog-bottomsheet-hybrids.md](../references/dialog-bottomsheet-hybrids.md#L5):5-30,32-45 | A BottomSheetDialogFragment hosts a ComposeView without a lifecycle strategy and also launches a Compose ModalBottomSheet for the same tap. Fix it. | 4 |
| [interop-performance-checklist.md](../references/interop-performance-checklist.md#L5):5-35,45-47 | A hybrid Android screen resets RecyclerView content every bind, double-consumes insets, and is timed in debug. Give a pre-merge checklist. | 5 |
| [multi-activity-patterns.md](../references/multi-activity-patterns.md#L7):7-21,23-50 | A legacy XML Activity adds a Compose island while a new Activity uses multiple independent setContent calls and passes full UI state in an Intent. Suggest a migration pattern. | 6 |
| [recycler-view-interop.md](../references/recycler-view-interop.md#L7):7-38 | Our adapter does `override fun onBindViewHolder(holder: H, position: Int) { (holder.itemView as ComposeView).setContent { ItemRow(items[position]) } }`. Fix scroll churn. | 7 |
| [single-activity-fragments.md](../references/single-activity-fragments.md#L7):7-36,44-50 | A Fragment hosts Compose, holds binding after onDestroyView, and passes its ViewModel deep into children. How should it manage lifecycle and state? | 8 |
| [view-binding-bridge.md](../references/view-binding-bridge.md#L3):3-40,43-56 | A hybrid Fragment reinflates ViewBinding during recomposition and mirrors the same title independently in TextView and mutableStateOf. Fix the bridge. | 9 |
| [viewpager2-interop.md](../references/viewpager2-interop.md#L7):7-32,39-48 | A ViewPager2 keeps many heavy Compose Fragment pages offscreen and calls setContent on every page selection. What changes reduce lifecycle and memory risks? | 10 |

- Compliant control: 11; off-topic control: 12.
- Informal variant: 13, separate from base 1.
- Boundary: Lazy AndroidView reuse requires Compose 1.4+ (base 1).


## Source-to-case provenance (checked)

Each row identifies the source used to construct or adapt the concrete prompt; line numbers refer to the current reference file.

| Base ID | Reference lines | Provenance |
|---:|---|---|
| 1 | [android-view-in-compose.md](../references/android-view-in-compose.md#L17):17-40,43-61 | adapted MyWidget lazy-item example with onReset omitted |
| 2 | [compose-view-in-views.md](../references/compose-view-in-views.md#L8):8-29,53-60 | adapted Fragment example with lifecycle strategy omitted and unique-ID rule |
| 3 | [custom-view-wrappers.md](../references/custom-view-wrappers.md#L3):3-35 | adapted LegacyChart wrapper with version guard and height omitted |
| 4 | [dialog-bottomsheet-hybrids.md](../references/dialog-bottomsheet-hybrids.md#L5):5-30,32-40 | adapted ComposeBottomSheet example without lifecycle strategy and modal ownership rule |
| 5 | [interop-performance-checklist.md](../references/interop-performance-checklist.md#L3):3-21,31-35,45-47 | descriptive checklist with exact checklist item, inset and release-baseline conditions |
| 6 | [multi-activity-patterns.md](../references/multi-activity-patterns.md#L7):7-21,23-45 | adapted old/new Activity examples and lightweight Intent rule |
| 7 | [recycler-view-interop.md](../references/recycler-view-interop.md#L7):7-38 | verbatim onBindViewHolder bad snippet and holder pattern |
| 8 | [single-activity-fragments.md](../references/single-activity-fragments.md#L7):7-36 | adapted LegacyFragment example with strategy and binding cleanup omitted |
| 9 | [view-binding-bridge.md](../references/view-binding-bridge.md#L18):18-40,43-56 | adapted HybridFragment example and single-owner bridge guidance |
| 10 | [viewpager2-interop.md](../references/viewpager2-interop.md#L7):7-32 | adapted page Fragment example with strategy omitted and offscreen-limit guidance |
