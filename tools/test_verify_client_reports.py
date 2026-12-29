"""Paired reports with matching XML and JSON, including internally contradictory verdicts."""
import importlib.util
import json
import os
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET


path = os.environ.get("HQA_VERIFIER", Path(__file__).with_name("verify-client-reports.py"))
spec = importlib.util.spec_from_file_location("verifier", path)
verifier = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verifier)


class EvidenceTest(unittest.TestCase):
    def evidence(self, state="passed", required=True, code=0, name="run[row.2]", fatal=None, classname="mod:Suite",
                 test_id="mod:Suite.run[row.2]", failure=None):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        directory = Path(tmp.name).resolve()
        junit = directory / "TEST-horizonqa.xml"
        status = directory / "horizonqa-result.json"
        case = dict(id=test_id, classname=classname, name=name, status=state, required=required,
                    ticks=1, timeSeconds=0.05)
        if failure is not None:
            case["failure"] = failure
        failures = int(state in ("failed", "timedOut"))
        issues = [] if fatal is None else [dict(id="config", kind="config", source="config",
                                                name="problem", message="problem", fatalInCi=fatal)]
        counts = dict(selectedTests=1, issues=len(issues), incomplete=int(state in ("notStarted", "running")),
                      requiredFailures=failures * required, optionalFailures=failures * (not required),
                      diagnosticErrors=int(bool(fatal)), junitFailures=failures * required,
                      junitErrors=len(issues) + int(state in ("error", "running")),
                      junitSkipped=int(state in ("skipped", "notStarted")) + failures * (not required))
        counts.update({key: int(key == state) for key in ("passed", "failed", "timedOut", "skipped")})
        suite = ET.Element("testsuite", tests=str(1 + len(issues)), errors=str(counts["junitErrors"]),
                           failures=str(counts["junitFailures"]), skipped=str(counts["junitSkipped"]))
        props = ET.SubElement(suite, "properties")
        for key, value in (("launchId", "abc"), ("exitCode", str(code))):
            ET.SubElement(props, "property", name="horizonqa." + key, value=value)
        xml_case = ET.SubElement(suite, "testcase", classname=case["classname"], name=name)
        if counts["junitFailures"]:
            ET.SubElement(xml_case, "failure")
        elif counts["junitSkipped"]:
            ET.SubElement(xml_case, "skipped")
        elif state in ("running", "error"):
            ET.SubElement(xml_case, "error")
        for issue in issues:
            ET.SubElement(ET.SubElement(suite, "testcase", classname="config", name="problem"), "error")
        ET.ElementTree(suite).write(junit)
        status.write_text(json.dumps(dict(schemaVersion=5, tests=[case], issues=issues, counts=counts,
            launchId="abc", status=["passed", "failed", "error"][code], exitCode=code,
            configuration=dict(mode="ci", tests=test_id), reports=dict(junit=str(junit), status=str(status)))),
            encoding="utf-8")
        return verifier.verify(directory, test_id, launch_id="abc")["exitCode"]

    def test_consistent_verdicts(self):
        for state in ("failed", "timedOut"):
            self.assertEqual(self.evidence(state, required=False), 0)
            self.assertEqual(self.evidence(state, code=1), 1)
        self.assertEqual(self.evidence(), 0)
        self.assertEqual(self.evidence(fatal=False), 0)

    def test_diagnostic_preserves_failure_verdicts(self):
        diagnostic = dict(code="ITEM_COUNT_MISMATCH", target="output_bus", position=dict(x=1, y=0, z=2),
                          item="minecraft:iron_ingot", metadata=0, expected=4, actual=0)
        failure = dict(message="Expected 4 iron ingots but found 0", type="GameTestAssertException",
                       stackTrace="GameTestAssertException: Expected 4 iron ingots but found 0", diagnostic=diagnostic)
        self.assertEqual(self.evidence("failed", code=1, failure=failure), 1)
        self.assertEqual(self.evidence("failed", required=False, failure=failure), 0)

    def test_contradictions(self):
        for state in ("failed", "timedOut", "running", "notStarted", "error"):
            with self.subTest(state=state), self.assertRaises(ValueError):
                self.evidence(state)
        for args in (dict(code=1), dict(code=2), dict(fatal=True), dict(state="failed", code=1, fatal=True)):
            with self.subTest(args=args), self.assertRaises(ValueError):
                self.evidence(**args)

    def test_wrong_method_or_row_in_both_reports(self):
        for name in ("other", "other[row.2]", "run[row.1]", "run"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                self.evidence(name=name)
        with self.assertRaises(ValueError):
            self.evidence(classname="mod:Other")
        with self.assertRaises(ValueError):
            self.evidence(name="nested.run[row.2]", test_id="mod:Suite.nested.run[row.2]")


if __name__ == "__main__":
    unittest.main()
