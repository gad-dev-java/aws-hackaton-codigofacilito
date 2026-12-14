param(
    [Parameter(Mandatory)][string]$ApiBaseUrl,
    [string]$UploadPostUrl,
    [string]$OutputPath = (Join-Path $PSScriptRoot '../frontend/public/config.js')
)
$ErrorActionPreference='Stop'
$apiUri=[uri]$ApiBaseUrl
if (!$apiUri.IsAbsoluteUri -or $apiUri.UserInfo -or $apiUri.Query -or $apiUri.Fragment -or
    $apiUri.AbsolutePath.TrimEnd('/') -ne '/api/v1' -or
    ($apiUri.Scheme -ne 'https' -and !($apiUri.Scheme -eq 'http' -and $apiUri.IsLoopback))) {
    throw 'API_BASE_URL debe ser HTTPS, o HTTP local, sin credenciales ni query.'
}
$values=@{API_BASE_URL=$ApiBaseUrl.TrimEnd('/')}
if($UploadPostUrl){
    $upload=[uri]$UploadPostUrl
    if($upload.Scheme -ne 'https' -or $upload.UserInfo -or $upload.Query -or $upload.Fragment -or
        $upload.AbsolutePath -ne '/' -or $upload.Host -notmatch '^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]\\.s3\\.us-east-2\\.amazonaws\\.com$'){
        throw 'UPLOAD_URL requiere el endpoint HTTPS regional exacto de S3, sin firma.'
    }
    $values.UPLOAD_URL=$UploadPostUrl
}
$configuration=$values | ConvertTo-Json -Compress
[IO.File]::WriteAllText([IO.Path]::GetFullPath($OutputPath),
    "globalThis.PASOCLARO_CONFIG = Object.freeze($configuration);" + [char]10,[Text.UTF8Encoding]::new($false))
Write-Output 'Configuración pública escrita: endpoints verificados, sin credenciales.'
