# Cliperoo

## Descrierea aplicației

Cliperoo este o aplicație Android de wellbeing digital. Utilizatorul alege ce aplicații vrea să monitorizeze, iar Clipper, un companion în forma unei agrafe de birou, și foaia sa digitală reflectă obiceiurile de utilizare. Foaia se șifonează treptat și își revine în timpul pauzelor. Aplicația nu blochează accesul și nu impune limite de timp.

## Funcționalități principale

- **Monitorizare locală.** Cliperoo urmărește doar aplicațiile selectate, cu permisiunea de acces la datele de utilizare.
- **Clipper și intervenții contextuale.** Clipper poate apărea peste o aplicație selectată, cu permisiunea utilizatorului. Oferă sugestii, întrebări scurte de reflecție și notificări opționale. Întrebările apar în fereastra lui Clipper.
- **Foaie personalizată.** Utilizatorul alege aspectul foii și materialul lui Clipper, apoi poate importa fotografii și muta, redimensiona sau roti stickerele. O foaie acceptă până la 24 de imagini distincte și 64 de plasări, cu un buget de 440 KiB pentru imaginile unice comprimate.
- **Clip-it și arhiva privată.** Două persoane deschid Clip-it, iar telefoanele transmit invitația prin NFC sau Bluetooth Low Energy. Ambii participanți văd foile și confirmă schimbul. Fiecare poate oferi opțional o copie a unui sticker. Arhiva fiecăruia păstrează ambele foi în forma aprobată și permite căutarea după nume.

## Tehnologii utilizate

- **Limbaje:** Kotlin pentru aplicație, Kotlin DSL pentru Gradle, JavaScript pentru testele Firebase și limbajul de reguli Cloud Firestore.
- **Framework-uri și biblioteci:** Jetpack Compose, Material 3, Kotlin Coroutines și Flow, WorkManager.
- **API-uri Android:** UsageStatsManager, servicii în prim-plan, WindowManager, notificări Android, Photo Picker, BLE, NFC și Host Card Emulation (HCE).
- **Backend și stocare:** Firebase Authentication, Cloud Firestore și stocare privată locală prin SharedPreferences și JSON.
- **Dezvoltare și testare:** Android SDK, Gradle Wrapper, Git și GitHub, JUnit, Robolectric, Android Lint și Firebase Emulator Suite.

## Arhitectura aplicației

Aplicația are un singur modul Android. Motorul de wellbeing prelucrează local datele de utilizare. Serviciul Android coordonează monitorizarea și afișarea lui Living Clipper, conform permisiunilor. NFC și BLE transportă o invitație temporară. Firebase autentifică participanții și sincronizează profilurile, confirmările și copiile păstrate în arhivele private. Istoricul brut de utilizare, aplicațiile selectate și scorul de wellbeing rămân pe telefon.

## Instalare și compilare

Instalați un **JDK 17 complet**, Android SDK Platform 35, SDK Build Tools și Platform Tools. Configurați `JAVA_HOME` și `ANDROID_HOME` sau calea SDK în `local.properties`. Folosiți wrapperul Gradle inclus. Aplicația rulează pe Android 9 sau mai nou.

Pentru **LIVE**, înregistrați aplicația Android `com.cliperoo.app` într-un proiect Firebase, activați autentificarea anonimă și configurați Cloud Firestore cu regulile și indexurile din proiect. Descărcați configurația Android în `app/google-services.json`. Fișierul conține configurația clientului și rămâne local. Cheile private și fișierele conturilor de serviciu se gestionează separat. O clonă nouă poate compila **DEMO** fără configurație Firebase. Folosiți comenzi explicite pentru a evita modul implicit mixt.

```bash
# LIVE Debug — monitorizare, Firebase, BLE, NFC și Developer Tools
./gradlew assembleDebug testDebugUnitTest submissionDebugApk -Pcliperoo.usage=LIVE -Pcliperoo.social=LIVE

# DEMO Debug — monitorizare și schimburi simulate, marcate în interfață
./gradlew assembleDebug testDebugUnitTest submissionDebugApk -Pcliperoo.usage=DEMO -Pcliperoo.social=DEMO

# LIVE Release — funcționalitate reală și diagnostic de citire
./gradlew assembleRelease -Pcliperoo.usage=LIVE -Pcliperoo.social=LIVE
```

Fișierele pentru predare se păstrează în `app/build/outputs/submission/`.

| Configurație | Fișier |
| --- | --- |
| LIVE Debug | `cliperoo-v4.3-live-debug.apk` |
| DEMO Debug | `cliperoo-v4.3-demo-debug.apk` |
| LIVE Release, după semnare | `cliperoo-v4.3-live-release.apk` |

Pentru instalare, folosiți `adb install -r app/build/outputs/submission/<fișier.apk>` cu APK-ul potrivit și același certificat de semnare ca la instalarea existentă. Pașii de semnare și verificare sunt în [handoff](docs/HANDOFF.md).

## Echipa

The Hussers, Hermes Hackathon 2026. [Contribuții înregistrate pe GitHub](https://github.com/LucasMare/hermes-hackathon-2026/graphs/contributors)
