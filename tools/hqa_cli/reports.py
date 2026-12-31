"""Validate runtime evidence and reconcile the supervisor's process observations."""
import json
import math
from pathlib import Path
import re
import xml.etree.ElementTree as ET


def require(condition, message):
    if not condition:
        raise ValueError(message)


def check_file(path, earliest):
    require(path.is_file() and not path.is_symlink(), f"Missing or unsafe file: {path}")
    require(path.stat().st_mtime >= earliest, f"Stale report: {path}")


def read_json(path, earliest=0):
    check_file(path, earliest)
    data = json.loads(path.read_text(encoding="utf-8"))
    require(isinstance(data, dict), f"Invalid JSON object: {path}")
    return data


def verify(directory, selectors, earliest=0, launch_id=None, selection_mode=None, all_tests=False):
    directory = Path(directory).resolve()
    status = directory / "horizonqa-result.json"
    junit = directory / "TEST-horizonqa.xml"
    result = read_json(status, earliest)
    check_file(junit, earliest)
    require(type(result.get("schemaVersion")) is int and result["schemaVersion"] == 5, "unsupported status schema")
    tests, issues, counts = result.get("tests"), result.get("issues"), result.get("counts")
    require(type(tests) is list and type(issues) is list and type(counts) is dict, "missing tests/issues/counts")
    require(all(type(test) is dict for test in tests), "malformed cases")
    require(all(type(issue) is dict and type(issue.get("fatalInCi")) is bool
        and all(type(issue.get(name)) is str and issue[name] for name in ("id", "kind", "source", "name", "message"))
        for issue in issues), "malformed issues")
    ids = [test.get("id") for test in tests]
    require(all(type(value) is str and value for value in ids) and len(ids) == len(set(ids)), "missing/duplicate case ids")
    allowed = {"passed", "failed", "timedOut", "skipped", "error", "notStarted", "running"}
    require(all(test.get("status") in allowed and type(test.get("required")) is bool for test in tests), "invalid case status/required")
    require(all(all(type(test.get(name)) is str and test[name] for name in ("classname", "name"))
        and type(test.get("ticks")) is int and test["ticks"] >= 0
        and type(test.get("timeSeconds")) in (int, float) and 0 <= test["timeSeconds"] <= 1e12
        and math.isfinite(test["timeSeconds"]) and type(test.get("output", [])) is list
        and all(type(line) is str for line in test.get("output", []))
        and isinstance(test.get("skipReason", ""), str) and isinstance(test.get("failure", {}), dict)
        and isinstance(test.get("failure", {}).get("message", ""), str) for test in tests), "missing/invalid case metadata")
    require(all(":" in value and value.count(":") == 1 and all(value.split(":")) for value in ids), "invalid case id")
    for test in tests:
        # Split the base ID before the row suffix, which may itself contain dots.
        name = test["name"]
        require(re.fullmatch(r"[^.\[\]#:]+(?:\[[A-Za-z0-9_.-]{1,128}\])?", name)
                and test["id"] == test["classname"] + "." + name
                and re.fullmatch(r"[a-z0-9_.-]+:[^.\[\]#:]+", test["classname"]),
                f"case ID does not match class and method: {test['id']}")
    failures = lambda test: test["status"] in {"failed", "timedOut"}
    tally = {"selectedTests": len(tests), "issues": len(issues)}
    for name, state in (("passed", "passed"), ("failed", "failed"), ("timedOut", "timedOut"), ("skipped", "skipped")):
        tally[name] = sum(test["status"] == state for test in tests)
    tally["incomplete"] = sum(test["status"] in {"notStarted", "running"} for test in tests)
    tally["requiredFailures"] = sum(failures(test) and test["required"] for test in tests)
    tally["optionalFailures"] = sum(failures(test) and not test["required"] for test in tests)
    tally["diagnosticErrors"] = sum(issue["fatalInCi"] for issue in issues)
    tally["junitFailures"] = tally["requiredFailures"]
    tally["junitErrors"] = len(issues) + sum(test["status"] in {"error", "running"} for test in tests)
    tally["junitSkipped"] = tally["optionalFailures"] + tally["skipped"] + sum(test["status"] == "notStarted" for test in tests)
    require(all(type(counts.get(name)) is int and counts[name] == number for name, number in tally.items()), "inconsistent status counts")
    code = result.get("exitCode")
    require(type(code) is int and code in (0, 1, 2), "invalid exit code")
    require(result.get("status") == {0: "passed", 1: "failed", 2: "error"}[code], "incorrect run status")
    infrastructure = tally["diagnosticErrors"] or tally["incomplete"] or any(t["status"] == "error" for t in tests)
    expected_code = 2 if infrastructure else 1 if tally["requiredFailures"] else 0
    require(code == expected_code, "exit code contradicts the reported cases or fatal issues")
    report_id = result.get("launchId")
    if report_id is not None or launch_id is not None:
        require(type(report_id) is str and report_id and (launch_id is None or launch_id == report_id), "incorrect JSON launch ID")
    configuration = result.get("configuration", {})
    require(type(configuration) is dict, "malformed configuration")
    require(configuration.get("mode") == "ci", "expected reported CI mode")
    # Older schema-5 producers omitted the mode in both reports and always used prefix matching.
    mode = configuration.get("selectionMode", "prefix")
    require(mode in ("prefix", "exact", "manual"), "invalid selection mode")
    if selectors or selection_mode is not None:
        require(mode == (selection_mode or "prefix"), "report used a different selection mode")
    if mode == "exact" or selection_mode == "manual":
        require(selectors, f"{mode} verification requires --tests")
    if all_tests:
        require(not selectors and configuration.get("selectsAllTests") is True
                and not configuration.get("tests"), "expected all tests")
    allow_empty = configuration.get("allowNoTests") is True and configuration.get("selectsAllTests") is True
    require(tests or code == 2 or allow_empty, "empty execution cannot establish success")
    if selectors:
        # A command selects its own cases. configuration.tests still describes the JVM's startup flags.
        if mode != "manual":
            require(configuration.get("tests") == selectors, "report used a different selector")
        tokens = [token.strip() for token in selectors.split(",")]
        require(all(token and "*" not in token for token in tokens), "invalid requested selector")
        if mode in ("exact", "manual"):
            requested = set(tokens)
            require(len(requested) == len(tokens), "duplicate exact selector")
            require(set(ids) <= requested, "unexpected exact case")
            require(code == 2 or set(ids) == requested, "missing exact case")
            require(all("unresolvedCaseFamily=true" not in test.get("output", []) for test in tests),
                    "unresolved case family in exact selection")
        else:
            if code != 2:
                for token in tokens:
                    require(any(matches(test, token) for test in tests), f"unexecuted selector: {token}")
            require(all(any(matches(test, token) for token in tokens) for test in tests), "unexpected selected cases")
    reports = result.get("reports", {})
    require(type(reports) is dict and all(type(reports.get(name)) is str for name in ("junit", "status")), "malformed report paths")
    require(Path(reports.get("junit", "")).resolve() == junit and Path(reports.get("status", "")).resolve() == status, "report paths do not match invocation")
    root = ET.parse(junit).getroot()
    modes = [p.get("value") for p in root.findall("./properties/property[@name='horizonqa.selectionMode']")]
    require(modes == ([mode] if "selectionMode" in configuration else []), "JUnit selection mode differs from JSON")
    junit_ids = [p.get("value") for p in root.findall("./properties/property[@name='horizonqa.launchId']")]
    require(junit_ids == ([] if report_id is None else [report_id]), "JUnit launch ID differs from JSON")
    if report_id is not None:
        codes = [p.get("value") for p in root.findall("./properties/property[@name='horizonqa.exitCode']")]
        require(codes == [str(code)], "JUnit exit code differs from JSON")
    cases = root.findall("testcase")
    require(root.tag == "testsuite" and len(cases) == len(tests) + len(issues), "incomplete JUnit suite")
    for attribute, number in (("tests", len(cases)), ("failures", tally["junitFailures"]), ("errors", tally["junitErrors"]), ("skipped", tally["junitSkipped"])):
        require(root.get(attribute) == str(number), f"inconsistent JUnit {attribute}")
    expected_cases = []
    for test in tests:
        state = test["status"]
        outcome = "failure" if failures(test) and test["required"] else "error" if state in {"error", "running"} else "skipped" if failures(test) or state in {"skipped", "notStarted"} else None
        expected_cases.append((test.get("classname"), test.get("name"), outcome))
    expected_cases.extend((issue.get("source"), issue.get("name"), "error") for issue in issues)
    observed = []
    for case in cases:
        outcomes = [tag for tag in ("failure", "error", "skipped") if case.find(tag) is not None]
        require(len(outcomes) <= 1, "JUnit case has contradictory outcomes")
        observed.append((case.get("classname"), case.get("name"), outcomes[0] if outcomes else None))
    require(observed == expected_cases, "JUnit cases/outcomes differ from JSON")
    return result


