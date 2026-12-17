# NetScholar (Phase 15)

Global learning network for students of any school. Kotlin + Jetpack Compose (Material 3), Firebase Auth (Google Sign-In) and Cloud Firestore. Package: `com.netscholar.app`.

## Phase 0a includes
Royal theme (Light/Dark/System), 3D "N" logo (in-app and launcher icon), Google sign-in, 3-step onboarding wizard (country, any institution, faculty, department, level, year, unique username), bottom navigation + side drawer, profile with badges and follower counts, settings/theme, feedback, privacy, terms, about the author, and `firestore.rules` for `users`, `usernames`, `public_profiles`, `feedback`.
## Phase 0b adds
- **Materials**: Create tab (Next -> Preview -> Submit). PDF/Word files upload to the POSTER'S OWN Google Drive (drive.file scope, anyone-with-link can view); links need no Drive. Feed shows My Institution or Explore Global, 15 per page, pull-to-refresh + Load more (no live listeners). Save bookmarks, delete own posts (also deletes the Drive file).
- **Study groups**: create, join, leave, text chat (last 50 messages, members only).
- Sort order uses time-sortable document ids, so no Firestore composite index is needed.
- Not yet: sharing materials inside a group (later), images, ratings, polls, quizzes, follow, reports.

## Phase 15 adds: launch safety, achievements and editing
- **Delete my account** (Settings): type DELETE. Removes the profile, username, posts (and their Drive files if Drive access is available), groups, quizzes, events and comments you created, then closes the sign-in. The admin account cannot be deleted this way. Comment deletion needs a one-time Firestore index: when the app first tries, Firebase may log a link to create a collection-group index for `comments` on field `authorId`. Google Play also needs a web page where people can request deletion; add one to your listing.
- **Crash reports**: Firebase Crashlytics (free). Crashes appear in the Firebase console under Crashlytics. They need `google-services.json` in the build. The Privacy Policy mentions it.
- **App Check** is added but NOT enforced. It only works for apps installed from Google Play. After you publish on Play, turn on enforcement for Firestore in Firebase > App Check.
- **Achievements** (drawer): 12 badges for posting, commenting, quizzes, ratings, polls and daily streaks, with progress bars and a streak counter. Unlocked badges show on your profile. These are fun badges: counters can only grow by 1 per write, but they are not tamper-proof.
- **Edit your own post**: Post > Edit post (title, course, details, level, category, colour). Search words are rebuilt.
- **Group admin tools**: group page > **Members** to see everyone, **Remove** a member, or **Make admin** (hand the group over). Handing over makes you a normal member.
- **Block** a person (their profile, or inside a private chat): you stop seeing their posts, comments, group messages and DMs, and the database refuses private chats from them. **Blocked people** (drawer) lets you unblock.
- **Report a private message**: hold a message you received. The admin cannot read private chats, so these reports show the text you chose to share, and the admin can suspend the author or dismiss.
- Re-publish `firestore.rules` after updating.

