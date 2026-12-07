# Code ka naksha

Sab `app/src/main/java/com/ruko/app/` mein.

| File | Kaam |
| --- | --- |
| `core/TargetApp.kt` | Teeno apps ke package naam |
| `core/Detection.kt` | View ID / description se tay karna: player, surakshit screen, ya kuch aur |
| `core/Rules.kt` | Intezaar, raat, chhoot, faisla: ALLOW / PAUSE / SEND_BACK |
| `core/Strings.kt` | Teeno bhashaon ka poora text |
| `data/Store.kt` | SharedPreferences: settings aur aaj ke aankde |
| `service/BlockerService.kt` | Accessibility service, poora flow |
| `service/ScreenScanner.kt` | Screen ke view tree mein player dhoondhna |
| `service/PauseOverlay.kt` | Doosre app ke upar Compose window |
| `service/MediaSilencer.kt` | Awaaz rokna aur wapas lana |
| `ui/` | Theme, Font, Setup, Home, Rules, Pause aur Reason screens, app icon |
| `MainActivity.kt` | App ke andar page badalna, anumati jaanchna |

Test: `app/src/test/java/com/ruko/app/CoreTest.kt`.

## Rok kaise lagti hai

1. Target app se accessibility event aata hai.
2. Background thread par `ScreenScanner` view tree padhta hai (do scan ke beech 400 ms).
3. Player tabhi mana jaata hai jab woh screen ka 75% chaudai aur oonchai ghere.
4. Camera, editor ya chat dikhe to rok nahi lagti.
5. `Rules.decide` faisla karta hai.
6. PAUSE par awaaz band, `PauseOverlay` upar. SEND_BACK par Back dabaya jaata hai.

Chhoot khatam hona pakadne ke liye har 1.5 second par bhi scan hota hai. Back ke baad
2.5 second tak dobara rok nahi lagti. Ek swipe ke kai scroll event 700 ms mein ek gine jaate hain.

## Nazuk jagah

- **Pehchaan**: doosre apps ke view ID kabhi bhi badal sakte hain. Rok na lage to pehle `Detection.kt`.
- **Overlay**: Compose window ko `LifecycleOwner` aur `SavedStateRegistryOwner` chahiye, dono
  window ke root view par.
- **Back key**: overlay mein Back pakadne ke liye `enableOnBackInvokedCallback="false"` hai. Mat hatao.
- **Overlay hatna**: doosre (non-target) app ka window event ya screen band hona. Keyboard,
  system UI aur Ruko ke apne event andekhe kiye jaate hain.
