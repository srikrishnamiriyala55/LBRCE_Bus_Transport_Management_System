param([Parameter(Mandatory=$true)][string]$BackupPath)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Security
$resolvedBackup = (Resolve-Path -LiteralPath $BackupPath).Path
$scope = [Security.Cryptography.DataProtectionScope]::CurrentUser
$bytes = [Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($resolvedBackup), $null, $scope)
$text = [Text.Encoding]::UTF8.GetString($bytes)
$removed = 0
$fixed = foreach ($line in ($text -split "`n")) {
    $line = $line.TrimEnd("`r")
    if ($line -match '^INSERT INTO `(transfer_request|transport_allocation)` \((.*?)\) VALUES \((.*)\);$') {
        $table = $Matches[1]
        $columns = $Matches[2] -split ','
        $values = $Matches[3] -split ','
        if ($columns.Count -ne $values.Count) { throw 'Backup column/value mismatch' }
        $keep = @(0..($columns.Count-1) | Where-Object { $columns[$_] -notin @('`active_transfer_student_id`','`active_student_year_key`') })
        $removed += $columns.Count-$keep.Count
        'INSERT INTO `' + $table + '` (' + (($keep | ForEach-Object {$columns[$_]}) -join ',') + ') VALUES (' + (($keep | ForEach-Object {$values[$_]}) -join ',') + ');'
    } else { $line }
}
if ($removed -ne 196) { throw "Expected to remove 196 generated values; found $removed" }
$output = Join-Path (Split-Path -Parent $resolvedBackup) 'before-restorable.sql.dpapi'
$encrypted = [Security.Cryptography.ProtectedData]::Protect([Text.Encoding]::UTF8.GetBytes(($fixed -join "`n")), $null, $scope)
[IO.File]::WriteAllBytes($output, $encrypted)
$verified = [Text.Encoding]::UTF8.GetString([Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($output), $null, $scope))
if ($verified -match '(?m)^INSERT INTO .*\(`?[^\r\n]*(?:`active_student_year_key`|`active_transfer_student_id`)') { throw 'Generated values remain in backup' }
Write-Output "Verified restorable encrypted backup: $output ($removed generated values omitted)"
