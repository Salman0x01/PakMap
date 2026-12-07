<#
.SYNOPSIS
  Trims the transparent border of the Blender car renders and scales them down to
  app-ready PNGs in feature/map (drawable-nodpi; the app scales them to dp at runtime).

  Run after render_car_sprites.py:
    .\pack-car-sprites.ps1
#>
param(
    [string] $RenderDir = (Join-Path $PSScriptRoot '..\..\art\car\render'),
    [string] $ResDir = (Join-Path $PSScriptRoot '..\..\feature\map\src\main\res\drawable-nodpi')
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

function Get-OpaqueBounds([System.Drawing.Bitmap] $bmp, [int] $alphaMin = 10) {
    $minX = $bmp.Width; $minY = $bmp.Height; $maxX = -1; $maxY = -1
    for ($y = 0; $y -lt $bmp.Height; $y += 1) {
        for ($x = 0; $x -lt $bmp.Width; $x += 1) {
            if ($bmp.GetPixel($x, $y).A -ge $alphaMin) {
                if ($x -lt $minX) { $minX = $x }; if ($x -gt $maxX) { $maxX = $x }
                if ($y -lt $minY) { $minY = $y }; if ($y -gt $maxY) { $maxY = $y }
            }
        }
    }
    return [System.Drawing.Rectangle]::FromLTRB($minX, $minY, $maxX + 1, $maxY + 1)
}

function Save-Sprite([string] $src, [string] $dst, [int] $targetWidth, [switch] $Square) {
    $bmp = [System.Drawing.Bitmap]::FromFile($src)
    $r = Get-OpaqueBounds $bmp
    if ($Square) {
        # Rotating sprites must stay centred on the car: square crop around the car centre.
        $side = [Math]::Max($r.Width, $r.Height)
        $cx = $r.X + $r.Width / 2; $cy = $r.Y + $r.Height / 2
        $r = New-Object System.Drawing.Rectangle ([int]($cx - $side / 2)), ([int]($cy - $side / 2)), $side, $side
    }
    $h = [int]([Math]::Round($targetWidth * $r.Height / $r.Width))
    $out = New-Object System.Drawing.Bitmap $targetWidth, $h, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($out)
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
    $g.Clear([System.Drawing.Color]::Transparent)
    $g.DrawImage($bmp, (New-Object System.Drawing.Rectangle 0, 0, $targetWidth, $h), $r, [System.Drawing.GraphicsUnit]::Pixel)
    $out.Save($dst, [System.Drawing.Imaging.ImageFormat]::Png)
    $g.Dispose(); $out.Dispose(); $bmp.Dispose()
    Write-Host ("{0}  {1}x{2}  {3:N0} bytes" -f (Split-Path $dst -Leaf), $targetWidth, $h, (Get-Item $dst).Length)
}

New-Item -ItemType Directory -Force $ResDir | Out-Null
Save-Sprite (Join-Path $RenderDir 'car_rear.png') (Join-Path $ResDir 'car_rear.png') 192
Save-Sprite (Join-Path $RenderDir 'car_top.png') (Join-Path $ResDir 'car_top.png') 160 -Square
