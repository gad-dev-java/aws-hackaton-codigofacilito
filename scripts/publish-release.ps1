[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^v[0-9]+\.[0-9]+\.[0-9]+$')][string]$Tag,
    [Parameter(Mandatory)][string]$ArtifactDirectory,
    [ValidateSet('Prepare','Apply','Enable','Recover')][string]$Phase='Prepare',
    [string]$InputsPath=(Join-Path $PSScriptRoot '../.local/deployment-inputs.json'),
    [string]$StatePath,
    [string]$GuideReviewPath=(Join-Path $PSScriptRoot '../.local/verification/002-guide-prepared.json')
)
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$artifact=[IO.Path]::GetFullPath($ArtifactDirectory)
$revision=([IO.File]::ReadAllText((Join-Path $artifact 'source-revision.txt'))).Trim()
$tagCommit=(& git -C $root rev-parse ($Tag+'^{commit}')).Trim()
if($LASTEXITCODE -ne 0 -or $tagCommit -cne $revision){throw 'Artefacto distinto del commit etiquetado.'}
$verified=& python (Join-Path $PSScriptRoot 'verify-release-artifact.py') --directory $artifact --expected-revision $revision --require-feature 002
if($LASTEXITCODE -ne 0){throw 'Solo se publican artefactos002 CI completos.'}
$result=$verified|ConvertFrom-Json
if($result.result -cne 'PASS'){throw 'Un candidato local no puede publicarse.'}
$hash=(Get-FileHash -LiteralPath (Join-Path $artifact 'release-manifest.json') -Algorithm SHA256).Hash.ToLowerInvariant()
$stage=Join-Path $root ('.local/deploy/'+$Tag+'-'+$hash.Substring(0,16))
& python (Join-Path $PSScriptRoot 'extract-release-runtime.py') --artifact $artifact --stage $stage --revision $revision|Out-Null
if($LASTEXITCODE -ne 0){throw 'No se extrajo el runtime verificado.'}
if(!$StatePath){$StatePath=Join-Path $root ('.local/verification/002-publication-'+$Tag+'.json')}
$state=[IO.Path]::GetFullPath($StatePath);$privateRoot=[IO.Path]::GetFullPath((Join-Path $root '.local'))+[IO.Path]::DirectorySeparatorChar
if(!$state.StartsWith($privateRoot,[StringComparison]::OrdinalIgnoreCase)){throw 'El estado privado debe quedar dentro de .local del proyecto.'}
# After bootstrap verification, all operational code comes from verification-tools.zip.
$entry=Join-Path $stage 'tools/scripts/deploy-documents.mjs'
& node $entry --phase $Phase --artifact $artifact --stage $stage --inputs ([IO.Path]::GetFullPath($InputsPath)) --state $state --revision $revision --guide-review ([IO.Path]::GetFullPath($GuideReviewPath))
if($LASTEXITCODE -ne 0){throw 'Publicación detenida; consultar el estado privado. No se habilita una mezcla de versiones.'}
Write-Output ('Fase completada: '+$Phase)
