param(
    [Parameter(Mandatory = $true)]
    [version]$Version
)

$ErrorActionPreference = "Stop"

$desktop = (Resolve-Path "$PSScriptRoot/../..").Path
$src = "$desktop/build/msix/staging-release-$Version"
$out = "$desktop/build/msix/LCPlayer_${Version}_x64_STORE.msix"
$tool = "${env:ProgramFiles(x86)}\Windows Kits\10\App Certification Kit\makeappx.exe"

if ($Version.Build -lt 0 -or $Version.Revision -ne 0) {
    throw "Versao MSIX invalida."
}

if (!(Test-Path $tool -PathType Leaf)) {
    throw "MakeAppx nao encontrado."
}

if (Test-Path $out) {
    throw "Pacote ja existente. Nenhuma sobrescrita."
}

foreach ($item in @(
    "AppxManifest.xml",
    "LCPlayer.exe",
    "app",
    "runtime",
    "licenses/THIRD_PARTY_NOTICES.md",
    "licenses/vlc/AUTHORS",
    "licenses/vlc/COPYING",
    "licenses/vlc/COPYING.LIB",
    "licenses/vlc/README"
)) {
    if (!(Test-Path "$src/$item")) {
        throw "Arquivo ou diretorio ausente: $item"
    }
}

[xml]$manifest = Get-Content "$src/AppxManifest.xml" -Raw
$id = $manifest.Package.Identity

if ($id.Name -cne "LCAdmin.53582364EE6C" -or
    $id.Publisher -cne "CN=4462EAFC-C774-43C7-8C80-6181DFF9A68E" -or
    $id.Version -ne $Version.ToString() -or
    $id.ProcessorArchitecture -ne "x64") {
    throw "Identidade do pacote incorreta."
}

if (Get-ChildItem $src -Recurse -File -Filter "INTERNAL_AUDIT_PENDING_ITEMS.md") {
    throw "Relatorio interno encontrado no staging."
}

& $tool pack /h SHA256 /no /d $src /p $out

if ($LASTEXITCODE -ne 0 -or !(Test-Path $out)) {
    throw "Falha no empacotamento."
}

Get-Item $out | Select-Object Name, Length
Get-FileHash $out -Algorithm SHA256