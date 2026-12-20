param(
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$BuildTools = '35.0.0'
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_SDK_ROOT }
if (-not $SdkRoot) { throw 'Set ANDROID_HOME or pass -SdkRoot.' }
$sdk = Join-Path $SdkRoot 'platforms/android-35/android.jar'
$tools = Join-Path $SdkRoot "build-tools/$BuildTools"
$javac = Get-Command javac
$java = Get-Command java
$jar = Get-Command jar
foreach ($file in $sdk, "$tools/aapt.exe", "$tools/d8.bat", "$tools/zipalign.exe") {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw "Missing SDK file $file" }
}

Push-Location $PSScriptRoot
try {
    $output = Join-Path $PSScriptRoot "build/$([guid]::NewGuid().ToString('N'))"
    $stubs = Join-Path $output 'stubs'
    $classes = Join-Path $output 'classes'
    $tests = Join-Path $output 'tests'
    $dex = Join-Path $output 'dex'
    New-Item -ItemType Directory -Path $stubs, $classes, $tests, $dex -Force | Out-Null
    $stubSources = (Get-ChildItem api, hidden -Recurse -Filter '*.java').FullName
    $testSources = (Get-ChildItem -Filter '*Test.java').FullName
    $sources = (Get-ChildItem -Filter '*.java' | Where-Object Name -notlike '*Test.java').FullName + (Get-ChildItem freeform -Filter '*.java').FullName
    & $javac.Source -encoding UTF-8 --release 8 -cp $sdk -d $stubs @stubSources
    & $javac.Source -encoding UTF-8 --release 17 -cp "$sdk;$stubs" -d $classes @sources
    & $javac.Source -encoding UTF-8 --release 8 -cp $classes -d $tests @testSources
    foreach ($test in 'GeometryTest', 'RateTest', 'SignalPolicyTest') {
        & $java.Source -cp "$classes;$tests" "local.motostack.lsp.$test"
    }
    $code = Join-Path $output 'code.jar'
    $apk = Join-Path $output 'package.apk'
    $alignedApk = Join-Path $output 'MotoStack-unsigned.apk'
    & $jar.Source cf $code -C $classes .
    & "$tools/d8.bat" --lib $sdk --classpath $stubs --min-api 35 --output $dex $code
    & "$tools/aapt.exe" package -f -M AndroidManifest.xml -S res -A assets -I $sdk -F $apk
    Push-Location $dex
    try {
        & "$tools/aapt.exe" add $apk classes.dex
    } finally {
        Pop-Location
    }
    & "$tools/zipalign.exe" -f 4 $apk $alignedApk
    Write-Output "Unsigned APK: $alignedApk"
} finally {
    Pop-Location
}
