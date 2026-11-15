# Activa Java 25 solo en esta sesion de PowerShell.
# Uso: . .\scripts\Use-Java25.ps1
# Al actualizar el JDK: . .\scripts\Use-Java25.ps1 -JdkHome 'ruta del nuevo JDK 25'
[CmdletBinding()]
param(
    [string]$JdkHome = (Join-Path $env:USERPROFILE '.jdks\temurin-25.0.5')
)

$javaExecutable = Join-Path $JdkHome 'bin\java.exe'
$javacExecutable = Join-Path $JdkHome 'bin\javac.exe'
$releaseFile = Join-Path $JdkHome 'release'
if (-not (Test-Path -LiteralPath $javaExecutable) -or
    -not (Test-Path -LiteralPath $javacExecutable) -or
    -not (Test-Path -LiteralPath $releaseFile)) {
    throw "No se ha encontrado un JDK completo en: $JdkHome"
}
if (-not (Select-String -LiteralPath $releaseFile -Pattern '^JAVA_VERSION="25(?:\.|["+\-])' -Quiet)) {
    throw "El JDK indicado no es Java 25: $JdkHome"
}

$env:JAVA_HOME = (Resolve-Path -LiteralPath $JdkHome).Path
$jdkBin = Join-Path $env:JAVA_HOME 'bin'
$remainingPath = @($env:Path -split ';' | Where-Object {
    $_ -and $_.TrimEnd('\') -ine $jdkBin.TrimEnd('\')
})
$env:Path = (@($jdkBin) + $remainingPath) -join ';'
Write-Host "Java 25 activado en esta terminal: $env:JAVA_HOME"
Write-Host 'Comprueba: java -version; javac -version; mvn -version'
