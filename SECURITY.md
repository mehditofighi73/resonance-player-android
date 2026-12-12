# Security policy

## Signing material

- Never commit .jks, .keystore, .p12, .pfx, key.properties, or local environment files.
- Keep the release keystore backup offline and access-controlled.
- Store the Base64 keystore and its passwords only as GitHub Actions repository secrets.
- Do not print secret values in Actions logs or upload the keystore as a build artifact.
- If the signing key or its passwords are exposed, changing the signing key prevents seamless updates for ordinary sideloaded APK installs.

## Reporting

Report suspected vulnerabilities privately to the repository owner. Do not include private media files or personal device data in bug reports.
