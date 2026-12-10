#!/usr/bin/env python3
"""Check tracked text files for NUL bytes and invalid UTF-8."""

import os
import subprocess
import sys

EXCLUDE_DIRS = {'.git', 'node_modules', '.venv', 'target', 'dist', '__pycache__', '.pytest_cache', '.mvn', 'scripts'}
EXCLUDE_EXTS = {'.nc', '.png', '.jpg', '.jpeg', '.gif', '.ico', '.svg', '.woff', '.woff2', '.ttf', '.eot', '.map', '.class', '.jar', '.war', '.ear', '.zip', '.gz', '.tar', '.tgz', '.7z', '.rar', '.pkl', '.bz2', '.gzip', '.lzma', '.xz', '.npy', '.npz', '.lib', '.pyd', '.so', '.dll', '.exe', '.joblib', '.pyd', '.whl'}
INCLUDE_EXTS = {'.py', '.jsx', '.js', '.java', '.sql', '.md', '.json', '.yml', '.yaml', '.xml', '.properties', '.txt', '.gradle', '.gradle.kts', '.toml', '.ini', '.cfg', '.conf', '.sh', '.bat', '.cmd', '.ps1', '.css', '.scss', '.html', '.vue', '.ts', '.tsx'}

def get_tracked_files():
    """Get list of files tracked by git."""
    try:
        result = subprocess.run(
            ['git', '-c', 'safe.directory=D:/disaster-intelligence-ai', 'ls-files'],
            capture_output=True, text=True, check=True, cwd='D:/disaster-intelligence-ai'
        )
        return result.stdout.strip().split('\n')
    except subprocess.CalledProcessError as e:
        print(f"Git error: {e.stderr}", file=sys.stderr)
        return []

def is_binary_file(filepath, blocksize=512):
    """Check if file is binary by looking for NUL bytes in first block."""
    try:
        with open(filepath, 'rb') as f:
            chunk = f.read(blocksize)
            return b'\x00' in chunk
    except Exception:
        return True

def check_file(filepath):
    """Check a file for NUL bytes and UTF-8 validity."""
    errors = []
    try:
        with open(filepath, 'rb') as f:
            content = f.read()
        
        # Check for NUL bytes
        nul_count = content.count(b'\x00')
        if nul_count > 0:
            errors.append(f"{filepath}: contains {nul_count} NUL byte(s)")
        
        # Check UTF-8 validity
        try:
            content.decode('utf-8')
        except UnicodeDecodeError as e:
            errors.append(f"{filepath}: invalid UTF-8 - {e}")
        
        # Check for BOM
        if content.startswith(b'\xef\xbb\xbf'):
            errors.append(f"{filepath}: has UTF-8 BOM")
            
    except Exception as e:
        errors.append(f"{filepath}: cannot read - {e}")
    
    return errors

def main():
    # Get tracked files
    tracked = get_tracked_files()
    if not tracked or tracked == ['']:
        print("No tracked files found")
        return 1
    
    all_errors = []
    for rel_path in tracked:
        if not rel_path:
            continue
        abs_path = os.path.join('D:/disaster-intelligence-ai', rel_path)
        if not os.path.exists(abs_path):
            continue
        
        # Skip directories
        if os.path.isdir(abs_path):
            continue
            
        # Skip excluded directories
        parts = rel_path.split('/')
        if any(part in EXCLUDE_DIRS for part in parts):
            continue
        
        # Check extension
        ext = os.path.splitext(rel_path)[1].lower()
        if ext in EXCLUDE_EXTS:
            continue
            
        # Only check text files (has known text extension or no extension but small)
        if ext not in INCLUDE_EXTS:
            # Check if it's likely a text file
            if not is_binary_file(abs_path):
                pass  # Check it anyway
            else:
                continue
        
        errors = check_file(abs_path)
        all_errors.extend(errors)
    
    if all_errors:
        print("TEXT FILE CHECK FAILED:")
        for err in all_errors:
            print(f"  {err}")
        return 1
    else:
        print("All tracked text files are clean (no NUL bytes, valid UTF-8, no BOM)")
        return 0

if __name__ == '__main__':
    sys.exit(main())