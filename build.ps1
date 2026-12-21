# 應用管家 TV — 一鍵編譯腳本（不依賴 Gradle）
# 用法：pwsh -File build.ps1
param(
    [string]$SdkRoot = "$PSScriptRoot\..\tools\android-sdk",
    [string]$JdkHome = "$PSScriptRoot\..\tools\jdk17"
)

$ErrorActionPreference = 'Stop'
$bt      = Join-Path $SdkRoot 'build-tools\34.0.0'
$android = Join-Path $SdkRoot 'platforms\android-34\android.jar'
$build   = Join-Path $PSScriptRoot 'build'
$gen     = Join-Path $build 'gen'
$classes = Join-Path $build 'classes'
$dex     = Join-Path $build 'dex'

if (-not (Test-Path $android)) { throw "找不到 android.jar：$android" }
$env:JAVA_HOME = $JdkHome
$env:PATH = "$JdkHome\bin;$env:PATH"

if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory -Force -Path $gen, $classes, $dex | Out-Null

Write-Host '[1/7] 編譯資源 (aapt2 compile)'
& "$bt\aapt2.exe" compile --dir "$PSScriptRoot\res" -o "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile 失敗' }

Write-Host '[2/7] 連結資源並產生 R.java (aapt2 link)'
& "$bt\aapt2.exe" link -o "$build\app-unsigned.apk" `
    -I $android `
    --manifest "$PSScriptRoot\AndroidManifest.xml" `
    -R "$build\res.zip" `
    --java $gen `
    --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link 失敗' }

Write-Host '[3/7] 編譯 Java 原始碼 (javac)'
$sources = @(Get-ChildItem -Path "$PSScriptRoot\src", $gen -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& "$JdkHome\bin\javac.exe" -source 8 -target 8 -encoding UTF-8 -nowarn `
    -bootclasspath $android `
    -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw 'javac 失敗' }

Write-Host '[4/7] 打包 class 並轉成 dex (d8)'
& "$JdkHome\bin\jar.exe" cf "$build\classes.jar" -C $classes .
& "$bt\d8.bat" --release --lib $android --min-api 21 --output $dex "$build\classes.jar"
if ($LASTEXITCODE -ne 0) { throw 'd8 失敗' }

Write-Host '[5/7] 把 classes.dex 塞進 APK'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$build\app-unsigned.apk", 'Update')
$existing = $zip.GetEntry('classes.dex')
if ($existing) { $existing.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$dex\classes.dex", 'classes.dex') | Out-Null
$zip.Dispose()

Write-Host '[6/7] 對齊 (zipalign)'
& "$bt\zipalign.exe" -f 4 "$build\app-unsigned.apk" "$build\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign 失敗' }

Write-Host '[7/7] 簽名 (apksigner)'
$ks = Join-Path $PSScriptRoot 'debug.keystore'
if (-not (Test-Path $ks)) {
    & "$JdkHome\bin\keytool.exe" -genkeypair -v -keystore $ks -storetype JKS `
        -alias appmanager -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass android -keypass android `
        -dname 'CN=App Manager TV Debug, O=Doubao, C=HK' | Out-Null
}
& "$bt\apksigner.bat" sign --ks $ks --ks-key-alias appmanager `
    --ks-pass pass:android --key-pass pass:android `
    --out "$build\signed.apk" "$build\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'apksigner 失敗' }

& "$bt\apksigner.bat" verify --print-certs "$build\signed.apk"

# 中文檔名由 PowerShell 複製（apksigner 對非 ASCII 路徑會報錯）
# 版本號直接讀 AndroidManifest，輸出檔名跟著它走，不用手動同步
$manifest = Get-Content (Join-Path $PSScriptRoot 'AndroidManifest.xml') -Raw
if ($manifest -notmatch 'android:versionName\s*=\s*"([^"]+)"') { throw 'AndroidManifest 找不到 versionName' }
$ver = $Matches[1]
$final = Join-Path $PSScriptRoot "应用管家TV_v$ver.apk"
Copy-Item "$build\signed.apk" $final -Force

$apk = Get-Item $final
Write-Host ("版本：{0}   完成：{1}  ({2:N0} KB)" -f $ver, $apk.FullName, ($apk.Length / 1KB))



