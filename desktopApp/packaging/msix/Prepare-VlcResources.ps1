param(
    [string]$Package = "$env:USERPROFILE\Downloads\videolan.libvlc.windows.3.0.24.nupkg"
)

$ErrorActionPreference = "Stop"
$expected = "3DA3F37EE2B2B10E5C788D830A3B513658C36521EA1B0F966ED86EB69F41EF3C"

if ((Get-FileHash $Package -Algorithm SHA256).Hash -ne $expected) {
    throw "SHA-256 incorreto. Pacote rejeitado."
}

Add-Type -AssemblyName System.IO.Compression.FileSystem

$desktop = (Resolve-Path "$PSScriptRoot\..\..").Path
$dest = Join-Path $desktop "build\vlc-resources\windows\vlc"

if (Test-Path $dest) {
    $archive = [IO.Compression.ZipFile]::OpenRead($Package)
    $sha = [Security.Cryptography.SHA256]::Create()

    try {
        $entries = @($archive.Entries | Where-Object {
            $_.FullName.StartsWith("build/x64/") -and $_.Name
        })

        $files = @(Get-ChildItem $dest -Recurse -File -Force)

        if ($files.Count -ne $entries.Count) {
            throw "Inventario VLC divergente."
        }

        foreach ($entry in $entries) {
            $target = Join-Path $dest $entry.FullName.Substring(10)

            if (-not (Test-Path $target -PathType Leaf)) {
                throw "Arquivo ausente: $target"
            }

            $stream = $entry.Open()
            try {
                $hash = [BitConverter]::ToString(
                    $sha.ComputeHash($stream)
                ).Replace("-", "")
            } finally {
                $stream.Dispose()
            }

            if ((Get-FileHash $target -Algorithm SHA256).Hash -ne $hash) {
                throw "Arquivo divergente: $target"
            }
        }

        Write-Host "LibVLC LGPL existente validado." -ForegroundColor Green
    } finally {
        $sha.Dispose()
        $archive.Dispose()
    }

    return
}

$zip = [IO.Compression.ZipFile]::OpenRead($Package)

try {
    foreach ($entry in $zip.Entries) {
        if ($entry.FullName.StartsWith("build/x64/") -and $entry.Name) {
            $target = Join-Path $dest $entry.FullName.Substring(10)
            New-Item -ItemType Directory -Path (Split-Path $target) -Force | Out-Null
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target, $false)
        }
    }
} finally {
    $zip.Dispose()
}

Write-Host "LibVLC LGPL 3.0.24 x64 preparado." -ForegroundColor Green
