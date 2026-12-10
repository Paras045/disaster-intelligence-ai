$excludeDirs = @('.git', 'node_modules', '.venv', 'target', 'dist', '__pycache__', '.pytest_cache', '.mvn')
$excludeExts = @('.nc', '.png', '.jpg', '.jpeg', '.gif', '.ico', '.svg', '.woff', '.woff2', '.ttf', '.eot', '.map', '.class', '.jar', '.war', '.ear', '.zip', '.gz', '.tar', '.tgz', '.7z', '.rar', '.pkl', '.bz2', '.gzip', '.lzma', '.xz', '.npy', '.npz', '.lib', '.pyd', '.so', '.dll', '.exe')

Get-ChildItem -Recurse -File -ErrorAction SilentlyContinue | Where-Object { 
    $dirName = $_.Directory.Name
    $ext = $_.Extension.ToLower()
    ($excludeDirs -notcontains $dirName) -and ($excludeExts -notcontains $ext)
} | ForEach-Object { 
    try { 
        $bytes = [System.IO.File]::ReadAllBytes($_.FullName)
        $nullCount = ($bytes | Where-Object { $_ -eq 0 }).Count
        if ($nullCount -gt 0) { 
            Write-Host "$($_.FullName): $nullCount NUL bytes"
        } 
    } catch { } 
}