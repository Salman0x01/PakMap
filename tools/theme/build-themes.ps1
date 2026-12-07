<#
.SYNOPSIS
  Generates the PakMap map themes (day + night) from pakmap-theme.template.xml, and the online
  map themes (online-day / online-night) from online-theme.template.xml with the same palettes.

  - Colours are calm and low-glare for long drives (day: warm off-white, sage greens, soft blue;
    night: deep slate blue, dimmed roads and labels — no dazzling brights).
  - Place types come from ONE table ($places). Each gets two theme categories:
      poi-<id>  normal icon (street zoom)      hl-<id>  highlighted icon (from city zoom)
    The app's place filters use the same ids (checked by a unit test in feature:search).

  Run after editing the template, a palette or the place table:  .\build-themes.ps1
#>
param(
    [string] $OutDir = (Join-Path $PSScriptRoot '..\..\feature\map\src\main\assets\themes')
)

$ErrorActionPreference = 'Stop'

# id, OSM key, OSM values, icon, zoom for the normal icon
$places = @(
    @{ id = 'fuel';     k = 'amenity'; v = 'fuel';                                  icon = 'transport/fuel.svg';               zoom = 14 }
    @{ id = 'food';     k = 'amenity|shop'; v = 'restaurant|fast_food|cafe|food_court|ice_cream|bakery'; icon = 'food/restaurant.svg'; zoom = 17 }
    @{ id = 'hotel';    k = 'tourism'; v = 'hotel|motel|guest_house|hostel';        icon = 'accommodation/hotel2.svg';         zoom = 16 }
    @{ id = 'hospital'; k = 'amenity'; v = 'hospital|clinic|doctors';               icon = 'health/hospital.svg';              zoom = 14 }
    @{ id = 'pharmacy'; k = 'amenity'; v = 'pharmacy';                              icon = 'health/pharmacy.svg';              zoom = 17 }
    @{ id = 'atm';      k = 'amenity'; v = 'atm|bank';                              icon = 'money/atm2.svg';                   zoom = 17 }
    @{ id = 'police';   k = 'amenity'; v = 'police';                                icon = 'amenity/police2.svg';              zoom = 14 }
    @{ id = 'mosque';   k = 'amenity|building'; v = 'place_of_worship|mosque';      icon = 'place_of_worship/islamic.svg';     zoom = 16 }
    @{ id = 'parking';  k = 'amenity'; v = 'parking';                               icon = 'transport/parking.svg';            zoom = 16 }
    @{ id = 'car';      k = 'shop|amenity'; v = 'car_repair|tyres|car|car_parts|car_wash'; icon = 'shopping/car_repair.svg';    zoom = 17 }
    @{ id = 'market';   k = 'shop|amenity'; v = 'supermarket|convenience|mall|department_store|marketplace'; icon = 'shopping/supermarket.svg'; zoom = 17 }
    # Same values as SHOP_CATEGORIES in PoiFilter.kt ("shop" itself only comes from Overture, not the map).
    @{ id = 'shop';     k = 'shop';    v = 'clothes|shoes|fabric|jewelry|electronics|mobile_phone|computer|hardware|doityourself|furniture|books|stationery|gift|variety_store|general|kiosk|butcher|greengrocer|confectionery|optician|cosmetics|sports|toys|bicycle|motorcycle'; icon = 'shopping/convenience.svg'; zoom = 17 }
)

$day = [ordered]@{
    land = '#F1EEE8'; residential = '#EAE6DF'; commercial = '#EFE3E0'; industrial = '#E6E3E9'
    farmland = '#EDF0E0'; forest = '#C9E0BC'; park = '#CDE6C0'; cemetery = '#D8E2CE'
    sand = '#F1E7CF'; rock = '#E3E0DA'; hospital_area = '#F4DCDD'; school_area = '#F1EAD6'; parking_area = '#E6E4E1'
    water = '#B5D3E7'; water_line = '#9FC3DD'
    building = '#DCD8D1'; building_edge = '#C6C0B6'; building_side = '#CFC9BF'; building_top = '#E8E4DD'
    motorway = '#E7B36A'; trunk = '#EECB8B'; primary = '#F8E8BF'; secondary = '#FFFFFF'
    primary_thin = '#E9CF97'; secondary_thin = '#D9D3C8'
    road = '#FFFFFF'; road_service = '#F8F6F2'; track = '#C8BBA6'; footway = '#D9CFC2'
    casing_major = '#C2AE8C'; casing = '#CFC8BD'
    rail = '#A9A39A'; rail_stipple = '#F1EEE8'
    label_strong = '#3D4148'; label = '#4E535B'; label_soft = '#6E737A'; label_building = '#5D5A6E'
    label_poi = '#7A6A58'; label_highlight = '#5A3E8C'; label_water = '#4F7A99'
    poi_dot = '#A08A70'; halo = '#F6F4F0'; shield_motorway = '#5C7C9A'; shield_highway = '#7C8A5C'
    hl_fill = '#559B6BE0'; hl_stroke = '#7E52C7'
}