def matches(test, selector):
    test_id = test["id"]
    if ":" in selector:
        return test_id.startswith(selector) or (
            test["status"] == "skipped" and test.get("skipType") == "MISSING_REQUIRED_MOD"
            and "unresolvedCaseFamily=true" in test.get("output", []) and selector.startswith(test_id + "["))
    namespace, holder = test_id.split(":", 1)
    holders = [line[len("holderClass="):] for line in test.get("output", []) if line.startswith("holderClass=")]
    return selector == namespace or holder.startswith(selector + ".") or any(
        selector == name or selector == name.replace("$", ".") for name in holders)


def catalog(directory, launch):
    """Check a live preview or a discovery snapshot, never a test verdict."""
    preview = launch["preview"]
    path = directory / ("horizonqa-preview.json" if preview else "horizonqa-catalog.json")
    data = read_json(path, launch["startedAt"])
    runtime = "client" if launch["runtime"] == "client" else "server"
    require(type(data.get("schemaVersion")) is int and data["schemaVersion"] == 1
            and data.get("runtime") == runtime and data.get("provisional") is (not preview)
            and data.get("selectionMode") == "prefix", "Invalid runtime catalog")
    require(data.get("launchId") == launch["launchId"], "Catalog belongs to a different launch")
    require(all(isinstance(data.get(key), list) for key in ("tests", "unavailable", "discoveryIssues")),
            "Incomplete runtime catalog")
    for key, states in (("tests", ("available", "skipped")), ("unavailable", ("unavailable",))):
        require(all(isinstance(case, dict) and isinstance(case.get("id"), str) and case["id"]
                    and isinstance(case.get("reason", ""), str)
                    and type(case.get("required")) is bool and case.get("availability") in states
                    for case in data[key]), f"Invalid catalog {key}")
    ids = [case["id"] for case in data["tests"]]
    all_ids = ids + [case["id"] for case in data["unavailable"]]
    require(ids == data.get("selectedIds") and len(set(all_ids)) == len(all_ids), "Inconsistent catalog IDs")
    require(all(isinstance(issue, dict) and isinstance(issue.get("kind"), str) and isinstance(issue.get("message"), str)
                for issue in data["discoveryIssues"]), "Invalid discovery issues")
    if preview:
        require(type(data.get("exitCode")) is int and data["exitCode"] in (0, 2)
                and isinstance(data.get("issues"), list) and (ids or data["exitCode"] == 2),
                "Incomplete preview")
        require(all(isinstance(issue, dict) and type(issue.get("fatalInCi")) is bool and isinstance(issue.get("message"), str)
                    for issue in data["issues"]) and
                (data["exitCode"] == 2) == any(issue["fatalInCi"] for issue in data["issues"]), "Invalid preview issues")
    return data


