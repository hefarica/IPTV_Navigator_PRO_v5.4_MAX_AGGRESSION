# APE Live OSD - 10 seconds

## Scope
Android companion ARA, not a modification of proprietary OTT Navigator.
A supported OTT MediaSession with a non-empty media ID is the automatic trigger.
The local player emits an explicit opening request. Neither proves the video
filters have been executed. Some OTT versions expose no MediaSession; in that
case the OTT overlay is deliberately silent. The exact zap detection on the
owner device requires validation before claiming all zaps are covered.

## Display
One non-focusable, non-touchable overlay for ten seconds after an observed
change, deduplicated by media ID. A new ID starts a fresh window; late API
replies and old timers cannot affect a newer one. No provider credentials,
URL, channel name or media ID are sent to the readiness route.
The local display mode is physical output resolution and refresh Hz, not
decoded stream resolution or measured content FPS. The API readiness status
is not evidence that OTT is applying APE algorithms.

## API
GET /ape/ott/osd-health -> 200 minimal readiness JSON, no private data.
Existing backup, restore, config and telemetry authentication is unchanged.
POST or a query string is rejected. The OSD requests it asynchronously only
on a new observation; no probes of media streams, no extra provider sessions.

## Device validation
Install a correctly signed ARA update on the owner's Android TV. Retain the
existing overlay and notification access permissions, and foreground sensor
permission. Open OTT and change channels A/B/C; use the actual UI to confirm
one window per change and disappearance at ten seconds. Check that the
display never says video processing is verified without evidence. If OTT
does not expose an ID, capture only the needed native player event on the
authorized device and validate a separate observer; do not use global audio
or another device's requests as a substitute. Do not distribute an APK built
with placeholder enrollment credentials as a production update.

Rollback: restore previous signed ARA APK and remove the minimal route from
server.py if desired. The previous manual resolution badge is retained.
