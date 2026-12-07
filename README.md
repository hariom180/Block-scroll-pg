# रुको (Ruko)

YouTube Shorts, Instagram Reels ya Snapchat Spotlight khulte hi Ruko ek pal rokta hai.

- **Rok screen**: saans lene ka intezaar (15, 30, 60, 120 second), phir bhi dekhna ho to kaaran (3 shabd) aur samay (1, 2, 5 minute).
- **Rozana chhoot**: 1 se 10 (default 3). Khatam hone par sirf "वापस चलो".
- **5 swipe ki seema**, **raat 11 se subah 6 tak poori rok**, **sakht mode**.
- **Bhasha**: Hinglish, हिंदी, English.
- **Font**: Anek Devanagari (SIL Open Font License, `app/src/main/assets/licenses`).
- Internet permission nahi hai. Sab kuch phone par hi rehta hai.

## APK kaise banayein

**GitHub par (computer ki zaroorat nahi):** is folder ki saari files ek repository ki `main` branch mein daalein.
**Actions → Build APK** chalega. Poora hone par `ruko-debug-apk` download karke zip kholein aur APK install karein.

GitHub har build ko nayi debug key se sign karta hai, isliye naya APK lagane se pehle purana uninstall karein.

**Computer par:** folder ko Android Studio mein kholein aur Run dabayein.

## Phone par setup

1. App kholein aur bhasha chunein.
2. Accessibility chalu karein. Agar switch "Restricted" dikhe: App info → ⋮ → **Allow restricted settings**.
3. "Display over other apps" ki anumati dein.

## Agar Shorts ya Reels na rukein

Pehchaan doosre apps ke andar ke view ID par tiki hai, jo unke update ke saath badal sakte hain.
Rules `app/src/main/java/com/ruko/app/core/Detection.kt` mein hain.

## Code ka naksha

| Folder | Kaam |
| --- | --- |
| `core/` | Rules, pehchaan, teeno bhashayein (Android se alag, tested) |
| `data/` | Phone par settings aur aaj ke aankde |
| `service/` | Accessibility service, rok wali window, awaaz band karna |
| `ui/` | Compose screens |
