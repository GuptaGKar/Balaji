# Previews and Parameters

## @Preview Basics

- Preview composables in `src/debug/` or dedicated preview source set
- Wrap preview content with the app theme, optionally using a shared composable wrapper.

```kotlin
@Preview(showBackground = true, name = "Light")
@Composable
fun MyButtonPreview() {
    AppTheme { MyButton(text = "Save", onClick = {}) }
}
```

Useful params: `showBackground`, `uiMode`, `fontScale`, `locale`, `device`, `name`.

## Theme wrappers and unverified API

Use a regular composable wrapper to share theme setup across previews. `@PreviewWrapper` and `PreviewWrapperProvider` have not been confirmed in the official documentation index; do not assume they are available or required.

## @PreviewParameter

Generates one preview per provider value:

```kotlin
class UserStateProvider : PreviewParameterProvider<UserState> {
    override val values = sequenceOf(Loading, Success("Jane"), Error("Timeout"))
}

@Preview
@Composable
fun UserCardPreview(@PreviewParameter(UserStateProvider::class) state: UserState) {
    UserCard(state = state)
}
```

**Decision:** use for distinct state variants (loading/success/error). Avoid >10 previews per component — degrades IDE performance.

## Preview Content Composables

Preview **Content** composables (stateless) with fake `UiState` — not Screen/ViewModel wiring.

## Layout Inspector (API 29+, Compose 1.2+)

- Recomposition counts per composable
- Semantics tree inspection
- Modifier chain visualization

Enable: Android Studio → View → Tool Windows → Layout Inspector

## Common Pitfalls

| Pitfall | Fix |
|---------|-----|
| Previewing Screen with real ViewModel | Preview Content with sample state |
| Missing theme wrapper | Wrap content in the app theme or a shared composable wrapper |
| `@PreviewParameter` with huge cartesian product | Limit provider values |
