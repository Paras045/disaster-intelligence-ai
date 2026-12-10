import subprocess
import sys
import os

def test_text_files_clean():
    """Test that all tracked text files are clean (no NUL bytes, valid UTF-8, no BOM)."""
    # Run the check script
    script_path = os.path.join(os.path.dirname(__file__), "..", "..", "scripts", "check_text_files.py")
    result = subprocess.run(
        [sys.executable, script_path],
        capture_output=True,
        text=True,
        cwd=os.path.join(os.path.dirname(__file__), "..", "..")
    )
    assert result.returncode == 0, f"Text file check failed:\n{result.stdout}\n{result.stderr}"