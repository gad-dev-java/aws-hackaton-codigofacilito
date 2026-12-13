param(
    [Parameter(Mandatory)][string]$BucketName,
    [Parameter(Mandatory)][string]$AwsProfile,
    [string]$Region='us-east-2'
)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
& node (Join-Path $PSScriptRoot 'finalize-template-manifest.mjs') --check
if ($LASTEXITCODE -ne 0) {throw 'Plantilla no verificada.'}
$versioning=& aws s3api get-bucket-versioning --bucket $BucketName --profile $AwsProfile --region $Region --output json
if ($LASTEXITCODE -ne 0 -or ($versioning|ConvertFrom-Json).Status -ne 'Enabled') {throw 'Se requiere versionado habilitado.'}
$source=Join-Path $root 'templates/taller-demo/v1'
$manifest=Get-Content (Join-Path $source 'schema.json') -Raw | ConvertFrom-Json
$published=@()
foreach ($asset in @('schema.json') + @($manifest.assetHashes.psobject.Properties.Name)) {
    $file=Join-Path $source $asset
    $key='templates/taller-demo/v1/'+$asset
    $sha=(Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant()
    $headResult=& aws s3api head-object --bucket $BucketName --key $key --profile $AwsProfile --region $Region --output json 2>&1
    if ($LASTEXITCODE -eq 0) {
        $head=($headResult -join [char]10)|ConvertFrom-Json
        if ($head.Metadata.sha256 -ne $sha) {throw "El recurso publicado es distinto; no se sobrescribe v1: $asset"}
        $version=$head.VersionId
    } else {
        if ("$headResult" -notmatch '404|Not Found|NotFound') {throw "No se pudo verificar el recurso privado: $asset"}
        $type=switch -Regex ($asset) {'\.pdf$' {'application/pdf';break} '\.json$' {'application/json';break} '\.ttf$' {'font/ttf';break} default {'text/plain'}}
        $result=& aws s3api put-object --bucket $BucketName --key $key --body $file --content-type $type --metadata "sha256=$sha" --profile $AwsProfile --region $Region --output json
        if ($LASTEXITCODE -ne 0) {throw "Falló la publicación: $asset"}
        $version=($result|ConvertFrom-Json).VersionId
    }
    if (!$version -or $version -eq 'null') {throw 'El recurso no tiene versionId.'}
    $published+=@{key=$key;versionId=$version;sha256=$sha}
}
$output=Join-Path $root '.local/verification/template-versions.json'
[IO.File]::WriteAllText($output,($published|ConvertTo-Json),[Text.UTF8Encoding]::new($false))
Write-Output ('Recursos privados verificados/publicados: '+$published.Count)
