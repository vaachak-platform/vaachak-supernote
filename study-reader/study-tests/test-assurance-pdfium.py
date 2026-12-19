#!/usr/bin/env python3
"""Offline archive-validation tests. Synthetic ELF headers are not executable PDFium."""
import hashlib
import importlib.util
import io
from pathlib import Path
import struct
import tarfile
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('pdfium', Path(__file__).resolve().parents[2] / 'tools/study-reader-pdfium.py')
pdfium = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pdfium)


class ArchiveTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name) / 'asset.tgz'
        elf = bytearray(64)
        elf[:6] = b'\x7fELF\x02\x01'
        struct.pack_into('<H', elf, 18, 183)
        self.elf = bytes(elf)

    def write(self, entries):
        with tarfile.open(self.path, 'w:gz') as archive:
            for name, data in entries:
                member = tarfile.TarInfo(name)
                member.size = len(data)
                archive.addfile(member, io.BytesIO(data))
        return hashlib.sha256(self.path.read_bytes()).hexdigest()

    def test_pins(self):
        self.assertEqual(pdfium.TAG, 'chromium/8206')
        for _, digest, _ in pdfium.ASSETS.values():
            self.assertRegex(digest, '^[0-9a-f]{64}$')

    def test_verified_bytes(self):
        digest = self.write([('lib/libpdfium.so', self.elf), ('LICENSE', b'test license')])
        lib, notices = pdfium.read_archive(self.path, digest, 183)
        self.assertEqual(lib, self.elf)
        self.assertEqual(list(notices.values()), [b'test license'])

    def test_wrong_hash_and_machine(self):
        digest = self.write([('lib/libpdfium.so', self.elf), ('LICENSE', b'test')])
        with self.assertRaises(ValueError):
            pdfium.read_archive(self.path, '0' * 64, 183)
        with self.assertRaises(ValueError):
            pdfium.read_archive(self.path, digest, 62)

    def test_duplicate_and_missing(self):
        for entries in ([('libpdfium.so', self.elf), ('other/libpdfium.so', self.elf), ('LICENSE', b'test')],
                        [('libpdfium.so', self.elf)], [('LICENSE', b'test')]):
            digest = self.write(entries)
            with self.assertRaises(ValueError):
                pdfium.read_archive(self.path, digest, 183)


if __name__ == '__main__':
    unittest.main()
