"""Paired reports with matching XML and JSON, including internally contradictory verdicts."""
import json
import os
from pathlib import Path
import runpy
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET


VERIFIER = Path(os.environ.get("HQA_VERIFIER", Path(__file__).with_name("verify-client-reports.py"))).resolve()


def load_tool(script):
    """Use the script's own modules, including when CI supplies an unpacked tools ZIP."""
    with patch.object(sys, "path", [str(script.parent), *sys.path]):
        return runpy.run_path(str(script))


verify = load_tool(VERIFIER)["verify"]


class ReportFixture(unittest.TestCase):
    def reports(self, state="passed", required=True, code=0, name="run[row.2]", fatal=None, classname="mod:Suite",
                 test_id="mod:Suite.run[row.2]", selectors=None, mode=None,
                 junit_mode=None, unresolved=False, directory=None):
        if directory is None:
            tmp = tempfile.TemporaryDirectory()
            self.addCleanup(tmp.cleanup)
            directory = Path(tmp.name).resolve()
        junit = directory / "TEST-horizonqa.xml"
        status = directory / "horizonqa-result.json"
        case = dict(id=test_id, classname=classname, name=name, status=state, required=required,
                    ticks=1, timeSeconds=0.05)
        if unresolved:
            case.update(skipType="MISSING_REQUIRED_MOD", output=["unresolvedCaseFamily=true"])
        if selectors is None:
            selectors = test_id
        configuration = dict(mode="ci", tests=selectors)
        if mode is not None:
            configuration["selectionMode"] = mode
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
        if junit_mode or mode:
            ET.SubElement(props, "property", name="horizonqa.selectionMode", value=junit_mode or mode)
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
            configuration=configuration, reports=dict(junit=str(junit), status=str(status)))),
            encoding="utf-8")
        return directory, selectors


class EvidenceTest(ReportFixture):
    def evidence(self, state="passed", requested_mode=None, requested_tests=None, **kwargs):
        directory, selectors = self.reports(state=state, **kwargs)
        requested = selectors if requested_tests is None else requested_tests
        return verify(directory, requested, launch_id="abc", selection_mode=requested_mode)["exitCode"]

    def test_selection_mode_must_agree_with_request_and_both_reports(self):
        self.assertEqual(self.evidence(mode="exact", requested_mode="exact"), 0)
        self.assertEqual(self.evidence(mode="prefix", selectors="mod:Suite.run"), 0)
        for args in (dict(mode="exact"), dict(requested_mode="exact"),
                     dict(mode="exact", requested_mode="exact", junit_mode="prefix")):
            with self.subTest(args=args), self.assertRaises(ValueError):
                self.evidence(**args)

    def test_exact_selection_requires_complete_distinct_ids(self):
        case = "mod:Suite.run[row.2]"
        for selectors in ("mod:Suite.run", case + ",mod:Suite.other", case + "," + case):
            with self.subTest(selectors=selectors), self.assertRaises(ValueError):
                self.evidence(selectors=selectors, mode="exact", requested_mode="exact")
        family = dict(state="skipped", name="run", test_id="mod:Suite.run", unresolved=True)
        self.assertEqual(self.evidence(**family, selectors=case, mode="prefix"), 0)
        with self.assertRaises(ValueError):
            self.evidence(**family, selectors=case, mode="exact", requested_mode="exact")
        with self.assertRaises(ValueError):
            self.evidence(**family, mode="exact", requested_mode="exact")

    def test_manual_selection_checks_command_ids_independently_of_startup_selectors(self):
        case = "mod:Suite.run[row.2]"
        manual = dict(mode="manual", requested_mode="manual", selectors="")
        self.assertEqual(self.evidence(**manual, requested_tests=case), 0)
        self.assertEqual(self.evidence(**manual, requested_tests=case, state="failed", code=1), 1)
        self.assertEqual(self.evidence(mode="manual", requested_mode="manual", selectors="mod:Other",
                                       requested_tests=case), 0)
        for requested in ("", "mod:Suite.run", "mod:Suite.run[row.1]", case + "," + case, case + ",mod:Other.test"):
            with self.subTest(requested=requested), self.assertRaises(ValueError):
                self.evidence(**manual, requested_tests=requested)
        with self.assertRaises(ValueError):
            self.evidence(**manual, requested_tests=case, junit_mode="exact")
        with self.assertRaises(ValueError):
            self.evidence(mode="manual", requested_mode="exact", requested_tests=case)

    def test_manual_repeat_rejects_either_stale_file_even_with_the_same_id_and_launch(self):
        directory, case = self.reports(mode="manual")
        command = [sys.executable, VERIFIER, directory, "--selection-mode", "manual",
                   "--tests", case, "--launch-id", "abc", "--earliest", "100"]
        for name in ("TEST-horizonqa.xml", "horizonqa-result.json"):
            with self.subTest(name=name):
                os.utime(directory / name, (90, 90))
                result = subprocess.run(command, capture_output=True, text=True)
                self.assertEqual(result.returncode, 2)
                self.assertIn("Stale report", result.stderr)
                os.utime(directory / name, (110, 110))

    def test_consistent_verdicts(self):
        for state in ("failed", "timedOut"):
            self.assertEqual(self.evidence(state, required=False), 0)
            self.assertEqual(self.evidence(state, code=1), 1)
        self.assertEqual(self.evidence(), 0)
        self.assertEqual(self.evidence(fatal=False), 0)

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
