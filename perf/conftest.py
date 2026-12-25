import sys
from pathlib import Path

# 让 `python -m pytest perf/tests` 能直接导入 perflib
sys.path.insert(0, str(Path(__file__).resolve().parent))
