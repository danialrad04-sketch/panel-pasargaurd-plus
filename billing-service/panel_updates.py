"""Small file-based interface between the admin and the host updater."""
import json
import os
import stat
from pathlib import Path
from tempfile import NamedTemporaryFile

UPDATE_DIR = Path("/panel-updates")


def read_record(path):
    try:
        fd = os.open(path, os.O_RDONLY | os.O_NONBLOCK | os.O_NOFOLLOW)
        with os.fdopen(fd, "rb") as stream:
            if not stat.S_ISREG(os.fstat(stream.fileno()).st_mode):
                return {}
            data = json.loads(stream.read(4096))
            return data if isinstance(data, dict) else {}
    except (OSError, ValueError):
        return {}


def write_record(path, data, mode=0o600):
    with NamedTemporaryFile(dir=path.parent, delete=False) as stream:
        temporary = Path(stream.name)
        try:
            stream.write(json.dumps(data).encode())
            stream.flush()
            os.fchmod(stream.fileno(), mode)
            os.replace(temporary, path)
        finally:
            temporary.unlink(missing_ok=True)
