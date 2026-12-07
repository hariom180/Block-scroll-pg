# Ruko: AI ke liye instructions

Ruko ek Android app hai. YouTube Shorts, Instagram Reels ya Snapchat Spotlight khulte hi yeh
user ko ek pal rokta hai.

Kaam shuru karne se pehle `docs/STATUS.md` padho. Baaki docs zaroorat ke hisaab se.

## User se baat

- User Hindi / Hinglish mein likhta hai. Roman Hinglish mein, seedhe aur chhote jawab do.
- User aksar phone se kaam karta hai. Computer ke steps maan kar mat chalo.
- Bade ya palatne mein mushkil faisle se pehle poochho. Chhote faisle khud lo aur bata do.

## User ke faisle (bina pooche mat badlo)

- Purane app se sirf **idea** liya hai. UI, features aur code naya hai.
- Yeh purane publish kiye app ka update **nahi** hai. Package `com.ruko.app` naya hai.
- Teen bhashayein: **Hinglish** (default, Devanagari + English shabd), **हिंदी**, **English**.
- Font bilkul design wala: **Anek Devanagari**, teeno bhashaon mein.
- Nayi repository ka naam **ruko**.

## Code ke niyam

- Kotlin + Jetpack Compose. Naya library tabhi jodo jab sach mein zaroorat ho.
- **Internet permission mat jodo** jab tak user na kahe. App ka waada hai ki kuch bahar nahi jaata.
- Screen se sirf view ID, description aur size padhe jaate hain. Screen ka text save mat karo.
- Har dikhne wala shabd `core/Strings.kt` mein, teeno bhashaon mein. UI file mein seedha text mat likho.
- `core/` mein Android import mat karo, taaki test chal sakein. Naya rule = naya test.
- Service ki state sirf main thread par badlo. Sirf screen scan background thread par hota hai.
- Signing key, keystore ya token kabhi commit mat karo.
- Doosri companies ke logo code se mat banao aur app mein mat daalo. Icon phone mein installed app se aata hai.

## Sach bolo

- Jo compile ya test nahi hua, use "ho gaya" mat kaho.
- Shorts / Reels ki pehchaan asli phone par jaanche bina pakki mat maano.

## Commands

```bash
./gradlew testDebugUnitTest     # core ke test
./gradlew assembleDebug         # APK: app/build/outputs/apk/debug/app-debug.apk
```
