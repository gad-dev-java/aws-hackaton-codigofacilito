[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$OutputsPath,
    [Parameter(Mandatory)][string]$OutputPath,
    [string]$InputsPath=(Join-Path $PSScriptRoot '../.local/deployment-inputs.json'),
    [string]$ObservationsPath
)
$ErrorActionPreference='Stop'
$outputs=Get-Content -LiteralPath $OutputsPath -Raw|ConvertFrom-Json
if($ObservationsPath){
    $observed=Get-Content -LiteralPath $ObservationsPath -Raw|ConvertFrom-Json
    $observed|Add-Member -NotePropertyName provenance -NotePropertyValue 'OFFLINE_OBSERVATIONS' -Force
}else{
    $inputs=Get-Content -LiteralPath $InputsPath -Raw|ConvertFrom-Json
    if($inputs.Region -cne 'us-east-2' -or $inputs.AwsProfile -cne 'hackaton-aws-codigo-facilito'){throw 'Región/perfil fuera del acuerdo.'}
    function Read-Cloud([string[]]$Arguments){
        $raw=& aws @Arguments --profile $inputs.AwsProfile --region $inputs.Region --output json --no-cli-pager 2>&1
        if($LASTEXITCODE -ne 0){throw 'No se pudo inspeccionar la limpieza privada.'}
        return (($raw -join [char]10)|ConvertFrom-Json)
    }
    $genericBefore=Read-Cloud @('s3api','list-object-versions','--bucket',$outputs.PrivateBucketName,'--prefix','guides/')
    $controlKey='{"PK":{"S":"CONTROL#DEMO"},"SK":{"S":"LIMITS"}}'
    $controlBefore=Read-Cloud @('dynamodb','get-item','--table-name',$outputs.SessionTableName,'--key',$controlKey,'--consistent-read')
    $httpPath=[IO.Path]::ChangeExtension([IO.Path]::GetFullPath($OutputPath),'.http.json')
    & node (Join-Path $PSScriptRoot 'document-security.mjs') --outputs $OutputsPath --output $httpPath
    if($LASTEXITCODE -ne 0){throw 'El recorrido HTTP de seguridad no se completó; conserva el informe para revisar.'}
    $http=Get-Content -LiteralPath $httpPath -Raw|ConvertFrom-Json
    $markers=@()
    foreach($session in $http.revokedSessions){
        $key=@{PK=@{S=('SESSION#'+$session.sessionId)};SK=@{S='META'}}|ConvertTo-Json -Compress
        $item=Read-Cloud @('dynamodb','get-item','--table-name',$outputs.SessionTableName,'--key',$key,'--consistent-read')
        $rows=Read-Cloud @('dynamodb','query','--table-name',$outputs.SessionTableName,'--key-condition-expression','PK=:pk','--expression-attribute-values',(@{':pk'=@{S=('SESSION#'+$session.sessionId)}}|ConvertTo-Json -Compress),'--consistent-read')
        $versions=@()
        foreach($prefix in @('uploads','analyses','exports')){
            $objects=Read-Cloud @('s3api','list-object-versions','--bucket',$outputs.PrivateBucketName,'--prefix',($prefix+'/'+$session.sessionId+'/'))
            $versions+=@($objects.Versions|Where-Object {$null -ne $_})+@($objects.DeleteMarkers|Where-Object {$null -ne $_})
        }
        $markers+=@{sessionId=$session.sessionId;expectedExpiresAt=(([datetimeoffset]$session.expiresAt).ToUnixTimeSeconds());
            item=$item.Item;dependentRows=@($rows.Items|Where-Object {$_.SK.S -ne 'META'}).Count;remainingVersions=$versions.Count}
    }
    $logText=''
    foreach($function in @($outputs.ApiFunctionName,$outputs.DocumentFunctionName)){
        $logs=Read-Cloud @('logs','filter-log-events','--log-group-name',('/aws/lambda/'+$function),'--start-time',([datetimeoffset]::UtcNow.AddMinutes(-30).ToUnixTimeMilliseconds().ToString()))
        $logText+=($logs.events.message -join [char]10)
    }
    $genericAfter=Read-Cloud @('s3api','list-object-versions','--bucket',$outputs.PrivateBucketName,'--prefix','guides/')
    $afterVersions=@($genericAfter.Versions|Where-Object {$null -ne $_}|ForEach-Object {$_.Key+'#'+$_.VersionId})
    $genericPreserved=@($genericBefore.Versions|Where-Object {$null -ne $_ -and ($_.Key+'#'+$_.VersionId) -notin $afterVersions}).Count -eq 0
    $controlAfter=Read-Cloud @('dynamodb','get-item','--table-name',$outputs.SessionTableName,'--key',$controlKey,'--consistent-read')
    $monotonic=[long]$controlAfter.Item.analysisAttempts.N -ge [long]$controlBefore.Item.analysisAttempts.N -and
        [long]$controlAfter.Item.bedrockInvocations.N -ge [long]$controlBefore.Item.bedrockInvocations.N
    $observed=[pscustomobject]@{http=$http;markers=$markers;genericPreserved=$genericPreserved;monotonicCounters=$monotonic;
        logsRedacted=$logText -notmatch '(?i)x-amz-signature|x-amz-security-token|Authorization\s*[:=]\s*Bearer|Bearer [A-Za-z0-9_-]{43}|Ana Prueba Demo|Calle Ejemplo s/n';
        provenance='AWS_PRIVATE_STORAGE_AND_LOGS'}
}
$checks=[ordered]@{httpSecurity=$observed.http.result -eq 'HTTP_PASS_PENDING_STORAGE_AUDIT';logsRedacted=$observed.logsRedacted -eq $true;genericPreserved=$observed.genericPreserved -eq $true;monotonicCounters=$observed.monotonicCounters -eq $true}
$required=@('PK','SK','sessionId','tokenHash','accessState','expiresAt','revokedAt','cleanupState','cleanupNotBefore','stateVersion')
foreach($record in $observed.markers){
    $item=$record.item;$keys=@($item.PSObject.Properties.Name)
    $minimal=$keys.Count -eq 10 -and @($keys|Where-Object {$_ -notin $required}).Count -eq 0
    $cutoff=([datetimeoffset]$item.cleanupNotBefore.S)
    $revoked=([datetimeoffset]$item.revokedAt.S)
    $checks[('marker-'+$record.sessionId)]=$minimal -and $item.accessState.S -eq 'REVOKED' -and $item.cleanupState.S -eq 'COMPLETE' -and
        [long]$item.expiresAt.N -eq [long]$record.expectedExpiresAt -and $cutoff -ge $revoked.AddSeconds(110) -and
        [datetimeoffset]::UtcNow -ge $cutoff -and [long]$record.dependentRows -eq 0 -and [long]$record.remainingVersions -eq 0
}
$checks.allSessionsInspected=@($observed.markers).Count -eq 4
$report=[ordered]@{sourceRevision=$outputs.PublishedRevision;region='us-east-2';checks=$checks;provenance=$observed.provenance;
    result=if(@($checks.Values|Where-Object {$_ -ne $true}).Count -eq 0){'PASS'}else{'FAIL'}}
[IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName([IO.Path]::GetFullPath($OutputPath)))|Out-Null
[IO.File]::WriteAllText([IO.Path]::GetFullPath($OutputPath),($report|ConvertTo-Json -Depth 12),[Text.UTF8Encoding]::new($false))
Write-Output ('Seguridad '+$report.result)
if($report.result -ne 'PASS'){throw 'Seguridad002 no confirmada.'}
