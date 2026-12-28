# Only Us

A small Android app for exactly two people: photos and drawings, notes, letters (also for "open when…"
or for a day), how you both feel, hugs, a question a day, plans, and the days you've had. Nobody else
can come in after the two of you.

- Kotlin and Compose, Android 7 and newer. Colors: each person picks one; what's shared wears the mix.
- Everything is in Firebase (Auth and Firestore), in the same project as Nortch Music
  (`music/cloud/config.json`). The rules are in `music/cloud/firestore.rules`.
- News with the app closed is looked up every 15 minutes; there's no server of our own.

Tests: `./gradlew :app:testDebugUnitTest` (with `SHOTS=/some/folder` every screen is drawn there).
`CloudTest` says how to run the app's cloud code against Firebase's emulators.