def process_problem(launch, report_code):
    """The game runs in a nested Gradle build, which collapses both HQA failures to exit 1."""
    for key in ("launchError", "storageError", "clientFailure"):
        if launch.get(key):
            return launch[key]
    if launch.get("timedOut") is not False:
        return "Launch timed out or has no timeout status"
    if launch.get("forcedTermination") is not False:
        return "Missing or unclean process shutdown"
    if launch["runtime"] == "multiplayer":
        players, codes = launch.get("players"), launch.get("clientExitCodes")
        if not (isinstance(players, list) and players and isinstance(codes, dict)
                and sorted(codes) == sorted(players) and all(type(c) is int and c == 0 for c in codes.values())):
            return "Missing or failed multiplayer client"
    elif launch.get("players") or launch.get("clientExitCodes"):
        return "Unexpected multiplayer evidence"
    worker = launch.get("processExitCode")
    if type(worker) is not int or worker != int(report_code != 0):
        return f"Gradle process exit {worker} disagrees with report exit {report_code}"
    return None


def verify_launch(directory, launch):
    """Use exactly the same evidence rules during supervision and later in hqa result."""
    require(isinstance(launch, dict) and launch.get("reportDir") == str(directory)
            and isinstance(launch.get("launchId"), str) and launch["launchId"]
            and launch.get("runtime") in ("server", "client", "multiplayer")
            and type(launch.get("preview")) is bool and isinstance(launch.get("tests"), str)
            and launch.get("selectionMode") in ("exact", "prefix")
            and type(launch.get("startedAt")) in (int, float) and launch["startedAt"] > 0
            and all(isinstance(launch.get(key), str) or launch.get(key) is None
                    for key in ("launchError", "storageError", "clientFailure", "horizonQaJar"))
            and type(launch.get("customArguments")) is bool
            and (launch.get("gameHeap") is None or re.fullmatch(r"[1-9]\d*[mMgG]", launch["gameHeap"]))
            and all(type(launch.get(key)) is list and all(isinstance(item, str) and item for item in launch[key])
                    for key in ("runtimeMods", "players")),
            "Missing or invalid launch details. Use a run from matching Horizon-QA tools")
    server, client, prepare = (launch.get(key) for key in ("serverTask", "clientTask", "prepareClientTask"))
    runtime = launch["runtime"]
    require(all(task is None or isinstance(task, str) and task for task in (server, client, prepare))
            and bool(server) == (runtime != "client") and bool(client or prepare) == (runtime != "server")
            and (not prepare or runtime == "multiplayer" and not client)
            and bool(launch["players"]) == (runtime == "multiplayer"), "Inconsistent runtime tasks or players")
    if launch["preview"]:
        require(not launch["tests"] and launch["selectionMode"] == "prefix" and launch["runtime"] != "multiplayer",
                "Expected a full server or client preview")
        data = catalog(directory, launch)
    else:
        data = verify(directory, launch["tests"], launch["startedAt"], launch["launchId"],
                      launch["selectionMode"], all_tests=not launch["tests"])
        world = data["configuration"].get("world")
        if world is not None:
            require(world == ("normal" if runtime == "client" else "void"), "World does not match launch runtime")
    return data, process_problem(launch, data["exitCode"])
