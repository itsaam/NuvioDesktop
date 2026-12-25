param([Parameter(Mandatory)][string]$Msi)

$ErrorActionPreference = 'Stop'
$vendors = 'Nuvio Media', 'itsaam'
$registries = $vendors | ForEach-Object { "HKLM:\SOFTWARE\$_\Nuvio" }
if ($env:RUNNER_ENVIRONMENT -ne 'github-hosted' -or ($registries | Where-Object { Test-Path -LiteralPath $_ })) {
    throw 'This test requires a clean GitHub-hosted Windows runner.'
}

$root = Join-Path $env:RUNNER_TEMP "MSI test $([guid]::NewGuid())"
$inputDir = New-Item -ItemType Directory -Path "$root\input"
$cleanup = 'RM_RF48431AECBD69377EA800D62616352F20'
$upgradeCode = '395990ee-9b8a-3548-922c-e7a23a495b8d'

function Invoke-Installer($Operation, $Package, $Name, $Destination = '', $Expected = 0) {
    $log = "$root\$Name.log"
    $arguments = @($Operation, "`"$Package`"", '/qn', '/norestart', '/l*v', "`"$log`"")
    if ($Destination) { $arguments += "INSTALLDIR=`"$Destination`"" }
    $process = Start-Process msiexec.exe -ArgumentList $arguments -PassThru -Wait
    if ($process.ExitCode -ne $Expected) {
        Get-Content -LiteralPath $log -Tail 100
        throw "$Name returned $($process.ExitCode), expected $Expected"
    }
    Write-Host "$Name returned the expected exit code $Expected"
}

function Assert-Preserved($Files) {
    foreach ($file in $Files) {
        if ([IO.File]::ReadAllText($file) -cne 'keep') { throw "Changed unrelated file $file" }
    }
}

function Test-BlockedUpgrade($Vendor, $Version, $Destination) {
    $key = [Microsoft.Win32.Registry]::LocalMachine.OpenSubKey(
        "SOFTWARE\$Vendor\Nuvio\$Version",
        [Microsoft.Win32.RegistryKeyPermissionCheck]::ReadWriteSubTree,
        [Security.AccessControl.RegistryRights]'ReadKey, ChangePermissions'
    )
    if (!$key) { throw "Missing legacy registry key for $Vendor $Version" }
    try {
        $acl = $key.GetAccessControl()
        $original = $acl.GetSecurityDescriptorBinaryForm()
        $everyone = [Security.Principal.SecurityIdentifier]::new('S-1-1-0')
        $acl.AddAccessRule([Security.AccessControl.RegistryAccessRule]::new($everyone, 'SetValue', 'Deny'))
        $key.SetAccessControl($acl)
        try {
            Invoke-Installer /i $Msi "blocked-$Vendor-$Version" $Destination 1603
            if (!(Select-String -LiteralPath "$root\blocked-$Vendor-$Version.log" -SimpleMatch 'Setup stopped to protect your files' -Quiet)) {
                throw 'Upgrade failed without reporting the cleanup guard error'
            }
        } finally {
            $acl.SetSecurityDescriptorBinaryForm($original, [Security.AccessControl.AccessControlSections]::Access)
            $key.SetAccessControl($acl)
        }
    } finally {
        $key.Dispose()
    }
}

& jar --create --file "$inputDir\legacy.jar" -C $PSScriptRoot upgrade.cpp
if ($LASTEXITCODE) { throw 'Could not create fixture JAR' }

foreach ($vendor in $vendors) {
    $case = New-Item -ItemType Directory -Path "$root\$vendor"
    $target = "$case\Program Files\Nuvio"

    foreach ($version in '1.1.1', '1.1.44') {
        & jpackage --type msi --input $inputDir.FullName --dest $case --name Nuvio --vendor $vendor `
            --app-version $version --main-jar legacy.jar --main-class Legacy --add-modules java.base `
            --win-upgrade-uuid $upgradeCode --win-dir-chooser
        if ($LASTEXITCODE) { throw "Could not create legacy $vendor $version fixture" }

        $previous = if ($version -eq '1.1.1') { $target } else { "$case\Software" }
        Invoke-Installer /i "$case\Nuvio-$version.msi" "install-$vendor-$version" $previous
        $saved = Get-ItemPropertyValue -LiteralPath "HKLM:\SOFTWARE\$vendor\Nuvio\$version" -Name $cleanup
        if ($saved.TrimEnd('\') -ne $previous -or !(Test-Path "$previous\app\legacy.jar")) {
            throw 'Legacy installer did not register the expected recursive cleanup path'
        }

        $outside = New-Item -ItemType Directory -Path "$case\outside-$version"
        New-Item -ItemType Junction -Path "$previous\link-$version" -Target $outside.FullName | Out-Null
        $steamLog = "$previous\logs\appinfo_log.txt"
        $files = @("$previous\unrelated.txt", $steamLog, "$previous\steamapps\game.bin", "$outside\save.dat")
        foreach ($file in $files) {
            [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($file)) | Out-Null
            [IO.File]::WriteAllText($file, 'keep')
        }

        Invoke-Installer /i $Msi "reject-$vendor-$version" "$case\Software" 1603
        Assert-Preserved $files
        if (!(Test-Path "$previous\app\legacy.jar")) { throw 'Rejected upgrade removed the old installation' }

        Test-BlockedUpgrade $vendor $version $target
        Assert-Preserved $files
        if (!(Test-Path "$previous\app\legacy.jar")) { throw 'Failed guard removed the old installation' }

        $lock = [IO.File]::Open($steamLog, 'Open', 'Read', 'None')
        try {
            Invoke-Installer /i $Msi "upgrade-$vendor-$version" $target
        } finally {
            $lock.Dispose()
        }
        Assert-Preserved $files
        $registered = $registries | Where-Object { Test-Path -LiteralPath $_ } | ForEach-Object { Get-ChildItem -LiteralPath $_ }
        if ($registered | Where-Object { $_.Property -contains $cleanup }) {
            throw 'Upgrade left a recursive cleanup path registered'
        }
        if ((Test-Path "$previous\app\legacy.jar") -or !(Test-Path "$target\Nuvio.exe")) {
            throw 'Upgrade did not replace the previous application'
        }
        $extra = "$target\app\unrelated.txt"
        [IO.File]::WriteAllText($extra, 'keep')
        Invoke-Installer /x $Msi "remove-$vendor-$version"
        Assert-Preserved ($files + $extra)
        if (Test-Path "$target\Nuvio.exe") { throw 'Uninstall left the application installed' }
        Write-Host "Upgrade and uninstall from $vendor $version preserved all unrelated files"
    }
}
