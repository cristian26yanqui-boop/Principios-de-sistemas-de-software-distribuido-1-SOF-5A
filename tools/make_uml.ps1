# Genera el diagrama UML de clases principal en ../docs/uml.png (sin cruces de flechas sobre cajas)
Add-Type -AssemblyName System.Drawing
$root = Split-Path -Parent $PSScriptRoot
$docs = Join-Path $root 'docs'
New-Item -ItemType Directory -Force $docs | Out-Null

$W = 1320; $H = 820
$bmp = New-Object System.Drawing.Bitmap $W, $H
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = 'AntiAlias'
$g.TextRenderingHint = 'AntiAliasGridFit'
$g.Clear([System.Drawing.Color]::FromArgb(255, 248, 250, 252))

$fTitle = New-Object System.Drawing.Font 'Segoe UI', 18, ([System.Drawing.FontStyle]::Bold)
$fSub   = New-Object System.Drawing.Font 'Segoe UI', 10, ([System.Drawing.FontStyle]::Italic)
$fHead  = New-Object System.Drawing.Font 'Segoe UI', 11, ([System.Drawing.FontStyle]::Bold)
$fBody  = New-Object System.Drawing.Font 'Consolas', 9.0
$fLbl   = New-Object System.Drawing.Font 'Segoe UI', 9, ([System.Drawing.FontStyle]::Bold)

$navy  = [System.Drawing.Color]::FromArgb(255, 29, 53, 87)
$teal  = [System.Drawing.Color]::FromArgb(255, 20, 116, 111)
$plum  = [System.Drawing.Color]::FromArgb(255, 114, 9, 183)
$slate = [System.Drawing.Color]::FromArgb(255, 71, 85, 105)

$io = [string][char]0x00F3 # ó

$g.DrawString("Diagrama UML Principal - Juego Cliente-Servidor (TCP / UDP + Protocolo JSON)", $fTitle, (New-Object System.Drawing.SolidBrush $navy), 24, 16)
$g.DrawString(("UIDE - Principios de Sistemas de Software Distribuido | Aprendizaje Aut" + $io + "nomo 2 (Cristian Yanqui)"), $fSub, (New-Object System.Drawing.SolidBrush $slate), 26, 48)

function Draw-Package($x, $y, $w, $h, $label, $col) {
    $bg = [System.Drawing.Color]::FromArgb(18, $col.R, $col.G, $col.B)
    $g.FillRectangle((New-Object System.Drawing.SolidBrush $bg), $x, $y, $w, $h)
    $pen = New-Object System.Drawing.Pen $col, 1.5
    $pen.DashStyle = 'Dash'
    $g.DrawRectangle($pen, $x, $y, $w, $h)
    $g.FillRectangle((New-Object System.Drawing.SolidBrush $col), $x, $y - 22, 245, 22)
    $g.DrawString($label, $fLbl, [System.Drawing.Brushes]::White, $x + 8, $y - 19)
}

function Draw-Class($x, $y, $w, $h, $title, $attrs, $methods, $col) {
    $g.FillRectangle([System.Drawing.Brushes]::White, $x, $y, $w, $h)
    $g.FillRectangle((New-Object System.Drawing.SolidBrush $col), $x, $y, $w, 28)
    $g.DrawRectangle((New-Object System.Drawing.Pen $col, 1.8), $x, $y, $w, $h)
    $sf = New-Object System.Drawing.StringFormat; $sf.Alignment = 'Center'; $sf.LineAlignment = 'Center'
    $g.DrawString($title, $fHead, [System.Drawing.Brushes]::White, (New-Object System.Drawing.RectangleF $x, $y, $w, 28), $sf)
    $cy = $y + 33
    foreach ($a in $attrs) {
        $g.DrawString($a, $fBody, [System.Drawing.Brushes]::Black, $x + 8, $cy)
        $cy += 15
    }
    $g.DrawLine((New-Object System.Drawing.Pen ([System.Drawing.Color]::LightGray), 1), $x + 2, $cy + 3, $x + $w - 2, $cy + 3)
    $cy += 7
    foreach ($m in $methods) {
        $g.DrawString($m, $fBody, [System.Drawing.Brushes]::Black, $x + 8, $cy)
        $cy += 15
    }
}

function Draw-Polyline($pts, $label, $lx, $ly, $col, $dashed) {
    $pen = New-Object System.Drawing.Pen $col, 1.9
    if ($dashed) { $pen.DashStyle = 'Dash' }
    $cap = New-Object System.Drawing.Drawing2D.AdjustableArrowCap 5, 7
    $pen.CustomEndCap = $cap
    $arr = [System.Drawing.PointF[]]::new($pts.Count)
    for ($i = 0; $i -lt $pts.Count; $i++) {
        $arr[$i] = New-Object System.Drawing.PointF $pts[$i][0], $pts[$i][1]
    }
    $g.DrawLines($pen, $arr)
    if ($label) {
        $sz = $g.MeasureString($label, $fLbl)
        $g.FillRectangle([System.Drawing.Brushes]::White, $lx - $sz.Width/2 - 4, $ly - $sz.Height/2 - 1, $sz.Width + 8, $sz.Height + 2)
        $g.DrawString($label, $fLbl, (New-Object System.Drawing.SolidBrush $col), $lx - $sz.Width/2, $ly - $sz.Height/2)
    }
}

