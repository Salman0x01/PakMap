<#
.SYNOPSIS
  Simulates driving in the Android emulator by feeding GPS positions (1 per second)
  along a straight line between two points.

.EXAMPLE
  .\simulate-drive.ps1 -FromLat 31.5660 -FromLon 74.3080 -ToLat 31.5495 -ToLon 74.3420 -SpeedKmh 50
#>
param(
    [Parameter(Mandatory)] [double] $FromLat,
    [Parameter(Mandatory)] [double] $FromLon,
    [Parameter(Mandatory)] [double] $ToLat,
    [Parameter(Mandatory)] [double] $ToLon,
    [double] $SpeedKmh = 50,
    [int] $MaxSeconds = 600,
    [string] $Adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
)

$ErrorActionPreference = 'Stop'
$inv = [Globalization.CultureInfo]::InvariantCulture

# Distance (m) between the two points, equirectangular approximation (fine for short drives).
$mPerDegLat = 110574.0
$mPerDegLon = 111320.0 * [Math]::Cos($FromLat * [Math]::PI / 180)
$dy = ($ToLat - $FromLat) * $mPerDegLat
$dx = ($ToLon - $FromLon) * $mPerDegLon
$distance = [Math]::Sqrt($dx * $dx + $dy * $dy)
$totalSteps = [int][Math]::Ceiling($distance / ($SpeedKmh / 3.6))
$steps = [Math]::Min($totalSteps, $MaxSeconds)   # stop early, never speed up

Write-Host ("Driving {0:N0} of {1:N0} m at {2} km/h ({3} s)" -f ($distance * $steps / $totalSteps), $distance, $SpeedKmh, $steps)
for ($i = 0; $i -le $steps; $i++) {
    $t = $i / [double]$totalSteps
    $lat = ($FromLat + ($ToLat - $FromLat) * $t).ToString('0.000000', $inv)
    $lon = ($FromLon + ($ToLon - $FromLon) * $t).ToString('0.000000', $inv)
    & $Adb emu geo fix $lon $lat | Out-Null
    Start-Sleep -Milliseconds 1000
}
