@echo off
title SmartSur - GitHub secret setup
set "SELF=%~f0"
powershell -NoProfile -Command "$t=[IO.File]::ReadAllText($env:SELF); $m='#'+'PS-CODE'; Invoke-Expression $t.Substring($t.LastIndexOf($m))"
set "RC=%ERRORLEVEL%"
echo.
if not defined SMARTSUR_TEST pause
exit /b %RC%

#PS-CODE
# This file holds no secret. The key is made on this computer and goes only to your GitHub.
$ErrorActionPreference = 'Stop'
$repo = 'Sobuj71/SmartSur'
$test = [bool]$env:SMARTSUR_TEST
$dir  = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'SmartSur-key'
$p12  = Join-Path $dir 'smartsur.p12'
$pwf  = Join-Path $dir 'password.txt'

function Step($s) { Write-Host ''; Write-Host "== $s" -ForegroundColor Cyan }
# gh chaliye output, bhul hole khali
function Gh-Out {
    $ErrorActionPreference = 'Continue'
    $o = & $script:gh @args 2>$null
    if ($LASTEXITCODE -eq 0) { return $o }
}
function Can-Set {
    $ErrorActionPreference = 'Continue'
    & $script:gh secret list --repo $repo 2>$null | Out-Null
    return ($LASTEXITCODE -eq 0)
}
function Find-Gh {
    $c = Get-Command gh.exe -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }
    foreach ($p in "$env:ProgramFiles\GitHub CLI\gh.exe", "$env:LOCALAPPDATA\Programs\GitHub CLI\gh.exe") {
        if (Test-Path $p) { return $p }
    }
}
function Set-Secret($name, $value) {
    $value | & $script:gh secret set $name --repo $repo
    if ($LASTEXITCODE -ne 0) { throw "$name GitHub-e bosano jayni." }
}

try {
    if (-not $test) {
        Step '1/4  GitHub CLI'
        $gh = Find-Gh
        if (-not $gh) {
            Write-Host 'GitHub CLI nei, install hocche. Windows permission chaile Yes chapun.'
            if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
                throw 'winget nei. https://cli.github.com theke GitHub CLI install kore abar ei file chalan.'
            }
            winget install --id GitHub.cli -e --source winget --accept-package-agreements --accept-source-agreements
            $gh = Find-Gh
            if (-not $gh) { throw 'Install hoyni. https://cli.github.com theke install kore abar chalan.' }
        }
        Write-Host 'Thik ache.'

        Step '2/4  GitHub login'
        $before = Gh-Out api user --jq .login
        if (-not (Can-Set)) {
            if ($before) { Write-Host "Ekhon login ache: $before. Ei login-er secret bosanor permission nei, tai notun kore login korte hobe." -ForegroundColor Yellow }
            Write-Host 'Niche ekta code dekhabe. Enter chapun, browser khulbe.'
            Write-Host 'Browser-e Sobuj71 account ache kina dekhun, code ta likhe Authorize korun.'
            # purono token variable thakle gh sudhu setai bebohar kore; ei window-te bad
            Remove-Item Env:GH_TOKEN, Env:GITHUB_TOKEN -ErrorAction SilentlyContinue
            & $gh auth login --hostname github.com --git-protocol https --web
            if ($LASTEXITCODE -ne 0) { throw 'GitHub login hoyni. Abar file ta chalan.' }
            $who = Gh-Out api user --jq .login
            if (-not (Can-Set)) {
                throw "Login hoyeche '$who' account-e, kintu $repo te permission nei. Browser-e github.com theke logout kore Sobuj71 diye login korun, tarpor ei file abar chalan."
            }
        }
        $names = & $gh secret list --repo $repo
        $names = @($names | ForEach-Object { ($_ -split '\s+')[0] })
        Write-Host 'Login thik ache.'
        if (($names -contains 'SMARTSUR_KEYSTORE_B64') -and -not (Test-Path $p12)) {
            throw 'GitHub-e age thekei signing key ache, kintu ei computer-e nei. Notun key bosale purono app-er upor update hobe na, tai thamlam.'
        }
    }

    Step '3/4  Signing key'
    if ((Test-Path $p12) -and (Test-Path $pwf)) {
        Write-Host 'Ager key pawa geche, setai bebohar hobe.'
        $pass = ([IO.File]::ReadAllText($pwf)).Trim()
    } elseif ((Test-Path $p12) -or (Test-Path $pwf)) {
        throw "$dir folder-e key ba password er ekta nei. Backup theke duitai rakhun."
    } else {
        New-Item -ItemType Directory -Force $dir | Out-Null
        $b = New-Object byte[] 24
        $r = [Security.Cryptography.RandomNumberGenerator]::Create(); $r.GetBytes($b); $r.Dispose()
        $pass = ([BitConverter]::ToString($b)).Replace('-', '').ToLower()
        $cert = New-SelfSignedCertificate -Type Custom -Subject 'CN=SmartSur' -FriendlyName 'smartsur' `
            -KeyAlgorithm RSA -KeyLength 3072 -HashAlgorithm SHA256 -KeyExportPolicy Exportable `
            -KeyUsage DigitalSignature -NotAfter (Get-Date).AddYears(30) -CertStoreLocation 'Cert:\CurrentUser\My'
        try {
            $sec = ConvertTo-SecureString $pass -AsPlainText -Force
            Export-PfxCertificate -Cert $cert -FilePath $p12 -Password $sec | Out-Null
            [IO.File]::WriteAllText($pwf, $pass)
        } finally {
            Remove-Item "Cert:\CurrentUser\My\$($cert.Thumbprint)" -DeleteKey -ErrorAction SilentlyContinue
        }
        Write-Host "Notun key toiri hoyeche: $dir"
    }
    # password diye key khule kina dekha
    $chk = New-Object Security.Cryptography.X509Certificates.X509Certificate2 -ArgumentList $p12, $pass
    if (-not $chk.HasPrivateKey) { throw 'Key file thik nei.' }
    $b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($p12))

    if ($test) { Write-Host 'TEST: GitHub-e kichu pathano hoyni.'; exit 0 }

    Step '4/4  GitHub-e secret bosano'
    Set-Secret 'SMARTSUR_KEYSTORE_B64' $b64
    Set-Secret 'SMARTSUR_KEYSTORE_PASSWORD' $pass
    Write-Host ''
    Write-Host 'YouTube key bodlate chaile ekhane paste kore Enter din (lekha dekha jabe na).'
    $s = Read-Host 'Na bodlale shudhu Enter chapun' -AsSecureString
    if ($s.Length -gt 0) {
        $yt = (New-Object Net.NetworkCredential('', $s)).Password.Trim()
        if ($yt -match '^[A-Za-z0-9_-]{30,60}$') { Set-Secret 'YOUTUBE_API_KEY' $yt }
        else { Write-Host 'Eta YouTube key er moto na, tai bosano hoyni.' -ForegroundColor Yellow }
    }
    Write-Host ''
    Write-Host 'HOYE GECHE. Claude ke likhun: hoyeche' -ForegroundColor Green
    Write-Host "Khub joruri: ei folder ta pendrive-e copy rakhun, kaukei deben na:" -ForegroundColor Yellow
    Write-Host "  $dir"
    if ($before -and $who -and $before -ne $who) {
        Gh-Out auth switch --hostname github.com --user $before | Out-Null
        Write-Host "GitHub CLI abar ager account-e ($before) ferano hoyeche."
    }
    try { Start-Process explorer.exe $dir } catch { }
    exit 0
} catch {
    Write-Host ''
    Write-Host "HOYNI: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
