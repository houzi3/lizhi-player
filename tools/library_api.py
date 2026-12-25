"""Serve a user-selected music directory to 南京李志 over an adb reverse tunnel."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


TYPES = {".mp3": "audio/mpeg", ".m4a": "audio/mp4", ".flac": "audio/flac",
         ".wav": "audio/wav", ".ogg": "audio/ogg", ".opus": "audio/ogg", ".aac": "audio/aac"}


def make_server(directory, port=8787):
    root = Path(directory).resolve(strict=True)
    if not root.is_dir():
        raise NotADirectoryError(root)

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            path = self.path.partition("?")[0]
            if path == "/tracks":
                self.catalog()
                return
            if self.server.files is None:
                self.index()  # The app may still have its catalogue after a restart.
            file = self.server.files.get(path)
            if not file or file.resolve() != file or not file.is_file():
                self.send_error(404)
                return
            try:
                stream = file.open("rb")
            except OSError:
                self.send_error(404)
                return
            with stream:
                self.audio(stream, TYPES[file.suffix.lower()])

        do_HEAD = do_GET

        def index(self):
            files, tracks = {}, []
            for parent, dirs, names in os.walk(root, followlinks=False):
                dirs.sort()
                for name in sorted(names):
                    file = Path(parent, name)
                    if file.suffix.lower() not in TYPES or file.is_symlink() or not file.is_file():
                        continue
                    key = hashlib.sha256(os.fsencode(file.relative_to(root))).hexdigest()
                    url = "/audio/" + key
                    files[url] = file
                    tracks.append({"title": file.stem, "album": file.parent.name, "url": url})
            self.server.files = files
            return tracks

        def catalog(self):
            tracks = self.index()
            data = json.dumps({"tracks": tracks}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            if self.command == "GET":
                self.wfile.write(data)

        def audio(self, stream, mime):
            size = os.fstat(stream.fileno()).st_size
            start, end = 0, size - 1
            requested = self.headers.get("Range")
            if requested is not None:
                match = re.fullmatch(r"bytes=([0-9]{0,20})-([0-9]{0,20})", requested)
                first, last = match.groups() if match else ("", "")
                if first:
                    start = int(first)
                    if last:
                        end = min(int(last), end)
                else:
                    start = max(0, size - int(last or 0))
                if start > end:
                    self.send_response(416)
                    self.send_header("Content-Range", f"bytes */{size}")
                    self.end_headers()
                    return
            self.send_response(206 if requested else 200)
            if requested:
                self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Type", mime)
            remaining = end - start + 1
            self.send_header("Content-Length", str(remaining))
            self.end_headers()
            if self.command == "HEAD":
                return
            stream.seek(start)
            try:
                while remaining:
                    chunk = stream.read(min(remaining, 65536))
                    if not chunk:
                        break
                    self.wfile.write(chunk)
                    remaining -= len(chunk)
            except (BrokenPipeError, ConnectionResetError):
                pass  # Seeking cancels the previous stream.

    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    server.files = None
    return server


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    with make_server(parser.parse_args().directory) as server:
        print("http://127.0.0.1:8787/tracks", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
