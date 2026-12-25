"""Loopback integration checks with arbitrary bytes, no audio files required."""

from http.client import HTTPConnection
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread
import unittest

from library_api import make_server


class LibraryTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name, "输入")
        self.file = self.root / "测试专辑" / "01 #测试.MP3"
        self.file.parent.mkdir(parents=True)
        self.file.write_bytes(b"0123456789")
        self.outside = Path(temp.name, "other", "test.flac")
        self.outside.parent.mkdir()
        self.outside.write_bytes(b"excluded")
        (self.root / "skip.txt").write_bytes(b"skip")
        (self.root / "link.wav").symlink_to(self.outside)
        (self.root / "linked").symlink_to(self.outside.parent)
        self.server = make_server(self.root, 0)
        self.addCleanup(self.server.server_close)
        Thread(target=self.server.serve_forever, args=(0.01,), daemon=True).start()
        self.addCleanup(self.server.shutdown)
        self.url = json.loads(self.request("/tracks")[2])["tracks"][0]["url"]

    def request(self, path, method="GET", byte_range=None):
        conn = HTTPConnection(*self.server.server_address, timeout=3)
        try:
            conn.request(method, path, headers={"Range": byte_range} if byte_range else {})
            res = conn.getresponse()
            return res.status, res.headers, res.read()
        finally:
            conn.close()

    def test_catalog_and_access(self):
        self.assertEqual(self.server.server_address[0], "127.0.0.1")
        self.assertEqual(json.loads(self.request("/tracks")[2]), {
            "tracks": [{"title": "01 #测试", "album": "测试专辑", "url": self.url}]})
        self.assertEqual(self.request("/audio/../other/test.flac")[0], 404)
        self.server.files = None
        self.assertEqual(self.request(self.url)[2], b"0123456789")
        self.file.unlink()
        self.file.symlink_to(self.outside)
        self.assertEqual(self.request(self.url)[0], 404)
        self.assertEqual(json.loads(self.request("/tracks")[2]), {"tracks": []})

    def test_head_and_seek(self):
        code, headers, body = self.request(self.url, "HEAD")
        self.assertEqual((code, headers["Content-Length"], headers["Accept-Ranges"], body),
                         (200, "10", "bytes", b""))
        for value, span, content in [("1-3", "1-3", b"123"), ("6-", "6-9", b"6789"),
                                     ("8-16", "8-9", b"89"), ("-3", "7-9", b"789")]:
            code, headers, body = self.request(self.url, byte_range="bytes=" + value)
            self.assertEqual((code, headers["Content-Range"], body),
                             (206, f"bytes {span}/10", content))
        for value in ["10-", "8-5", "-0", "-", "a", "0-4,8-9"]:
            code, headers, body = self.request(self.url, byte_range="bytes=" + value)
            self.assertEqual((code, headers["Content-Range"], body), (416, "bytes */10", b""))


if __name__ == "__main__":
    unittest.main()
