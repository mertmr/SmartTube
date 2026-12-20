# SmartTube Fast Start

This experimental build uses the stfdroid flavor with the package ID
`app.smarttube.faststart`. It installs alongside the upstream app and has separate settings.

Browse, search and channel screens request stream information after a video
has been selected for at least 160 ms. This sends the focused video ID to
YouTube even when you never press Play. It does not download video segments.
Only one speculative request runs at a time, with at least one second
between starts. Live and upcoming items and child mode are excluded. Moving focus or
leaving the screen cancels a pending timer. An already running lookup may
delay a different selection because the service serializes lookups.

The existing service handles startup warmup, network connection reuse and
expiration of the last resolved format. Playback now targets 500 ms of
buffered media before starting. The rebuffer threshold is unchanged.
Slow connections may stall more often just after playback begins.

## Second build

The most recent focused item stays eligible if another request is finishing.
For regular on-demand playback, the format lookup starts while the player
screen opens. Only the pending selection consumes that lookup, once. The
normal path handles retries and engine startups taking over five seconds.

Use `adb logcat -s FastStart:D` to compare "Video requested" and "First frame
rendered" timestamps for a single uninterrupted selection. This measures
the interval from the player request to the renderer callback, excluding
remote input latency. No titles, video IDs or URLs are included in these markers.

## Build and compare

Use JDK 17 and Android SDK 34. Initialize submodules with
`git submodule update --init --recursive`, then run
`bash gradlew :smarttubetv:assembleStfdroidRelease`. Sign the universal APK
with your own Android signing key and keep that key for updates.

Compare against the same upstream version on the same device and network.
Match quality and codec settings. Alternate apps across several ordinary
videos and measure from remote click to first moving frame. Compare immediate
clicks with a two-second pause on each thumbnail. Record stalls in the first
ten seconds as well as startup times.
