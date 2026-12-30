# MK7LKO AI — Magic Hour Image-to-Video

This backend connects the Android app to Magic Hour without exposing the provider API key in the APK.

## 1. Deploy the backend

Deploy this `backend` folder as a Node.js 20+ web service. Set these environment variables in the hosting dashboard:

- `MAGIC_HOUR_API_KEY`: the API key created in Magic Hour Developer Hub
- `PORT`: supplied automatically by most hosts; otherwise 8080

Do not commit a real API key and do not put it in Android code or GitHub Actions.

## 2. Android integration

The Kotlin client is:
`app/src/main/java/com/mk7lko/ai/MagicHourVideoService.kt`

Call `createFromImage(...)` on `Dispatchers.IO` with the deployed backend HTTPS base URL. Save the returned `projectId`. Poll `getVideoStatus(...)` with that same ID until status is `complete`; then use `downloadUrl`.

## 3. API flow

- `GET /health`: backend health check
- `GET /v1/magic-hour/account`: reads Magic Hour account credits (no generation)
- `POST /v1/magic-hour/image-to-video`: uploads the original selected image, then queues one video
- `GET /v1/magic-hour/video/:id`: polls the existing job and returns its download URL when complete

The generation endpoint charges Magic Hour credits when the job is queued. Do not call it as a test unless you intend to generate a video. Checking health/account/status does not create a video.

Default generation settings mirror the 3-second preview flow: MiniMax H3, 480p, audio off. Actual model availability and credits are determined by the Magic Hour account.
