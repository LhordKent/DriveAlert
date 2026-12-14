# DriveAlert System Audit — 2026-11-11

## Current status (plain English) - last updated 2026-12-14

- **Android release check (2026-12-14).** Driver Management now shows when removal needs Bluetooth confirmation. Offline access may continue until the camera confirms. Gradle confirmed the APK and 369 passing Android unit tests were up to date. The APK signature matches the December 9 release. Live rules, Worker compatibility and camera removal were not verified in this release check.

- **Mobile verification preview (2026-12-14).** A signup using the Android and Firebase emulators displayed the verification screen, the email-sent message, and the automatic continuation instructions. Captured [the mobile screen](output/DriveAlert-Email-Verification-Mobile.png) while the test account was waiting for verification.

- **Push registration repaired (2026-12-14).** Live Worker dc707ce7 required a missing database column, causing HTTP 503 when enabling notifications. Applied D1 migration 0005 and verified the registration query with a temporary row, then verified cleanup. All 12 dispatch tests passed. Chrome retry and live request delivery remain unverified.

- **Driver Management (2026-12-13).** Renamed Additional Drivers and updated its subtitle, title and related Android messages. Installed the current debug build including the alarm changes in place on the TECNO LE6h. Tests skipped by request. Parked speaker check pending.

- **Android alarm update (2026-12-13, local).** All three signs share one repeating alarm at every stage. Only Stage 3 requests the existing combined recording once after confirmed recovery. The current recording can finish before another alarm starts. No firmware changes permitted going forward. All 368 unit tests passed, Android test sources compiled, and the debug APK signature verified. Saved output/DriveAlert-2026-12-13-recovery-reminder.apk. Installed with Driver Management. Parked speaker verification pending.

- **Trusted Contact request push (2026-12-10, local).** The browser notification now covers new pending Driver invitations and opens Requests. The Worker checks every two minutes and retries within 15 minutes, with per-installation deduplication. The web and Worker checks passed. Chromium displayed both notification types with the portal closed using injected test messages. Worker and D1 are live as of Dec 14. The request-capable web release and live request delivery test remain pending.

- **Browser push (2026-12-10, live).** After a verified Trusted Contact signs in, the portal offers to enable Stage 3 system notifications. Enable opens the browser Allow prompt. Settings can also turn push on or off. The web and Worker checks passed, and Chromium displayed a simulated push with the portal closed. Published the portal and notification Worker. Verified the live prompt bundle, service worker, manifest, browser registration preflight, and that unsigned registrations are rejected. An isolated Chrome profile obtained a production FCM token and displayed a live test push with the DriveAlert tab closed. The test registration was removed. A separate live test with two temporary accounts passed through Firestore, the notification Worker and Firebase to Brave with the portal tab closed. The input was a simulated Stage 3 record submitted as the test Driver. Removed the temporary accounts, Firestore records, and browser registration. Physical camera detection was not part of this test. The screenshot retest passed again and Brave reported the notification 1.3 seconds after dispatch. See output/DriveAlert-2026-12-10-brave-push-retest/.

- **Full physical retest (2026-12-07).** Started from released and used three new rehearsal accounts on the TECNO. Registration, offline preview for primary and additional drivers, sandbox cancellation and single grant, handoff, former-driver denial, interrupted retirement recovery, and final release passed. Payment reconciliation briefly stayed pending. Wi-Fi was needed to complete the interrupted release in this run. Sound and volume changes showed Delivered and 280 of 280 local network replies. Actual loudness was not measured. Camera ended released, with zero owners or grants. See output/DriveAlert-2026-12-06-retirement-hard-test.md.

- **Warning Sound and volume hardware retest (2026-12-06).** With the camera enclosed, exercised all five warning sounds at Minimum, Medium, and High, then rapid changes with mobile data off. Received 300 of 300 local network replies, preview commands returned Delivered online and offline, and the live stream resumed without re-pairing. Actual speaker loudness was not measured. Retired the dedicated account and verified the camera is released. Evidence is in output/DriveAlert-2026-12-06-retirement-hard-test.md.

- **Closed-enclosure retest (2026-12-06).** Installed and verified the updated APK on the TECNO. The previous three accounts had retired, so used three fresh accounts. All three streamed offline. Sandbox checkout, physical handoff, corrected retirement retry message, and fresh registration passed. Left the camera released with zero owners, active grants, and pending operations. The existing firmware was used. Results are in output/DriveAlert-2026-12-06-retirement-hard-test.md.

- **Warning preview camera drop (2026-12-06).** Reproduced on the TECNO. The speaker played and the camera dropped off the hotspot while the phone app and hotspot stayed running. Bluetooth setup restored the connection. Video streamed for a full minute without audio and stayed connected during a later Minimum volume retest. Both settings preview through the same camera command used for Stage 1 warnings. A camera reset during playback is possible, but the unit's reset reason was unavailable. No code changed.

- **Former primary handoff message (2026-12-06).** Fixed the Worker response when the former primary retries an already completed retirement. Android explicitly confirms the loss of access and no longer tells a user to refresh to regain camera access. Android build and unit tests passed, and all four retirement emulator tests passed, including the new retry assertions. The APK was built locally and remains uninstalled. Published Worker c3412c36-6d4f-49ef-a75c-0e27a83de4fc and verified that the live retirement endpoint requires authentication.

- **Web notifications (2026-12-06).** Added a bell to the Trusted Contact portal on desktop and mobile. It shows unread shared alerts and pending connection requests while signed in. Reviewing a Driver’s shared history clears that Driver’s count, and resolving a request clears it from the bell. Also restored the Dashboard alert banner’s link role for screen readers. The build, lint, typecheck, 77 unit and component tests, and nine browser tests passed. The website update is local.

- **Offline connection message (2026-12-06).** Removed the line about previously verified access from the generic device-access error. It now says only “Connect to the internet and try again.” Android unit tests and the build passed. The signed update was installed in place and hash-verified on the TECNO. The camera remains released.

- **Retirement and additional-driver hard test (2026-12-06).** Used four dedicated rehearsal accounts. Sandbox cancellation granted nothing. Successful checkouts, removal, re-addition, leaving, handoff, offline preview, former-primary denial, interrupted retirement recovery, and fresh-account camera registration passed. Final release verified with no owner, active grants, or pending retirement. Physical stale-key, fresh PIN, cold power cycle, calibrated offline monitoring, and live verification email delivery were not exercised. Report at output/DriveAlert-2026-12-06-retirement-hard-test.md.

- **Physical retirement released the camera (2026-12-06).** The camera accepted retirement over Bluetooth. The Worker could prepare the operation but could not finish because the checkout writer role lacked Firestore delete permission. Added only that permission and retried Finish retirement. Verified RELEASED in Firestore with zero primary drivers, zero active additional drivers, and no device credentials. Left the camera free for the re-defense. Fresh signup and registration after this retirement were not attempted.

- **Disconnect before retirement (2026-12-06).** Entering or resuming Bluetooth retirement now keeps an active Wi-Fi camera connection visible. Device Connection shows the normal green Connected status and Disconnect control. Disconnect sends the existing camera command to return to Bluetooth setup while preserving the pending retirement request. Android build and unit tests passed, and the signed retirement-disconnect APK was installed and hash-verified on the TECNO. Physical retirement remains untested.

- **Offline camera reconnect (2026-12-06).** Android now accepts previously verified, camera-backed authorization for repeat Bluetooth setup, preview, and monitoring. Accounts and first registration still require internet. New retirement uses the ESP32 key-rotation flow. Former-driver claim checks passed Worker emulator tests and were deployed in Worker version b1b5eaf0-604d-404b-a988-032df7382889. Verified that the live route rejects unauthenticated requests. The physical retirement and fresh registration test is pending. Android build and unit tests passed. Installed the signed offline-camera APK on the TECNO. The user verified that the existing primary driver could reconnect and stream live video with mobile data off.

- **Camera registration reset (2026-12-06).** After the firmware recovery, removed the registration marker, primary-driver assignment, and former owner credential in one Firestore commit. Verified no account holds the camera. Existing accounts and history were preserved. Fresh registration and Camera Preview remain pending.

- **ESP32-CAM recovery firmware (2026-12-06).** Built with Arduino-ESP32 3.3.12. Firmware authorization tests and package checks passed. Confirmed the board identity, flashed and verified all four images, then erased only NVS to clear the stale owner key, Wi-Fi credentials, and Bluetooth pairing data. After reboot, DriveAlert-E9D4 started Bluetooth setup with a new pairing PIN. Serial reported a core dump data check error during startup before Bluetooth came up. Current-owner pairing and Camera Preview are pending. Package at output/DriveAlert-2026-12-06-ESP32-CAM-recovery.zip.

- **Retirement rollout and TECNO hardware test (2026-12-06).** Worker version 4dd92a97-7ee2-48b4-bc93-da3e62c42bd5 and Firestore rules are live. The retirement route answered the expected method check. The signed APK output/DriveAlert-2026-12-06-hardware-test.apk was installed in place on the TECNO, matched the tested APK hash, kept the original install identity and sign-in, and showed existing calibration. The Android build, 364 Android unit tests, 14 Android emulator checks, 60 Worker tests, and 40 Firebase emulator tests passed. One initial emulator run timed out. The full rerun passed. Bluetooth found the assembled camera. The signed-in account has no current camera grant and Firestore assigns the camera to another test account. The phone also hit an online authorization timeout. Live checkout, preview, retirement, and final release are pending access through the current primary account. Ownership and Firebase data were left in place.

- **Automatic email verification (2026-12-04).** Android and the web portal check Firebase when users return from the email link and every five seconds while the verification screen is visible. Users continue automatically once Firebase confirms the address and DriveAlert finishes account setup. Both builds passed, along with 364 Android unit tests, 77 web unit and component tests, 11 Android emulator checks, and the browser auth and cross-browser checks. The website-to-Android signup handoff passed. The web update is live on Firebase Hosting version `64b19a277d495f7c`. All four live files matched the production build. The live sign-in, registration and signed-out dashboard redirect checks passed. The Android update is local. Live Gmail delivery remains untested. The unrelated web history assertion rejects valid times with a leading zero.

