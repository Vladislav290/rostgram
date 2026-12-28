# Gives the settings that ServersTest has written to the real sing-box and Xray, which say whether they understand them.
param([Parameter(Mandatory)][string]$SingBox, [Parameter(Mandatory)][string]$Xray)
$bad = 0
foreach ($file in Get-ChildItem "$PSScriptRoot\..\app\build\servers" -Filter *.json) {
	$said = if ($file.Name -match '\.xray\.json$') { & $Xray run -test -c $file.FullName 2>&1 } else { & $SingBox check -c $file.FullName 2>&1 }
	if ($LASTEXITCODE -eq 0) { "ok    $($file.Name)" } else { $bad++; "WRONG $($file.Name): $($said | Select-Object -Last 1)" }
}
exit $bad
