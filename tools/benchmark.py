"""Optional Python 3 experiment. Run from the built project root. No third-party modules."""
from pathlib import Path
import sqlite3
import subprocess
import tempfile
import time

jar = Path("target/seekos.jar").resolve(strict=True)
query = """
    SELECT relative_path, word, first_line FROM postings
    JOIN terms ON terms.id = term_id JOIN files ON files.id = file_id
    ORDER BY relative_path, word
"""
print("files,workers,generation_ms,index_ms,postings")
with tempfile.TemporaryDirectory(prefix="seekos-bench-") as directory:
    temp = Path(directory)
    for count in (100, 1000, 5000):
        source = temp / str(count)
        source.mkdir()
        start = time.perf_counter()
        for i in range(count):
            (source / f"file{i}.txt").write_text(
                f"binary search graph item{i}\npriorityqueue graph group{i % 20}\n", encoding="utf-8")
        generation = (time.perf_counter() - start) * 1000
        expected = None
        for workers in (1, 2, 4):
            db = temp / f"{count}-{workers}.sqlite"
            cmd = ["java", "-jar", str(jar), "index", str(source), "--db", str(db),
                   "--threads", str(workers), "--queue-size", "64"]
            start = time.perf_counter()
            subprocess.run(cmd, check=True, stdout=subprocess.PIPE)
            elapsed = (time.perf_counter() - start) * 1000
            con = sqlite3.connect(db.as_uri() + "?mode=ro", uri=True)
            try:
                rows = con.execute(query).fetchall()
                if len(rows) != 6 * count or (expected is not None and rows != expected):
                    raise RuntimeError("Different postings or incomplete index")
                expected = rows
            finally:
                con.close()
            print(f"{count},{workers},{generation:.1f},{elapsed:.1f},{len(rows)}", flush=True)
