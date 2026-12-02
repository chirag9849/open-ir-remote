# Copy this file to signing.local.ps1 (git-ignored) and fill in your own keystore.
# Make a keystore once with:
#   keytool -genkeypair -keystore my-release.jks -alias openir -keyalg RSA -keysize 2048 -validity 10000
$env:KS_PATH  = "C:\path\to\my-release.jks"
$env:KS_PASS  = "your-keystore-password"
$env:KS_ALIAS = "openir"
