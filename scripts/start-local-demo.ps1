$ErrorActionPreference = 'Stop'

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$stateRoot = Join-Path $repoRoot '.local-demo'
$tlsRoot = Join-Path $stateRoot 'tls'
$envPath = Join-Path $stateRoot 'demo.env'
$backendEnvPath = Join-Path $stateRoot 'demo.backend.env'
$trustStorePath = Join-Path $tlsRoot 'truststore.p12'
$trustStorePassword = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(24))

if (-not (Test-Path -LiteralPath $stateRoot)) {
    New-Item -ItemType Directory -Path $stateRoot | Out-Null
}
if (-not (Test-Path -LiteralPath $tlsRoot)) {
    New-Item -ItemType Directory -Path $tlsRoot | Out-Null
}

$keytool = (Get-Command keytool -ErrorAction Stop).Source
$docker = (Get-Command docker -ErrorAction Stop).Source
$certificates = @(
    @{ Name = 'gateway'; Dns = @('localhost', 'gateway'); Ip = @('127.0.0.1') },
    @{ Name = 'player'; Dns = @('player-service'); Ip = @() },
    @{ Name = 'collection'; Dns = @('collection-service'); Ip = @() }
)

function New-LocalCertificate($Certificate) {
    $certificateName = $Certificate['Name']
    $key = [System.Security.Cryptography.RSA]::Create(2048)
    $name = [System.Security.Cryptography.X509Certificates.X500DistinguishedName]::new("CN=$($Certificate['Dns'][0])")
    $request = [System.Security.Cryptography.X509Certificates.CertificateRequest]::new(
        $name,
        $key,
        [System.Security.Cryptography.HashAlgorithmName]::SHA256,
        [System.Security.Cryptography.RSASignaturePadding]::Pkcs1)
    $san = [System.Security.Cryptography.X509Certificates.SubjectAlternativeNameBuilder]::new()
    foreach ($dnsName in $Certificate['Dns']) { $san.AddDnsName($dnsName) }
    foreach ($ipAddress in $Certificate['Ip']) { $san.AddIpAddress([System.Net.IPAddress]::Parse($ipAddress)) }
    $request.CertificateExtensions.Add($san.Build())
    $certificate = $request.CreateSelfSigned([DateTimeOffset]::UtcNow.AddMinutes(-5), [DateTimeOffset]::UtcNow.AddDays(365))
    [IO.File]::WriteAllText((Join-Path $tlsRoot "$certificateName.pem"), $certificate.ExportCertificatePem(), [Text.UTF8Encoding]::new($false))
    [IO.File]::WriteAllText((Join-Path $tlsRoot "$certificateName.key"), $key.ExportPkcs8PrivateKeyPem(), [Text.UTF8Encoding]::new($false))
}

foreach ($certificate in $certificates) {
    $certPath = Join-Path $tlsRoot "$($certificate['Name']).pem"
    $keyPath = Join-Path $tlsRoot "$($certificate['Name']).key"
    if (-not (Test-Path -LiteralPath $certPath) -or -not (Test-Path -LiteralPath $keyPath)) {
        New-LocalCertificate $certificate
    }
}

if (-not (Test-Path -LiteralPath $trustStorePath)) {
    foreach ($certificate in $certificates) {
        & $keytool -importcert -noprompt -storetype PKCS12 -keystore $trustStorePath `
            -storepass $trustStorePassword -alias "hollow-parley-$($certificate['Name'])" `
            -file (Join-Path $tlsRoot "$($certificate['Name']).pem") | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Could not create the local trust store for $($certificate.Name)." }
    }
}
else {
    $existingBackendEnv = if (Test-Path -LiteralPath $backendEnvPath) { Get-Content -LiteralPath $backendEnvPath -Raw } else { '' }
    if ($existingBackendEnv -match '(?m)^DEV_TRUSTSTORE_PASSWORD=(.+)$') { $trustStorePassword = $Matches[1] }
    else { throw 'A local trust store exists without its matching generated password. Preserve it and restore the password from your local backup.' }
}

