"""Exercise the CI lint policy using temporary XML fixtures."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from ci import verify_lint


class LintPolicy(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.directory = Path(tmp.name)
        self.files = [self.directory / f"lint-results-{variant}.xml"
                      for variant in ("debug", "internalRc", "release")]
        for path in self.files:
            path.write_text('<issues format="6"/>')

    def test_all_clean(self):
        verify_lint(self.directory)

    def test_each_report_required(self):
        for path in self.files:
            with self.subTest(report=path.name), self.assertRaises(SystemExit):
                path.unlink()
                verify_lint(self.directory)
            path.write_text("<issues/>")

    def test_reject_findings_and_invalid_xml(self):
        for xml in ('<issues><issue severity="Warning"/></issues>',
                    '<issues><issue severity="Error"/></issues>', "<issues", "<unexpected/>"):
            with self.subTest(xml=xml), self.assertRaises(SystemExit):
                self.files[1].write_text(xml)
                verify_lint(self.directory)


if __name__ == "__main__":
    unittest.main()
