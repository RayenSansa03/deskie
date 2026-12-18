# Downloads the MediaPipe model bundles the coach needs into app/src/main/assets and checks their SHA-256.
# First run records the hashes in models.sha256; later runs verify against it (a changed upstream file fails loudly).
$ErrorActionPreference = 'Stop'
$assets = Join-Path $PSScriptRoot '..\app\src\main\assets'
$hashFile = Join-Path $PSScriptRoot 'models.sha256'
New-Item -ItemType Directory -Force $assets | Out-Null

$models = @{
    'face_landmarker.task'       = 'https://huggingface.co/litert-community/MediaPipe-FaceLandmarker/resolve/main/face_landmarker.task'
    'pose_landmarker_lite.task'  = 'https://huggingface.co/litert-community/MediaPipe-PoseLandmarker-Lite/resolve/main/pose_landmarker_lite.task'
    'efficientdet_lite0_int8.tflite' = 'https://huggingface.co/litert-community/MediaPipe-ObjectDetector-EfficientDet-Lite0/resolve/main/efficientdet_lite0_int8.tflite'
}
$known = @{}
if (Test-Path $hashFile) {
    Get-Content $hashFile | Where-Object { $_ -match '^\w{64}\s+\S+' } | ForEach-Object {
        $parts = $_ -split '\s+', 2; $known[$parts[1].Trim()] = $parts[0]
    }
}

foreach ($name in $models.Keys) {
    $path = Join-Path $assets $name
    if (-not (Test-Path $path)) {
        Write-Host "Downloading $name ..."
        Invoke-WebRequest -Uri $models[$name] -OutFile $path
    }
    $hash = (Get-FileHash $path -Algorithm SHA256).Hash.ToLower()
    $size = [math]::Round((Get-Item $path).Length / 1MB, 2)
    if ($known.ContainsKey($name)) {
        if ($known[$name] -ne $hash) { throw "$name does not match the recorded SHA-256 ($hash)" }
        Write-Host "$name  $size MB  hash OK"
    } else {
        $known[$name] = $hash
        Write-Host "$name  $size MB  hash recorded"
    }
}
$known.GetEnumerator() | Sort-Object Name | ForEach-Object { "$($_.Value)  $($_.Name)" } | Set-Content $hashFile -Encoding ascii
