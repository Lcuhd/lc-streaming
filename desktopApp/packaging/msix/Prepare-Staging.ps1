param(
    [Parameter(Mandatory = $true)]
    [version]$Version
)

$ErrorActionPreference = "Stop"

$desktop = (Resolve-Path "$PSScriptRoot/../..").Path
$src = "$desktop/build/compose/binaries/main/app/LCPlayer"
$dst = "$desktop/build/msix/staging-release-$Version"

if ($Version.Build -lt 0 -or $Version.Revision -ne 0) {
    throw "Informe uma versao MSIX com quatro numeros e revisao zero."
}

if (Test-Path $dst) {
    throw "Staging ja existente. Nenhum arquivo sobrescrito."
}

foreach ($item in @("LCPlayer.exe", "app", "runtime")) {
    if (!(Test-Path "$src/$item")) {
        throw "Distribuicao incompleta: $item"
    }
}

New-Item -ItemType Directory -Path $dst | Out-Null

Copy-Item "$src/*" $dst -Recurse
Copy-Item "$PSScriptRoot/AppxManifest.xml" $dst
Copy-Item "$PSScriptRoot/Assets" $dst -Recurse

[xml]$manifest = Get-Content "$dst/AppxManifest.xml" -Raw
$manifest.Package.Identity.Version = $Version.ToString()
$manifest.Save("$dst/AppxManifest.xml")

New-Item -ItemType Directory "$dst/licenses/vlc" -Force | Out-Null

Copy-Item "$desktop/licenses/THIRD_PARTY_NOTICES.md" "$dst/licenses/"

foreach ($nome in @("AUTHORS", "COPYING", "COPYING.LIB", "README")) {
    Copy-Item "$desktop/licenses/vlc/$nome" "$dst/licenses/vlc/"
}

Write-Host "Staging preparado: $dst" -ForegroundColor Green