# LearnHarness for Android

Shows your own [LearnHarness](https://github.com/overcuriousity/learnharness) server on a black-and-white e-paper tablet: black on white, no animations, text sizes for a 10" screen. It needs Android 10 and Android System WebView 111 or newer. The server stays as it is.

## Install

In [Obtainium](https://github.com/ImranR98/Obtainium), add `https://github.com/overcuriousity/learnharness-android`. No filters are needed.

On the first start, enter your server's address. It has to be HTTPS; for a certificate of your own the app shows the fingerprint once and asks. Compare it with

```bash
openssl x509 -in your-certificate.pem -noout -fingerprint -sha256
```

On the server, set `LH_PUBLIC_ORIGIN` to exactly the address you enter in the app, for example `https://learn.example.org`.

The server's own login works in the app with a password or through your OIDC provider. The provider needs a certificate Android trusts, and security keys don't work inside the app.

## Release

Android installs an update only if it is signed with the same key as before, so make one key and keep a copy of it and its password:

```bash
keytool -genkeypair -keystore release.jks -alias learnharness -keyalg RSA -keysize 4096 -validity 20000 -dname "CN=LearnHarness"
```

In the repository's settings, under *Secrets and variables → Actions*, add:

| Secret | Value |
|---|---|
| `LH_KEYSTORE_BASE64` | output of `base64 -w0 release.jks` |
| `LH_KEYSTORE_PASSWORD` | the password |
| `LH_KEY_ALIAS` | `learnharness` |
| `LH_KEY_PASSWORD` | the password again |

Pushing a tag such as `v0.1.0` then tests, builds and publishes the release. Each version has to be higher than the last.

## License

[AGPL-3.0](LICENSE), like LearnHarness, whose icon the app uses.
