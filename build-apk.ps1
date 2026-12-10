param(
    [string]$SdkRoot = "",
    [string]$JdkHome = "",
    [string]$JsonJar = "",
    [switch]$SkipTests,
    [switch]$KeepBuild
)

$ErrorActionPreference = "Continue"

$proj = $PSScriptRoot
$workspace = Split-Path $proj -Parent

if (-not $SdkRoot) {
    $SdkRoot = Join-Path $workspace ".toolchain\sdk"
}
if (-not $JdkHome) {
    $candidates = Get-ChildItem (Join-Path $workspace ".toolchain\jdk") -Directory -ErrorAction SilentlyContinue
    if ($candidates) {
        $JdkHome = $candidates[0].FullName
    }
}
if (-not $JsonJar) {
    $JsonJar = Join-Path $workspace ".toolchain\libs\json-20240303.jar"
}

$env:JAVA_HOME = $JdkHome

function Resolve-Tool([string]$path, [string]$name) {
    if (-not (Test-Path $path)) {
        throw "$name nicht gefunden: $path (SDK/JDK installiert?)"
    }
    return $path
}

$androidJar = Resolve-Tool (Join-Path $SdkRoot "platforms\android-35\android.jar") "android.jar"
$bins = Join-Path $SdkRoot "build-tools\35.0.0"
$aapt2 = Resolve-Tool (Join-Path $bins "aapt2.exe") "aapt2"
$d8 = Resolve-Tool (Join-Path $bins "d8.bat") "d8"
$zipalign = Resolve-Tool (Join-Path $bins "zipalign.exe") "zipalign"
$apksigner = Resolve-Tool (Join-Path $bins "apksigner.bat") "apksigner"
$javac = Resolve-Tool (Join-Path $JdkHome "bin\javac.exe") "javac"
$jarTool = Resolve-Tool (Join-Path $JdkHome "bin\jar.exe") "jar"
$java = Resolve-Tool (Join-Path $JdkHome "bin\java.exe") "java"
$keytool = Resolve-Tool (Join-Path $JdkHome "bin\keytool.exe") "keytool"

$src = Join-Path $proj "app\src\main"
$build = Join-Path $proj "build"
$dist = Join-Path $proj "dist"
$signing = Join-Path $proj ".signing"

Write-Host "== CodeSpinne Build =="
Write-Host "SDK : $SdkRoot"
Write-Host "JDK : $JdkHome"

if (Test-Path $build) {
    if (-not $KeepBuild) { Remove-Item -Recurse -Force $build }
}
New-Item -ItemType Directory -Force -Path $build | Out-Null
New-Item -ItemType Directory -Force -Path $dist | Out-Null
New-Item -ItemType Directory -Force -Path $signing | Out-Null

# ---------------------------------------------------------------- JVM-Tests
if (-not $SkipTests) {
    Write-Host ""
    Write-Host "== JVM-Tests =="
    $testOut = Join-Path $build "test-classes"
    New-Item -ItemType Directory -Force -Path $testOut | Out-Null
    $pure = @(
        (Join-Path $src "java\de\codespinne\app\CrawlUtil.java"),
        (Join-Path $src "java\de\codespinne\app\RobotsRules.java"),
        (Join-Path $src "java\de\codespinne\app\PayloadParser.java"),
        (Join-Path $src "java\de\codespinne\app\TrackerBlocklist.java")
    )
    $testSources = Get-ChildItem (Join-Path $proj "tests") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
    & $javac -encoding UTF-8 -classpath $JsonJar -d $testOut $pure $testSources
    if ($LASTEXITCODE -ne 0) { throw "Test-Kompilierung fehlgeschlagen ($LASTEXITCODE)" }
    & $java -cp "$testOut;$JsonJar" de.codespinne.app.SelfTest
    if ($LASTEXITCODE -ne 0) { throw "Tests fehlgeschlagen ($LASTEXITCODE)" }
}

