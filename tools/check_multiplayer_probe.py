"""Check process exits and evidence from the multiplayer launcher CI step."""

import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def check_run(report, probe):
    result = json.loads((report / "launch-result.json").read_text(encoding="utf-8"))
    if probe in {"direct", "shared"}:
        assert result["exitCode"] == result["processExitCode"] == 0, result
        assert not result["timedOut"] and not result["forcedTermination"], result
        assert result["clientExitCodes"] == {"Alice": 0, "Bob": 0}, result
        assert (report / "prepared-client/launch.log").is_file() == (probe == "shared")
        for player in result["clientExitCodes"]:
            assert (report / f"clients/player-{player}/launch.log").stat().st_size > 0
        status = json.loads((report / "horizonqa-result.json").read_text(encoding="utf-8"))
        case, = status["tests"]
        assert case["id"] == "horizonqaexamples:MultiplayerChestTests.chestUpdateReachesSecondClient", case
        assert case["status"] == "passed", case
        suite = ET.parse(report / "TEST-horizonqa.xml").getroot()
        test, = suite.findall("testcase")
        assert test.get("name") == case["name"] and test.get("classname") == case["classname"]
        assert suite.get("failures") == suite.get("errors") == suite.get("skipped") == "0"
        return
    assert result["exitCode"] == 2 and not result["timedOut"], result
    if probe == "prepared":
        assert result["clientFailure"].endswith("exited before multiplayer shutdown"), result
        assert 7 in result["clientExitCodes"].values(), result
        return
    if probe == "stalled":
        suite = ET.parse(report / "TEST-horizonqa.xml").getroot()
        assert suite.find("testcase[@name='pendingAtTimeout']/error[@type='CLEANUP_TIMEOUT']") is not None
        assert suite.find("testcase[@name='reusePlayers']/skipped[@type='EXECUTION_ABORTED']") is not None
        return
    if probe == "disconnect":
        assert result["clientFailure"] == "Alice disconnected: lost during preparation", result
        assert set(result["clientExitCodes"]) == {"Alice", "Bob"}, result
        assert not (report / "clients/player-Bob/client-classpath-ready").exists()
        return

    assert not result["forcedTermination"] and result["processExitCode"] == 0, result
    assert result["clientExitCodes"] == {"Alice": 1, "Bob": 0}, result
    assert result["clientFailure"] == "Alice exited with code 1", result
    suite = ET.parse(report / "TEST-horizonqa.xml").getroot()
    cases = {case.get("name"): case for case in suite.findall("testcase")}
    assert suite.get("errors") == suite.get("failures") == "0"
    assert suite.get("skipped") == "2"
    assert cases["reusePlayers"].find("skipped") is None
    for name, operation in [
        ("failedAssertion", "lastAction=horizonqaexamples:emptyChest"),
        ("pendingAtTimeout", "pendingAction=horizonqaexamples:waitForClose"),
    ]:
        assert cases[name].find("skipped") is not None
        lines = cases[name].findtext("system-out").splitlines()
        assert "Bob " + operation in lines, lines
        assert "Bob lastScreen=net.minecraft.client.gui.inventory.GuiChest" in lines, lines
        capture, = (Path(s.split("=", 1)[1]) for s in lines if s.startswith("Bob artifact="))
        assert capture.name == "final.png" and capture.stat().st_size > 0, capture


if __name__ == "__main__":
    check_run(Path(sys.argv[1]), sys.argv[2])
