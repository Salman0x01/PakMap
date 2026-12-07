<#
.SYNOPSIS
  Drives the Android emulator along a real road route (GeoJSON LineString, e.g. from BRouter),
  feeding one GPS position per second at a steady speed — so tests follow actual roads,
  not straight lines through buildings.

.EXAMPLE
  # Route from BRouter (same engine/data as the app), then drive it at 45 km/h:
  .\drive-route.ps1 -From 74.3110,31.5675 -To 74.3446,31.5105 -SpeedKmh 45
  .\drive-route.ps1 -GeoJson route.json -SpeedKmh 60 -MaxSeconds 120
#>
param(
    [string] $GeoJson,
    [double[]] $From,          # lon,lat
    [double[]] $To,            # lon,lat
    [double] $SpeedKmh = 45,
    [int] $MaxSeconds = 600,
    [int] $StartAtMeters = 0,
    [string] $Adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
)

$ErrorActionPreference = 'Stop'
$inv = [Globalization.CultureInfo]::InvariantCulture

if (-not $GeoJson) {
    if (-not $From -or -not $To) { throw "Give -GeoJson, or -From lon,lat and -To lon,lat" }
    # Public BRouter server, same engine + OSM data as the app. Only the two coordinates are sent.
    $lonlats = "{0},{1}|{2},{3}" -f $From[0].ToString($inv), $From[1].ToString($inv), $To[0].ToString($inv), $To[1].ToString($inv)
    $GeoJson = Join-Path $env:TEMP "pakmap-sim-route.json"
    & curl.exe -sS --max-time 90 -o $GeoJson "https://brouter.de/brouter?lonlats=$lonlats&profile=car-fast&alternativeidx=0&format=geojson"
}

$coords = (Get-Content $GeoJson -Raw | ConvertFrom-Json).features[0].geometry.coordinates
if ($coords.Count -lt 2) { throw "Route has no geometry" }

function Get-Dist($a, $b) {
    $mLat = 110574.0; $mLon = 111320.0 * [Math]::Cos($a[1] * [Math]::PI / 180)
    $dx = ($b[0] - $a[0]) * $mLon; $dy = ($b[1] - $a[1]) * $mLat
    [Math]::Sqrt($dx * $dx + $dy * $dy)
}

# Cumulative distance along the route
$cum = New-Object double[] $coords.Count
for ($i = 1; $i -lt $coords.Count; $i++) { $cum[$i] = $cum[$i - 1] + (Get-Dist $coords[$i - 1] $coords[$i]) }
$total = $cum[$coords.Count - 1]
Write-Host ("Route {0:N1} km, {1} points; driving at {2} km/h" -f ($total / 1000), $coords.Count, $SpeedKmh)

$mps = $SpeedKmh / 3.6
$d = [double]$StartAtMeters
$seg = 0
$sw = [Diagnostics.Stopwatch]::StartNew()
$last = 0.0
while ($d -le $total -and $sw.Elapsed.TotalSeconds -lt $MaxSeconds) {
    while ($seg -lt $coords.Count - 2 -and $cum[$seg + 1] -lt $d) { $seg++ }
    $segLen = $cum[$seg + 1] - $cum[$seg]
    $t = if ($segLen -gt 0) { ($d - $cum[$seg]) / $segLen } else { 0 }
    $lon = $coords[$seg][0] + ($coords[$seg + 1][0] - $coords[$seg][0]) * $t
    $lat = $coords[$seg][1] + ($coords[$seg + 1][1] - $coords[$seg][1]) * $t
    & $Adb emu geo fix $lon.ToString('0.000000', $inv) $lat.ToString('0.000000', $inv) | Out-Null

    Start-Sleep -Milliseconds 1000
    $now = $sw.Elapsed.TotalSeconds
    $d += $mps * ($now - $last)   # real elapsed time keeps the speed honest
    $last = $now
}
Write-Host ("Drove {0:N0} m" -f [Math]::Min($d, $total))
