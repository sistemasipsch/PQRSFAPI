# Lee el texto de unas imagenes con el reconocimiento de texto de Windows (no usa internet).
# Escribe una linea por palabra: imagen, renglon, ancho, alto, x, y, w, h, texto (separados por tabulador).
param([string]$Salida, [string]$Lista)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
[void][Windows.Media.Ocr.OcrEngine, Windows.Foundation, ContentType = WindowsRuntime]
[void][Windows.Graphics.Imaging.BitmapDecoder, Windows.Foundation, ContentType = WindowsRuntime]
[void][Windows.Storage.StorageFile, Windows.Storage, ContentType = WindowsRuntime]
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Wait-Result($operacion, $tipo) {
    $tarea = $asTask.MakeGenericMethod($tipo).Invoke($null, @($operacion))
    [void]$tarea.Wait(-1)
    $tarea.Result
}
$idioma = [Windows.Media.Ocr.OcrEngine]::AvailableRecognizerLanguages | Where-Object { $_.LanguageTag -like 'es*' } | Select-Object -First 1
if ($null -eq $idioma) { throw 'Windows no tiene instalado el reconocimiento de texto en espanol.' }
$motor = [Windows.Media.Ocr.OcrEngine]::TryCreateFromLanguage($idioma)
$punto = [Globalization.CultureInfo]::InvariantCulture
$lineas = New-Object System.Collections.Generic.List[string]
$n = 0
foreach ($ruta in [IO.File]::ReadAllLines($Lista)) {
    $archivo = Wait-Result ([Windows.Storage.StorageFile]::GetFileFromPathAsync($ruta)) ([Windows.Storage.StorageFile])
    $flujo = Wait-Result ($archivo.OpenAsync([Windows.Storage.FileAccessMode]::Read)) ([Windows.Storage.Streams.IRandomAccessStream])
    $lector = Wait-Result ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync($flujo)) ([Windows.Graphics.Imaging.BitmapDecoder])
    $ajuste = New-Object Windows.Graphics.Imaging.BitmapTransform
    $mayor = [Math]::Max($lector.PixelWidth, $lector.PixelHeight)
    if ($mayor -gt 4000) {
        $ajuste.ScaledWidth = [uint32]($lector.PixelWidth * 4000 / $mayor)
        $ajuste.ScaledHeight = [uint32]($lector.PixelHeight * 4000 / $mayor)
    }
    # Las fotos del celular vienen acostadas y con la marca de como girarlas
    $imagen = Wait-Result ($lector.GetSoftwareBitmapAsync([Windows.Graphics.Imaging.BitmapPixelFormat]::Bgra8, [Windows.Graphics.Imaging.BitmapAlphaMode]::Premultiplied,
        $ajuste, [Windows.Graphics.Imaging.ExifOrientationMode]::RespectExifOrientation, [Windows.Graphics.Imaging.ColorManagementMode]::DoNotColorManage)) ([Windows.Graphics.Imaging.SoftwareBitmap])
    $texto = Wait-Result ($motor.RecognizeAsync($imagen)) ([Windows.Media.Ocr.OcrResult])
    $renglon = 0
    foreach ($l in $texto.Lines) {
        foreach ($p in $l.Words) {
            $r = $p.BoundingRect
            $datos = @($n, $renglon, $imagen.PixelWidth, $imagen.PixelHeight, $r.X, $r.Y, $r.Width, $r.Height) | ForEach-Object { ([double]$_).ToString($punto) }
            $lineas.Add(($datos -join "`t") + "`t" + $p.Text)
        }
        $renglon++
    }
    $flujo.Dispose()
    $n++
}
[IO.File]::WriteAllLines($Salida, $lineas)
