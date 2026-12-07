# Helpers for driving the PakMap UI in the emulator by view ID (not fixed pixels),
# so test scenarios survive layout changes.
#   Import-Module .\tools\emulator\PakMapUi.psm1 -Force

$script:Adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$script:Pkg = 'pk.pakmap.debug'

function Invoke-Adb { & $script:Adb @args }

function Get-PakMapUi {
    # Returns visible PakMap views: id, text, bounds (x1,y1,x2,y2) and centre.
    Invoke-Adb shell uiautomator dump /sdcard/pakmap-ui.xml | Out-Null
    [xml]$xml = Invoke-Adb shell cat /sdcard/pakmap-ui.xml
    $xml.SelectNodes('//node') | Where-Object { $_.'resource-id' -like "$($script:Pkg):id/*" } | ForEach-Object {
        $b = [regex]::Matches($_.bounds, '\d+') | ForEach-Object { [int]$_.Value }
        [pscustomobject]@{
            Id = $_.'resource-id'.Split('/')[-1]; Text = $_.text
            X = [int](($b[0] + $b[2]) / 2); Y = [int](($b[1] + $b[3]) / 2)
        }
    }
}

function Test-PakMapView([string] $Id) {
    [bool](Get-PakMapUi | Where-Object Id -eq $Id)
}

function Invoke-PakMapTap([string] $Id, [int] $Index = 0) {
    $v = @(Get-PakMapUi | Where-Object Id -eq $Id)
    if ($v.Count -le $Index) { throw "View '$Id' not visible" }
    Invoke-Adb shell input tap $v[$Index].X $v[$Index].Y
}

function Wait-PakMapView([string] $Id, [int] $TimeoutSec = 30) {
    $sw = [Diagnostics.Stopwatch]::StartNew()
    while ($sw.Elapsed.TotalSeconds -lt $TimeoutSec) {
        if (Test-PakMapView $Id) { return $sw.Elapsed.TotalSeconds }
        Start-Sleep -Milliseconds 500
    }
    throw "Timed out waiting for '$Id'"
}

function Get-PakMapText([string] $Id) {
    (Get-PakMapUi | Where-Object Id -eq $Id | Select-Object -First 1).Text
}

function Save-PakMapScreen([string] $Path) {
    cmd /c "`"$script:Adb`" exec-out screencap -p > `"$Path`""
}

function Set-PakMapGps([double] $Lat, [double] $Lon) {
    $inv = [Globalization.CultureInfo]::InvariantCulture
    Invoke-Adb emu geo fix $Lon.ToString('0.000000', $inv) $Lat.ToString('0.000000', $inv) | Out-Null
}

function Send-PakMapText([string] $Text) {
    Invoke-Adb shell input text ($Text -replace ' ', '%s')
}

Export-ModuleMember -Function Invoke-Adb, Get-PakMapUi, Test-PakMapView, Invoke-PakMapTap, Wait-PakMapView, Get-PakMapText, Save-PakMapScreen, Set-PakMapGps, Send-PakMapText
