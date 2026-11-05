[CmdletBinding()]
param([string]$JdkHome)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

function Test-Jdk21([string]$Directory) {
    if (-not $Directory -or -not (Test-Path -LiteralPath $Directory -PathType Container)) { return $false }
    $release = Join-Path $Directory 'release'
    if (-not (Test-Path -LiteralPath $release -PathType Leaf)) { return $false }
    if (-not (Test-Path -LiteralPath (Join-Path $Directory 'bin\java.exe') -PathType Leaf)) { return $false }
    if (-not (Test-Path -LiteralPath (Join-Path $Directory 'bin\javac.exe') -PathType Leaf)) { return $false }
    return [bool]([IO.File]::ReadAllText($release) -match '(?m)^JAVA_VERSION="21(?:\.|\+|"|-)')
}

try {
    $project = $PSScriptRoot
    $hasBuild = (Test-Path -LiteralPath (Join-Path $project 'build.gradle')) -or
                (Test-Path -LiteralPath (Join-Path $project 'build.gradle.kts'))
    if (-not $hasBuild -or -not (Test-Path -LiteralPath (Join-Path $project 'gradlew.bat'))) {
        throw 'Extract these files into the EXISTING project root (beside build.gradle and gradlew.bat), then run again.'
    }

    if ($JdkHome) {
        if (-not (Test-Jdk21 $JdkHome)) { throw 'The -JdkHome directory must contain a full JDK 21 (bin\java.exe and bin\javac.exe).' }
        $selectedJdk = (Resolve-Path -LiteralPath $JdkHome).Path
    } else {
        $candidates = @()
        if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
        foreach ($base in @($env:ProgramFiles, ${env:ProgramFiles(x86)})) {
            if (-not $base) { continue }
            foreach ($vendor in @('Eclipse Adoptium', 'Java', 'Microsoft', 'Amazon Corretto', 'Zulu', 'BellSoft', 'Semeru')) {
                $vendorDir = Join-Path $base $vendor
                if (Test-Path -LiteralPath $vendorDir) {
                    $candidates += @(Get-ChildItem -LiteralPath $vendorDir -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | ForEach-Object { $_.FullName })
                }
            }
        }
        if ($env:USERPROFILE) {
            foreach ($relative in @('.jdks', '.gradle\jdks', 'scoop\apps\temurin21-jdk', 'scoop\apps\openjdk21')) {
                $jdkDir = Join-Path $env:USERPROFILE $relative
                if (Test-Path -LiteralPath $jdkDir) {
                    $candidates += @(Get-ChildItem -LiteralPath $jdkDir -Directory -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName })
                }
            }
        }
        $selectedJdk = $null
        foreach ($candidate in $candidates) {
            if (Test-Jdk21 $candidate) { $selectedJdk = (Resolve-Path -LiteralPath $candidate).Path; break }
        }
        if (-not $selectedJdk) {
            throw 'JDK 21 not found. Install JDK 21 or run: FIX_GRADLE_JAVA21.cmd -JdkHome "C:\path\to\jdk-21"'
        }
    }

    # Back up configuration before editing it. Nothing in src is changed.
    $backup = Join-Path $project ('java21-fix-backup\' + [DateTime]::Now.ToString('yyyyMMdd-HHmmss-fff'))
    [IO.Directory]::CreateDirectory($backup) | Out-Null
    $properties = Join-Path $project 'gradle.properties'
    $criteria = Join-Path $project 'gradle\gradle-daemon-jvm.properties'
    $ideaGradle = Join-Path $project '.idea\gradle.xml'
    foreach ($relative in @('gradle.properties', 'gradle\gradle-daemon-jvm.properties', '.idea\gradle.xml')) {
        $original = Join-Path $project $relative
        if (Test-Path -LiteralPath $original -PathType Leaf) {
            $destination = Join-Path $backup $relative
            [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($destination)) | Out-Null
            Copy-Item -LiteralPath $original -Destination $destination
        }
    }

    $utf8 = New-Object System.Text.UTF8Encoding($false)
    $propertyLines = @()
    if (Test-Path -LiteralPath $properties) { $propertyLines = [IO.File]::ReadAllLines($properties) }
    $kept = New-Object 'System.Collections.Generic.List[string]'
    $skipContinuation = $false
    foreach ($line in $propertyLines) {
        if ($skipContinuation -or $line -match '^\s*org\.gradle\.java\.home\s*(?:[=:]|\s)') {
            $trailingSlashes = [regex]::Match($line, '\\+$').Length
            $skipContinuation = ($trailingSlashes % 2) -eq 1
            continue
        }
        $kept.Add($line)
    }
    $javaPath = $selectedJdk.Replace('\', '/').Replace(':', '\:')
    $kept.Add('org.gradle.java.home=' + $javaPath)
    [IO.File]::WriteAllLines($properties, $kept.ToArray(), $utf8)
    [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($criteria)) | Out-Null
    [IO.File]::WriteAllText($criteria, "# Gradle daemon requires an installed JDK 21.`r`ntoolchainVersion=21`r`n", $utf8)

    # Remove stale IDE selection; re-opening lets IDEA use org.gradle.java.home.
    if (Test-Path -LiteralPath $ideaGradle) {
        $xml = New-Object System.Xml.XmlDocument
        $xml.PreserveWhitespace = $true
        $xml.Load($ideaGradle)
        foreach ($node in @($xml.SelectNodes('//GradleProjectSettings/option[@name="gradleJvm"]'))) {
            $node.ParentNode.RemoveChild($node) | Out-Null
        }
        $xml.Save($ideaGradle)
    }

    $env:JAVA_HOME = $selectedJdk
    $env:PATH = (Join-Path $selectedJdk 'bin') + ';' + $env:PATH
    Write-Host "Configured JDK: $selectedJdk"
    Write-Host "Configuration backup: $backup"
    Write-Host 'Checking Gradle wrapper with Java 21...'
    Push-Location $project
    try {
        & (Join-Path $project 'gradlew.bat') --version
        $wrapperResult = $LASTEXITCODE
    } finally { Pop-Location }
    if ($wrapperResult -ne 0) {
        throw 'Configuration saved, but the Gradle wrapper check failed. Review its output above (a first download requires Internet).'
    }
    Write-Host 'SUCCESS: Close and reopen the project in IntelliJ, then Reload All Gradle Projects.'
    Write-Host 'If IDEA still selects Java 25, set Settings > Build Tools > Gradle > Gradle JVM to the JDK 21 path shown above.'
    exit 0
} catch {
    Write-Host ('ERROR: ' + $_.Exception.Message) -ForegroundColor Red
    exit 1
}
