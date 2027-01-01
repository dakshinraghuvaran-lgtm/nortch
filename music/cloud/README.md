# three4 (was Toggle, and Nortch Music before that): the cloud

- `firestore.rules`: accounts and data on Firebase (free plan). Replace `INVITE_SHA256` with the SHA-256 of the invite code before publishing them; the code itself is never kept here.
- `worker.js`: the song files on Cloudflare (R2 bucket bound as `SONGS`, or KV bound as `KV`; variable `PROJECT` = the Firebase project ID), and the page for "Continue with Google" (`/sign-in`; needs Google switched on in Firebase, and the Worker's address in its authorized domains).
- `config.json`: where the apps find both. These values are public by design: what protects the data is the rules.
- `test/`: `npm i && npm test`.
