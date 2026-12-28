# 應用管家 TV — 一鍵編譯腳本（不依賴 Gradle）
# 用法：pwsh -File build.ps1
#
# v9.6：加入 Kotlin 混編。src 裡有 .kt 才會跑 kotlinc，一個都沒有就照舊純 Java 編譯，
#       所以同一個腳本可以同時應付「全 Java」與「Java＋Kotlin 混編」兩種狀態。
param(
    [string]$SdkRoot = "$PSScriptRoot\..\tools\android-sdk",
    [string]$JdkHome = "$PSScriptRoot\..\tools\jdk17",
    [string]$KotlinHome = "$PSScriptRoot\..\tools\kotlinc\kotlinc"
)

$ErrorActionPreference = 'Stop'
$bt      = Join-Path $SdkRoot 'build-tools\34.0.0'
$android = Join-Path $SdkRoot 'platforms\android-34\android.jar'
$build   = Join-Path $PSScriptRoot 'build'
$gen     = Join-Path $build 'gen'
$classes = Join-Path $build 'classes'
$ktOut   = Join-Path $build 'ktclasses'
$dex     = Join-Path $build 'dex'

if (-not (Test-Path $android)) { throw "找不到 android.jar：$android" }
$env:JAVA_HOME = $JdkHome
$env:PATH = "$JdkHome\bin;$env:PATH"

if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory -Force -Path $gen, $classes, $ktOut, $dex | Out-Null

Write-Host '[1/8] 編譯資源 (aapt2 compile)'
& "$bt\aapt2.exe" compile --dir "$PSScriptRoot\res" -o "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile 失敗' }

Write-Host '[2/8] 連結資源並產生 R.java (aapt2 link)'
& "$bt\aapt2.exe" link -o "$build\app-unsigned.apk" `
    -I $android `
    --manifest "$PSScriptRoot\AndroidManifest.xml" `
    -R "$build\res.zip" `
    --java $gen `
    --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link 失敗' }

# Kotlin 先編：kotlinc 會讀 Java 原始碼只為拿簽名，不編 Java；
# 之後 javac 再把 Kotlin 的 .class 放進 classpath 去編 Java。互相呼叫都成立。
$ktFiles = @(Get-ChildItem -Path "$PSScriptRoot\src" -Recurse -Filter *.kt -ErrorAction SilentlyContinue |
             ForEach-Object { $_.FullName })
$hasKotlin = $ktFiles.Count -gt 0
$stdlib = Join-Path $KotlinHome 'lib\kotlin-stdlib.jar'

if ($hasKotlin) {
    Write-Host ("[3/8] 編譯 Kotlin 原始碼 (kotlinc，{0} 個檔)" -f $ktFiles.Count)
    if (-not (Test-Path $stdlib)) { throw "找不到 kotlin-stdlib.jar：$stdlib" }
    $ktArgs = @(
        '-classpath', $android,
        "-Xjava-source-roots=$PSScriptRoot\src;$gen",
        '-jvm-target', '1.8',
        '-nowarn',
        '-d', $ktOut
    ) + $ktFiles
    & "$KotlinHome\bin\kotlinc.bat" @ktArgs
    if ($LASTEXITCODE -ne 0) { throw 'kotlinc 失敗' }
} else {
    Write-Host '[3/8] 沒有 .kt，跳過 Kotlin'
}

Write-Host '[4/8] 編譯 Java 原始碼 (javac)'
$sources = @(Get-ChildItem -Path "$PSScriptRoot\src", $gen -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$javacArgs = @('-source', '8', '-target', '8', '-encoding', 'UTF-8', '-nowarn',
               '-bootclasspath', $android, '-d', $classes)
if ($hasKotlin) { $javacArgs += @('-classpath', $ktOut) }
$javacArgs += $sources
& "$JdkHome\bin\javac.exe" @javacArgs
if ($LASTEXITCODE -ne 0) { throw 'javac 失敗' }

Write-Host '[5/8] 打包 class 並轉成 dex (d8)'
$jarArgs = @('cf', "$build\classes.jar", '-C', $classes, '.')
if ($hasKotlin) { $jarArgs += @('-C', $ktOut, '.') }
& "$JdkHome\bin\jar.exe" @jarArgs
$d8Inputs = @("$build\classes.jar")
$r8 = Join-Path $PSScriptRoot '..\tools\r8.jar'
if ($hasKotlin) {
    # Kotlin 標準庫一定要進 dex，否則 runtime 會 NoClassDefFoundError(kotlin/jvm/internal/Intrinsics)
    $d8Inputs += $stdlib
}
if ($hasKotlin -and (Test-Path $r8)) {
    # R8 收窄：只保留我們用到的 stdlib 類（實測 dex 由 2.26 MB 回到 ~208 KB）
    $rules = Join-Path $build 'r8.pro'
    @(
        '-keep class com.doubao.tvappmanager.** { *; }',
        '-dontwarn **',
        '-dontoptimize'
    ) | Set-Content -LiteralPath $rules -Encoding utf8
    & "$JdkHome\bin\java.exe" -cp $r8 com.android.tools.r8.R8 --release `
        --lib $android --min-api 21 --output $dex --pg-conf $rules @d8Inputs
    if ($LASTEXITCODE -ne 0) { throw 'R8 失敗' }
} else {
    & "$bt\d8.bat" --release --lib $android --min-api 21 --output $dex @d8Inputs
    if ($LASTEXITCODE -ne 0) { throw 'd8 失敗' }
}

Write-Host '[6/8] 把 classes.dex 塞進 APK'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$build\app-unsigned.apk", 'Update')
$existing = $zip.GetEntry('classes.dex')
if ($existing) { $existing.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$dex\classes.dex", 'classes.dex') | Out-Null
$zip.Dispose()

Write-Host '[7/8] 對齊 (zipalign)'
& "$bt\zipalign.exe" -f 4 "$build\app-unsigned.apk" "$build\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign 失敗' }

Write-Host '[8/8] 簽名 (apksigner)'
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