Draw-Package 24 102 925 692 ("M" + $io + "dulo tcp/ (Juego Completo)") $navy
Draw-Package 972 102 324 692 ("M" + $io + "dulo udp/ (Versi" + $io + "n Reducida)") $plum

# Fila superior TCP: Client (izq), Server (der-arriba), ClientHandler (centro)
Draw-Class 46 122 252 180 "Client (Swing JFrame)" @(
    "- socket : Socket",
    "- lbModel : DefaultTableModel",
    "- endAtMs : long"
) @(
    "+ main(args) : void",
    "- send(type, payload) : void",
    "- readLoop() : void",
    "- handle(JSONObject) : void",
    "- showImage(b64) : void"
) $teal

Draw-Class 390 122 258 202 "ClientHandler (Runnable)" @(
    "- socket : Socket",
    "- leaderboard : Leaderboard",
    "- name : String"
) @(
    "+ run() : void",
    "- handshake() : boolean",
    "- playOne() : boolean",
    "- finish(Game, reqId, win)",
    "- next(deadlineMs) : JSON",
    "- readLine() : String"
) $navy

Draw-Class 705 122 224 118 "Server" @(
    "- DEFAULT_PORT = 8080"
) @(
    "+ main(args) : void",
    "  // ServerSocket :8080",
    "  // ExecutorService pool"
) $navy

# Fila media TCP: Protocol (izq), Game (centro), Leaderboard (der)
Draw-Class 46 410 252 175 "Protocol (TCP)" @(
    "+ DEFAULT_PORT = 8080",
    "+ MAX_LINE = 8192",
    "+ HELLO/GUESS/MORE/NEXT"
) @(
    "+ message(type,id,payload)",
    "+ error(id,code,msg)",
    "+ payloadOf(JSON) : JSON",
    "+ validName(String) : bool"
) $slate

Draw-Class 355 410 250 198 "Game" @(
    "+ TARGET = 3",
    "+ LIMIT_MS = 60000",
    "- clue, wrong, solved : int",
    "- score : int"
) @(
    "+ guess(answer) : boolean",
    "+ more() : boolean",
    "+ next() : void",
    "+ expired() / won() : bool",
    "+ timeLeftMs() : long"
) $navy

Draw-Class 660 410 258 140 "Leaderboard" @(
    "- file : File (leaderboard.json)",
    "- entries : List<Entry>"
) @(
    "+ add(name, score) : void",
    "+ top(n) : JSONArray",
    "- save() / load() : void"
) $teal

# Fila inferior TCP: Characters (centro-abajo), ImageStore (der-abajo)
Draw-Class 355 650 250 122 "Characters" @(
    "+ ALL : List<Character> (6x4)",
    "+ CLUES = 4"
) @(
    "+ normalize(String) : String",
    "+ matches(Char, ans) : bool"
) $slate

Draw-Class 660 630 258 142 "ImageStore" @(
    "- CACHE : Map<String,String>",
    "- dir : File (../img)"
) @(
    "+ base64(fileName) : String",
    "+ exists(fileName) : bool"
) $slate

# Modulo UDP
Draw-Class 994 128 280 175 "UdpClient (Swing JFrame)" @(
    "- host : String (localhost)",
    "- port : int (8080)",
    "- TIMEOUT=3000, ATTEMPTS=3"
) @(
    "+ main(args) : void",
    "- exchange(name) : JSON",
    "- show(JSONObject) : void"
) $plum

Draw-Class 994 375 280 148 "UdpServer" @(
    "- DEFAULT_PORT = 8080",
    "- MAX_REQUEST = 1024"
) @(
    "+ main(args) : void",
    "+ handle(DatagramPacket)"
) $plum

Draw-Class 994 600 280 150 "Protocol / ImageStore (UDP)" @(
    "+ HELLO / IMAGE / ERROR",
    "+ MAX_DATAGRAM = 65000",
    "+ AVATARS = 5"
) @(
    "+ message(type,id,payload)",
    "+ base64(avatar_i.png)"
) $slate

# Flechas limpias TCP (sin atravesar cajas)
Draw-Polyline @(@(298, 212), @(390, 212)) "TCP :8080" 344 196 $teal $true
Draw-Polyline @(@(705, 182), @(648, 182)) "crea" 676 168 $navy $false
Draw-Polyline @(@(172, 302), @(172, 410)) "usa" 172 356 $slate $true
Draw-Polyline @(@(420, 324), @(420, 360), @(230, 360), @(230, 410)) "usa" 325 358 $slate $true
Draw-Polyline @(@(480, 324), @(480, 410)) "gestiona" 480 375 $navy $false
Draw-Polyline @(@(600, 324), @(600, 368), @(785, 368), @(785, 410)) "actualiza" 695 366 $teal $false
Draw-Polyline @(@(648, 290), @(935, 290), @(935, 700), @(918, 700)) "lee PNG" 860 288 $slate $false
Draw-Polyline @(@(480, 608), @(480, 650)) "consulta" 480 628 $slate $false

# Flechas UDP
Draw-Polyline @(@(1134, 303), @(1134, 375)) "UDP :8080 (JSON)" 1134 338 $plum $true
Draw-Polyline @(@(1134, 523), @(1134, 600)) "usa" 1134 560 $slate $true

$outPath = Join-Path $docs 'uml.png'
$bmp.Save($outPath, [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $bmp.Dispose()
Write-Host "UML limpio generado en $outPath"
