# Sonix V2 Web, Admin & Browser Extension Assets

This branch holds only the two ready-to-extract Sonix V2 bundles (leaving `main`, `v1.0.0`, and APK signing completely untouched):

- **`Sonix-Site-And-Admin.zip`** — extract to `E:\Sonix\`
  - Contains `index.html`, `admin-notify.html`, `database.rules.json`, `firebase.json`, `.firebaserc`, `version.json`, and `DEPLOY.md`.
  - Fill in your Firebase Web `apiKey` and `appId` locally in `E:\Sonix\admin-notify.html`, then deploy:
    ```powershell
    firebase deploy --only hosting,database --project sonix-862d8
    ```
- **`Sonix-Extension.zip`** — extract to `E:\Sonix-Extension\`
  - Load unpacked in Chrome (`chrome://extensions`), Edge (`edge://extensions`), or Brave (`brave://extensions`) with Developer mode enabled.