$night = [ordered]@{
    land = '#1E2633'; residential = '#222B39'; commercial = '#29293A'; industrial = '#232838'
    farmland = '#1F2A2E'; forest = '#1D3029'; park = '#1F3A2F'; cemetery = '#212F2C'
    sand = '#2A2C2E'; rock = '#262A31'; hospital_area = '#33283A'; school_area = '#2A2C33'; parking_area = '#242B37'
    water = '#1A3A52'; water_line = '#285575'
    building = '#2B3445'; building_edge = '#3A4558'; building_side = '#2A3343'; building_top = '#36415A'
    motorway = '#B98E4F'; trunk = '#9C8A63'; primary = '#77839A'; secondary = '#66718A'
    primary_thin = '#7C7461'; secondary_thin = '#4C5666'
    road = '#535E73'; road_service = '#414B5C'; track = '#4A4A45'; footway = '#3C4554'
    casing_major = '#141A23'; casing = '#18202B'
    rail = '#566070'; rail_stipple = '#1E2633'
    label_strong = '#C9D2DD'; label = '#AEB8C5'; label_soft = '#8D97A4'; label_building = '#A9A5C4'
    label_poi = '#A99B88'; label_highlight = '#D2B8FF'; label_water = '#7FA6C4'
    poi_dot = '#8A7D6C'; halo = '#161D28'; shield_motorway = '#4A6680'; shield_highway = '#5F6B47'
    hl_fill = '#559B6BE0'; hl_stroke = '#B28CF0'
}

function New-PoiRules($p) {
    $lines = foreach ($x in $places) {
@"
    <m e="any" cat="poi-$($x.id)" k="$($x.k)" v="$($x.v)" zoom-min="$($x.zoom)">
        <symbol src="assets:symbols/$($x.icon)" />
        <m zoom-min="17">
            <text use="poi-icon" />
        </m>
    </m>
    <m e="any" cat="hl-$($x.id)" k="$($x.k)" v="$($x.v)" zoom-min="11">
        <circle radius="13" fill="$($p.hl_fill)" stroke="$($p.hl_stroke)" stroke-width="2" />
        <symbol src="assets:symbols/$($x.icon)" />
        <m zoom-min="15">
            <text use="poi-highlight" />
        </m>
    </m>
"@
    }
    $lines -join "`n"
}

$cats = @('buildings-3d') + ($places | ForEach-Object { "poi-$($_.id)"; "hl-$($_.id)" })
$menuCats = ($cats | ForEach-Object { "            <cat id=`"$_`" />" }) -join "`n"

$template = Get-Content (Join-Path $PSScriptRoot 'pakmap-theme.template.xml') -Raw -Encoding UTF8
New-Item -ItemType Directory -Force $OutDir | Out-Null

foreach ($theme in @(@{ name = 'pakmap-day'; palette = $day }, @{ name = 'pakmap-night'; palette = $night })) {
    $xml = $template.Replace('{{style_menu_cats}}', $menuCats).Replace('{{poi_rules}}', (New-PoiRules $theme.palette))
    foreach ($k in $theme.palette.Keys) { $xml = $xml.Replace("{{$k}}", $theme.palette[$k]) }
    $missing = [regex]::Matches($xml, '\{\{(\w+)\}\}') | ForEach-Object { $_.Groups[1].Value } | Select-Object -Unique
    if ($missing) { throw "$($theme.name): palette is missing: $($missing -join ', ')" }
    $xml = $xml -replace 'PakMap map theme TEMPLATE\. Do not edit the generated files', "GENERATED from tools/theme/pakmap-theme.template.xml ($($theme.name)). Do not edit by hand"
    [IO.File]::WriteAllText((Join-Path $OutDir "$($theme.name).xml"), $xml, (New-Object Text.UTF8Encoding $false))
    [xml]$check = $xml   # fails loudly on malformed XML
    Write-Host "Wrote $($theme.name).xml"
}

# Online map themes (OpenMapTiles schema): the same palettes, so online looks like offline, day and night.
$onlineTemplate = Get-Content (Join-Path $PSScriptRoot 'online-theme.template.xml') -Raw -Encoding UTF8
foreach ($theme in @(@{ name = 'online-day'; palette = $day }, @{ name = 'online-night'; palette = $night })) {
    $xml = $onlineTemplate
    foreach ($k in $theme.palette.Keys) { $xml = $xml.Replace("{{$k}}", $theme.palette[$k]) }
    $missing = [regex]::Matches($xml, '\{\{(\w+)\}\}') | ForEach-Object { $_.Groups[1].Value } | Select-Object -Unique
    if ($missing) { throw "$($theme.name): palette is missing: $($missing -join ', ')" }
    $xml = $xml -replace 'PakMap ONLINE map theme TEMPLATE', "PakMap online map theme, GENERATED from tools/theme/online-theme.template.xml ($($theme.name)). Do not edit by hand"
    [IO.File]::WriteAllText((Join-Path $OutDir "$($theme.name).xml"), $xml, (New-Object Text.UTF8Encoding $false))
    [xml]$check = $xml   # fails loudly on malformed XML
    Write-Host "Wrote $($theme.name).xml"
}

# Place ids for the app (kept in sync by a unit test)
($places | ForEach-Object { $_.id }) -join ',' | Set-Content (Join-Path $OutDir 'place-ids.txt') -Encoding ascii -NoNewline
