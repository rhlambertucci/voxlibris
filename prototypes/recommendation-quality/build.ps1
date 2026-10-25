$ErrorActionPreference = 'Stop'
$labRoot = $PSScriptRoot
$sdkRoot = Join-Path $env:LOCALAPPDATA 'Android/Sdk'
$buildTools = Join-Path $sdkRoot 'build-tools/36.0.0'
$androidJar = Join-Path $sdkRoot 'platforms/android-36/android.jar'
$outputRoot = Join-Path $labRoot 'build'
New-Item -ItemType Directory -Force "$outputRoot/classes", "$outputRoot/dex" | Out-Null
function Checked([scriptblock]$Action) { & $Action; if ($LASTEXITCODE -ne 0) { throw "Build failed: $LASTEXITCODE" } }
Checked { & "$buildTools/aapt2.exe" compile --dir "$labRoot/res" -o "$outputRoot/resources.zip" }
Checked { & "$buildTools/aapt2.exe" link -o "$outputRoot/base.apk" -I $androidJar --manifest "$labRoot/AndroidManifest.xml" "$outputRoot/resources.zip" }
$labSources = Get-ChildItem -LiteralPath $labRoot -Filter '*.java' | Select-Object -ExpandProperty FullName
Checked { javac -encoding UTF-8 -source 8 -target 8 -classpath $androidJar -d "$outputRoot/classes" $labSources }
Checked { jar cf "$outputRoot/classes.jar" -C "$outputRoot/classes" . }
Checked { & "$buildTools/d8.bat" --lib $androidJar --min-api 26 --output "$outputRoot/dex" "$outputRoot/classes.jar" }
Copy-Item -LiteralPath "$outputRoot/base.apk" -Destination "$outputRoot/with-dex.apk" -Force
Checked { jar uf "$outputRoot/with-dex.apk" -C "$outputRoot/dex" classes.dex }
Checked { & "$buildTools/zipalign.exe" -f 4 "$outputRoot/with-dex.apk" "$outputRoot/aligned.apk" }
# Standard local Android debug key, never included in the repository.
Checked { & "$buildTools/apksigner.bat" sign --ks "$env:USERPROFILE/.android/debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$outputRoot/voxlibris-recommendation-lab.apk" "$outputRoot/aligned.apk" }
Checked { & "$buildTools/apksigner.bat" verify "$outputRoot/voxlibris-recommendation-lab.apk" }
Get-FileHash "$outputRoot/voxlibris-recommendation-lab.apk" -Algorithm SHA256
