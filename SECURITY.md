# Security

## Reporting a problem

If you find a security problem, please report it privately: open the repository's **Security** tab and choose **Report a vulnerability**. Please do not open a public issue for it. If that button is missing, open an issue that only says you have a security problem to report, with no details, and you will get a private way to send them.

Say what you found, the app version (on the Releases page, or in Android's app info), and the steps to see it.

## What the app does with your data

- Devices, buttons and settings are stored only on the phone, in the app's private storage. Android's cloud backup is switched off for the app, so they are not copied to Google's servers.
- The only network connection is the optional voice-control link to Sinric Pro (`ws.sinric.pro`, port 443, TLS with the certificate checked). It is made only while **Stay connected** is on.
- The Sinric Pro App Secret is stored on the phone and never sent. The app uses it to check the signature on every command, and ignores commands that are not signed with it.
- The app does not listen for network connections and has no analytics.

The README's [Privacy and permissions](README.md#privacy-and-permissions) section explains each Android permission the app asks for.

## Supported versions

Fixes go into the newest release. Please update before reporting.
