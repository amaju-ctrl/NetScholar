# NetScholar (Phase 0a)

Global learning network for students of any school. Kotlin + Jetpack Compose (Material 3), Firebase Auth (Google Sign-In) and Cloud Firestore. Package: `com.netscholar.app`.

## Phase 0a includes
Royal theme (Light/Dark/System), 3D "N" logo (in-app and launcher icon), Google sign-in, 3-step onboarding wizard (country, any institution, faculty, department, level, year, unique username), bottom navigation + side drawer, profile with badges and follower counts, settings/theme, feedback, privacy, terms, about the author, and `firestore.rules` for `users`, `usernames`, `public_profiles`, `feedback`.
Study groups and Drive materials arrive in Phase 0b; follow/interests in Phase 1.

## Setup (all free)
1. **GitHub**: create a new repo and upload everything in this folder (keep the folder structure, including `.github/workflows`).
2. **Firebase**: create a NEW project. Build > Authentication > Sign-in method > enable **Google**. Build > Firestore Database > create (production mode). Add an Android app with package `com.netscholar.app`.
3. **Stable SHA-1**: Actions tab > "Generate keystore" > Run workflow. Copy the SHA-1 into Firebase (Project settings > your Android app > Add fingerprint). Copy the BASE64 text (between START/END) into a repo secret named `DEBUG_KEYSTORE_BASE64` (Settings > Secrets and variables > Actions). Then delete `generate-keystore.yml`, and delete that workflow run.
4. **google-services.json**: after adding the SHA-1, download the new file from Firebase and either put it at `app/google-services.json` or save its full text as a secret named `GOOGLE_SERVICES_JSON`.
5. **Rules**: Firebase > Firestore > Rules: paste `firestore.rules` and Publish.
6. **Build**: push to GitHub. The "Build NetScholar Debug APK" workflow prints the SHA-1 in its log and run summary and uploads `netscholar-debug-apk`.

The first build works even before steps 3-4 (the APK just can't sign in yet).

## Notes
- No Gradle wrapper is included; the workflow installs Gradle 8.10.2 itself. For Android Studio, open the folder and let it create the wrapper.
- minSdk 26, so the adaptive launcher icon in `mipmap-anydpi-v26` covers every supported device.
- Quota-saving: no realtime listeners, no Cloud Functions or Firebase Storage. Later phases follow the same rules.
