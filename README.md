# Satay Corner

Android POS formerly known as Warisan POS. Package ID `my.warisan.pos` and existing signing key are unchanged.

## APK updates

Owner → Settings → Semak Update checks the latest public GitHub release. Backup first; download the official APK and install over the existing app. Do not uninstall or clear data. Android asks for installation confirmation.

After review and successful testing, create a version tag such as `v3.46.8` matching `app/build.gradle`. The build workflow runs tests, builds using the existing permanent signing key and publishes the APK only on a matching version tag. ToyyibPay integration is deferred; current payment behavior is unchanged.