function Get-CertificatePin([string]$Path) {
    $certificate = [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($Path)
    return [Convert]::ToHexString([System.Security.Cryptography.SHA256]::HashData($certificate.RawData)).ToLowerInvariant()
}

function Set-EnvSetting([string]$Path, [string]$Name, [string]$Value) {
    $lines = [System.Collections.Generic.List[string]]::new()
    if (Test-Path -LiteralPath $Path) { (Get-Content -LiteralPath $Path) | ForEach-Object { $lines.Add($_) } }
    $prefix = "$Name="
    $index = -1
    for ($i = 0; $i -lt $lines.Count; $i++) { if ($lines[$i].StartsWith($prefix)) { $index = $i; break } }
    if ($index -ge 0) { $lines[$index] = "$Name=$Value" } else { $lines.Add("$Name=$Value") }
    $lines | Set-Content -LiteralPath $Path -Encoding utf8NoBOM
}

if (-not (Test-Path -LiteralPath $envPath)) {
    $values = [ordered]@{
        PLAYER_DB_NAME = 'player_db'
        PLAYER_DB_ADMIN_USER = 'player_bootstrap'
        PLAYER_DB_ADMIN_PASSWORD = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        PLAYER_DB_MIGRATION_USER = 'player_migrator'
        PLAYER_DB_MIGRATION_PASSWORD = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        PLAYER_DB_RUNTIME_USER = 'player_runtime'
        PLAYER_DB_RUNTIME_PASSWORD = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        PLAYER_OIDC_ISSUER = 'https://localhost:8444/auth/realms/hollow-parley'
        PLAYER_OIDC_JWK_SET_URI = 'https://gateway:8443/auth/realms/hollow-parley/protocol/openid-connect/certs'
        PLAYER_OIDC_AUDIENCE = 'player-service'
    }
    $values.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" } | Set-Content -LiteralPath $envPath -Encoding utf8NoBOM
}

if (-not (Test-Path -LiteralPath $backendEnvPath)) {
    $values = [ordered]@{
        COLLECTION_DB_NAME = 'collection_db'
        COLLECTION_DB_ADMIN_USER = 'collection_bootstrap'
        COLLECTION_DB_ADMIN_PASSWORD = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        COLLECTION_DB_MIGRATION_USER = 'collection_migrator'
        COLLECTION_DB_MIGRATION_PASSWORD = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        COLLECTION_DB_RUNTIME_USER = 'collection_runtime'
        COLLECTION_DB_RUNTIME_PASSWORD = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        COLLECTION_OIDC_ISSUER_ADDRESS = 'localhost:8444/auth/realms/hollow-parley'
        COLLECTION_OIDC_JWKS_ADDRESS = 'gateway:8443/auth/realms/hollow-parley/protocol/openid-connect/certs'
        COLLECTION_OIDC_AUDIENCE = 'collection-service'
        COLLECTION_OIDC_INTERNAL_AUDIENCE = 'collection-service-internal'
        KEYCLOAK_ADMIN_USERNAME = 'local-admin'
        KEYCLOAK_ADMIN_PASSWORD = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        KEYCLOAK_PUBLIC_URL = 'https://localhost:8444/auth'
        GATEWAY_BIND_ADDRESS = '127.0.0.1'
        GATEWAY_HOST_PORT = '8444'
        GATEWAY_CORS_ORIGINS = 'http://localhost:5174'
        GATEWAY_TLS_CERTIFICATE_FILE = (Join-Path $tlsRoot 'gateway.pem')
        GATEWAY_TLS_PRIVATE_KEY_FILE = (Join-Path $tlsRoot 'gateway.key')
        COLLECTION_JWKS_TLS_CERTIFICATE_SHA256 = Get-CertificatePin (Join-Path $tlsRoot 'gateway.pem')
        COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256 = Get-CertificatePin (Join-Path $tlsRoot 'player.pem')
        PLAYER_TLS_CERTIFICATE_FILE = (Join-Path $tlsRoot 'player.pem')
        PLAYER_TLS_PRIVATE_KEY_FILE = (Join-Path $tlsRoot 'player.key')
        COLLECTION_TLS_CERTIFICATE_FILE = (Join-Path $tlsRoot 'collection.pem')
        COLLECTION_TLS_PRIVATE_KEY_FILE = (Join-Path $tlsRoot 'collection.key')
        DEV_TRUSTSTORE_FILE = $trustStorePath
        DEV_TRUSTSTORE_PASSWORD = $trustStorePassword
    }
    $values.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" } | Set-Content -LiteralPath $backendEnvPath -Encoding utf8NoBOM
}

Set-EnvSetting $envPath 'PLAYER_OIDC_ISSUER' 'https://localhost:8444/auth/realms/hollow-parley'
Set-EnvSetting $backendEnvPath 'COLLECTION_OIDC_ISSUER_ADDRESS' 'localhost:8444/auth/realms/hollow-parley'
Set-EnvSetting $backendEnvPath 'KEYCLOAK_PUBLIC_URL' 'https://localhost:8444/auth'
Set-EnvSetting $backendEnvPath 'GATEWAY_HOST_PORT' '8444'
Set-EnvSetting $backendEnvPath 'GATEWAY_CORS_ORIGINS' 'http://localhost:5174'

$composeArgs = @(
    'compose', '--project-name', 'hollow-parley-demo',
    '--env-file', $envPath, '--env-file', $backendEnvPath,
    '-f', (Join-Path $repoRoot 'compose.yaml'),
    '-f', (Join-Path $repoRoot 'compose.backend.yaml')
)
$frontendEnv = @(
    'VITE_GATEWAY_URL=https://localhost:8444',
    'VITE_OIDC_AUTHORITY=https://localhost:8444/auth/realms/hollow-parley',
    'VITE_OIDC_CLIENT_ID=hollow-parley-web'
)
$frontendEnv | Set-Content -LiteralPath (Join-Path $repoRoot 'frontend/.env.local') -Encoding utf8NoBOM
Push-Location $repoRoot
try {
    & $docker @composeArgs config --quiet
    if ($LASTEXITCODE -ne 0) { throw 'Compose configuration is invalid. Review the local demo files and cert paths.' }
    & $docker @composeArgs up --build --wait --wait-timeout 240
    if ($LASTEXITCODE -ne 0) { throw 'The backend did not become healthy. Review the Compose logs before retrying.' }

    $syncWebClient = @'
set -eu
config=/tmp/hollow-parley-kcadm.config
trap 'rm -f "$config"' EXIT
/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" --config "$config" >/dev/null 2>&1
client_id=$(/opt/keycloak/bin/kcadm.sh get clients -r hollow-parley -q clientId=hollow-parley-web --fields id --format csv --config "$config" | tr -d '"\r' | tail -n 1)
test -n "$client_id"
/opt/keycloak/bin/kcadm.sh update "clients/$client_id" -r hollow-parley -s 'redirectUris=["http://localhost:5173/*","http://localhost:5174/*"]' -s 'webOrigins=["http://localhost:5173","http://localhost:5174"]' --config "$config" >/dev/null
'@
    & $docker @composeArgs exec -T keycloak /usr/bin/bash -c $syncWebClient
    if ($LASTEXITCODE -ne 0) { throw 'Could not synchronize the local Keycloak browser callback URLs.' }
}
finally { Pop-Location }

$gatewayFingerprint = Get-CertificatePin (Join-Path $tlsRoot 'gateway.pem')
Write-Host ''
Write-Host 'Backend is running at https://localhost:8444.'
Write-Host "Gateway certificate: $(Join-Path $tlsRoot 'gateway.pem')"
Write-Host "Gateway certificate SHA-256: $gatewayFingerprint"
Write-Host 'Trust this local certificate in your browser before signing in. Do not bypass the browser TLS warning.'
Write-Host 'Frontend settings were written to frontend/.env.local.'
Write-Host 'Then run: cd frontend; npm ci; npm run dev -- --port 5174'
Write-Host 'Starter grants remain disabled by default. For the disposable opt-in browser rehearsal, follow docs/demo/browser-demo.md after PR #48 is included.'
