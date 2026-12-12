# Cliperoo

## Descrierea aplicației

Cliperoo este o aplicație nativă pentru Android care încurajează utilizarea mai conștientă a telefonului. Utilizatorul alege aplicațiile pe care vrea să le urmărească. Aspectul foii digitale și starea lui Clipper, companionul virtual, se schimbă în funcție de obiceiurile de utilizare și se refac în timpul pauzelor. Clipper poate oferi mici sugestii și întrebări de reflecție, fără să blocheze aplicații sau să impună limite de timp.

Foaia poate fi personalizată cu stickere și fotografii. Prin Clip-it, două persoane aflate în apropiere pot păstra câte o copie a ambelor foi în arhivele lor private, după ce amândouă confirmă schimbul. Fiecare poate oferi și o copie a unui sticker. Invitația se transmite prin NFC sau Bluetooth Low Energy.

## Tehnologii utilizate

- **Kotlin, Android SDK, Jetpack Compose și Material 3** pentru aplicația nativă, interfață și animații.
- **Kotlin Coroutines și Flow, WorkManager și Gradle** pentru operații asincrone, gestionarea stării, sarcini periodice și compilare.
- **UsageStatsManager, Android Foreground Services, WindowManager și Android Notification API** pentru monitorizarea locală, afișarea lui Clipper și notificări.
- **Bluetooth Low Energy (BLE), NFC și Host Card Emulation (HCE)** pentru schimbul de invitații în proximitate. **Android Photo Picker** pentru importul fotografiilor.
- **Firebase Authentication și Cloud Firestore** pentru autentificare, profiluri, schimburi și arhive. **SharedPreferences și JSON** pentru preferințe și date locale.
- **Git, GitHub, JUnit, Robolectric și Firebase Emulator Suite** pentru colaborare și testare.

## Compilare și instalare locală

Folosiți Android SDK 35, un JDK 25 complet pentru Gradle și wrapperul inclus în proiect. Codul Kotlin și Java vizează JVM 17.

```bash
./gradlew assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Implicit, monitorizarea utilizează date reale, iar ghidul de la prima pornire solicită permisiunile. Schimburile reale necesită configurarea Firebase și fișierul local `app/google-services.json`. În lipsa acestuia, schimburile implicite sunt simulate și marcate ca atare. Pentru a simula și monitorizarea, adăugați `-Pcliperoo.usage=DEMO -Pcliperoo.social=DEMO` la comanda Gradle.

[Verificări și configurare](docs/POST_INTEGRATION.md) · [Instrucțiunile inițiale ale proiectului](START_HERE.md) · [Verificarea versiunii de bază](docs/MVP_VERIFICATION.md)
