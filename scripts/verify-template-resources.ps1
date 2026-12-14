$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$source=Join-Path $root 'templates/taller-demo/v1'
$copies=@(
    (Join-Path $root 'backend/common/target/classes/templates/taller-demo/v1'),
    (Join-Path $root 'frontend/dist/pasoclaro/browser/assets/templates/taller-demo/v1')
)
$manifest=Get-Content (Join-Path $source 'schema.json') -Raw | ConvertFrom-Json
foreach ($copy in $copies) {
    foreach ($name in @('schema.json','recognition-profile.json') + @($manifest.assetHashes.psobject.Properties.Name)) {
        $original=Join-Path $source $name
        $packaged=Join-Path $copy $name
        if (!(Test-Path -LiteralPath $packaged) -or
            (Get-FileHash -LiteralPath $original -Algorithm SHA256).Hash -ne (Get-FileHash -LiteralPath $packaged -Algorithm SHA256).Hash) {
            throw "Recurso empaquetado distinto: $name"
        }
    }
}
$revision=Join-Path $root 'backend/worker/target/classes/source-revision.txt'
if(Test-Path -LiteralPath $revision){
    $expected=[IO.File]::ReadAllText($revision).Trim()
    foreach($target in @('backend/api/target/classes/source-revision.txt','frontend/dist/pasoclaro/browser/assets/source-revision.txt')){
        if([IO.File]::ReadAllText((Join-Path $root $target)).Trim() -cne $expected){throw 'Marcas de revisión distintas.'}
    }
}
Write-Output 'PASS: recursos de Java y Angular idénticos a la versión revisada.'
