param([string]$File, [string]$Version, [string]$Upgrade)
$ErrorActionPreference = 'Stop'
if ($File.EndsWith('.msi')) {
    $installer = New-Object -ComObject WindowsInstaller.Installer
    $db = $installer.OpenDatabase($File, 0)
    function Read-MsiProperty([string]$PropertyName) {
        $view = $db.OpenView("SELECT ``Value`` FROM ``Property`` WHERE ``Property``='$PropertyName'")
        [void]$view.Execute()
        $row = $view.Fetch()
        if (!$row) { throw "Missing MSI field $PropertyName" }
        return $row.StringData(1)
    }
    if ((Read-MsiProperty 'ProductName') -ne 'SeekOS' -or
        (Read-MsiProperty 'ProductVersion') -ne $Version -or
        [guid](Read-MsiProperty 'UpgradeCode') -ne [guid]$Upgrade) {
        throw 'Incorrect MSI metadata'
    }
    $shortcuts = $db.OpenView("SELECT * FROM ``Shortcut``")
    $shortcuts.Execute()
    if (!$shortcuts.Fetch()) { throw 'Missing MSI shortcut' }
} else {
    $bytes = [IO.File]::ReadAllBytes($File)
    $pe = [BitConverter]::ToInt32($bytes, 60)
    if ([BitConverter]::ToUInt32($bytes, $pe) -ne 0x4550) { throw 'Invalid PE file' }
    $meta = [Diagnostics.FileVersionInfo]::GetVersionInfo($File)
    $productName = if ($Upgrade) { 'SeekOS Installer' } else { 'SeekOS' }
    if ($meta.ProductName -ne $productName -or !$meta.ProductVersion.StartsWith($Version)) {
        throw 'Incorrect Windows product metadata'
    }
    if (!$Upgrade) {
        if ([BitConverter]::ToUInt16($bytes, $pe + 4) -ne 0x8664) { throw 'Expected x64 launcher' }
        if ([BitConverter]::ToUInt16($bytes, $pe + 92) -ne 2) { throw 'Expected GUI subsystem' }
        Add-Type -AssemblyName System.Drawing
        $icon = [Drawing.Icon]::ExtractAssociatedIcon($File)
        if (!$icon) { throw 'Missing executable icon' }
        $icon.Dispose()
    }
}
