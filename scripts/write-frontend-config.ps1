param(
    [Parameter(Mandatory)][string]$ApiBaseUrl,
    [string]$OutputPath = (Join-Path $PSScriptRoot '../frontend/public/config.js')
)
$ErrorActionPreference='Stop'
$apiUri=[uri]$ApiBaseUrl
if (!$apiUri.IsAbsoluteUri -or $apiUri.UserInfo -or $apiUri.Query -or $apiUri.Fragment -or
    $apiUri.AbsolutePath.TrimEnd('/') -ne '/api/v1' -or
    ($apiUri.Scheme -ne 'https' -and !($apiUri.Scheme -eq 'http' -and $apiUri.IsLoopback))) {
    throw 'API_BASE_URL debe ser HTTPS, o HTTP local, sin credenciales ni query.'
}
$configuration=@{API_BASE_URL=$ApiBaseUrl.TrimEnd('/')} | ConvertTo-Json -Compress
[IO.File]::WriteAllText([IO.Path]::GetFullPath($OutputPath),
    "globalThis.PASOCLARO_CONFIG = Object.freeze($configuration);" + [char]10,[Text.UTF8Encoding]::new($false))
Write-Output 'Configuración pública escrita: solo API_BASE_URL.'
