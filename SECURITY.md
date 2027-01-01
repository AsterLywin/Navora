# Security policy

## Supported versions

Navora is in beta. Security fixes land on the current beta/release
line (`main`); older test builds are not patched.

## Reporting a vulnerability

Please report security issues privately, not in a public issue:

- Preferred: GitHub private vulnerability reporting for this
  repository (*Security* tab → *Report a vulnerability*), if it is
  enabled.
- Otherwise open a regular GitHub issue with only a minimal,
  non-exploitable description (affected area and version) and ask
  for a private channel; do not post exploit details, credentials
  or personal data in public.

There is no security email address; please do not send reports to
addresses guessed from commit metadata.

## Scope notes

- Server passwords (SMB/WebDAV/FTP) are stored encrypted with the
  Android Keystore and are excluded from backups.
- Cleartext HTTP is possible only to servers/stations the user
  adds themselves (internet radio, WebDAV without TLS, plain FTP);
  everything Navora contacts on its own is HTTPS-only.
- Downloaded updates are verified (SHA-256 digest and signing
  certificate) before the system installer is offered.