- **Sealed camera retirement (2026-12-03).** The assembled PCB cannot be flashed. The revised Android and Worker flow transfers the primary app role to an active successor or releases it for the next verified Driver to register through the normal device flow. Android verifies internet access before a new camera connection or drive. The existing camera can still accept legacy cached credentials from older clients. The Android build, 364 unit tests, 14 Android emulator checks, 60 Worker tests, 40 Firebase emulator tests, and the host test of the previous camera authorization firmware passed. Former primary accounts cannot reclaim the same camera directly after retirement. The standard Additional Drivers checkout remains available. The confirmation explains that retirement is free, the driver loses camera access, and the next primary driver must add them back through a one-time ₱500 sandbox checkout. The signed local APK is output/DriveAlert-2026-12-03-retirement-disclaimer.apk. The cloud rollout and parked two-phone check in [the sealed camera re-defense checklist](drivealert-iot/deployment/DEVICE_SUBSCRIPTION_RELEASE.md#re-defense-with-the-sealed-camera) are pending.

- **Primary driver retirement (2026-12-02).** In Android Additional Drivers, the primary driver chooses an active additional driver as successor or releases the camera if no active drivers remain. The camera invalidates the former key and session, clears saved Wi-Fi, and supports resuming retirement after a lost response. The Android build, 364 unit tests, 14 Android emulator checks, 58 Worker tests, 39 Firebase emulator tests, firmware host test, and AI Thinker ESP32-CAM build passed. Local APK and firmware are in output. Live rollout, flashing, and the two-phone tests in [the re-defense checklist](drivealert-iot/deployment/DEVICE_SUBSCRIPTION_RELEASE.md#primary-driver-retirement-re-defense) are pending.

- **Synced Driver Alerts (2026-12-02).** Driver Alert History has a Synced filter showing successfully shared Stage 3 records with their warning times and detected signs. Stage 3 started and Stage 3 continued have distinct labels. The Android build, 364 unit tests, and three emulator UI tests passed. Installed in place on the TECNO LE6h and Huawei JLN-LX1 at 12:59 AM Manila on December 2. Both installed APKs matched the tested build, both apps launched, and the existing database and settings directories were preserved. Verified the new filter on the TECNO with its existing shared records.

- **Facial visibility reminder timing (2026-12-02).** Blocked eyes, blocked mouth, both regions blocked, and loss of face tracking repeat after 15 seconds. Low-light reminders remain at 30 seconds. The first facial warning still qualifies after 3 seconds, and recovery still takes 2 seconds. The Android build and all 364 unit tests passed. Signed APK: `output/DriveAlert-2026-12-02-15s-face-reminders.apk`. Installed in place on the TECNO LE6h and Huawei JLN-LX1. Both installed APK hashes matched, both apps opened, and each phone retained its existing database and settings directories. Physical speaker verification is pending.

- **Monitoring Activity hidden (2026-12-02).** Android Driver Settings no longer offers the Monitoring Activity screen. Driver Home can still start monitoring and open Camera Preview. Monitoring Logs remain in Settings. The Android build, 364 unit tests, and three emulator UI tests passed. Installed in place on the Huawei JLN-LX1 at 12:21 AM Manila on December 2. The installed APK matched the tested build, the app launched, and the existing database and settings directory were preserved.

- **TECNO time-format update (2026-12-01).** Installed `output/DriveAlert-2026-12-01-ui-time-cleanup.apk` in place. The installed APK hash matched, the app opened, and the original package identity, local database and settings directories were preserved.

- **Warning Sound, Alert History and time display (2026-12-01).** Removed the Device application and Debug speaker test panels, kept sound previews and the minimum-volume notice, and hid session IDs in Alert History and Alert Detail. Android and web show 12-hour clock times with AM/PM, including Monitoring Logs, Trusted Contact alerts and admin payment history. Both builds passed, along with 364 Android unit tests, nine Android emulator checks, 77 web unit and component tests, and six browser tests. The signed APK is at `output/DriveAlert-2026-12-01-ui-time-cleanup.apk`. Website publishing is pending.

- **Stage 3 eye-closure alarm (2026-12-01).** After the spoken advice finishes, the selected alarm now repeats about every 2.3 seconds while both eyes stay closed. Passed all 364 Android unit tests, the Android build, and the camera speaker test with a simulated player. The signed APK is available at `output/DriveAlert-2026-12-01-stage3-eye-alarm.apk`. Physical speaker playback still needs a parked test.

- **Automatic Android history cleanup (2026-12-01).** All 18 focused emulator tests passed. Triggered the registered hourly cleanup job against an isolated database with one-day retention. It removed expired alerts and logs with their associated signs and events, while preserving recent records, active sessions, Manual-mode history, and calibration.

- **Huawei update (2026-12-01).** Installed the same software audit APK as the TECNO on the Huawei JLN-LX1 at 10:05 PM Manila. Verified the installed APK and preservation of the local database and settings directories. The app opened to the sign-in screen.

- **Release acceptance retest (2026-12-01).** The payment backend and checkout screens passed with simulated Maya responses. The browser suite reproduced a password-reset failure immediately after logout. A separate browser run that waited for the reset page successfully replaced the password. See the [acceptance retest](#release-acceptance-retest--2026-12-01).

- **TECNO update and backend release (2026-12-01).** Installed the software audit fixes on the TECNO at 8:37 PM Manila. The app stayed signed in, and its local database and settings files were preserved. The notification Worker, Firestore rules, and website are live. The database migration applied successfully and the existing Firestore indexes match the project.

- **Audit fixes 1–4 (2026-12-01).** The separate fix branch prevents overlapping Stage 3 sends, closes stale deliveries after reapproval, preserves web signup details on another browser or Android, and labels delayed messages in Manila time. See the [regression retest](#audit-fixes-14-and-regression-retest--2026-12-01). Issue 5 is deferred.

- **Hard test without IoT (2026-12-01).** Reproduced two Stage 3 retry failures, incomplete profiles when signup moves browsers, misleading delayed-alert times, and malformed requests returning server errors. The [current software hard test](#software-hard-test-without-iot--2026-12-01) records the results and coverage.

- **Primary driver identity (2026-12-01).** Android shows who added an active shared device, using the name saved with the grant and the primary driver's email from the Worker. The Worker verifies that the signed-in additional driver still has active access. The Android build, 361 unit tests, two emulator screen tests, and 42 Worker tests passed. Deployed the Worker and installed the APK in place on the TECNO at 12:41 AM Manila. Verified the name and email on the live shared device, the installed APK hash, and preservation of the app data and sign-in.

- **Android invite and device directions (2026-12-01).** The Trusted Contact invite explains which details are shared, including the saved phone number after approval, without displaying the sender's name or email. Additional Drivers uses plain Bluetooth pairing and registration directions. Passed 361 Android unit tests and two emulator screen tests. Installed in place on the TECNO and verified its app data and sign-in were preserved. The emulator was shut down.

- **Hard test without IoT (2026-11-30).** Reproduced duplicate Stage 3 push submissions during overlapping retries and loss of sign-up details when a contact first signs in through a different browser. The tested app, portal, database and server results are in the [software hard-test report](#software-hard-test-without-iot--2026-11-30).

- **Timing audit (2026-11-30).** Added the teammate handoff in [DriveAlert timing audit](TIMING_AUDIT.md), covering alerts, speaker playback, camera recovery, contact delivery, checkout and retention. Verified 363 Android unit tests, 73 web tests, 44 Worker tests, 37 Firestore emulator tests and two native firmware checks. Real camera and speaker latency and live push delivery still need measurement.

- **Bluetooth recovery (2026-11-30).** On the Starting camera screen, replaced the two Bluetooth recovery buttons with “Go back to Bluetooth setup”. It keeps the manual-restart confirmation and opens Bluetooth discovery on the phone. Passed the Android build, three focused unit tests, and an emulator test for Cancel and confirmation. Installed the APK on the TECNO at 1:33 AM Manila with app data preserved. The installed APK hash and launch were verified.

### 2026-11-30 — Sandbox checkout rollout

- **Physical additional-driver check (2026-11-30).** The user reported Gabriel Borces could connect and use the camera on the second tap of the saved Bluetooth device. The first attempt showed a provisioning-status message. TECNO logs show Wi-Fi setup completed at 1:17 AM Manila. The exact cause of the first failure was not captured.

- **Admin receipt labels (2026-11-30).** The web preview identifies the additional driver, labels the main driver as the person who started checkout, and displays “Payment successful” with the amount and confirmation time. The reference is hidden. The user asked to preview the change before publishing.

- **Hosted card form fix (2026-11-30).** Cloudflare Workers rejected the redirect mode used for outgoing Maya requests. Switched to manual redirects with status handling, added one reference-checked creation retry, and deployed the Worker. The affected live order recovered a Maya-hosted link, and the TECNO displayed Resume checkout. The live card submission is pending.

- The ₱500 sandbox checkout is enabled on the live Worker. The Firebase rules, index, and web admin Payment history are published. Cloudflare checks payment status every two minutes.
- The live TECNO owner session received HTTP 200 from checkout and HTTP 403 from the admin-only receipt endpoint. The current web assets serve both admin and payment return.
- Passed 363 Android unit tests, 7 Android checkout screen checks, 43 Worker tests, 37 Firestore rules tests, 73 web unit/component tests, and 20 browser tests. Four cross-platform browser audit cases were skipped. Actual Maya Sandbox payment and cancellation passed with isolated Firebase data. Duplicate starts and repeated confirmation produced one receipt. A full payment on the live Firebase project and physical camera pairing are still untested.

### 2026-11-30 — Email searches with no match

- On Android, both invite screens show **No match found for this email** below the search field and offer a connection code as a fallback.
- The APK built and 363 Android unit tests, nine Android emulator checks, and six email lookup service tests passed. Physical-phone testing of the message is pending.

### 2026-11-29 — Maya Sandbox additional-driver checkout

- At 11:54 PM Manila, installed the background payment-status cleanup on the TECNO LE6h with app data preserved. The build and Android unit tests passed. Opened Additional Drivers on the phone and verified that the warning only triggered by opening the tab is gone.

- At 11:18 PM Manila, updated the TECNO preview in place with standard payment labels and one short sandbox disclaimer. The APK hash matched, its app identity and data directories stayed the same, and DriveAlert opened. All seven Android checkout checks and three focused browser tests passed after the wording change.

- Installed the Android preview on the TECNO LE6h at 11:14 PM Manila. The updated app opened, its APK hash matched, and its original install time, app identity, and data directories were preserved. The payment server and admin website still need the coordinated rollout.

- Checkpointed current Android, web, and Worker source as `a2af245d` on GitHub, then implemented checkout on `codex/maya-sandbox-checkout`.
- Android **Additional Drivers** shows a one-time ₱500 test checkout. The Worker independently verifies payment and activates the new driver's access in Firestore. The web admin shows successful test payments per device.
- Passed 363 Android unit tests, 7 Android checkout screen tests, 43 Worker tests, 37 Firestore rules tests, 73 web unit and component tests, and 20 browser tests. A real Maya Sandbox test card completed the flow through background activation in Firestore Emulator and produced exactly one admin receipt. The release still needs deployment approval, a dedicated Maya Sandbox webhook, and a physical Bluetooth pairing check. See `output/sandbox-checkout-verification/TEST_RESULTS.md`.

### 2026-11-28 — Cancel stale mouth-blocked warnings

- A clear mask reading below 0.50 cancels the automatic warning countdown. To speak, the app now needs fresh mask evidence of at least 0.80 from the same warning interval, including after waiting for Stage 3 audio.
- Replayed the recorded false warning and confirmed it stays silent. Sustained obstruction still qualifies and stale readings cannot trigger speech. All 363 Android unit tests passed, and the APK and instrumentation sources built.
- Installed and launched `output/DriveAlert-2026-11-28-mouth-warning-freshness.apk` on the TECNO LE6h at 9:26 PM Manila. The installed hash, original app identity, and launch were verified. Parked-camera comparisons with an uncovered mouth and a real mask are pending.

### 2026-11-28 — More tolerant Regional Lighting

- Lowered the Regional brightness cutoffs from 15/35 to 10/30. Previously usable checks continue through brief bad light if the camera has fresh, valid measurements. A lighting-driven pause now needs five continuous seconds of bad light.
- All 360 Android unit tests passed. The APK and Android instrumentation sources built. Installed `output/DriveAlert-2026-11-28-regional-lighting-5s.apk` in place on the TECNO LE6h at 4:10 PM Manila and verified its hash, original app identity, and launch. Parked-camera retesting is pending.
- A later TECNO trace caught the reported “Mouth blocked” warning while lighting passed and the current mask score was zero. Earlier mask-score spikes had kept the obstruction flag on, which withheld the mouth reading. Two confirmed yawns also appeared when the mouth reading was available. The follow-up alert the user described as a yawn had Stage 3 and eye-closure records in the captured window, with no new yawn record. The user stopped monitoring.

### 2026-11-28 — Edit profile now includes suffix

- Android and web show **Suffix (optional)** after Last name. Edit profile fills in the saved value. Users can add, change, or clear it, and the name shown with their connection code updates on save.
- Passed 357 Android unit tests, two Android emulator tests, 73 web unit and component tests, and seven browser tests. The browser and Firebase emulator checks verified saved edits and removal. The live website serves the tested build.
- Installed the signed Regional build on the TECNO at 3:20 PM Manila. The installed APK matches `output/DriveAlert-2026-11-28-edit-profile-suffix.apk`. The app UID and original installation time match, and DriveAlert opened successfully.

### 2026-11-28 — Web admin device directory

- Built a separate read-only admin page with the DriveAlert logo and portal styling. It lists each device and its main driver. Open a device to see active and pending additional drivers.
- The web app and Worker require the account's verified Firebase admin claim. The Worker returns only device labels, driver names, and current access status. Simulated payments and Trusted Contacts are absent from the admin page.
- Published Firebase Hosting release `fa1aa6b6e60ddf0f` and Worker version `cd4463ea-cfc1-4b69-b4ec-c1480b6d5514`. Provisioned the designated Firebase Auth account with the admin role. Confirmed live browser sign-in, one real device with its main driver, one additional driver in the detail view, and sign-out. The live API returned 401 when signed out and 403 without the admin role. Verified the served assets match the local build.

### 2026-11-28 — Regional lighting on Android

- The new default checks light near each eye and the mouth. One shaded feature can pause its own reading while the other signs remain available. Very dark views still pause all checks and follow the existing whole-face warning timing.
- Built the Regional and Classic fallback APKs in `output/`. Both passed 357 unit tests and compiled Android instrumentation tests. The old method remains available through the build flag, with no Settings switch.
- Installed the Regional APK on the TECNO LE6h as an in-place update at 3:07 PM Manila. The installed APK hash matched, the app UID and original installation time stayed the same, and DriveAlert opened. Parked-camera and audible warning checks are pending. No ESP32 reflash is needed.
- The driver reported normal operation in bright light and false mouth-blocked warnings with light behind them. The follow-up parked trace was a deliberate mask-on trial and did not reproduce the reported false warning. All 72 logged mouth lighting samples stayed available. The trace contained a Stage 1 eye-closure warning. The eye posture at that point was unlabeled. The original false warning remains open.
- The driver later reported that a yawn held for about seven seconds gave no warning and a second attempt did. The phone had already rotated out those readings. The follow-up trace captured an idle preview without driver lock, so the cause of the missed yawn remains open.

### 2026-11-27 — Light and Dark appearance
- Added **Settings → Appearance** on Android and web. Dark is the default. The choice is saved on the phone or in the browser and applies to sign-in, settings, monitoring, and alert screens. Android also updates the system bar icons.
- Android and web builds passed. All 346 Android unit tests, 23 Android emulator tests, 69 web unit and component tests, and 10 browser tests passed. Verified the Android appearance setting, system bars after recreation, and all three warning stages.
- Light mode is live on Firebase Hosting. The served HTML, JavaScript, and CSS match the tested build. The signed Android installer is `output/DriveAlert-2026-11-27-light-mode.apk`. Its signature matches the prior release. No physical phone was connected for installation.

### 2026-11-27 — Published sign-up and invitation-name updates
- The website, Firestore rules, and invitation Worker are live. Verified the served web assets against the tested build, read back the active rules, and confirmed the new Worker version serves traffic. The live form passed checks at desktop and phone widths without creating accounts. The live Firebase policy passed the password boundary and special-character checks.
- Release tests passed on the signed APK and local Firebase. All 10 Android, six browser, 37 Firestore rules, and 20 Worker checks passed. Tests covered email verification and profile edits with and without a suffix, sign-in with an older password, and replacing it through the reset email.
- The signed Android installer is `output/DriveAlert-2026-11-27-signup-suffix-and-password.apk`. Its signing certificate matches the previous installer. No physical phone was connected for installation.

### 2026-11-27 — Stronger passwords for sign-ups and resets
- Live Firebase Authentication now requires at least eight characters with an uppercase letter, a lowercase letter, and a special character. A digit is optional. Existing passwords remain valid for sign-in.
- Read back the live settings and checked valid and invalid samples through the Firebase SDK without creating or changing an account. Android and web sign-up now explain and check the same requirements before submission. Both builds passed, along with 345 Android unit tests, nine Android emulator tests, 69 web unit and component tests, and three browser tests.

### 2026-11-27 — Optional suffix on Android and web sign-up
- **Suffix (optional)** follows Last name. First, middle, and last name fields remove numbers during typing or pasting. The suffix allows numbers, trims surrounding spaces, and is saved with the profile after email verification if filled in. Full names and new invitations include it, and editing other profile details preserves it.
- Passed 345 Android unit tests, nine Android emulator sign-up and authentication checks, 68 web unit and component tests, five browser tests, 37 Firestore rules tests, and 20 Worker tests. The browser sign-up test verified the name after email verification, sign-in, and a profile edit. The Android and web builds passed.
- The Firebase rules, website, and Worker are live. The Android installer is ready and physical-device installation is pending.

### 2026-11-25 — Show additional driver names and phone numbers
- The read-only Worker route checks device ownership and current membership, then returns the saved phone number. Android omits the Active · Demo subscription row label. Passed 345 Android unit tests and 20 Worker tests, including the Firebase emulator integration. Android UI tests compiled. The Android emulator lacked disk space, so the list was verified on the updated TECNO with an existing membership. Worker version `91473325-f0ae-4c50-8540-7e51d6306046` is live. Installed in place at 11:12 PM Manila with app data preserved.

### 2026-11-25 — Fix BLE provisioning status text
- Corrected a garbled ellipsis in the saved-network check message. Android build and unit tests passed. Installed in place on the TECNO at 11:00 PM Manila and verified the account, settings, and alert database.

### 2026-11-25 — Match the Remove driver button to Search
- Subscriptions & Drivers uses the same filled red button for Remove driver and Search. Removal still requires confirmation. Built the debug APK and passed Android unit tests. Included in the 11:00 PM Manila TECNO update.

### 2026-11-25 — Remove ended device access from the lists
- Pending and active entries are shown. Removed drivers and other ended entries disappear from the primary driver list and the recipient’s shared devices. Firestore retains ended records so the camera can reject old credentials. Passed five emulator UI checks and Android unit tests. Installed on the TECNO with account, settings, and alert database preserved.
- Published D1 migration 0003, the Worker, and Firebase Hosting. Verified the web assets, a signed-in device lookup, and a Trusted Contact match without sending an invitation.

### 2026-11-25 — Immediate additional-driver access
- Add driver grants access in one owner-only demo transaction. Existing pending grants can be activated by the primary driver without a second demo event. The first authenticated Bluetooth session presents a one-time notice.
- Passed 345 Android unit tests, 11 emulator UI and storage tests, 37 Firestore rules tests, and 19 Worker tests. Candidate APK is F:/DriveAlert-direct-device-access-2026-11-25/android/app/outputs/apk/debug/app-debug.apk. Published the Firestore rules and verified their live source. Installed the matching APK on the TECNO at 10:23 PM Manila and confirmed the original account, settings, and alert database. Physical Bluetooth verification is pending.

### 2026-11-25 — Email-first additional-driver invitations
- Removed the email discovery switch in the updated Android and web clients. Exact-email lookup finds active, verified recipients eligible for the invitation. The primary driver’s device invitation starts with email, keeps the connection-code option, and shows the name and email before Send invite. Device access starts after the recipient accepts. The registered-device warning points to Settings and Subscriptions & Drivers.
- Passed 345 Android unit tests, four Android emulator UI tests, 65 web unit/component tests, five browser tests, 19 Worker tests and 35 Firestore emulator tests. The Worker dry-run and web production build passed. Signed Android candidate is F:/DriveAlert-device-invite-release-2026-11-25/android/app/outputs/apk/debug/app-debug.apk. Installed on the TECNO in place at 10:09 PM Manila. Verified the installed APK, original installation, saved account, settings, and alert database, and reopened DriveAlert. D1 migration 0003, the Worker, and the website are now in production.

### 2026-11-25 — Camera disconnect wording
- The connected camera confirmation now says **Disconnect camera?** and uses **Disconnect** for the action. All three camera connection emulator tests passed. Installed on the TECNO as an in-place update and verified the original package identity, database, and preferences directories.

### 2026-11-25 — Connected Drivers row alignment
- Centered **Disconnect** vertically beside the driver’s name, email, and phone, with the alert summary below. Passed 345 Android unit tests and three emulator tests covering alignment, confirmation and cancel, opening records, and relationship revocation. Installed in place on the TECNO and verified the signed-in account, settings, and alert database.

### 2026-11-25 — Contacts row alignment
- Moved **Remove** beside the three-line contact details and centered it vertically. All 345 Android unit tests passed. Installed on the TECNO with the account, settings, and alert database intact. Verified both rows and opened and canceled the removal confirmation.

### 2026-11-25 — Contacts and Connected Drivers
- Android shows equal **Invite** and **Sent requests** buttons and a dedicated pending-request screen. Both Android views and the web Connected Drivers list show name, email, and stored phone for approved peers. The Worker checks the approval and owner for each lookup. Pending and disconnected accounts cannot receive the number.
- Passed 345 Android unit tests, four Android emulator UI tests, 65 web unit/component tests, five browser tests, and 18 Worker tests including Firebase emulator access checks. Published the Worker and website and verified an existing approved driver’s details live. Installed the Android update on the TECNO in place and verified the signed-in account, settings, and alert database. The Huawei was unavailable.

### 2026-11-25 — Required phone numbers and simpler Account profile
- Android and web signup and profile edits in the updated source require exactly 11 digits with any prefix. The phone field no longer says optional, and the web Account page omits User role and Account status. Firebase Hosting now serves the new web build. Verified the live signup assets and signed-in Account page after deployment.
- Passed 345 Android unit tests, 65 web unit and component tests, web typecheck, lint and production build, and three browser tests with local Firebase emulators. The browser tests covered blank signup, legacy-profile editing, malformed numbers, and saving a valid number. The Android update was installed in place on the TECNO and the account, settings, and alert database were verified. The Huawei was unavailable.

### 2026-11-25 — Trusted Contact lookup by email
- The Android Driver can search for a Trusted Contact by exact email, see the name and verified email, and send a separate in-app invitation. **Find me by email** is off by default and available in Trusted Contact Settings on Android and web. The connection code option is still available.
- The Worker checks the account roles and contact consent, limits repeated searches, and rechecks the short-lived match before sending. The invite uses the Driver's Firebase token and existing Firestore rules.
- Passed 345 Android unit tests, three Android emulator tests, 65 web unit and component tests, a browser opt-in/out test, 35 Firestore rules tests, and 16 Worker tests including a Firebase emulator integration test. The Android emulator used the real HTTP client, local Worker handler, and Firebase emulators to look up, send, and accept. Deployed the dedicated read-only Firebase Auth credential, D1 migration, Worker, Firestore rules, and website on 2026-11-25. Confirmed the opt-in setting was off in the signed-in live website, and verified that the in-place TECNO update retained the account, app settings, and alert database. Full lookup and invitation verification used emulators. The Huawei was unavailable for this rollout.

### 2026-11-25 — Conditional hotspot prompt after Bluetooth setup
- Restored the **Turn on your hotspot** popup after Bluetooth setup completes, when Android reports the tethered hotspot is off. Confirmed on or unknown states keep the popup hidden. Cancel allows another Wi-Fi network.
- Android build and all three focused setup unit tests passed. Candidate is `output/DriveAlert-2026-11-25-conditional-hotspot-prompt.apk`. All four Android 35 emulator UI tests passed. The real Android hotspot was toggled, and camera Bluetooth completion was simulated. Confirmed no popup before Bluetooth completion, a popup after setup with the hotspot off, and no popup with the hotspot on. TECNO-only installation and physical validation are pending USB access.

### 2026-11-25 — Read-only Trusted Contact alert rows
- Shared alerts display the time and detected signs as plain rows on Android and on the web dashboard and driver history. The rows have no arrows, links, or tap actions. Clear history is still available, and existing direct web record links work.
- Verification passed for 61 scoped web unit/component tests, seven browser checks, 343 Android unit tests, and two Android emulator checks. Firebase Hosting version e9896e186845298c went live at 00:34 Manila. Verified all four published assets and the live history. Installed the matching APK on both phones in place and verified both original alert databases, settings directories, and signed-in accounts.

### 2026-11-25 — Simpler Trusted Contact alert records
- Web and Android now show the driver, one alert time, and detected signs. Shared history rows show the alert time and signs. Removed record type, period start/end rows, event count, session ID, delivery and sync indicators, and the repeated detail explanations. The record data and sync behavior are preserved.
- Both builds passed. Verified desktop and phone-width web layouts, 65 web unit and component tests, seven browser checks with one startup timeout passing on rerun, 343 Android unit tests, and two Android emulator checks. Installed the verified APK on both the TECNO LE6h and Huawei JLN-LX1 as in-place updates. Both retained the original installation identity, alert database, app settings, and signed-in account. Deployed the shared-alert changes to Firebase Hosting at 00:23 Manila. All four published files matched the tested Hosting build, and an existing live alert showed the three simplified fields.

### 2026-11-24 — Live Stage 3 sync to Huawei and web
- The live Stage 3 record reached Firestore at 23:56:41.321 Manila and was visible in the Trusted Contact portal by 23:56:41.603. The TECNO generated it and acknowledged upload about 1.4 seconds after queuing it. The Huawei cached the same record through DriveAlert, with a Firestore snapshot time of 23:56:41.388 Manila, about 67 ms after upload. The user saw it in the Huawei app. The Huawei was signed in as the contact and lacks Google Play services. Firebase rejected the only push attempt with an invalid token. A phone push retest requires the Huawei signed in as Driver and the TECNO registered under the approved contact account.

### 2026-11-24: latest APK installed fresh on Huawei
- Installed the actual latest tested APK, output/DriveAlert-2026-11-24-one-way-trusted-contact-invitations.apk, on the newly connected HUAWEI JLN-LX1 (serial U4YYD22408513458, Android API31) at22:01 Manila. Its SHA-256 BFA98017341F3F5B3D7F3889206C5A32AF0AF2A1ABE03F99248A25D24B5874AC matches both the current app-debug.apk and installed Huawei base.apk. User explicitly requested clearing data: targeted Huawei-only adb install -r and pm clear com.lhordkent.drivealert both returned Success. App-private directory was empty before first launch; MainActivity then opened, process23596 ran, and its crash buffer was empty. No account created or monitoring started. TECNO LE6h was connected simultaneously but was not installed to, cleared or otherwise changed. No source changes, new build/tests, cloud changes, commit or push in this delivery.

### 2026-11-24 — One-way Trusted Contact invitations
- Released the scoped portal bundle and invitation rules to Firebase production at 18:43 Manila. Live Hosting version `4ad407e440abc8e3` serves the four tested assets byte for byte. The active Firestore rules match the emulator-tested source. A signed-out browser loaded both the home and former invitation URLs and reached sign-in. Production verification was read-only.
- Installed the emulator-tested APK on the TECNO LE6h at 18:39 Manila with an in-place update. Verified the installed hash and preserved app UID, original installation date, Room database file, and preferences directory.
- Hard emulator retest used the exact candidate APK. All 11 selected Android instrumentation checks, 35 Firebase emulator tests, and two Android-to-browser checks passed. Twelve duplicate-send and accept-versus-cancel trials kept one valid outcome each. Switching off both Android networks left a legacy request intact, and re-inviting after reconnection succeeded. The retest covered the Stage 3 sharing cutoff and separate camera-driver access.
- One earlier mixed run saved the invitation on the server but timed out waiting for the Driver’s pending list. The rerun passed after the test fixture confirmed both accounts were online before timing the lists. Application code and the candidate APK were unchanged during the retest.
- In the local candidate, the Driver sends an invitation using the Trusted Contact’s code. The contact accepts or declines on Android or the web. The Driver can cancel a pending invitation, and either side can disconnect an approved relationship.
- Existing approvals keep their original dates. A fresh Driver invitation can replace an old pending request sent by the contact. Additional-driver camera invitations still use their separate workflow and codes.
- All 343 Android unit tests, 35 Firebase emulator tests, 67 workspace web unit and component tests, and 13 standard browser tests passed. Two Android instrumentation tests and two cross-platform browser tests passed. The web accepted the fresh invite sent from Android after the contact declined the previous request on Android.
- The APK is `output/DriveAlert-2026-11-24-one-way-trusted-contact-invitations.apk`. The published web bundle at `output/DriveAlert-2026-11-24-one-way-trusted-contact-web` was built from the committed web baseline plus the invitation change. All 63 unit and component tests and four connection browser tests passed on that baseline.

### 2026-11-24 — Logout progress and monitoring notifications
- Confirming logout shows a blocking **Logging out…** spinner while camera and account cleanup finishes. On the TECNO phone, a Home tap and Back did not interrupt the flow. The welcome screen appeared automatically and the existing account was signed back in.
- The Android monitoring notification shows **Paused** while reconnecting or waiting for fresh camera readings. It shows **Active** when monitoring can assess the driver. Four focused monitoring-policy unit tests passed, and the APK built successfully. The notification fix was not retested in a live camera outage.
- Installed the update as `output/DriveAlert-2026-11-24-logout-and-monitoring-status.apk` with app identity and first-install time preserved. The installed SHA-256 is `dcfc4c10155a914bee3306b445a29bde885f6daa95aac053c7b03d600f708f3c`.

### 2026-11-24: latest combined APK built and installed
- Built from the latest C:/DriveAlert working tree, combining lighting/calibration grace/view memory, mandatory exactly11-digit signup with any prefix, and the November24 hotspot-popup removal. All341 unit tests pass (0 failures/errors/skips), APK build and Android-test compilation pass. Inspected the packaged APK: phone-required error and ^[0-9]{11}$ present, lighting15/35 and2s confirmation present, automatic hotspot popup absent, saved-network action retained. Installed output/DriveAlert-2026-11-24-latest-combined.apk on TECNO LE6h with adb install -r (Success), no uninstall/data reset. Installed SHA-256 DE6EEA35B5890823BE5BB8985F6ED90C4A62731A84B9BA17B727D7BC31DED1D4 matches the candidate; UID10545 and firstInstallTime2026-11-12 21:41:49 unchanged, lastUpdateTime2026-11-24 16:00:14. MainActivity launched and app process verified. No account creation, monitoring manually started, camera accuracy/sign-up UI retest, firmware flash, web deployment, commit or push in this delivery. Private build/installation proof and source fingerprints are in ignored tmp/latest-combined-verification-2026-11-24.json.
- Updated shared project/cloud/detection/camera/functions/continuation/timeline notes. The earlier focused hotspot APK is superseded; required-number signup is now installed on Android. Website deployment remains pending.

### 2026-11-24: reconnecting during active monitoring
- On the TECNO phone with a driver in view, turning off Bluetooth alone kept fresh driver tracking and the monitoring service active.
- With the hotspot off for about 15 seconds, fresh camera readings stopped whether Bluetooth was on or off. After restoring the hotspot, fresh locked tracking and active assessment returned automatically in the same session for both outage cases. Bluetooth remained off during the second recovery.
- The Android notification said “Monitoring is active; reconnecting to the camera” while fresh camera readings were unavailable. A separate monitoring session was started for the hotspot checks after the Bluetooth-only check. Stopped monitoring after the test and left the hotspot on and Bluetooth off.

### 2026-11-24: misleading hotspot prompt fixed and retested
- Removed the automatic hotspot popup from Android Bluetooth setup. Setup still explains how to enter Wi-Fi details when needed.
- Built the Android update from the installed November 16 app baseline plus this one fix. Installed it on the TECNO phone as an update and verified its hash, app identity, original install time, and existing sign-in.
- Retested with Android reporting the hotspot on throughout setup. The saved-network button was directly available after Bluetooth connected, the popup stayed absent, and the live connection returned. The retest covered only this fault.

### 2026-11-24: real camera connection test
- Tested the installed Android app on the TECNO phone with the ESP32 camera. Video continued with phone Bluetooth off after Wi-Fi setup. A roughly 16-second hotspot outage interrupted the feed, which returned automatically after the hotspot was restored.
- After 107 seconds without the hotspot, turning it back on alone did not restore the feed. The camera appeared in Bluetooth setup and reconnected using its saved network without a power cycle or re-entering Wi-Fi details.
- The app prompted to turn on the hotspot even though Android confirmed it was on. Dismissing the prompt allowed the saved-network connection. The app was left connected over the hotspot with Bluetooth off. This test covered connectivity only.

### 2026-11-24: password reset minimum
- Firebase Authentication now requires at least 8 characters when setting a password, matching Android and web sign-up. Forced upgrades at sign-in are off.
- Verified the live Firebase policy. The emailed reset flow has yet to be tested with a test account.

### 2026-11-17: required sign-up phone number, any11 digits
- New account creation now requires exactly11 ASCII digits with any prefix (^[0-9]{11}$), after trimming surrounding whitespace. User explicitly removed the earlier09-prefix requirement. Android AuthValidation/CreateAccountScreen and AuthViewModel guard reject blank or malformed numbers before Firebase account creation. Web registration form/schema and authRepository.register use the same required rule via registrationPhoneSchema. Existing form fields only; no popup/new screen. Profile editing, peer contact display, Firestore rules and existing account data were not changed.
- Fresh341 Android unit tests pass (0 failures/errors/skips), assembleDebug and compileDebugAndroidTestSources succeed. Web check passes typecheck, lint, all78 unit/component tests and production build. Regression coverage includes blank/10/12-digit/nondigit values, valid non09 prefixes, form submission blocking, direct auth guard and trimmed pending-profile persistence without password storage. Updated native UI and browser emulator fixtures; instrumentation/browser end-to-end tests were not run.
- Candidate output/DriveAlert-2026-11-17-required-phone.apk built, not installed; website production bundle built, not deployed. Phone still has2026-11-16 view-memory/calibration-grace APK. No new commit/push or live account creation. Firebase deployment requires the existing ask-first project rule. Shared Claude project/cloud/functions/continuation/timeline notes updated.

### 2026-11-16: plain-language PDF reference guides
- Created matching monitoring (3 pages) and full tech-stack (4 pages) PDFs in `output/pdf/`. Covered thresholds, timing, stages, visibility, limitations, technologies and their roles. Monitoring includes current15/35 lighting thresholds,2s poor confirmation +3s lighting-warning qualification and2s calibration missing-lighting grace.
- Rendered and visually checked every page; verified page counts, readable text and content bounds. This was document work only: no monitoring behavior changed or new app/hardware tests performed.

### 2026-11-16: authorized main checkpoint
- User authorized committing and pushing all pending source, tests, tools and documentation to main. This checkpoint includes lighting tolerance, existing face-unavailable attribution, bounded calibration lighting grace and per-account Driver/Trusted Contact view memory.
- Latest code verification remains340 passing unit tests, successful APK build and Android-test compilation; the same build is installed on TECNO with data preserved. Real-camera and login UI/stress checks remain pending.
- APKs, screenshots, raw camera captures, session logs and generated firmware outputs remain local, as previously requested. Shared Obsidian memory records the resulting commit after push verification.

### 2026-11-16: calibration lighting tolerance and last-view memory installed
- Calibration bridges absent lighting for up to2s since the last admitted usable sample while fresh (<=1s) locked/aligned face measurements continue. Actual poor lighting/recovery, face loss, target/alignment/connection changes and camera stalls cancel grace. Initial admission/phase start still require fresh usable light; missing facial measurements never advance calibration. Monitoring freshness and warning timings remain unchanged.
- Root cause of returning BOTH accounts resetting to Driver: every profile snapshot defaulted to Driver and no last view was saved. PostAuthViewModel now saves the selected view per Firebase UID in local SharedPreferences. Login/profile refresh restore it; sign-out retains it; accounts stay separate. BOTH retains its capability meaning. Select the desired view once after this update; previous unsaved choices cannot be recovered. Preference is per phone, not cloud synchronized.
- All340 Android unit tests pass (0 failures/errors/skips); assembleDebug and compileDebugAndroidTestSources pass. Installed output/DriveAlert-2026-11-16-view-memory-calibration-grace.apk on TECNO LE6h using adb install -r (Success). UID10545 and first-install time2026-11-12 21:41:49 unchanged. Installed SHA-256 matches36C035E8D8B8EC4A911C206667B477240031CD163287C1993B63A38AD8412925; MainActivity reopened and process verified.
- Shared Claude project/detection/cloud/functions/continuation/timeline notes updated. Real-camera dim-cabin/calibration/audio and device login UI/stress checks remain pending. No synthetic records written to real accounts/databases, monitoring manually started, firmware flashed, cloud change or new commit/push. Eye investigation remains stopped.

### 2026-11-16: lighting update installed on TECNO with data preserved
- Installed output/DriveAlert-2026-11-16-lighting-tolerance.apk on TECNO LE6h (080633723R000519) using adb install -r; installer returned Success. No uninstall or app-data clearing. Existing Android app UID and first-install time remained unchanged; installed base.apk SHA-256 matches the tested candidate.
- Reopened MainActivity and verified the app process is running. Updated the shared Claude project, detection, warning, function, continuation and timeline notes. This verifies installation/basic launch, not real-camera lighting accuracy, nod handling, UI/stress coverage or audible timing. No monitoring session was manually started, firmware flashed, cloud change or commit/push performed.

### 2026-11-16: bounded follow-up verification; emulator run blocked
- User requested stronger testing, then asked to do it quickly. Reviewed the lighting/controller/runtime changes and freshly packaged assembleDebugAndroidTest successfully. Previous final331 unit tests and app build remain passing; production source unchanged since that run.
- Attempted a separate disposable API35 emulator for monitoring/calibration screen checks. Startup was blocked by insufficient disk space (about4GB available; image required more than7GB even after reducing requested partition size). No instrumentation/UI test executed in this follow-up, and no monkey/stress test or real-camera accuracy check performed. A physical phone appeared in ADB but was not installed to or used. Stopped additional setup to respect the time constraint; no claim of complete hardware regression validation.

### 2026-11-16: lighting tuning implemented locally; candidate APK built
- User requested implementation after lowering proposed brightness cutoffs another5 points. Local code now uses15/35 with contrast20, immediate assessment pause,2s poor-light confirmation plus3s lighting-warning qualification, quick return after an unconfirmed dip and2s recovery after confirmed darkness. Sampling/freshness remain unchanged.
- Removed ambient-darkness overrides of existing face loss; original face alert3s timing/text/track/recovery remain. Lighting qualification is independent of face-loss time; queued lighting output revalidates fresh same-interval evidence. UI/service status handles checking/recovery without stale lighting attribution.
- Fresh final verification: all331 Android unit tests pass (0 failures/skips), assembleDebug and compileDebugAndroidTestSources pass. Regression coverage includes cutoffs, brief dips,5s qualification, independent face/light clocks, cache/gap handling, recovery, queued-speech eligibility and calibration baseline exclusion. Existing face3s/recovery/reminder tests remain passing; the screen test now expects face loss in dim scenes and separately checks selected-face lighting states.
- Initial focused iterations exposed obsolete assertions; a later compile hit Java native-memory exhaustion. Final build passed with command-only single-worker/in-process compilation and a lower JVM heap, without project/version changes. Built output/DriveAlert-2026-11-16-lighting-tolerance.apk. No ADB device connected: no phone install or current camera/audio/UI execution. Actual dim-cabin accuracy/timing still needs a parked-camera test. No firmware/cloud change or new commit/push; shared project notes updated.

### 2026-11-16: lighting proposal expanded; existing face alert unchanged
- User requested brightness cutoffs another 5 points below the previous proposal: severe-dark 15 and dim/weak-contrast 35, with contrast 20 unchanged. Updated plan examples and boundary cases. Proposal only; production thresholds remain 25/45 and warning timings are unchanged.
- Expanded LIGHTING_TUNING_PLAN.md with candidate thresholds, startup/calibration handling, lighting confirmation/recovery timelines, code inspection points and automated/parked-camera acceptance cases. Documentation only; no runtime changes or new tests/build/install.
- User clarified the existing face-not-visible alert already works. Removed the earlier proposal to increase its delay: current 3s delay, recovery, speech and reminders stay in place. Only the ambient-dark override and lighting-specific qualification are proposed for change. Lighting time must not inherit missing-face time from the controller's shared candidate clock.
- Checkpoint96fa8ca2 is pushed to main. This plan revision is local and has not been committed/pushed.

### 2026-11-16: save existing work to main; lighting change remains a proposal
- User authorized committing/pushing existing source, tests, tools and documentation to main. APKs, phone images, raw session exports and generated firmware outputs stay local. All old local feature-branch commits are already in main; no additional branch merge is needed.
- Reviewed the pending calibration recovery, speaker timing/protection, visibility episode, eye diagnostic/safeguard and setup-dialog changes. Fresh checks: 315 Android unit tests pass with no skips; assembleDebug and compileDebugAndroidTestSources pass on JDK17; firmware warning-output host test passes. Initial sandboxed Android check failed on SDK file access; the approved rerun passes. No new physical-phone/camera or live FCM test performed.
- LIGHTING_TUNING_PLAN.md records the proposed fast sampling, five-second warning confirmation, correct missing-face attribution and provisional dim-light threshold trial. No lighting implementation, threshold change, phone installation, firmware flash or cloud deployment in this step. Earlier trial edits were undone at the user's request. Eye-gaze investigation remains stopped.

### 2026-11-15: only the two specified accessory choices removed
- User clarified with screenshots: remove Ordinary eyeglasses and Mask and sunglasses only. No obstruction, Face mask and Sunglasses remain selectable. A static notice now says covering both eyes and mouth is not allowed and obstructions must be removed before monitoring.
- Automatic obstruction/pausing behavior unchanged; old enum values remain readable for persisted session recovery. This is a dialog change, not a detector fix. Earlier setup disclaimer removal remains in place.
- assembleDebug and targeted whitespace check pass. Installed output/DriveAlert-2026-11-15-three-accessory-choices.apk preserving data and reopened app. Rendered dialog verification could not proceed because home was not ready; no monitoring session started. No new tests for this simple UI change, firmware flash, commit/push/deploy or data reset. Eye investigation remains stopped.

### 2026-11-15: requested Setup & Device notice removed entirely
- Deleted the screenshot's entire selected-visible-signs/no-diagnosis card, including container, check icon, copy and dedicated spacer, from SetupDeviceContent. No replacement text or banner.
- assembleDebug and targeted diff whitespace check pass. Installed output/DriveAlert-2026-11-15-remove-setup-notice.apk as an update preserving phone data, then reopened the app. No new tests for this simple UI deletion.
- Eye investigation stays stopped. Detection, calibration and firmware unchanged; no commit/push/deploy or app-data reset.

### 2026-11-15: user stops eye investigation; disclose limitation during defense
- User explicitly stopped troubleshooting for now. No more research, code changes, installs, captures or pose tests unless resumed. Numeric collectors were already stopped. Current raw-eye-diagnostic APK stays installed; no detector fix claimed.
- Camera position varies by driver; the current mount cannot be moved for the proposed eye-level comparison. Fixed eye-level placement is not an accepted product requirement.
- Defense statement: Reliable distinction between downward gaze and actual eye closure across different camera positions is outside the prototype's validated scope. False eye-closure alerts under these conditions remain a known limitation and future improvement.
- Internet research identified candidate eye-image classification and 3D geometry approaches; none was implemented or validated as a fix. Do not represent these suggestions or passing software tests as detection-accuracy validation.

### 2026-11-15: paired EAR/gaze test confirms overlap; candidate agreement rule rejected
- User confirms lens was below eye level. Low viewpoint is a candidate contributor, not a confirmed cause. Next proposed parked comparison temporarily raises camera nearer eye level while keeping distance/light similar, monitoring stopped and calibration unchanged. No collector or pose hold started.
- User completed ahead/open, down/open and gentle closure after separate cues. Numeric raw EAR and eye scores now pair correctly. Monitoring stayed stopped; preview CONFIRMED is not a delivered alarm. Cue-to-reply windows include reading delay/transitions/recovery, not exact continuous pose labels.
- Ahead cue window EAR median0.248 with no CONFIRMED; down cue median0.136 and repeated CONFIRMED states at near-neutral relative pitch. Plausible closure response15:47:37–45.7 has EAR roughly0.125–0.184, overlapping down. Lowering EAR cutoff is unsupported. Blink/look-down scores overlap too.
- Simplified logged-sample replay: requiring both eye-open scores<=.20 continuously2s rejects current down and preserves current candidate closure, but misses the earlier user-confirmed14:54:45 closure. Looser .50/.80 still confirms down and misses that prior closure; .85 detects it but also down. Rejected candidate; no detector/settings/install changes. This is not exact production replay or accuracy validation.
- Collector stopped and no leftovers found; user relaxed, no more pose repetitions requested. Asked camera height/viewpoint only. No images/firmware/commit/deploy. Evidence: output/Eye-gaze-paired-review-2026-11-15.md, output/eye-gaze-paired-summary-2026-11-15.json. False-alert fix remains unresolved.

### 2026-11-15: raw EAR diagnostic correction installed and verified live
- Previous preview comparison withheld normal EAR/MAR/pitch. Debug expression line now includes selected-current-face raw EAR/pitch before assessment gates. DriveAlertEyes separately logs source timestamp, alignment, face lock, lighting eligibility and monitoring activity. No gate/threshold/calibration/alert behavior changed; no images captured.
- assembleDebug passes; targeted diff whitespace check passes. First install found no USB device; user reconnected and update install succeeded with data kept. Latest installed APK: output/DriveAlert-2026-11-15-raw-eye-diagnostic.apk. Normal app reopened. No test helper installed.
- User restored preview. New numeric raw EAR and gate context match by source timestamp. Sample shows alignment=true, lighting UNKNOWN withholding assessment, then USABLE admitting numeric EAR; monitoring=false. This explains those new gated samples, not every earlier uninstrumented sample. Natural posture was not labeled, so do not classify low readings as a confirmed false event. Saved output/raw-eye-diagnostic-verification-2026-11-15.log. No active collector or further timed pose requested.
- Previous 315 unit tests precede these logging-only edits and were not rerun. Downward-gaze fix remains unresolved; raw geometry does not bypass assessment, and expression scores have not reliably separated closure. No firmware flash, commit, push or deployment.

### 2026-11-15: numeric gaze comparison completed; simple new score cutoff not supported
- User completed no-mask/glasses ahead/open (normal blinking), down/open, then gentle4s closure with monitoring stopped. Selected-face blink/look-down scores were recorded; no images. Cue-to-reply windows include transition/recovery and are not exact continuous pose labels.
- Initial ahead/open blink ranges .122–.237/.065–.264; down cue interval peaks .708/.718; closed cue interval peaks .509/.745. Look-down activation was already .58–.81 in the initial ahead/open sample and reached ~.89 in both other intervals. These overlapping scores do not validate a simple gaze/blink cutoff; a look-down veto could suppress actual closure.
- Normal EAR/MAR/pitch were null/UNAVAILABLE for all237samples; the exact assessment gate was not established. This run validates expression logging, not actual monitoring alerts or synchronized EAR separation. Earlier downward-gaze EAR reproduction remains separate evidence.
- Collection stopped after final done; no further pose requested or live collector left. No detector/settings/install/firmware change. Fix remains unresolved. Detailed evidence: output/Eye-gaze-diagnostic-2026-11-15.md and output/eye-gaze-phase-summary-2026-11-15.json.

### 2026-11-15: downward-gaze error reproduced; numeric diagnostic installed
- User-labeled downward gaze produced EAR 0.12–0.18 below the saved 0.284 threshold, reaching preview CONFIRMED with near-neutral head pitch. This was a stopped-session preview, not a newly delivered alarm. Looking ahead afterward had median EAR 0.317 and no CONFIRMED state in the sampled recovery window. A head-pitch-only exclusion would miss this case.
- Calibration stores closed-eye EAR about 0.052, but the current threshold uses neutral EAR ×0.75 only. No threshold change is justified by this small sample; a lower threshold could miss genuine closure in other conditions.
- Enabled debug-only MediaPipe blink/look-down/squint numeric logging for the selected current face. The bundled task already contains its blendshape model. Scores do not affect alarms/calibration and no automatic image capture was added. Google's model card documents shared-landmark limitations; gaze-versus-closure separation on this camera is still unverified.
- 315 unit tests/build pass; targeted native empty-view test passes on TECNO. Installed output/DriveAlert-2026-11-15-eye-expression-diagnostic.apk with app data kept. Live numeric camera check could not reach the saved camera or discover it; no frames/scores collected. Helper removed and normal app reopened. User will reconnect later; no active collector or pose test. Final instrumentation build passes after strengthening expression-output checks. This is a diagnostic update, not a completed false-alert fix. No firmware flash, commit, push or deployment.

### 2026-11-15: Android emulator shared-record and notification test passes
- Added IT-09 to SoftwareIntegrationAuditTest and ran it on isolated emulator-5556 with local Firebase Auth/Firestore (9195/8185). Real Room -> WorkManager -> Firestore -> approved-contact mobile list/detail passed. Notification handler posted the expected title/body to Android's active notification list on the HIGH importance urgent channel with a tap intent; wrong-recipient message was ignored. One instrumentation test passed (29.197 s), no skips.
- Message was injected directly into DriveAlertMessagingService.onMessageReceived; Google FCM transport, live server credentials/device registration, real phone delivery and audible output were NOT exercised. No claim of live end-to-end push delivery.
- Test APK built with an empty worker URL to prevent production dispatch; keep this test build off user phones. Normal generated configuration restored afterwards. Production app behavior unchanged. No live accounts/records/notifications created. Isolated test services shut down after verification.
### 2026-11-15: Level 3 trusted-contact delivery checks pass locally; real phone receipt pending
- Fresh focused Android run: 36 tests pass (24 warning-stage, 9 sync foundation, 3 notification dispatcher). Worker TypeScript check and all 10 tests pass; dispatch tests use mocked Firebase/FCM, so they do not prove live push delivery. Firebase emulator rules: all 32 tests pass, including approved-contact access, pre-approval denial and revocation.
- Current generated Android configuration contains the notification-worker endpoint. Website provides shared records but no browser push; Android push requires an approved connection, a registered signed-in contact device and allowed notifications. Cloud upload/server completion is not a handset receipt acknowledgement.
- ADB reports no connected phone. No real notification sent, production data inserted, accounts created, app behavior changed or code deployed. Real verification still needs an actual Level 3 event while stationary, matching record on the approved contact account, and visible notification on their Android phone.
### 2026-11-13: eye safeguard retest partially passes; masked open-eye false alerts remain
- User reports no-mask/open20s passes; masked eyes-open20s still intermittently alarms. Masked deliberate4s closure and repeat after10s both alert as expected. These two trials preserve observed closure detection, not general accuracy certification.
- Current logs/persisted events saved. Several remaining low-EAR runs include .87–.89 open scores, below the .90 veto; exact test-phase timestamps are not labeled. No unsupported cutoff/timing adjustment or new install performed. Remaining work needs raw evidence matched to an actual masked false event.

### 2026-11-13: partial safeguard for mask-sensitive eye readings installed
- New 22:04 logs show six eye events; several candidates include one strongly open eye that the previous both-open rule ignored. User clarifies friend's open/closed EAR responds normally and mask changes little; no frozen-display report.
- Fresh available/unobstructed valid evidence from either eye >=0.90 now breaks bilateral-closure timing. EAR/calibration/2 s timing remain unchanged. Modeled mask/asymmetric replay and validity boundary checks added. Both-model errors can still trigger false warnings or suppress real closure; accuracy not certified.
- 315 unit tests pass; APK/instrumentation compile pass. Installed output/DriveAlert-2026-11-13-eye-conflict-guard.apk preserving data and reopened app. Physical masked closure/glasses retest pending. No firmware flash/commit/push/deploy in this step.

### 2026-11-13: latest eye Monitoring Logs inspected
- Saved monitoring records confirm actual eye-closure detections at 20:56:08 and 20:57:37, durations 2.008/2.376 s, both Stage1; second repeated about3s later. No logging gaps in those sessions.
- Fresh classifier readings include mixed/one-sided open evidence; current veto requires both eyes >=0.90 and does not fire during either qualifying sequence. Low EAR therefore confirms. Software trigger established; actual eyelid state/glasses not proven by scores. User context requested; no sensitivity or code change.
- Selected identifier-free event export and detailed local report saved; transient full DB snapshot removed. See output/Eye-monitoring-review-2026-11-13.md.

### 2026-11-13: mask popup/announcement loop corrected; classifier instability remains
- Mask-startup logs show locked-face mouth/both-region speaker commands 3–5 s apart as eye-obstruction classification fluctuates. Runtime dismissed popup on any issue change; controller restarted speech cadence. Both behaviors corrected.
- Same continuous episode retains its pending popup and 30 s speech cadence; new attribution still confirms for 3 s and can update prompt silently. Genuine recovery still clears after 2 s; acknowledgement never bypasses detection gates. Dialog clarifies face/light loss pauses monitoring.
- All 311 unit tests pass, APK/instrumentation compilation passes. Installed output/DriveAlert-2026-11-13-visibility-episode.apk preserving data and reopened app. Real popup retest pending. Actual classifier swings/masked face-loss not solved; no firmware change/flash or commit/push/deploy.

### 2026-11-13: original inputs captured; historical false warning not reproduced
- Native opt-in capture passed for 5 and 20 natural frames. Full images, landmarks and 100 Android-prepared crop inputs saved only locally for offline inspection. Example crops contain the full face and normal-looking colour.
- Offline replay matches all 100 native mask scores exactly. Current 0.20-margin scores stayed at 0.000–0.176, below 0.80. These healthy samples do not explain or disprove historical false warnings; failing original inputs are missing. Synthetic detail loss also does not establish a resolution fix.
- Added bounded diagnosticSamples (1..20, default5) and reusable replay script. Diagnostic builds/native runs pass; 307 prior unit tests pass. No production detection-setting change. Removed temporary phone captures/helper; normal app reopened; computer evidence excluded from Git. No ongoing image recording.

### 2026-11-13: USB restored; camera connection blocks original-input capture
- Opt-in native diagnostic now supports original frame/landmark and Android-prepared input export via exportModelInputs=true; default saves no images. Production inference omits its synchronous observer and keeps existing settings.
- 307 unit tests pass, app/instrumentation builds pass, diagnostic-compatible update installed preserving data. Saved camera address timed out; named-camera discovery also failed. No images collected. Normal app reopened; waiting only for camera live video restoration, no pose test.

### 2026-11-13: offline diagnosis available; original camera input still needed
- Added scripts/face_attribute_probe.py with usage notes: bundled-model inference, crop images and scores entirely offline. Smoke check passed and asset hash/quantization match. Pillow resize/manual bounds are approximations.
- Screenshot inspection shows modal overlay contaminates its padded face crop; it cannot establish raw-camera accuracy. No production detection change. ADB currently has no connected phone, preventing fresh native capture/retest. No further pose test requested.

### 2026-11-13: uncovered-mouth false warnings confirmed; crop diagnosis in progress
- User reported two mouth-blocked false positives while looking ahead, uncovered. Their phone screenshot confirms visible mouth plus the obstruction dialog. High mask scores persisted with tracking locked; this is not fixed by calling it a short spike.
- Production crop/threshold policy is unchanged. Optional classifier padding supports a guarded live diagnostic, skipped by normal test runs. On one same-frame uncovered-face comparison: padding 0.0 gave mask 0.324, 0.1 gave 0.520, current 0.2 gave 0.902, 0.3 gave 0.984. More clear frames and a positive covered-mouth control are needed before selecting a change.
- Native diagnostic initially failed due to its own premature MPImage closure; that test bug is corrected and the single-phase run passed. After reconnection, paired comparison completed: five clear and five covered frames; uncovered scores reached 0.996 at every padding, while covered scores stayed 0.996. Tighter cropping alone is not a reliable fix. Helper removed and normal app reopened. User clarified that hand and mask are both expected obstruction cases; false warnings with an uncovered mouth are the defect. No diagnostic face images persisted. Existing user screenshot saved at their request.
- Build and 307 unit tests pass. Do not consider mouth/glasses/extreme-down-gaze behavior validated. No firmware/production-mouth change, commit, push or deployment in this step.

### 2026-11-13: downward-gaze eye check installed; yawn onset being measured
- **Confirmed false eye warning:** at 19:07:44, EAR was 0.184 against threshold 0.246 while independent eye-open scores were 0.980/0.953. User says merely looking down to type triggers it.
- **Change:** fresh available/unobstructed classifier evidence with both eye-open outputs >=0.90 and age <=750 ms now rearms eye-closure timing. Stale, unknown or one-sided readings cannot veto closure. Calibration thresholds, 2 s genuine closure and yawn/head rules remain unchanged.
- **Verified:** 307 unit tests pass (including down-gaze replay then genuine closure, stale/one-sided evidence and unaffected other detectors); APK/instrumentation sources build. Installed `output/DriveAlert-2026-11-13-eye-gaze-crosscheck.apk`, preserving TECNO app data. Actual down-gaze/closure/glasses retest still required.
- **Mouth:** user now reports blocking works in this test. Stable obstruction needs 3 s after classifier recognition (typically 4–5 s total); voice waits if Stage 3 is speaking. Yawn warning onset feels slow: confirmation stays 3 s, and MAR/duration/head/event logs were added to identify additional delay. No firmware changes, commit, push or deployment in this step.

### 2026-11-13: speech cutoffs and premature pauses corrected in source; false eye alerts still open
- **New user reports:** roughly four sounds then a pause; Stage 3 speech cut off by another warning; mouth-blocked detection only partly reliable; eye false positives much worse with ordinary glasses.
- **Evidence/fixes:** Stage 3 requests 3–5 s apart were restarting the mixed track. App protection now coalesces warnings while that track's 10.3 s reservation is active and delays visibility speech, preserving event/history accounting. Camera firmware now protects pending/playing Stage 3 speech inside its existing 10 s guard too (source change, NOT flashed).
- **Pause evidence/fix:** valid ~450 ms inference plus ~600 ms sampling made a capture-age watchdog clear evidence just before a valid result. Capture-age admission and lighting/face checks remain strict; pipeline silence now measures elapsed time since a valid result completed. Old UI readings are hidden immediately without unnecessarily resetting temporal detectors during ongoing inference.
- **Verified:** 304 Android unit tests pass; app and instrumentation sources build. Firmware host tests pass including attempted interruption of queued/playing Stage 3. ESP32-CAM target firmware build passed (core 3.3.12, 59% flash / 27% globals); ready files in `output/stage3-speech-firmware/`, NOT flashed. Final app update is installed on TECNO with data preserved. New APK: `output/DriveAlert-2026-11-13-protected-speech-eye-diagnostics.apk`.
- **Still open:** actual audible protection/continuity retest; consistent mouth recognition; eye false positives with glasses. Added EAR/threshold/eye-open-probability diagnostics; no sensitivity retuning without the controlled eyes-open sample. User has not performed that diagnostic test yet. No firmware flashed, commit, push or deployment.

### 2026-11-13: Codex continuation — combined update installed; camera retest pending
- **Mouth test evidence:** normal sitting distance still caused face loss, but moving closer produced the "mouth blocked" message (confirmed by the user) and stable 0.996 mask readings. The detector's face scale/continuity is implicated; changing confidence alone did not fix it.
- **Recovery change:** a second single-face VIDEO tracker processes each current full frame, retaining MediaPipe's internal face-crop tracking. It supplements the multi-face graph only when that graph returns zero faces. Existing competing-face, driver-area, continuity, acquisition and freshness checks still apply. Both graphs preserve full-image geometry; no stale landmarks or face images are stored.
- **Alarm timing:** repeats are spaced from actual requests and camera acceptance: at least 2.3 seconds for ordinary alarms, 10.3 seconds for Stage 3 mixed speech and 4.3 seconds for visibility speech. Pending output requests suppress overlapping reminders. Late replies from an old session cannot delay the new session.
- **Verified:** 300 unit tests pass; APK/instrumentation build succeeds; the native two-tracker empty-view test passes on the TECNO (one specifically selected test; no app-data resets/accounts/Room writes). The test helper was removed afterwards.
- **Installed:** `output/DriveAlert-2026-11-13-face-recovery-alarm-timing.apk`, as an update preserving TECNO app data. **Still pending:** normal-distance mouth test and audible alarm-rhythm retest. No firmware flashed, commit, push or deployment.

### 🔊 2026-11-13: no sound from the camera speaker (being investigated)
- **What we saw:** covering your mouth showed "Limited monitoring" but made no sound. The app's own log shows most speaker requests to the camera got **no answer within 4 seconds** (only 1 of 5 drowsiness alarms went through). When the camera isn't streaming video it answers in about 45 ms, so we think it gets too busy while sending video.
- **Crash found and fixed:** the app crashed if monitoring stopped while an alarm was still waiting on the camera. Fixed; unit tests pass.
- **Added:** the app now logs how each speaker request went (worked/failed, how long it took).
- **Cause found (test run 17:34):** before every sound request the app checked the camera by connecting to its *video* port. While video streams, that port never accepts new connections, so the checks piled up. Later requests waited 1.5–4 s and failed, which gave random gaps (only ~half of alarms got through).
- **Fix (app only):** the check now uses the camera's free control port. **Retested 17:41: works.** Nearly every beep reaches the camera in under 0.1 s, and the user confirms eyes-closed now always sounds. A few repeats are still rejected as "busy" because the app's 2 s repeat collides with the camera's 2 s guard; a fix is optional (repeat about every 2.3 s).
- **Mouth cover said "face not visible":** a hand over the mouth made the face detector drop the whole face (0 faces seen). Lowered the face detector's confidence settings from 0.5 to 0.3 so a half-covered face is still tracked. Installed and **retested: not fixed.** At 17:47 on 2026-11-13 the user still reported "face not visible" and no phone pop-up. Codex recovered that final report from the Claude chat; investigation remains open. Saved phone logs also show zero-face results and accepted FACE_UNAVAILABLE sound commands (52–74 ms), so request delivery alone does not prove mouth classification or audible playback.
- **By design, not a bug:** eyes closed repeats the beep every 2 s. Stage 3 plays a longer sound + spoken advice, and the camera won't start a repeat for 10 s after it (an estimated track length, not measured).
- Covering the mouth showing "Limited monitoring" and pausing only yawn checks is by design (like a mask). The missing mouth sound was most likely the same connection problem.

### ✂️ 2026-11-13: calibration instructions cut way down
- The step pop-up went from about 90 words to two short lines (what to do, then "Tap Okay, wait for the countdown, then hold until you hear the ping"). The page intro, "step done" messages and the redo pop-up are shorter too.
- Build and unit tests pass, and the on-phone test files still compile. Installed on the TECNO phone. The on-phone screen tests weren't run, because running them would wipe the app's data on your phone.

### 🔧 2026-11-13: calibration no longer starts over when you step out of view
- **Problem:** during calibration, leaving the camera's view and coming back sent you back to step 1 (normal face).
- **Fix:** steps you already finished are now kept. Only the step you were on is repeated, and the app shows "Face lost… repeat this step". (Changing the camera's driver area or reconnecting the camera still restarts calibration, on purpose.)
- **Tested:** all Android unit tests pass, including a new test for this. **Not yet tried on the real camera.**
- **New install file:** `output/DriveAlert-2026-11-13-calibration-keeps-steps.apk`. **Installed on the TECNO test phone (2026-11-13)** as an update, so app data and sign-in are kept. Not saved to GitHub yet.

**In one line:** Everything we can test without the camera passes. The three bugs most likely to hurt real users are fixed. A few smaller or unlikely issues are written down but not fixed yet.

### 🧪 2026-11-12: "extreme" test run (everything that doesn't need the camera)
Ran every test suite more than once, plus a random-tap stress test. Nothing touched the live website or real database.

| What | Result |
| --- | --- |
| Android unit tests (294) + lint | ✅ 4 runs, 0 test failures (one run returned a build-tool error with no failed test) |
| On-phone tests on emulator (92, incl. accounts & connections on a local test database) | ✅ 2 runs, 0 failures (1 skipped: needs the real camera over Bluetooth) |
| Database security rules (32) | ✅ 3 runs, all pass |
| Website: type check, lint, 74 unit tests, build | ✅ passes; unit tests 3/3 runs |
| Website browser tests (14 + 3 skipped) | 🟡 passes when the PC is quiet; flaky under heavy load (timeouts) |
| Alert server (10) | ✅ pass |
| Camera firmware logic (3 suites) | ✅ 5 runs each with strict crash checks on |
| Random-tap stress (3 × 3,000 events, phone offline) | 🟡 1 crash + 1 freeze, neither repeated on replay |

**Found:**
1. **Rare crash when typing:** a bug inside Android's text-box library (Compose), not DriveAlert's own code. It needs very fast random tapping to trigger. **Checked 2026-11-12: updating does NOT fix it.** The same faulty line is still there in Compose 1.7.0, 1.7.8 (the newest that fits our version locks) and 1.8.3. So we're staying on BOM 2024.02.02 and accepting this as a known rare issue.
2. **One freeze** during stress testing on the slow software-graphics emulator. It didn't repeat and is probably the emulator, but that isn't proven.
3. **Flaky website test: FIXED (2026-11-12).** The cross-browser sign-up test now waits up to 10 seconds for the verification email instead of checking once. It passed 10/10 times, and the full browser suite then passed twice more (14 passed, 3 skipped by design). Only the test changed; the website didn't. (One earlier run failed because the PC ran out of memory while the emulator was open, which wasn't a test problem.)

Note: Steam uses port 8080 on this PC, so the local database tests were run on port 8085 using a temporary settings copy (deleted after).

### 🆕 2026-11-12: faster camera video start (phone app only, saved to GitHub; APK file kept local)
- **Problem:** after setup, the video took about 30 seconds to appear. The camera restarts into Wi-Fi mode, and during that time the phone was doing slow 8-second network searches and waiting longer and longer between tries.
- **Fix:** right after setup (within 1 minute), the phone now checks the camera's known address about every 0.75 seconds for up to 25 seconds. If that doesn't work, it falls back to the old search. The camera doesn't need reflashing.
- **Tests:** all 294 app tests pass, including 3 new ones for this. New install file: `output/DriveAlert-2026-11-12-faster-camera-start.apk`.
- **Installed on the real phone (TECNO LE6h, Android 11) on 2026-11-12:** the old app and all its data were removed first, so it starts fresh. The welcome, Sign In and Create Account screens open without crashing, and empty sign-in boxes show "required" errors. No account was created on the phone.
- **Not checked yet:** on the real camera. Expect the video in about 8–12 seconds. If it gets worse, reinstall `output/DriveAlert-2026-11-11-fixes.apk`.

### ✅ Done
- **Alerts getting stuck (F1): fixed and live.** One failed alert used to stop all of a driver's later Stage 3 alerts from reaching their contacts. Fixed in the app and in the alert server, and the server change is deployed.
- **Phone stuck "Starting monitoring" (F4): fixed.** If something changed while monitoring was starting up, the phone could keep a notification and drain the battery. It now stops cleanly and shows why.
- **Full test run: all green.** That covers the Android app, the web portal, the database security rules, the alert server and the camera firmware logic (on the PC, not the device).
- **Outdated test: fixed.** One test expected old on-screen wording; it now matches the app.
- **Everything above is saved to GitHub.**
- **Website is live with the latest fixes (2026-11-11).** https://drivealert.web.app now has the sign-up fix (F5) and the sharing notice. The live sign-in page loads with no errors. Full sign-up wasn't re-tested on the live site, to avoid creating a real account.
- **Phone app: new APK built (2026-11-11): `output/DriveAlert-2026-11-11-fixes.apk`.** It includes F1 (app side), F4 and the sharing notice, and it's set to use the live alert server. It installed and opened on a test phone (emulator) with no crashes. Phones get these fixes once this APK is installed on them.
- **Website sign-up across browsers (F5): fixed (saved to GitHub).** Signing up in one browser (for example Chrome) and then confirming and logging in from another (for example Brave) used to end on "Profile not found". Now the website builds the profile from the account's name and email. **Tested with real Chrome and real Brave:** the old code showed "Profile not found", and the new code reaches the Dashboard (passed 3 times in a row). Signing up and finishing in the same browser still keeps every detail. One limit: in the cross-browser case the phone number isn't carried over, so the user adds it later on the Account page.
- **New: sharing notice on connection requests (saved to GitHub).** Before sending a request, the phone app and the website now say: "Your name (…) and email (…) will be visible to the person you send this request to." Tests pass, but it hasn't been checked on screen.

### 🟡 Known but not fixed yet (in order of importance)
1. **F2 (lowered to Low–Medium):** a connection request shows the sender's name and email, but the sender's own app supplies them, so a tampered app could fake them. It only works for someone who already has your connection code. **Decision (2026-11-11):** for now we only added a notice telling senders what's shared. The behind-the-scenes block on faked emails was skipped on purpose.
2. **F3 (left for the future, decided 2026-11-11):** a stranger near the camera could register it online before you do. They still can't use the camera without its 6-digit pairing PIN; they could only block online features such as adding drivers. Low risk, so it's not being fixed now.
3. **Smaller items (F6–F11):** alert times shown in UTC, error messages that disappear too fast, and similar.

### 👀 Keep an eye on
- **IT-07 test:** failed once, then passed twice. It might mean a connection request sometimes says "already exists" even though it worked. Not confirmed.

### ❌ Not covered
- Anything that needs the physical camera: Bluetooth pairing, the live video stream, the speaker.

---

## Technical details

Scope: Firestore rules, notification-worker (Cloudflare), web portal, Android app (auth, sync, device access, monitoring service), ESP32 firmware authorization and HTTP layer. Every finding below was traced through the code. When the audit was first written, nothing had been modified; fixes since then are listed under **Current status** above.

## Audit fixes 1–4 and regression retest — 2026-12-01

The fix branch starts at the published `25471ebc` checkpoint. Audit issue 5 remains deferred. The retest uses local Firebase emulators, a local Cloudflare D1 database, Android API 35, throwaway browser accounts, and simulated push and payment services.

| Audit issue | Fix and expected behavior |
|---|---|
| 1. Duplicate Stage 3 push submissions | A database claim gives one Worker request up to 30 seconds to send to each installation. The push attempt has a ten-second timeout. If the result is uncertain, the retry carries the same delivery ID. Updated Android remembers posted IDs so dismissing a card or restarting the receiving service does not cause the same warning to reappear. |
| 2. Reapproval can break a pending alert | Each retry filters records by the current approval date. The Worker closes a delivery with no eligible records and filters mixed batches before formatting and sending them. |
| 3. Cross-browser signup loses details | Web signup stores a private Firestore draft before sending verification. Either client can consume it in the same transaction that creates the verified profile and connection code. Older clients cannot create an incomplete profile over an existing draft. Existing users can still use Edit Profile. |
| 4. Delayed alerts show the wrong local time | Delayed summaries show and label Manila time for everyone. The formatter shows both dates for a range spanning midnight in Manila. |

### Checks that passed

| Component | Result |
|---|---|
| Android | Debug and instrumentation APKs built. All 361 unit checks passed. Lint reported 0 errors and 84 warnings. The main emulator run passed 105 checks and skipped two hardware-only checks. Both registration cases and all 10 Android integration cases passed. Those cases included finishing a real website signup on Android, suppressing a replay after dismissing the warning and recreating the receiving service, posting a new warning, and sharing alerts after an offline queue resumes. |
| Web | Production build, type check, lint, 74 unit and component checks, all 21 standard browser checks, and five Android integration browser cases passed. Chrome-to-Brave sign-in preserved the full name, suffix, and phone. Two simultaneous first sign-ins created one profile and connection code. Android-uploaded alerts and invitations appeared on the web. |
| Firebase | All 38 rules checks passed. The new tests verified that unrelated or unverified accounts cannot read a signup draft, and an older client cannot create an incomplete profile while the draft exists. |
| Worker, D1 and checkout | Type checking and all 56 tests passed, including simulated Maya checkout. All four D1 migrations applied locally. A separate HTTP check against local D1 submitted one push during overlapping retries, closed the old delivery after reapproval, sent a newer eligible alert, and produced the expected Manila time. |
| Detection prototype, LED MVP and firmware | 105 Python tests, 6 LED MVP unit tests, and all three firmware logic tests passed. The LED MVP Android app and both ESP32 sketches built. |

The audit tests now use the current Invite button and Connected Drivers heading. The calibration, Wi-Fi keyboard, and Worker contact-details checks also use current behavior. An early web run reloaded before the emulator had generated a verification email, and the first Firebase run had a test cleanup error. The completed runs passed after fixing those test steps. Notification and payment integrations used simulated providers.

### Live rollout and device verification

- Applied D1 migration `0004_notification_delivery_leases.sql`. Verified Worker version `87b9f501-6b47-4159-abb2-cd914a1de229` handles all traffic, the configured service bindings are present, and signed-out calls to five protected endpoints are rejected.
- Published Firestore ruleset `fbc7f8cb-dc69-40ba-939a-7ecd3dac18eb` and verified the live rules match the project. The three existing indexes already matched. Published the website and verified the live registration and admin routes and both main assets against the production build.
- Installed `output/DriveAlert-2026-12-01-software-audit-fixes.apk` in place on the TECNO at 8:37 PM Manila. Verified the installed APK hash, original app identity and installation date, unchanged local database and preferences file IDs, and the existing signed-in session.
- Locally simulated push submission and Android notification posting cannot confirm live FCM delivery. Real email delivery, hosted Maya card submission, physical Bluetooth and camera use, and audible device output still need their own checks.

## Release acceptance retest — 2026-12-01

Used the Android APK installed on the TECNO, two Android emulator instances, local Firebase Auth and Firestore, and a local D1 database. All modified test records stayed in the isolated environment.

- **Maya Sandbox.** All seven Android checkout screen checks passed on the rerun, including the ₱500 confirmation, checkout recovery, and confirmed-payment UI. All 15 focused Worker payment checks passed, including background activation and exactly one receipt in Firestore Emulator. The suite supplied simulated responses. The public Maya checkout demo stayed on its cart, and this retest did not submit a new hosted card payment. The separate November 29 [verification](output/sandbox-checkout-verification/TEST_RESULTS.md) records an actual hosted Maya Sandbox payment with isolated DriveAlert data.
- **Stage 3 notifications.** The local push provider recorded one request when overlapping retries targeted the same contact. The Worker skipped a stale alert after reapproval, sent a newer alert, and formatted delayed time in Manila. Android posted an urgent notification for the correct account, ignored the wrong account, suppressed a replay after dismissal and service restart, and posted a new alert. This check used a local test payload. Delivery over Google's FCM network remains unverified.
- **Android integration.** Eight of ten tests passed in the broader run. A legacy-invitation retry could not read a document from Firestore Emulator, and a separate case timed out waiting for the acceptance to appear in both app views. Both cases passed on a focused rerun with the same build and Firebase emulators.
- **Web and deployment.** All 74 web unit and component tests and 20 browser tests passed. The legacy password-reset case failed once in the suite and twice on immediate rerun. After logout the reset screen reported “Enter a valid email address” for the seeded address. Separate browser checks that waited for the reset page succeeded with both typed and filled email input. Firebase Auth Emulator generated a reset code, rejected the old password, and accepted its replacement. Live inbox delivery was not tested. All 56 Worker and 38 Firestore rules checks passed. Live registration and admin routes and the published web assets were reachable, and signed-out protected Worker requests returned `401`.
- **TECNO.** The signed-in additional driver could see the existing active shared device. Its primary-driver-only checkout was tested on the Android emulator with fixtures.

## Software hard test without IoT — 2026-12-01

Tested the current working copy of `codex/maya-sandbox-checkout`, including local changes. Used Android API 35, local Firebase Auth and Firestore, local Cloudflare D1, and throwaway accounts. Push and payment tests used simulated provider responses.

### Confirmed product defects

| Finding | What happened |
|---|---|
| Stage 3 retries can send duplicates | The push provider returned HTTP 503 once. Two overlapping retries both returned HTTP 200 and submitted the same notification to the same installation twice. A sequential repeat submitted it once in total. [Worker delivery loop](notification-worker/src/index.ts#L125) |
| A pending Stage 3 alert can fail after a contact is removed and approved again | The new approval date made the old record ineligible, but its pending delivery remained. Two retries returned HTTP 503 because the formatter tried to read an empty list. The next group with an eligible record delivered successfully. [Record filtering](notification-worker/src/index.ts#L137), [formatter](notification-worker/src/fcm.ts#L23) |
| Web signup loses profile details when verification and first sign-in move to another browser | Signed up in Chrome with first, middle and last names, a suffix and a phone number. First sign-in from Brave put the suffix in Last name, combined the other names in First name and left Middle name, Suffix and Phone blank. Returning to Chrome kept the incomplete profile. [Registration fallback](drivealert-web/src/repositories/authRepository.ts#L30) |
| Delayed push summaries show unlabeled UTC | An alert at 10:00 AM Manila appeared as 2:00 AM with no timezone label. [Push formatter](notification-worker/src/fcm.ts#L14) |
| Malformed notification calls return a server error | Invalid JSON on device registration and a JSON `null` dispatch both returned HTTP 503 with internal parser or runtime text. [Request parsing](notification-worker/src/index.ts#L23), [Worker error response](notification-worker/src/index.ts#L201) |

### Test results

| Area | Result |
|---|---|
| Android build, detection and storage | App and test APKs built. All 361 unit tests passed. They exercised calibration, eye closure, yawning, head nodding, lighting, warning timing, stream parsing, connection recovery, history and sync. Lint reported 0 errors and 84 warnings. |
| Android emulator | 116 distinct checks passed across the original runs and focused reruns. The screen and storage run had 103 passes, 2 failures and 2 hardware-only skips. Registration and profile edits passed separately. All 10 Android integration scenarios passed across runs, including email lookup and sending, relationship changes, real Room-to-Firestore uploads, automatic resumption after losing connectivity, and local Android notification posting. |
| Web portal | All 73 unit and component checks, 20 standard browser checks and four Android-to-web checks passed across runs. Coverage included authentication, invites, read-only shared history, retention, account settings, appearance, admin access, payment return links and automated accessibility checks. Type checking, lint and the production build passed. Vite flagged the 1.16 MB JavaScript bundle, about 316 kB compressed. |
| Firebase | All 37 local Auth and Firestore checks passed. They covered verification, role and account boundaries, relationship transitions and revocation, Stage 3 record access and additional-driver access. |
| Worker, D1 and Maya checkout | Type checking, all three local D1 migrations and local Worker startup passed. The unmodified suite passed 44 of 45 tests. The remaining test passed in a temporary copy updated to expect the primary driver's email for an active additional driver and no details after removal. Checkout tests exercised lost responses, duplicate confirmations, access activation and one receipt using a simulated payment provider. |
| Desktop detection prototype and LED MVP | All 105 Python prototype checks and all 6 Android LED MVP unit tests passed. The LED MVP Android app and its ESP32 sketch both built. |
| Camera firmware software | The ESP32-CAM build passed at 59% of program storage and 27% of memory for global variables. All three PC tests passed using hardware stubs for warning output, authorization and session expiry. |

### Test harness findings and limits

- The Android calibration test expected old instructions, and the keyboard test always tried to dismiss a hotspot dialog that only appears when the phone confirms its hotspot is off. Four invitation tests still looked for the old Invite button label. The six cases passed with temporary updates to those tests.
- The four Android-to-web tests looked for the removed Approved badge. A temporary copy verified the current Connected Drivers screen, two Android-uploaded alerts and web acceptance of a fresh invitation from Android.
- The isolated Android network originally lacked the validation signal that WorkManager requires. Local validation allowed the offline queue and notification tests to pass. One immediate follow-up reported an existing connection during fixture setup. That scenario passed when run on its own with a fresh fixture. One web history test initially timed out at sign-in and passed on its own.
- Live camera frames, real Bluetooth pairing, speaker output and physical LED response require hardware. Live FCM delivery, real email delivery, Maya-hosted card submission and production behavior were outside this run.

## Software hard test without IoT — 2026-11-30

Tested the current working copy of `codex/maya-sandbox-checkout`, including local changes. Used an Android API 35 emulator, local Firebase, synthetic accounts, and simulated push and payment providers.

### Product issues reproduced

| Finding | What happened |
|---|---|
| Duplicate Stage 3 push submissions | After the simulated push provider returned HTTP 503, two simultaneous retries of the same alert both got HTTP 200 and both submitted the alert for the same contact. Sending the same request again after delivery produced one submission in total. Overlapping requests can both read the delivery as pending before either marks it sent. [Worker delivery loop](notification-worker/src/index.ts#L125) |
| Contact sign-up details lost across browsers | Signed up in Chrome with first, middle, and last names, a suffix and the required phone number, then verified and first signed in through Brave. The account opened, but the saved profile put the suffix in Last name, combined the rest of the name in First name, and omitted the structured middle name, suffix and phone. Returning to Chrome left the incomplete profile in place. [Registration fallback](drivealert-web/src/repositories/authRepository.ts#L30) |
| Delayed push summaries show unlabeled UTC | A sample event shown as 10:00 AM in Manila appeared as 2:00 AM in the notification text, with no timezone label. [Push formatter](notification-worker/src/fcm.ts#L11) |
| Malformed notification API inputs are reported as server outages | Invalid JSON on device registration and a JSON `null` dispatch body each returned HTTP 503 with the underlying error text. An invalid request should return a stable client error. [Request parsing](notification-worker/src/index.ts#L25), [Worker error handler](notification-worker/src/index.ts#L198) |

The current approval cutoff also withheld a Stage 3 notification from a contact approved after the record's qualifying period started. The automated sharing policy consistently uses the period start. For a transition, that can be the start of Stage 2, even when the contact was approved before Stage 3 itself. [Timing audit](TIMING_AUDIT.md#8-timing-issues-the-code-exposes), [Firestore sharing rule](firestore.rules#L171)

### Test results

| Area | Result |
|---|---|
| Android build, logic and storage | Debug app and test APKs built. All 363 unit tests passed on a fresh rerun, covering detector logic, calibration, warning stages, connection recovery, alert output, history and sync. Android lint reported 0 errors and 84 warnings. |
| Android screens and backend | 116 distinct emulator checks passed across the original run and focused reruns. The original screen and storage run had 103 passes, two UI assertion failures and two hardware-only skips. Registration passed separately. Six of ten integration cases passed as written. The four invitation cases and two UI cases passed after updating temporary tests to use the current Invite button, calibration wording and conditional hotspot dialog. |
| Web portal | All 73 unit and component tests, 20 standard browser tests and four Android-to-web browser checks passed. The four cross-platform tests passed with a temporary change from the removed Approved badge to the current Connected Drivers screen. They verified a relationship, two actual Android-uploaded alerts, and a web acceptance of an invitation resent from Android. ESLint, type checking and the production build passed. The production bundle reported a 1.16 MB main chunk before compression. |
| Firebase | All 37 local Auth and Firestore tests passed, including unverified access, cross-account restrictions, invitation transitions, alert access and additional-driver rules. |
| Worker, D1 and checkout | Type checking and all 44 tests passed with the Firebase emulators. All three D1 migrations applied locally. An extra HTTP check with simulated Maya confirmed checkout reuse, order-access restrictions, access withheld until confirmation, and one ₱500 admin receipt after a repeated webhook. An extra push check confirmed recipient scoping and recorded the overlapping retry failure above. |
| Other software | All 105 desktop detection-prototype tests passed without a webcam. The separate LED MVP built and passed all 6 unit tests. All three native firmware tests passed on the PC using hardware stubs for warning output, session expiry and device authorization. |

### Remaining verification

- The camera video stream, sensor conditions, Bluetooth pairing with an actual board and physical speaker output require the IoT equipment.
- Push submission and Android notification posting used synthetic inputs. The Maya HTTP checkout used a simulated provider response. Live FCM delivery, live Maya card submission and production deployment parity were outside this local run.
- The initial Android emulator startup and a few timing-sensitive tests failed under concurrent load. The Android, web and Worker unit suites passed on rerun. A saved airplane-mode setting blocked the first Android registration run. Registration passed after restoring emulator connectivity.
- The temporary UI assertion changes were used only for this run. The versioned [Android invitation tests](app/src/androidTest/java/com/lhordkent/drivealert/postauth/SoftwareIntegrationAuditTest.kt#L427), [calibration test](app/src/androidTest/java/com/lhordkent/drivealert/monitoring/CalibrationInstructionsScreenTest.kt#L49), [keyboard test](app/src/androidTest/java/com/lhordkent/drivealert/postauth/DeviceConnectionKeyboardTest.kt#L65) and [Android-to-web tests](drivealert-web/e2e/software-integration-audit.spec.ts#L31) still contain their original assertions.

## Summary

| ID | Severity | Area | Title |
| --- | --- | --- | --- |
| F1 | High | Worker + Android sync | A delivery row whose installation was deleted keeps its group "pending" forever, and this blocks every later Stage 3 alert from that driver |
| F2 | Low–Medium | Firestore rules | Connection requests accept a made-up email (and name) for the requester. The attacker must already have the target's connection code. |
| F3 | Medium | Firestore rules / device claim | Anyone who knows a camera's Bluetooth MAC can claim it in Firestore first, and users have no way to recover it themselves |
| F4 | Medium | Android monitoring | Monitoring start can end without calling either callback, leaving the foreground service and wake lock stuck |
| F5 | Medium (web) / Low (Android) | Web + Android auth | Profile details are only saved on the device used to register. On the web, signing in elsewhere leaves no profile; Android creates a fallback profile but loses the structured name and phone number |
| F6 | Low | Worker | Notification text shows record times in UTC |
| F7 | Low (policy-dependent) | Firestore rules | Users can change their own `accountStatus` (and `userRole`), so a deactivation can't be enforced |
| F8 | Low | Android monitoring | A start error is posted and then removed straight away, so the user never sees it |
| F9 | Low | Android monitoring | Stopping during start can leave an orphaned ACTIVE session row |
| F10 | Low | Worker | Groups that never complete are never purged, and the purge runs on every request |
| F11 | Low | Web + Android | Connection-code display names differ by platform (middle name included or not) |

---

## F1 — High: Stage 3 alerts stop for good once one delivery is orphaned

**Location:** `notification-worker/src/index.ts:120-157`, `app/.../data/sync/StageNotificationDispatcher.kt:34-60`, `CloudflareStageNotificationRemoteDataSource.kt:34`

**What's wrong**
- `finalizeGroup` picks pending deliveries with an `INNER JOIN installations`, but it counts pending rows from `device_deliveries` alone, with no join.
- If an installation is deleted while one of its deliveries is still `PENDING`, that row is never sent and never marked terminal. The pending count stays above zero, so every retry returns `202 DELIVERY_RETRY`.
- An installation is deleted when:
  - the user signs out (`DELETE /v1/devices/:id`)
  - the FCM token is re-registered under a new installation ID (`index.ts:41`)
  - the user goes over the 5-installation limit (`index.ts:45`)
  - another group gets `INVALID` for that token (`index.ts:136`)
- On Android, 202 maps to `AwaitingMore` and `dispatchPending` returns `false` at the first such group. Groups are processed oldest first, and there's no attempt limit. So the stuck group blocks every later group for that driver, permanently.

**Failure scenario**
1. Driver D has an approved trusted contact C with installation I.
2. Group G1 finalizes. FCM returns 503, so the delivery `(G1, C, I)` stays `PENDING`.
3. C signs out of the app, which deletes installation I.
4. Every retry of G1 now returns 202, and D's later Stage 3 groups G2, G3 and so on are never dispatched. None of D's trusted contacts get another push.

**Suggested fix**
- In `finalizeGroup`, use a `LEFT JOIN` and mark rows with no installation as `TERMINAL` (`INSTALLATION_REMOVED`).
- Or delete or terminate `device_deliveries` rows in the same batch whenever an installation is deleted.
- On Android, add an attempt cap or age limit per group, and don't let one group block the groups after it.

## F2 — Medium: Requesters can make up their own name and email

**Location:** `firestore.rules:71-87` (`validConnectionCreate`), `firestore.rules:112-129` (re-request)

**What's wrong**
- The rules check the field types of `driverName`, `driverEmail`, `trustedContactName` and `trustedContactEmail`, but not their values.
- The recipient's app shows these strings in the request (`PostAuthViewModel.kt:712-779`).
- The worker puts `driverName` into the push text (`notification-worker/src/firestore.ts:55`, `fcm.ts`).
- Device invitations already check names against `connectionCodes/*.displayName` (`firestore.rules:286-288`), but connection requests don't.

**Failure scenario:** a malicious user writes the connection document directly, with `trustedContactName: "Mom"` and `trustedContactEmail` set to the real parent's address. The driver sees a request that appears to come from their parent, approves it, and the attacker can now read the driver's Stage 3 history.

**Suggested fix**
- **Email (this is what stops the spoofing):** require the requester's email field to equal `request.auth.token.email`. The rules already require `email_verified`, so that email is proven to belong to the requester. Leave the target's email empty, as the clients already do. Show this verified email prominently on incoming requests so the recipient can recognize the sender.
- **Names (consistency only):** requiring names to match the `connectionCodes` `displayName` keeps them consistent across screens, but users choose their own display names. This can't prove that someone really is "Mom", so the UI shouldn't treat the name as an identity check.

## F3 — Medium: Device IDs can be claimed by someone else first

**Location:** `firestore.rules:242-263`, `app/.../data/device/DeviceAccessRepository.kt:74-91`

**What's wrong**
- The device ID is the public Bluetooth MAC (`device_authorization.cpp: deviceId()`), which the camera broadcasts in its BLE advertising.
- The rules allow any verified user whose profile says DRIVER or BOTH (a field they control, see F7) to create `devices/{id}` and `deviceOwnership/{id}` if no one has yet.
- Clients can't update or delete those documents, and the app has no recovery or transfer flow. An administrator could repair the records through the Firebase console or Admin SDK, but there's no documented procedure.

**Failure scenario:** a nearby attacker scans the camera's BLE address and claims it in Firestore before the real owner sets it up. The owner's `claim()` then fails with "This device is registered to another account". The firmware still accepts the owner's BLE `CLAIM`, but cloud features such as inviting drivers and syncing credentials stay blocked until an administrator steps in by hand. The protocol doc covers the trust model for the device itself, but not this cloud-side squatting.

**Suggested fix**
- Require proof of possession before the cloud claim, for example a signature or HMAC from the device's pairing PIN or factory secret, checked by a backend function.
- At a minimum, document an admin repair procedure: delete `devices/{id}`, `deviceOwnership/{id}` and the related `deviceCredentials`, and check the device's NVS owner record.

## F4 — Medium: Monitoring start can leave the service stuck

**Location:** `app/.../detection/DriverVisionViewModel.kt:642-645`, `app/.../monitoring/DriveAlertMonitoringService.kt:181-212`

**What's wrong**
- The service sets `startInProgress = true` and waits for `onStarted` or `onFailure`.
- After the session row is created, the runtime checks `expectedAccount != accountGeneration || !mayUse(device)`. If that check fails, it marks the session INTERRUPTED and returns without calling either callback.
- The service keeps its "Starting camera monitoring" foreground notification and renews the partial wake lock every 9 minutes (`:278-283`).
- Later START intents are ignored, because `monitoringStartAllowed` returns false while `startInProgress` is true.

**Failure scenario:** device access is revoked by a concurrent `DeviceAccessRepository.refresh`, or the account changes, while `monitoringSessionRepository.start` is running. The phone then holds a wake lock and an ongoing notification indefinitely, and monitoring can't be restarted until the user taps Stop.

**Suggested fix:** call `onFailure(IllegalStateException("Device access changed. Verify access and retry."))` before that `return@launch`.

## F5 — Medium: Registration only finishes on the device used to sign up

**Location:** `drivealert-web/src/repositories/authRepository.ts:24-32,55-60`, `app/.../auth/PendingRegistrationStore.kt`, `app/.../auth/AuthViewModel.kt:89-110`

**What's wrong:** the profile fields from sign-up are kept only in `localStorage` (web) or `SharedPreferences` (Android) until the email is verified. The Firestore profile is created only on that same device and browser.

**Failure scenario**
- **Web (Medium):** a user registers on the web portal, opens the verification link on their phone, then signs in from a different browser or after clearing site data. They get stuck on "Profile not found". The web has no fallback.
- **Android (Low):** after a reinstall or data clear before verification, there's no pending record, but `PostAuthViewModel.kt:129` calls `ensureProfile()`, which creates a fallback profile from the Firebase Auth details (`UserProfileRepository.kt:57-88`). The account works, but the whole display name goes into `firstName`, `lastName` is set to `""`, and `middleName` and `phoneNumber` are lost.

**Suggested fix**
- Web: add the same fallback as Android. When a verified user has no profile and no pending record, create a Trusted Contact profile from `user.displayName` and `user.email`, and let them edit it afterwards.
- Both platforms: to keep the structured fields too, create the profile right after `createUserWithEmailAndPassword`. That needs a rule exception that allows creating your own profile while unverified.

## F6 — Low: Push notification times are in UTC

**Location:** `notification-worker/src/fcm.ts:13-14`

**What's wrong:** `toLocaleTimeString(..., { timeZone: 'UTC' })` formats the "recorded 1:00 AM–1:05 AM" text. Anyone outside UTC sees the wrong time, for example 8 hours off in UTC+8.

**Suggested fix:** send the epoch millis in the FCM data payload and format the time on the recipient's device.

## F7 — Low: Role and status are under the user's own control

**Location:** `firestore.rules:134-139`, `firestore.rules:235-238`

**What's wrong:** `users/{uid}` updates may change `userRole` and `accountStatus` freely. How much this matters depends on the intended policy:
- **`accountStatus`:** if DEACTIVATED is meant as an enforced suspension, this is a real gap, because the user can set it back to ACTIVE themselves.
- **`userRole`:** the app lets users choose their own role (`selectRole`), so this is probably intended. In that case `activeDeviceDriver()` only stops honest clients, not a modified one, and shouldn't be relied on as a security boundary.

**Suggested fix:** if deactivation is enforced, block client changes to `accountStatus` and set it only from an admin or backend path. Leave `userRole` user-controlled if that's the product intent, and optionally restrict it to the transitions the app actually uses.

## F8 — Low: Start errors are never shown

**Location:** `DriveAlertMonitoringService.kt:257-260`

**What's wrong:** `failStart` posts a foreground notification with the error text, then `finishService` immediately calls `stopForeground(STOP_FOREGROUND_REMOVE)`, so the message disappears.

**Suggested fix:** post the error as a separate, non-ongoing notification, or use `STOP_FOREGROUND_DETACH`.

## F9 — Low: Orphaned ACTIVE session when stopped mid-start

**Location:** `DriverVisionViewModel.kt:626-647,687-692`

**What's wrong:** `stopMonitoring` cancels `monitoringStartJob`. If the cancel lands after `monitoringSessionRepository.start` has returned but before `monitoringController.start` runs, `monitoringController.state.sessionId` is still null. The new session row is never finished, so it stays ACTIVE in Room and shows up in monitoring logs.

**Suggested fix:** in the start job's `catch (CancellationException)`, finish the created session as INTERRUPTED, using `NonCancellable`.

## F10 — Low: Worker housekeeping

**Location:** `notification-worker/src/index.ts:174-176`

**What's wrong:** only groups with `completed_at` set are purged. Groups stuck in RECEIVING (missing chunks) or in delivery retry stay in D1 forever. The purge `DELETE` also runs on every request, including device registration.

**Suggested fix:** purge by `created_at` age as well, and move the purge to a scheduled (cron) trigger.

## F11 — Low: Display names differ by platform

**Location:** `app/.../data/profile/UserProfileRepository.kt:54` (`firstName + " " + lastName`) vs `drivealert-web/src/repositories/profileRepository.ts:46` (`fullName` with middle name)

**What's wrong:** the same person's connection-code `displayName` depends on which platform created it, so a name with a middle name shows up differently in requests and invitations. The web profile edit rewrites it with the middle name.

**Suggested fix:** use one shared formatting rule.

---

## Cross-component contract check

| Contract | Result |
| --- | --- |
| Android `StageSyncRemoteDataSource.upload` vs `stageSyncRecords` rule | Matches: every key, type, `uploadedAt == request.time`, record type values |
| Stage record → worker `readStageRecord` | Matches. The worker also accepts the legacy `STAGE3_*` values. |
| Android dispatch chunks vs worker validation | Matches: 20 records per chunk, ID pattern, deterministic `batchId` |
| Worker status codes → Android result mapping | 202 is used for both `AWAITING_CHUNKS` and `DELIVERY_RETRY`, and Android can't tell them apart (this feeds into F1) |
| Web stage query vs rules and indexes | `driverUserId ==` + `periodStartedAt >= approvedAt` + `orderBy desc` is covered by the index and the `approvedConnection()` rule |
| Device invitation (Android) vs `validDeviceInvitation` | Matches: revision/serial, event document, credential `createdAt`, display names |
| Credential crypto (Android `DeviceCredentialCrypto`) vs firmware `device_authorization.cpp` | Same message formats (`AUTH|`, `DRIVER|`, `CERT|`), uppercase hex, revocation floors match the doc |
| Firmware HTTP handlers | All 17 registered handlers call `requireHttp` first. `/resolution` reuses `win_handler`, which is also checked. |
| Connection name fields | Not enforced by rules (F2) |

## Test-suite results

| Suite | Command | Result |
| --- | --- | --- |
| Android JVM unit tests | `./gradlew testDebugUnitTest` (Android Studio JBR 17) | 286 tests in 45 classes, all passed |
| Web typecheck + lint + Vitest | `npm run typecheck && npm run lint && npm test` | Typecheck and lint clean; 69 tests in 19 files passed |
| Notification worker | `npm run check` | Typecheck clean; 7 tests in 2 files passed |
| Firestore rules (emulator) | `firebase emulators:exec … "npm --prefix firebase-tests test"` | 32 passing |
| Android instrumented, Playwright e2e, firmware host tests | — | Not run (they need an emulator or device, a browser-plus-emulator stack, or a Windows CNG host build) |

Environment notes:
- `JAVA_HOME` isn't set in this shell, so Gradle needed the Android Studio JBR.
- firebase-tools needs Java 21 or newer, so I used `~/.jdks/openjdk-23.0.2`.
- Port 8080 is taken by `steamwebhelper`, so the rules suite ran with the Firestore emulator on port 8085, using a temporary config outside the repo.

All existing suites pass. None of them exercise the failure paths behind F1–F5.

## Coverage gaps worth adding

- Worker: a test where an installation is deleted while a delivery is pending and the group must still complete (F1).
- Android: `StageNotificationDispatcher` with one permanently-202 group followed by other groups (head-of-line blocking).
- Rules: tests that a connection create with a forged `trustedContactName` or `driverName` is denied, once F2 is fixed.
- Service: a test that `startMonitoring` always calls exactly one of `onStarted` or `onFailure`.

## Not covered by this audit

- On-device behavior: BLE pairing timing, MJPEG streaming under packet loss, speaker output.
- MediaPipe and FaceAttribNet model accuracy, and the detection thresholds in `TemporalDetectors`. I read them for crashes only, not for whether the thresholds are tuned well.
- Android instrumented tests (`androidTest`), which need an emulator or device.
