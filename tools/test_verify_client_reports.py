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
                 test_id="mod:Suite.run[row.2]", failure=None, selectors=None, mode=None,
                 requested_mode=None, junit_mode=None, unresolved=False):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        directory = Path(tmp.name).resolve()
        junit = directory / "TEST-horizonqa.xml"
        status = directory / "horizonqa-result.json"
        case = dict(id=test_id, classname=classname, name=name, status=state, required=required,
                    ticks=1, timeSeconds=0.05)
        if failure is not None:
            case["failure"] = failure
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
        return verifier.verify(directory, selectors, launch_id="abc", selection_mode=requested_mode)["exitCode"]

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
