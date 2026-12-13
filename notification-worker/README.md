# DriveAlert notification worker

Cloudflare Worker for Trusted Contact FCM delivery and Driver email lookup. Android and Firestore own the Stage 3 records.

## Setup

1. Create a Cloudflare D1 database named `drivealert-notifications` and replace the ID in `wrangler.toml`.
2. Create a Firebase service account with Firestore read-only and Firebase Cloud Messaging API Admin roles.
3. Store its values as Worker secrets; never commit the JSON key:

```text
wrangler secret put FIREBASE_CLIENT_EMAIL
wrangler secret put FIREBASE_PRIVATE_KEY
```

4. Run `npm install`, `npm run d1:migrate:remote`, and `npm run deploy`.
5. Put the deployed URL in the Android Gradle property `DRIVEALERT_NOTIFICATION_WORKER_URL`.

The Worker verifies Firebase ID tokens, re-reads records and relationships from Firestore, groups chunked backlogs, and tracks delivery independently per installation.

Apply D1 migration `0004_notification_delivery_leases.sql` before releasing the updated Worker. Push attempts use an expiring claim and reuse the same delivery ID when FCM gives no confirmed result. Updated Android clients use that ID to suppress a replay. Older clients keep receiving alerts and can still repeat one after an uncertain provider response. Delayed summaries show Manila time.

Apply D1 migration `0005_trusted_contact_request_push.sql` before deploying request push support. The existing two-minute schedule checks recently created Trusted Contact requests that are still pending. Delivery goes to the recipient's browser installations that were enrolled for request push before the request was sent. The Worker retries transient failures within the 15-minute lookback and keeps one delivery record per request, send time, and installation. An existing browser enrollment picks up request support when the contact next opens the updated portal.

## Invitation email lookup setup

1. Use a separate Google Cloud service account with the `firebaseauth.users.get` permission on the Firebase project. Configure `FIREBASE_LOOKUP_CLIENT_EMAIL` and `FIREBASE_LOOKUP_PRIVATE_KEY` as Worker secrets.
2. Apply D1 migrations `0002_trusted_contact_email_lookup.sql` and `0003_device_driver_email_lookup.sql` before publishing the Worker.
3. Release the Worker and the Android and web updates together. Android uses its configured Worker URL for notification dispatch and both lookup flows.

Verified Drivers can search for an eligible account by exact email. The recipient needs an active, verified account with the role required for that invitation. D1 stores short-lived, requester-bound matches with a fingerprint of the email. Trusted Contact invitations use the driver's Firebase token and existing Firestore rules.

Additional-driver searches also require primary ownership of the selected device. The search result contains the name, verified email, and an opaque match ID. On confirmation, Android resolves that match for the same device and uses its existing signed device-invitation transaction. The additional driver accepts in **Subscriptions & Drivers**.

## Maya Sandbox additional-driver checkout

The checkout uses Maya's sandbox API and a one-time ₱500 test amount. Enable new checkouts with
`MAYA_SANDBOX_CREATE_ENABLED = "true"` after the Android, web, and Firestore rules rollout is ready.
Setting it to `"false"` pauses new orders and leaves status checks, reconciliation, and existing access available.

Configure these values as Worker secrets:

- `MAYA_SANDBOX_PUBLIC_KEY` and `MAYA_SANDBOX_SECRET_KEY` from Maya Sandbox. The school demo uses the published Sandbox Party 2 credentials.
- `FIREBASE_CHECKOUT_CLIENT_EMAIL` and `FIREBASE_CHECKOUT_PRIVATE_KEY` from a separate Firestore service account.
  Its custom role needs `datastore.databases.get` and `datastore.entities.get`, `.list`, `.create`, `.update`, and `.delete`. Retirement deletes the previous camera-owner credential and removes the ownership record when releasing a camera.
  Keep the existing notification and admin reader credentials in their current roles.

With dedicated Maya Sandbox credentials, register `/v1/maya-sandbox/webhook` on the Worker HTTPS origin for
`PAYMENT_SUCCESS`, `PAYMENT_FAILED`, `PAYMENT_CANCELLED`, and `PAYMENT_EXPIRED`.
Use Maya's sandbox webhook sources. The Worker retrieves each transaction directly from Maya before using its result.
The shared Maya Sandbox credentials use the scheduled trigger and in-app status checks for reconciliation. The scheduled trigger runs independently of Android.
The default return origin is DriveAlert Firebase Hosting. Set `MAYA_SANDBOX_RETURN_ORIGIN` to your deployed HTTPS web origin for isolated testing.

Deploy the Firestore indexes and rules with the updated Worker, web admin, and Android app.
Use designated test accounts and a registered test camera for the acceptance run.
Complete a test-card payment, close the primary driver's app, confirm the admin receipt, then pair the additional driver's phone through Bluetooth.
