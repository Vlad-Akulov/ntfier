# ntfier

A small Android app that shows when public YouTube, TikTok, Instagram and VSCO accounts last posted.
Handles are added in the app and stay on the phone. No logins, no server.

## Install
Add `https://github.com/Vlad-Akulov/ntfier` in Obtainium.

## Use
Add an account, then tap it to open the profile or hold it to remove it. A "NEW" mark means there is a
post newer than the last one you opened.

These sites have no common official API, so a check can be blocked or break. The app then says
"Couldn't check" instead of reporting nothing new.

## Releases
Every push to `main` builds. Until the `KEYSTORE_B64` repository secret is set, releases are temporary builds
that must be uninstalled before updating. The secret holds a
base64 PKCS12 keystore (alias and passwords: `ntfier`). Keep that key: updates need the same one.
