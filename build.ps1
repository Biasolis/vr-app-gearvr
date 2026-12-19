# Compila o APK sem Gradle, usando o SDK e o Java do Android Studio.
$ErrorActionPreference = 'Stop'
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
$bt = "$sdk\build-tools\36.0.0"
$jar = "$sdk\platforms\android-36\android.jar"
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
Set-Location $PSScriptRoot
function Assert-Ok($step) { if ($LASTEXITCODE -ne 0) { throw "falhou: $step" } }

if (Test-Path out) { Remove-Item out -Recurse -Force }
New-Item -ItemType Directory out\classes, out\dex | Out-Null
$src = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac -encoding utf8 --release 11 -classpath $jar -d out\classes $src; Assert-Ok javac
$classes = (Get-ChildItem out\classes -Recurse -Filter *.class).FullName
& "$bt\d8.bat" --min-api 29 --lib $jar --output out\dex $classes; Assert-Ok d8
& "$bt\aapt2.exe" compile --dir res -o out\res.zip; Assert-Ok aapt2-compile
& "$bt\aapt2.exe" link -I $jar --manifest AndroidManifest.xml -o out\base.apk out\res.zip; Assert-Ok aapt2
jar uf out\base.apk -C out\dex classes.dex; Assert-Ok jar
& "$bt\zipalign.exe" -f 4 out\base.apk out\aligned.apk; Assert-Ok zipalign
if (-not (Test-Path debug.keystore)) {
    keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias dbg -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=debug"
    Assert-Ok keytool
}
& "$bt\apksigner.bat" sign --ks debug.keystore --ks-pass pass:android --out out\opengearvr.apk out\aligned.apk; Assert-Ok apksigner
"APK: $PSScriptRoot\out\opengearvr.apk"