# ------------------------------------------------------------ Ressourcen
Write-Host ""
Write-Host "== Ressourcen kompilieren =="
$resZip = Join-Path $build "res.zip"
& $aapt2 compile --dir (Join-Path $src "res") -o $resZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile fehlgeschlagen ($LASTEXITCODE)" }

Write-Host "== Ressourcen linken =="
$unsigned = Join-Path $build "app-unsigned.apk"
$gen = Join-Path $build "gen"
New-Item -ItemType Directory -Force -Path $gen | Out-Null
& $aapt2 link -o $unsigned -I $androidJar --manifest (Join-Path $src "AndroidManifest.xml") `
    -R $resZip --auto-add-overlay --java $gen `
    --min-sdk-version 26 --target-sdk-version 35 --version-code 1 --version-name 1.0
if ($LASTEXITCODE -ne 0) { throw "aapt2 link fehlgeschlagen ($LASTEXITCODE)" }

# --------------------------------------------------------------- Java-Code
Write-Host "== Java kompilieren =="
$classes = Join-Path $build "classes"
New-Item -ItemType Directory -Force -Path $classes | Out-Null
$javaSources = @()
$javaSources += Get-ChildItem (Join-Path $src "java") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$javaSources += Get-ChildItem $gen -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& $javac -source 11 -target 11 -encoding UTF-8 -nowarn -classpath $androidJar -d $classes @javaSources
if ($LASTEXITCODE -ne 0) { throw "javac fehlgeschlagen ($LASTEXITCODE)" }

Write-Host "== Dex erzeugen =="
$classesJar = Join-Path $build "classes.jar"
& $jarTool cf $classesJar -C $classes .
if ($LASTEXITCODE -ne 0) { throw "jar fehlgeschlagen ($LASTEXITCODE)" }
$dexDir = Join-Path $build "dex"
New-Item -ItemType Directory -Force -Path $dexDir | Out-Null
& $d8 --release --lib $androidJar --min-api 26 --output $dexDir $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 fehlgeschlagen ($LASTEXITCODE)" }

Write-Host "== classes.dex in APK packen =="
$dexFile = Join-Path $dexDir "classes.dex"
if (-not (Test-Path $dexFile)) { throw "classes.dex fehlt" }
& $jarTool uf $unsigned -C $dexDir classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar update fehlgeschlagen ($LASTEXITCODE)" }
$entries = & $jarTool tf $unsigned
if (-not ($entries -contains "classes.dex")) { throw "classes.dex wurde nicht in die APK gepackt" }
Write-Host "classes.dex ist in der APK enthalten"

Write-Host "== Ausrichten (zipalign) =="
$aligned = Join-Path $build "app-aligned.apk"
& $zipalign -f -p 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign fehlgeschlagen ($LASTEXITCODE)" }

Write-Host "== Signieren =="
$keystore = Join-Path $signing "codespinne.jks"
$pass = "codespinne"
if (-not (Test-Path $keystore)) {
    & $keytool -genkeypair -v -keystore $keystore -storepass $pass -alias codespinne `
        -keypass $pass -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=CodeSpinne, OU=Spider, O=CodeSpinne, L=Netz, C=DE"
    if ($LASTEXITCODE -ne 0) { throw "keytool fehlgeschlagen ($LASTEXITCODE)" }
}
$finalApk = Join-Path $dist "CodeSpinne-1.0.apk"
if (Test-Path $finalApk) { Remove-Item -Force $finalApk }
& $apksigner sign --ks $keystore --ks-pass "pass:$pass" --key-pass "pass:$pass" --out $finalApk $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner sign fehlgeschlagen ($LASTEXITCODE)" }

Write-Host ""
Write-Host "== Pruefen =="
& $apksigner verify --print-certs $finalApk
& $aapt2 dump badging $finalApk | Select-Object -First 4

$size = (Get-Item $finalApk).Length / 1MB
Write-Host ""
Write-Host ("FERTIG: " + $finalApk + "  (" + [math]::Round($size, 2) + " MB)")
