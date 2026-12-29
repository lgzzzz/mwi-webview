#!/usr/bin/env python3
"""Create the log token config once, without printing any token values.

Usage: python3 mint_config.py /home/lgz/mwi-update/mwi-log-config.json

If the file already exists it is left untouched (only re-chmod'ed to 0600).
"""
from __future__ import annotations

import json
import os
import secrets
import sys
import tempfile


def main(argv):
    if len(argv) != 2:
        print("usage: mint_config.py <config-path>", file=sys.stderr)
        return 2
    path = os.path.abspath(argv[1])
    directory = os.path.dirname(path)
    os.makedirs(directory, exist_ok=True)
    if os.path.lexists(path):
        if os.path.islink(path) or not os.path.isfile(path):
            print("ERROR: token config path is not a regular file", file=sys.stderr)
            return 1
        try:
            os.chmod(path, 0o600)
        except OSError:
            pass
        print("exists: " + path)
        return 0

    data = {
        "ingestToken": secrets.token_urlsafe(32),
        "viewToken": secrets.token_urlsafe(32),
    }
    fd, tmp = tempfile.mkstemp(prefix=".mwi-log-config.", dir=directory)
    try:
        os.fchmod(fd, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as handle:
            json.dump(data, handle, ensure_ascii=True, separators=(",", ":"))
            handle.write("\n")
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(tmp, path)
        os.chmod(path, 0o600)
        tmp = ""
    finally:
        if tmp:
            try:
                os.unlink(tmp)
            except OSError:
                pass
    print("created: " + path)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
