$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$paths = Get-Content .\toolchain\paths.json | ConvertFrom-Json
$java = $paths.java
$jdkHome = Split-Path (Split-Path $java -Parent) -Parent
$env:JAVA_HOME = $jdkHome
$env:PATH = (Join-Path $jdkHome 'bin') + ';' + $env:PATH

$aapt2 = $paths.aapt2
$androidJar = $paths.androidjar
$buildTools = Split-Path $aapt2 -Parent
$d8 = Join-Path $buildTools 'd8.bat'
$zipalign = Join-Path $buildTools 'zipalign.exe'
$apksigner = Join-Path $buildTools 'apksigner.bat'
$keytool = Join-Path $jdkHome 'bin\keytool.exe'

$build = Join-Path $root 'build'
$gen = Join-Path $build 'gen'
$classes = Join-Path $build 'classes'
$dex = Join-Path $build 'dex'

Remove-Item $build -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $build, $gen, $classes, $dex | Out-Null

Write-Host '== aapt2 compile =='
& $aapt2 compile --dir 'app\src\main\res' -o (Join-Path $build 'res.zip')
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed: $LASTEXITCODE" }

Write-Host '== aapt2 link =='
& $aapt2 link -o (Join-Path $build 'app-unsigned.apk') `
    -I $androidJar `
    --manifest 'app\src\main\AndroidManifest.xml' `
    -R (Join-Path $build 'res.zip') `
    --java $gen `
    --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed: $LASTEXITCODE" }

Write-Host '== javac =='
$sources = @()
$sources += Get-ChildItem 'app\src\main\java' -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
$sources += Get-ChildItem $gen -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
& (Join-Path $jdkHome 'bin\javac.exe') -source 17 -target 17 -encoding UTF-8 `
    -classpath $androidJar -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw "javac failed: $LASTEXITCODE" }

Write-Host '== d8 =='
$classFiles = Get-ChildItem $classes -Recurse -Filter '*.class' | ForEach-Object { $_.FullName }
& $d8 --lib $androidJar --min-api 33 --output $dex $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed: $LASTEXITCODE" }

Write-Host '== package classes.dex =='
$unsigned = Join-Path $build 'app-unsigned.apk'
$dexFile = Join-Path $dex 'classes.dex'
python -c "import zipfile,sys; z=zipfile.ZipFile(sys.argv[1],'a',zipfile.ZIP_DEFLATED); z.write(sys.argv[2],'classes.dex'); z.close()" $unsigned $dexFile
if ($LASTEXITCODE -ne 0) { throw "zip classes.dex failed: $LASTEXITCODE" }

Write-Host '== zipalign =='
$aligned = Join-Path $build 'app-aligned.apk'
& $zipalign -f 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign failed: $LASTEXITCODE" }

Write-Host '== debug keystore =='
$ks = Join-Path $root 'debug.keystore'
if (-not (Test-Path $ks)) {
    & $keytool -genkeypair -keystore $ks -storepass android -alias androiddebugkey `
        -keypass android -keyalg RSA -keysize 2048 -validity 10000 `
        -dname 'CN=Android Debug,O=Android,C=US' -noprompt
    if ($LASTEXITCODE -ne 0) { throw "keytool failed: $LASTEXITCODE" }
}

Write-Host '== apksigner =='
$outApk = Join-Path $build 'DuoWallpaper.apk'
& $apksigner sign --ks $ks --ks-pass pass:android --key-pass pass:android `
    --out $outApk $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner failed: $LASTEXITCODE" }

& $apksigner verify --verbose $outApk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed: $LASTEXITCODE" }

Write-Host "APK: $outApk"
Get-Item $outApk | Select-Object FullName, Length, LastWriteTime
