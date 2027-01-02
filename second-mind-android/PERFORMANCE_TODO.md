# Snag – Performance TODO (scroll lag)

Status: **sirf list, kuch implement nahi hua.** Isko baad me user bole "performance list implement karo" tab karna hai.
Date noted: 2027-01-02 (app version at that time: v1.0.19-mvp).

## Problem (user ki shikayat)
App scroll karte waqt atak-atak ke chalti hai (user ka phone: Xiaomi/Redmi type, MIUI).
Samsung Galaxy jaise phones par smooth chalti hai.

## Asli wajah (order: sabse bada pehle)

1. **APK debug build hai.** CI me `assembleLiteDebug` / `assembleFullDebug` chalta hai.
   `release` me bhi `isMinifyEnabled = false`. Koi baseline profile nahi.
   Matlab code optimize nahi hota, app pehle se compile nahi hoti, Compose extra debug checks chalata hai.
   Tez phone ye jhel leta hai, kamzor phone par jhatke dikhte hain.
2. **Phone ka farq.** Mid-range Xiaomi chip, MIUI ka aggressive RAM cleaning, 60Hz screen.
3. **App ke andar ki cheezein:**
   - Har card par entrance animation (`staggerIn`, `animateItem`, 14 jagah) – `ui/components/Motion.kt`.
   - Posters/logos har tile me `SubcomposeAsyncImage` se (bhari hai) + Coil `crossfade(true)` + bade images decode hote hain.
   - Home me shelves ke andar sideways `LazyRow` (nested lists).
   - v1.0.19 ka header hide/show `AnimatedVisibility` hai: scroll ke dauraan list ka size har frame badalta hai (relayout).
   - App khulte hi background me poster/cover/YouTube/Play lookups CPU khate hain.

## Fix plan (priority order)

| # | Kaam | Asar (andaza) | Risk |
|---|------|---------------|------|
| 1 | **Release-style build**: `isMinifyEnabled = true` + `isShrinkResources = true`, proguard rules (Room, OkHttp, Coil, WorkManager, JSON models), profileinstaller + `baseline-prof.txt`. Same signing rakhni hai taaki purani debug APK ke upar install ho aur data bana rahe. CI me naya step `assembleLiteRelease/assembleFullRelease` (debug APK bhi saath me). | Sabse bada | R8 kabhi kuch hata deta hai (reflection/JSON) – isliye tests + phone par check zaroori |
| 2 | **Image load halka karo**: `SubcomposeAsyncImage` ki jagah `AsyncImage` + painter placeholder/fallback; Coil `size` se chhoti decode; memory/disk cache size set; list me crossfade band ya chhota. | Bada | Kam |
| 3 | **Per-card animations kam karo**: `staggerIn` sirf pehli screen ke kuch cards par, baaki par nahi; `animateItem` sirf jahan zaroori. | Medium | Bahut kam |
| 4 | **Header hide layout-free banao**: `AnimatedVisibility` ki jagah `graphicsLayer`/`offset` se upar khiskao (list ka size na badle). | Medium | Kam (v1.0.19 ka scroll-hide hi dobara likhna) |
| 5 | **Lists halki karo**: item lambdas me filter/`LinkArt.forItem` jaise kaam `remember`/pehle se compute; stable keys; nested `LazyRow` me chhote fixed height/`contentType`. | Medium | Kam |
| 6 | **Background lookups dheere**: app open par sab ek saath nahi; sirf dikhne wale items ke liye, scroll rukne par. | Chhota–Medium | Kam |

Suggested order jab kaam karein: **1 → 2 → (3, 4 saath) → 5 → 6**, har step ke baad user phone par check kare.

## Phone par check karne ke liye (user se poochna)
- Phone model + Android version?
- Atakna v1.0.19 se pehle bhi tha ya sirf uske baad badha? (header hide wali wajah pakadne ke liye)
- Atakna kis screen par zyada: Home, Library, ya card detail?

## Dhyan
- Repo public hai: keystore/keys kabhi commit nahi karni.
- DB version mat badhao (`fallbackToDestructiveMigration` se data udd sakta hai).
- CI hi compiler hai: syntax dhyan se, `balance.py` chalao, commit se pehle.
