#!/usr/bin/env python3
"""Host-side fault injection for AP11 reader load-failure audit.

Watches the XCUITest stdout log for explicit markers. The tests only drive UI;
this helper swaps the generated book bytes while the app is already in library,
restores the the exact bytes for the retry, and does the same once more for the
"back to library" branch. Product code is not touched.
"""
import hashlib
import shutil
import sys
import time
from pathlib import Path

log_path = Path(sys.argv[1])
book_path = Path(sys.argv[2])
backup_path = Path(sys.argv[3])
log_path.touch(exist_ok=True)

sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
backup_path.unlink(missing_ok=True)
shutil.copy2(book_path, backup_path)
original_sha = sha(backup_path)
print(f"WATCH_START book={book_path} sha={original_sha}", flush=True)
broken = b"this is not a musicxml file\n"
corruptions = 0
restores = 0
deadline = time.time() + 420
with log_path.open("r", encoding="utf-8", errors="replace") as f:
    while time.time() < deadline:
        line = f.readline()
        if not line:
            time.sleep(0.1)
            continue
        line = line.strip()
        if line == "R227 MARKER CORRUPT_BOOK" or line == "R227 MARKER CORRUPT_BOOK_AGAIN":
            # The test has explicitly announced the file swap point.
            book_path.write_bytes(broken)
            corruptions += 1
            print(f"CORRUPT {corruptions} at {time.strftime('%H:%M:%S')} bytes={book_path.stat().st_size} sha={sha(book_path)}", flush=True)
        elif line == "R227 MARKER RESTORE_BOOK" or line == "R227 MARKER RESTORE_BOOK_AGAIN":
            book_path.write_bytes(backup_path.read_bytes())
            restores += 1
            print(f"RESTORE {restores} at {time.strftime('%H:%M:%S')} bytes={book_path.stat().st_size} sha={sha(book_path)}", flush=True)
        elif line == "R227 AP11 FAILURE DONE":
            break
if restores != corruptions:
    # Make sure the fixture is never left broken even if a test aborted.
    print(f"CLEANUP corruptions={corruptions} restores={restores}", flush=True)
    book_path.write_bytes(backup_path.read_bytes())
print(f"WATCH_END corruptions={corruptions} restores={restores} original_sha={original_sha} final_sha={sha(book_path)}", flush=True)
sys.exit(0 if corruptions == 2 and restores == 2 and sha(book_path) == original_sha else 1)
