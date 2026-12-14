$ErrorActionPreference = "Stop"
New-Item -ItemType Directory -Force -Path "config" | Out-Null

$ks = "config\server-keystore.jks"
$ts = "config\client-truststore.jks"
$cer = "config\server.cer"
$pass = "changeit123"

Remove-Item $ks, $ts, $cer -ErrorAction SilentlyContinue

keytool -genkeypair -alias library-server -keyalg RSA -keysize 2048 `
  -validity 365 -keystore $ks -storepass $pass -keypass $pass `
  -dname "CN=localhost, OU=Library, O=University, L=HCMC, C=VN"

keytool -exportcert -alias library-server -keystore $ks -storepass $pass -file $cer
keytool -importcert -noprompt -alias library-server -file $cer -keystore $ts -storepass $pass
Remove-Item $cer -ErrorAction SilentlyContinue

Write-Host "Generated $ks and $ts (password: $pass). Set tls.enabled=true in config.properties to enable TLS." -ForegroundColor Green
