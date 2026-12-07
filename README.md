# NetScholar (Phase 4)

Global learning network for students of any school. Kotlin + Jetpack Compose (Material 3), Firebase Auth (Google Sign-In) and Cloud Firestore. Package: `com.netscholar.app`.

## Phase 0a includes
Royal theme (Light/Dark/System), 3D "N" logo (in-app and launcher icon), Google sign-in, 3-step onboarding wizard (country, any institution, faculty, department, level, year, unique username), bottom navigation + side drawer, profile with badges and follower counts, settings/theme, feedback, privacy, terms, about the author, and `firestore.rules` for `users`, `usernames`, `public_profiles`, `feedback`.
## Phase 0b adds
- **Materials**: Create tab (Next -> Preview -> Submit). PDF/Word files upload to the POSTER'S OWN Google Drive (drive.file scope, anyone-with-link can view); links need no Drive. Feed shows My Institution or Explore Global, 15 per page, pull-to-refresh + Load more (no live listeners). Save bookmarks, delete own posts (also deletes the Drive file).
- **Study groups**: create, join, leave, text chat (last 50 messages, members only).
- Sort order uses time-sortable document ids, so no Firestore composite index is needed.
- Not yet: sharing materials inside a group (later), images, ratings, polls, quizzes, follow, reports.

## Phase 4 adds: voice notes (group chat)
- In a group chat tap **Voice**: **Record** (up to 2 minutes) or **Choose audio file** (up to 5 minutes, max 10 MB). Preview it, then **Send**.
- The audio file is uploaded to the SENDER'S OWN Google Drive; only a link and the length are stored in Firestore.
- Tap **Play** on any voice note to listen (one plays at a time). If streaming fails, an **Open in Google Drive** button appears.
- The app asks for the microphone permission the first time you record.
- Re-publish `firestore.rules` after updating.

## Phase 3 adds: public and private study groups
- When creating a group the creator chooses **Public** (anyone joins instantly) or **Private** (people send a request; the creator is the group admin and accepts or rejects; only members can read the chat).
- An accepted person joins automatically the next time they open that group (no extra tap).
- The group list has My institution / Everywhere. Everyone sees every group's name; private chats stay members-only.
- The super admin (you) can read every group, including private ones, and delete groups.
- Older groups created before Phase 3 count as public.
- Re-publish `firestore.rules` after updating.

## Phase 2 adds
- **Questions**: Create > Question. Text question with an optional photo (screenshot, diagram, handwritten solution).
- **Photos on any post or comment**: compressed on the phone (max 1600px, about 500 KB) and uploaded to the POSTER'S OWN Google Drive. Tap an image to zoom. If an owner removes the file, a friendly note shows.
- **Ratings**: 1-5 stars on every post (one per user, you can change it, not on your own post). Average and count update in one transaction.
- **Comments** (text up to 1000 characters + optional photo), 20 per page, newest first, loaded on demand.
- Deleting a post or comment also deletes your files from your Drive.
- Re-publish `firestore.rules` after updating.

## Phase 1 adds
- **Follow / Unfollow** with live follower and following counts (follow graph stored as ids; one batch per tap; the follow list is loaded once per session).
- **Interests**: up to 10 per user (chips + custom tags), editable from your Profile.
- **Discover**: search by interest, username prefix, your institution, or country (single filter, max 20 results, Search button, no search-as-you-type).
- Tap any post author, search result, follower or following to open their profile.
- Limits: name search is by username only (Firestore has no full-text search).
- Re-publish `firestore.rules` after updating.

## Profile photos
Users' Google account photo is stored as a link (no file storage) and shown on the profile, drawer, post authors and group chat. It refreshes automatically when the Google photo changes. Re-publish `firestore.rules` after updating.

## Extra setup for Drive uploads
1. Google Cloud Console (same project as Firebase) > APIs & Services > Library > enable **Google Drive API**.
2. OAuth consent screen (Google Auth Platform) > Data Access > add scope `.../auth/drive.file`. Add test users, or Publish the app.
3. Re-publish `firestore.rules`.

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