## Phase 14 adds: lecture timetable, course reps and a fuller admin dashboard
- **My Lectures Timetable** (drawer): every institution's lectures, tests, exams and events. Pick a day (Mon-Sat) or "This week", then filter by level, department and a search box (venue, course code or title, e.g. "LT1 E" or "COM 203"). Filters work on what is already loaded, so they cost nothing.
- **Course reps**: the admin appoints ONE Course Rep (head) and ONE Assistant per department (Admin Dashboard > **Reps**). Only they can add venues and lectures, and only for their department. They get a badge.
- **No clashes**: a venue can host one class per start time. A second department trying the same venue, date and time is refused and told who has it. A venue can be used by many departments at different times.
- Dates must be today or later (Monday to Saturday). Reps can repeat a class weekly for up to 8 weeks, add a colour or banner photo (in their own Drive), **reschedule**, **cancel**, **adjourn** (with a note, e.g. till further notice), **end** a class, or delete it. A class reads **Ongoing** from its start time until the rep ends it (or the day ends).
- **I'm interested**: counts you, sets alarms 30 minutes before and at the start (they ring offline), and puts the class in your bell if it is cancelled, adjourned, moved or removed (checked when the app opens; the alarms are fixed automatically).
- **Reps' room**: for each venue and day, the reps who use it chat in one room that closes after that day.
- **Admin Dashboard tabs**: Overview (member, post, group, quiz, timetable and report counts), Reports, People, Ambassadors, Alumni, Welcome, **Reps**, **Announce** (a notice in everyone's bell for 24 hours), **Feedback** (read and delete what users sent).
- Optional TTL policies (Firestore > TTL): collection groups `lectures`, `venue_days` and `messages` on field `deleteAt`.
- Re-publish `firestore.rules` after updating.

## Phase 13 adds: notification bell and welcome posts
- **Notification bell** (top bar, with an unread count): admin announcements and welcome notices. Items vanish after 24 hours, can be marked read or unread, and each type can be switched off in the bell screen. Read marks and preferences stay on the phone. Class and event updates will use the same bell in the next phase. Nothing is pushed to people who are offline; the bell refreshes when the app opens or the bell screen is opened.
- **Welcome posts (admin)**: Admin Dashboard > **Welcome**. When 5 or more new members have joined since the last welcome post, the bell tells you. Write the message (a friendly default is filled in), add an optional banner photo (saved in YOUR Drive), and the new members fill in automatically (up to 200). The post appears at the top of the **global feed with everyone**, and in each **institution's feed with only that institution's members**.
- People can **like** the welcome post and **comment** on it.
- One-time setup (optional but recommended): Firestore TTL policy on collection group `announcements`, field `deleteAt`.
- Re-publish `firestore.rules` after updating.

## Phase 12 adds: search, institution list, locked files, group photos
- **Search** (magnifier in the top bar, also in the drawer): Materials (handouts, questions, course codes like COM203), People, Groups, Institutions. Filters: My institution / Everywhere, level, department, type. Each search reads at most 50 items and runs only when you press Search. Posts and groups made before this phase have no search words yet, so they will not appear in search.
- **Country and institution picker** at sign-up: type a country, pick it, then pick your institution from the suggestions or type your own. The world list (open data, MIT licence, from github.com/Hipo/university-domains-list) is downloaded once over HTTPS and stored on the phone. Coverage is not complete (polytechnics and colleges are often missing), so typing your own school always works.
- **Locked materials**: on your own uploaded file tap **Lock this file** (the public Drive link is switched off) or **Open this file to everyone**. Others see a lock and can **Request access**; you approve and Google Drive adds that person's Google account. Links to other websites cannot be locked. A person's Google email is shared only with the file owner.
- **Group photo**: the creator can set a group photo when creating a group and change it later (**Change group photo**). It is saved in the creator's Drive and shown as the group's banner in lists, search and the group page.
- Re-publish `firestore.rules` after updating.

## Phase 11 adds: profile editing, ambassadors, alumni association
- **Edit profile**: Profile tab > Edit profile. Change name, faculty, department, level, year of admission and institution type any time (the institution itself stays fixed).
- **Institution ambassadors**: Admin Dashboard > **Ambassadors**: look up a username and **Crown as Ambassador** (royal crown badge) or **Remove ambassador title**. An ambassador gets **Ambassador Desk** in the drawer to suspend/unsuspend members of THEIR OWN institution and to approve alumni requests. They cannot suspend you or other ambassadors, and cannot touch other institutions.
- **Alumni Association** (drawer): alumni, lecturers and professors join by request. Students can ask only in their final stage: university 400 level, 500 level or PG; polytechnic after 2 years; college after 3 years (based on level, year of admission and the institution type in the profile). The ambassador of that institution or you approve; approval gives the member a badge.
- **Onboarding** now asks the type of institution (University, Polytechnic, College, Other).
- **Group chat messages disappear after 24 hours** (hidden on the phone, deleted by Firestore TTL). Add a TTL policy: collection group `messages`, field `deleteAt`. DMs keep their one-time extension.
- **More Google tools** in the Learning Hub: Sheets, Slides, Forms, Calendar, Keep, YouTube, Chat, Flow and Excel (web).
- Admin Dashboard tabs: Reports, People, Ambassadors, Alumni.
- Re-publish `firestore.rules` after updating.

## Phase 10 adds: updates, Gemini fix, colourful posts, code snippets, badges
- **In-app updates (no redistributing).** Every push to your default branch builds the APK and publishes a **GitHub Release** (`netscholar.apk` + `latest.json`). The app checks it on start (and in Settings > Check for updates). Users tap **Download and install**; Android asks once to allow installs from NetScholar.
  - **Make an update mandatory**: put `[force]` in the commit message. Everyone on an older build then sees a blocking "Update required" screen until they install. Normal pushes show a dismissible "New update available" box.
  - Requirements: the repository must be **public** (the app downloads from `github.com/<owner>/<repo>/releases/latest/download`); keep using the SAME `DEBUG_KEYSTORE_BASE64` secret forever (Android only installs an update signed with the same key); each build's number is the GitHub run number, so newer builds are always higher.
  - The first build with this phase must still be installed by hand once. After that, updates come from inside the app.
- **Gemini chat fix.** When Gemini is overloaded (busy) or a model's free limit is used up, the app now tries other models (each has its own limit), waits and goes round again up to 3 times, and shows a clear message with a **Try again** button.
- **Coloured posts.** Pick a background colour (10 gradients) for any post or question; it shows as a big colourful card in the feed.
- **Code snippets on questions.** Add code in 17 languages; it shows as a dark code box with line numbers and coloured keywords, strings, numbers, comments and function names.
- **Badges instead of the word "Verified"**: a gold check seal for verified students and a gold star for contributors, on posts, comments and profiles.
- Direct messages already have voice notes: open a chat, tap **Attach**, then **Voice note**.
- Re-publish `firestore.rules` after updating.

## Phase 9 adds: reports, admin dashboard and quiz banners
- **Report** on posts, comments, quizzes and study-group messages (hold a message to report it). Reasons: Spam, Inappropriate Content, Wrong/Harmful Info, Harassment, Plagiarism. One report per person per item. You cannot report your own content.
- **Admin Dashboard** (drawer, only for the admin account): open reports, newest first. **Delete content**, **Dismiss**, or **Delete content and suspend author**. A second tab lets you **suspend or unsuspend** anyone by username. Suspended people cannot post, comment, message, vote or join anything; on their next sign-in they see a suspension notice.
- The admin can only delete paths of the exact expected shape, so a faked report cannot make the admin delete something else.
- **Quiz banner**: when setting a quiz, attach an optional banner picture. It is compressed and saved in the CREATOR'S OWN Google Drive; quizzes show it as a fancy header with the title on top (a royal gradient is used when there is no banner). Deleting the quiz deletes the banner from the creator's Drive.
- Re-publish `firestore.rules` after updating.

## Phase 8 adds: CBT polls and peer quizzes
- **CBT poll on a question**: Create > Question > tick "Add a CBT poll": 2-5 options, mark the correct one, choose the points, add an optional explanation. Others pick an option and **Submit once**; they instantly see green (right) or red (wrong) with the explanation, and can tap **Show winners** (the first correct answers).
- **Quizzes**: "Quizzes & Groups" tab > **Quizzes**. **Set a quiz** (up to 20 questions, optional time limit, My institution or Global). Others tap **Join quiz**, answer one question at a time (Next / Back / Submit; auto-submits when time is up), see their score with the correct answers, and can open the **leaderboard** (top 10 of the first 50 players, ranked by score then time).
- **Anti-cheat**: correct answers are stored in a separate key document that nobody can read until they have answered. Scores are computed on the phone from the stored answers, so nobody can post a fake score. One attempt per person; the creator cannot play their own quiz.
- Leaderboards and winners load only when tapped (quota friendly). Time taken is measured on the player's phone, so treat it as a tie-breaker only.
- Re-publish `firestore.rules` after updating.

## Phase 7 adds: Google Learning Hub and AI Study Assistant
- Drawer > **Google Learning Hub**: shortcuts that open Google Classroom, NotebookLM, Drive, Docs, Meet and Scholar in the user's own Google account (their app if installed, otherwise the browser). Edit the list in `config/LearningLinks.kt` (NotebookLM may be renamed by Google).
- Drawer > **AI Study Assistant**: Gemini chat using the USER'S OWN free key from Google AI Studio. The key is encrypted with the Android Keystore, stays on the phone, is never written to Firestore, and is erased on sign-out. Requests go from the phone straight to Google, so the questions use the user's quota, not yours.
- The user must confirm they are 18 or older and is warned that free-tier questions may be used by Google. Answers can be in simple English, Hausa, Yoruba, Igbo, Nigerian Pidgin or French.
- The app picks a model that the key can use and remembers it. Google renames and retires models over time, so if chat ever fails with "No Gemini model is available", update `Gemini.kt` or ask for a fix.
- No Firestore rule changes in this phase.
- Privacy Policy and Terms were updated (admin access to groups, DMs, AI assistant).

## Phase 6 adds: events with reminders
- Drawer > **Events**: create an event inside a PUBLIC study group you belong to (title, details, place, date and time). Events appear on the Feed (top 3) and on the Events screen, **ranked by how many people are interested**, with the interested count.
- Tapping **I'm interested** counts you, adds you to the event's group if you are not in it, and sets two reminders on YOUR phone: 30 minutes before and at the start. Cancel any time.
- Reminders are local alarms (AlarmManager) with an alarm-tone notification, so they ring **even with no internet**. They are re-armed after a phone restart.
- Android 13+: allow notifications when asked, and allow **Alarms & reminders** (banner on the Events screen) so reminders ring on time. On some phones, battery savers can still block alarms: set NetScholar to "Unrestricted" battery.
- Limits: editing an event is not available yet (delete and recreate); reminders already set on other phones are not recalled if an event is deleted.
- Optional TTL policy: collection group `events`, field `deleteAt`.
- Re-publish `firestore.rules` after updating.

## Phase 5 adds: private messages (DMs)
- Open anyone's profile and tap **Message**; your chats live in the drawer under **Messages**.
- Text, links, photos, files (PDF, Word, PowerPoint, Excel, text) and voice notes. Photos, files and voice stay in the SENDER'S OWN Google Drive.
- A chat lasts **24 hours**. **Extend 1 day** works once (48 hours max). After that it shows as expired, its messages disappear, and **Start a new chat** begins a fresh one.
- **Blue ticks**: "Sent" until the other person opens the chat, then a blue "Seen".
- Only the two people can read a chat (not even the super admin).
- **One-time setup**: Firebase console > Firestore > TTL > add two policies: collection group `dms`, field `deleteAt`; and collection group `dm_messages`, field `deleteAt`. TTL cleanup can lag; the app already hides expired chats by itself.
- Re-publish `firestore.rules` after updating.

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
