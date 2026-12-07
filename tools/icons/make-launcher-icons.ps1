<#
.SYNOPSIS
  Generates the PakMap launcher icon PNGs (mipmap-*dpi) — dark round badge with a green
  navigation arrow. PNG icons are used because Android 6 launchers cannot draw XML shape icons.
#>
param(
    [string] $ResDir = (Join-Path $PSScriptRoot '..\..\app\src\main\res')
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$sizes = [ordered]@{ 'mdpi' = 48; 'hdpi' = 72; 'xhdpi' = 96; 'xxhdpi' = 144; 'xxxhdpi' = 192 }

foreach ($density in $sizes.Keys) {
    $s = $sizes[$density]
    $bmp = New-Object System.Drawing.Bitmap $s, $s
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.Clear([System.Drawing.Color]::Transparent)

    # Badge
    $pad = $s * 0.04
    $g.FillEllipse((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 11, 16, 32))), $pad, $pad, $s - 2 * $pad, $s - 2 * $pad)
    $ring = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(255, 0, 230, 118)), ($s * 0.05)
    $g.DrawEllipse($ring, $pad * 2, $pad * 2, $s - 4 * $pad, $s - 4 * $pad)

    # Navigation arrow
    $pts = [System.Drawing.PointF[]]@(
        (New-Object System.Drawing.PointF ($s * 0.50), ($s * 0.20)),
        (New-Object System.Drawing.PointF ($s * 0.74), ($s * 0.76)),
        (New-Object System.Drawing.PointF ($s * 0.50), ($s * 0.63)),
        (New-Object System.Drawing.PointF ($s * 0.26), ($s * 0.76))
    )
    $g.FillPolygon((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 0, 230, 118))), $pts)
    $g.DrawPolygon((New-Object System.Drawing.Pen ([System.Drawing.Color]::White), ($s * 0.03)), $pts)

    $dir = Join-Path $ResDir "mipmap-$density"
    New-Item -ItemType Directory -Force $dir | Out-Null
    $bmp.Save((Join-Path $dir 'ic_launcher.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    $g.Dispose(); $bmp.Dispose()
    Write-Host "mipmap-$density/ic_launcher.png ($s px)"
}
