"""Opt-in integration test. Each comparison boots the examples server twice."""

import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[4]
GRADLE = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
SMELTING = "horizonqaexamples:GTNHExampleTests.testTitaniumSmelting"
VOLTAGE = "horizonqaexamples:ParameterizedTests.voltageTierHasPositiveEu"
UNRESOLVED = "horizonqaexamples:MissingModGatedTests.rowsRequireMod"


class SelectionPreviewTest(unittest.TestCase):
    def compare(self, selectors, expected, *, exact=True, issue=None):
        (ROOT / "build").mkdir(exist_ok=True)
        directory = Path(tempfile.mkdtemp(prefix="selection-", dir=ROOT / "build"))
        print(f"{selectors} -> {directory}", flush=True)
        command = [
            str(GRADLE), ":examples:runServer", "--mcJvmArgs=-Dhorizonqa.mode=ci",
            f"--mcJvmArgs=-Dhorizonqa.tests={selectors}",
            f"--mcJvmArgs=-Dhorizonqa.reportDir={directory}",
        ]
        if exact:
            command.append("--mcJvmArgs=-Dhorizonqa.selectionMode=exact")
        if issue:
            command.append("--mcJvmArgs=-Dhorizonqa.allowNoTests=true")

        def launch(name, *extra):
            log = directory / (name + ".log")
            with log.open("wb") as output:
                result = subprocess.run([*command, *extra], cwd=ROOT, stdout=output,
                                        stderr=subprocess.STDOUT, timeout=600)
            if issue:
                self.assertNotEqual(result.returncode, 0, log)
                self.assertRegex(log.read_bytes(), rb"non-zero exit value 2\b", log)
            else:
                self.assertEqual(result.returncode, 0, log)

        launch("execution")
        status = directory / "horizonqa-result.json"
        junit = directory / "TEST-horizonqa.xml"
        original = status.read_bytes(), junit.read_bytes()
        execution = json.loads(original[0])
        target = directory / "horizonqa-preview.json"
        self.assertFalse(target.exists())
        launch("preview", "--mcJvmArgs=-Dhorizonqa.preview=true")
        self.assertEqual(original, (status.read_bytes(), junit.read_bytes()))
        preview = json.loads(target.read_bytes())
        mode = "exact" if exact else "prefix"
        self.assertEqual(execution["configuration"]["tests"], selectors)
        self.assertEqual(execution["configuration"]["selectionMode"], mode)
        self.assertEqual(preview["selectionMode"], mode)
        for report in execution, preview:
            self.assertEqual(report["exitCode"], 2 if issue else 0)
            self.assertEqual([entry["kind"] for entry in report["issues"]], [issue] if issue else [])
        executed = [case["id"] for case in execution["tests"]]
        self.assertCountEqual(executed, expected)
        self.assertEqual(execution["counts"]["passed"], len(expected))
        self.assertCountEqual(preview["selectedIds"], executed)

    def test_smelting(self):
        self.compare(SMELTING, [SMELTING])
        self.compare(SMELTING, [SMELTING, SMELTING + "Imperative"], exact=False)

    def test_voltage(self):
        self.compare(VOLTAGE + "[lv]", [VOLTAGE + "[lv]"])

    def test_rejected_selections(self):
        for extra, issue in [
            (VOLTAGE + "[unknown]", "UNMATCHED_SELECTOR"),
            (SMELTING, "DUPLICATE_SELECTOR"),
            (UNRESOLVED, "UNRESOLVED_TEST_SELECTION"),
        ]:
            with self.subTest(extra=extra):
                self.compare(SMELTING + "," + extra, [], issue=issue)


if __name__ == "__main__":
    unittest.main()
