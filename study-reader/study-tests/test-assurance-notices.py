import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import urllib.error
import ssl

spec = importlib.util.spec_from_file_location('notices', Path(__file__).with_name('assurance-notices.py'))
n = importlib.util.module_from_spec(spec)
spec.loader.exec_module(n)


class NoticeTests(unittest.TestCase):
    def setUp(self):
        self.pins = json.loads(Path(__file__).with_name('assurance-notice-pins.json').read_text())
        self.actual = {'packages': [{k: v for k, v in row.items() if k != 'files'} for row in self.pins]}
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.target = Path(self.temp.name) / 'notices.zip'

    def test_exact_inventory(self):
        self.assertEqual(len(self.pins), 8)
        self.assertEqual(sum(any(f['kind'] == 'license' for f in p['files']) for p in self.pins), 5)
        for p in self.pins:
            for f in p['files']:
                self.assertRegex(f['blob_sha'], '^[0-9a-f]{40}$')

    def test_collection_and_review_status(self):
        data = b'fixture license\n'
        for p in self.pins:
            for f in p['files']:
                f['blob_sha'] = n.git_blob(data)
        report = n.collect(self.pins, self.actual, self.target, lambda url: data)
        self.assertEqual(len(report['packages']), 8)
        self.assertTrue(all('review-required' in p['status'] for p in report['packages']))

    def test_recover_only_transport_failure(self):
        def status(code):
            return urllib.error.HTTPError("https://example.invalid",code,"unavailable",{},None)
        with patch.object(n,"download",side_effect=status(503)):
            result=n.collect(self.pins,self.actual,self.target)
            self.assertEqual(14,sum(len(p["files"]) for p in result["packages"]))
            with self.assertRaises(ValueError):
                n.pinned_fallback("unused","jni@0.22.4/LICENSE-MIT","0"*40)
            with patch.object(n,"CACHE_HASH","0"*64), self.assertRaises(ValueError):
                n.pinned_fallback("unused","jni@0.22.4/LICENSE-MIT","0"*40)
        for error in [status(404),status(403),urllib.error.URLError(ssl.SSLError("TLS"))]:
            with patch.object(n,"download",side_effect=error), self.assertRaises(OSError):
                n.collect(self.pins,self.actual,self.target)
        with patch.object(n,"download",return_value=b"invalid"), self.assertRaises(ValueError):
            n.collect(self.pins,self.actual,self.target)

    def test_reject_bad_bytes_and_drift(self):
        with self.assertRaises(ValueError):
            n.collect(self.pins, self.actual, self.target, lambda url: b'wrong')
        self.actual['packages'][0]['source_commit'] = '0' * 40
        with self.assertRaises(ValueError):
            n.collect(self.pins, self.actual, self.target, lambda url: b'wrong')


if __name__ == '__main__':
    unittest.main()
