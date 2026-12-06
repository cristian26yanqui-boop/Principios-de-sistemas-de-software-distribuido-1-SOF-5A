# Genera las imágenes del juego en ../img usando System.Drawing (Windows PowerShell).
# Uso: powershell -ExecutionPolicy Bypass -File tools\make_images.ps1
Add-Type -AssemblyName System.Drawing
$root = Split-Path -Parent $PSScriptRoot
$img  = Join-Path $root 'img'
New-Item -ItemType Directory -Force $img | Out-Null
$data = Get-Content (Join-Path $PSScriptRoot 'phrases.json') -Raw -Encoding UTF8 | ConvertFrom-Json

function New-Canvas($w, $h) {
    $bmp = New-Object System.Drawing.Bitmap $w, $h
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'
    $g.TextRenderingHint = 'AntiAliasGridFit'
    return @($bmp, $g)
}
function Fill-Gradient($g, $w, $h, $c1, $c2) {
    $rect = New-Object System.Drawing.Rectangle 0, 0, $w, $h
    $br = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, $c1, $c2, 45
    $g.FillRectangle($br, $rect)
}
function Draw-Centered($g, $text, $font, $brush, $x, $y, $w, $h) {
    $sf = New-Object System.Drawing.StringFormat
    $sf.Alignment = 'Center'; $sf.LineAlignment = 'Center'
    $g.DrawString($text, $font, $brush, (New-Object System.Drawing.RectangleF $x, $y, $w, $h), $sf)
}

$W = 560; $H = 260
$iq = [string][char]0x00BF   # ¿
$ie = [string][char]0x00A1   # ¡
$ia = [string][char]0x00E9   # é
$ii = [string][char]0x00ED   # í
$io = [string][char]0x00F3   # ó

foreach ($c in $data) {
    $base = [System.Drawing.ColorTranslator]::FromHtml($c.color)
    $dark = [System.Drawing.Color]::FromArgb(255, [int]($base.R * 0.50), [int]($base.G * 0.50), [int]($base.B * 0.50))
    for ($i = 0; $i -lt 4; $i++) {
        $cv = New-Canvas $W $H; $bmp = $cv[0]; $g = $cv[1]
        Fill-Gradient $g $W $H $base $dark
        # Marco sutil y barra superior tipo tarjeta de cine
        $barBrush = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(65, 0, 0, 0))
        $g.FillRectangle($barBrush, 0, 0, $W, 44)
        $borderPen = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(90, 255, 255, 255)), 2
        $g.DrawRectangle($borderPen, 8, 8, $W - 16, $H - 16)

        $white = [System.Drawing.Brushes]::White
        $gold  = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 255, 214, 112))
        $f1 = New-Object System.Drawing.Font 'Segoe UI', 13, ([System.Drawing.FontStyle]::Bold)
        $f2 = New-Object System.Drawing.Font 'Segoe UI', 19, ([System.Drawing.FontStyle]::Italic)
        $header = ("Pista {0}/4  |  {1}Qui{2}n dijo esta frase?" -f ($i + 1), $iq, $ia)
        $g.DrawString($header, $f1, $gold, 18, 12)
        $q = [string][char]0x201C + $c.phrases[$i] + [string][char]0x201D
        Draw-Centered $g $q $f2 $white 28 52 ($W - 56) ($H - 72)
        $bmp.Save((Join-Path $img ("{0}_{1}.png" -f $c.id, ($i + 1))), [System.Drawing.Imaging.ImageFormat]::Png)
        $g.Dispose(); $bmp.Dispose()
    }
}

# Imágenes de victoria y derrota
$specs = @(
    @('win',  '#2a9d8f', '#144d46', ($ie + 'FELICITACIONES!'), 'Adivinaste los 3 personajes a tiempo'),
    @('lose', '#c1121f', '#5c040b', 'DERROTA', ('Se acab' + $io + ' el tiempo (60 s)'))
)
foreach ($spec in $specs) {
    $cv = New-Canvas $W $H; $bmp = $cv[0]; $g = $cv[1]
    Fill-Gradient $g $W $H ([System.Drawing.ColorTranslator]::FromHtml($spec[1])) ([System.Drawing.ColorTranslator]::FromHtml($spec[2]))
    $borderPen = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(120, 255, 255, 255)), 3
    $g.DrawRectangle($borderPen, 10, 10, $W - 20, $H - 20)
    $fb = New-Object System.Drawing.Font 'Segoe UI', 34, ([System.Drawing.FontStyle]::Bold)
    $fs = New-Object System.Drawing.Font 'Segoe UI', 17
    Draw-Centered $g $spec[3] $fb ([System.Drawing.Brushes]::White) 0 42 $W 105
    Draw-Centered $g $spec[4] $fs ([System.Drawing.Brushes]::White) 0 148 $W 60
    $bmp.Save((Join-Path $img ($spec[0] + '.png')), [System.Drawing.Imaging.ImageFormat]::Png)
    $g.Dispose(); $bmp.Dispose()
}

# Avatares pequeños para la versión UDP (160x160, ~3 KB en PNG, seguros en un solo datagrama UDP)
$cols = '#e76f51', '#f4a261', '#2a9d8f', '#457b9d', '#9b5de5'
for ($k = 0; $k -lt 5; $k++) {
    $cv = New-Canvas 160 160; $bmp = $cv[0]; $g = $cv[1]
    $g.Clear([System.Drawing.Color]::White)
    $col = [System.Drawing.ColorTranslator]::FromHtml($cols[$k])
    $g.FillEllipse((New-Object System.Drawing.SolidBrush $col), 8, 8, 144, 144)
    $g.FillEllipse([System.Drawing.Brushes]::White, 45, 55, 24, 24)
    $g.FillEllipse([System.Drawing.Brushes]::White, 91, 55, 24, 24)
    $g.FillEllipse([System.Drawing.Brushes]::Black, 53, 63, 9, 9)
    $g.FillEllipse([System.Drawing.Brushes]::Black, 99, 63, 9, 9)
    $pen = New-Object System.Drawing.Pen ([System.Drawing.Color]::White), 6
    $g.DrawArc($pen, 45, 80, 70, 45, 20, 140)
    $bmp.Save((Join-Path $img ("avatar_{0}.png" -f $k)), [System.Drawing.Imaging.ImageFormat]::Png)
    $g.Dispose(); $bmp.Dispose()
}
Write-Host "Imágenes generadas en $img"
