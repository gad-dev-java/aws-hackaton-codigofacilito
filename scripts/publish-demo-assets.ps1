param(
    [Parameter(Mandatory)][string]$BucketName,
    [Parameter(Mandatory)][string]$AwsProfile,
    [Parameter(Mandatory)][string]$AssetDirectory,
    [ValidateSet('legacy-v1','content-addressed-v1')][string]$Format='content-addressed-v1',
    [string]$Region='us-east-2',
    [string]$OutputPath
)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$source=[IO.Path]::GetFullPath($AssetDirectory)
$manifest=Get-Content (Join-Path $source 'schema.json') -Raw | ConvertFrom-Json
$assets=@('form.pdf','guide.json','text-rules.json','fonts/NotoSans-Regular.ttf','fonts/OFL.txt')
if($manifest.templateId -ne 'taller-demo' -or $manifest.templateVersion -ne 'v1' -or
    ((@($manifest.assetHashes.psobject.Properties.Name)|Sort-Object) -join '|') -ne (($assets|Sort-Object) -join '|')) {
    throw 'Identidad o manifiesto de recursos no válido.'
}
foreach($asset in $assets) {
    $actual=(Get-FileHash -LiteralPath (Join-Path $source $asset) -Algorithm SHA256).Hash.ToLowerInvariant()
    if($actual -ne $manifest.assetHashes.$asset){throw 'Recurso distinto del manifiesto extraído del artefacto.'}
}
$bundleHash=(Get-FileHash -LiteralPath (Join-Path $source 'schema.json') -Algorithm SHA256).Hash.ToLowerInvariant()
$prefix='templates/taller-demo/v1/'
if($Format -eq 'content-addressed-v1'){$prefix+='bundles/'+$bundleHash+'/'}
$versioning=& aws s3api get-bucket-versioning --bucket $BucketName --profile $AwsProfile --region $Region --output json
if ($LASTEXITCODE -ne 0 -or ($versioning|ConvertFrom-Json).Status -ne 'Enabled') {throw 'Se requiere versionado habilitado.'}
$extra=@()
if(Test-Path -LiteralPath (Join-Path $source 'recognition-profile.json')){
    $profile=Get-Content -LiteralPath (Join-Path $source 'recognition-profile.json') -Raw|ConvertFrom-Json
    if($profile.sourcePdfSha256 -cne $manifest.assetHashes.'form.pdf'){throw 'PerfilOCR distinto del PDF extraído.'}
    $extra=@('recognition-profile.json')
}
$published=@()
foreach ($asset in @('schema.json') + $assets + $extra) {
    $file=Join-Path $source $asset
    $key=$prefix+$asset
    $sha=(Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant()
    $headResult=& aws s3api head-object --bucket $BucketName --key $key --profile $AwsProfile --region $Region --output json 2>&1
    if ($LASTEXITCODE -eq 0) {
        $head=($headResult -join [char]10)|ConvertFrom-Json
        if ($head.Metadata.sha256 -ne $sha) {throw "El recurso publicado es distinto; no se sobrescribe: $asset"}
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
$output=if($OutputPath){[IO.Path]::GetFullPath($OutputPath)}else{Join-Path $root '.local/verification/template-versions.json'}
[IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($output))|Out-Null
[IO.File]::WriteAllText($output,($published|ConvertTo-Json),[Text.UTF8Encoding]::new($false))
Write-Output ('Recursos privados verificados/publicados: '+$published.Count)
