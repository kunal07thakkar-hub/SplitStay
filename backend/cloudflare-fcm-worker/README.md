# SplitStay trusted FCM sender

This Worker is an optional, Firebase-Spark-compatible external sender. It uses Firebase Cloud Messaging HTTP v1 and Firestore REST with a Google service account. No service-account key or FCM server credential is shipped in the Android app.

## What it does

- Accepts a server-to-server request at POST /send protected by SPLITSTAY_WEBHOOK_SECRET.
- Writes the notification to users/{recipientUid}/notifications so it appears in the app inbox.
- Reads that user's registered Android device tokens from users/{recipientUid}/devices.
- Sends data-only FCM messages so SplitStayFirebaseMessagingService can display the push.
- Removes device-token documents when FCM reports an unregistered token.

## Deploy

1. Create a Cloudflare account and install Wrangler.
2. In Google Cloud for Firebase project splitstay-7b551, enable the Firebase Cloud Messaging API and Cloud Firestore API.
3. Create a dedicated service account. Grant only the permissions needed to read Firestore device-token documents, create notification documents, and send FCM messages (Cloud Datastore/Firestore access plus Firebase Cloud Messaging API Admin).
4. Store the complete service-account JSON as a Worker secret:
   `wrangler secret put FIREBASE_SERVICE_ACCOUNT_JSON`
5. Create a long random webhook secret and store it:
   `wrangler secret put SPLITSTAY_WEBHOOK_SECRET`
6. From this folder run `wrangler deploy`.
7. Keep both secrets private. Never add them to GitHub, app resources, BuildConfig, or the Android client.

## Request

Only a trusted server-side event processor should call this endpoint. Do not call it directly from the Android app or embed the webhook secret in the APK.

```http
POST /send
Authorization: Bearer <SPLITSTAY_WEBHOOK_SECRET>
Content-Type: application/json

{
  "recipientUid": "Firebase-user-uid",
  "title": "Booking update",
  "body": "Your booking status has changed.",
  "type": "BOOKING_UPDATE",
  "route": "STUDENT_BOOKINGS"
}
```

Allowed types: BOOKING_UPDATE, PAYMENT_UPDATE, RENT_UPDATE, PROPERTY_UPDATE, GENERAL.

Allowed routes: STUDENT_BOOKINGS, OWNER_BOOKINGS, STUDENT_RENT, OWNER_RENT, STUDENT_INQUIRIES, OWNER_INQUIRIES, OWNER_PROPERTIES, or an empty route.

## Important integration boundary

The Worker is a trusted delivery endpoint, not a Firestore event trigger. A trusted event processor must call it after validating each business event and determining the recipient. Firebase Spark does not provide deployed Cloud Functions triggers. Do not have clients choose arbitrary recipient UIDs or call this endpoint directly. The app-side token registration, FCM receiver, notification centre, and Firestore read rules are already included; deploying this Worker alone does not automatically generate booking/rent events.
