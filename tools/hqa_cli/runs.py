"""Read completed launches and locate reusable, project-local discovery snapshots."""
from pathlib import Path
import uuid
import xml.etree.ElementTree as ET

from . import project
from .reports import catalog, read_json, require, verify_launch

RUNS = Path("build/horizonqa")
CATALOGS = RUNS / "catalogs"


def resolve(reference):
    path = Path(reference)
    if not path.is_absolute() and len(path.parts) == 1:
        path = (CATALOGS if (CATALOGS / path).is_dir() else RUNS) / path
    require(not path.is_symlink() and path.is_dir(), f"Unknown or expired run {reference}. Check the project and retention")
    return path.resolve()


def metadata(path):
    launch = read_json(path / "launch-result.json")
    marker = read_json(path / ".horizonqa-run.json")
    require(type(marker.get("version")) is int and marker["version"] == 1 and marker.get("projectRoot") == str(Path.cwd())
            and marker.get("reportDir") == launch.get("reportDir") == str(path)
            and marker.get("launchId") == launch.get("launchId") and isinstance(launch.get("launchId"), str)
            and launch["launchId"] and type(marker.get("completedAt")) is int, "Mismatched launch identity or project")
    require(type(launch.get("exitCode")) is int and launch["exitCode"] in (0, 1, 2), "Invalid launch exit code")
    return launch, marker["completedAt"]


def artifacts(path):
    files = [p for p in path.iterdir() if p.suffix in (".log", ".txt", ".xml", ".json") and not p.name.startswith(".")]
    files.extend(path.glob("clients/player-*/launch.log"))
    files.extend(path.glob("clients/player-*/diagnostics/crash-reports/*"))
    files.extend(path.glob("diagnostics/crash-reports/*"))
    files.append(path / "prepared-client/launch.log")
    for folder in [path / "artifacts", *path.glob("multiplayer/player-*/artifacts")]:
        if not folder.is_symlink() and folder.resolve().is_relative_to(path):
            files.extend(folder.rglob("*"))
    return [str(p) for p in sorted(files) if not p.is_symlink() and p.is_file() and p.resolve().is_relative_to(path)]


def gradle_diagnostic(path):
    """Include the nested build's error as context. Only verified evidence determines the exit code."""
    log = path / "launch.log"
    if not log.is_file() or log.is_symlink():
        return None
    with log.open("rb") as stream:
        stream.seek(max(0, log.stat().st_size - 32768))
        tail = stream.read(32768).decode("utf-8", errors="replace")
    _, marker, detail = tail.rpartition("* What went wrong:")
    if marker:
        lines = detail.strip().splitlines()
        for line in lines:
            if not line or line.startswith("* "):
                break
            if line.startswith("> "):
                return line[2:1026]
        if lines:
            return lines[0][:1024]
    return None


def read_run(path, *, expected=None, identity=None):
    launch, completed = metadata(path)
    if identity:
        require(launch["launchId"] == identity and all(launch.get(k) == v for k, v in expected.items()),
                "Launch identity or settings differ from the request")
    result = dict(runId=launch["launchId"], reportDir=str(path), runtime=launch.get("runtime"),
                  artifacts=artifacts(path), completedAt=completed, exitCode=2)
    try:
        data, problem = verify_launch(path, launch)
    except (ValueError, KeyError, TypeError, OSError, ET.ParseError) as error:
        detail = launch.get("launchError") or launch.get("clientFailure") or launch.get("storageError")
        if launch.get("timedOut"):
            detail = "Launch timed out"
        report = "horizonqa-preview.json" if launch.get("preview") else "horizonqa-result.json"
        if not detail and not (path / report).exists():
            detail = gradle_diagnostic(path)
        result["error"] = detail or f"{error}. Check launch.log and verification.log"
        return launch, result
    result.update(selectedIds=[test["id"] for test in data["tests"]], issues=data["issues"])
    if launch["preview"]:
        result.update(tests=data["tests"], unavailable=data["unavailable"], discoveryIssues=data["discoveryIssues"],
                      provisional=identity is None)
    else:
        result["tests"] = [{k: case[k] for k in ("id", "status", "required", "ticks", "skipReason") if k in case}
                           for case in data["tests"]]
        for case in data["tests"]:
            if case["status"] in ("failed", "timedOut", "error"):
                failure = case.get("failure", {})
                result["firstFailure"] = dict(id=case["id"], message=failure.get("message") or case["status"])
                break
    if problem or launch["exitCode"] != data["exitCode"]:
        result["error"] = problem or "Final launch status disagrees with reports. Check verification.log"
    else:
        result["exitCode"] = data["exitCode"]
        if result["exitCode"] == 2:
            result["error"] = next((issue["message"] for issue in data["issues"] if issue["fatalInCi"]),
                                   "Incomplete execution. Check the individual cases")
    return launch, result


def start(args, request):
    parent = CATALOGS if request["preview"] else RUNS
    if getattr(args, "dry_run", False):
        return dict(request=request, dryRun=True, exitCode=0, reportDir=str(parent.resolve() / "<run-id>"))
    identity = str(uuid.uuid4())
    path = (parent / identity).resolve()
    status = project.launch(args, request, identity, path)
    if not (path / ".horizonqa-run.json").is_file():
        return dict(runId=identity, reportDir=str(path), exitCode=2, artifacts=artifacts(path) if path.is_dir() else [],
                    error="Supervisor did not complete. Check the Gradle log and run hqa doctor")
    _, result = read_run(path, expected=request, identity=identity)
    if status != int(result["exitCode"] != 0) and not result.get("error"):
        result.update(exitCode=2, error="Gradle exit disagrees with the verified launch")
    return result


def retry(args):
    launch, result = read_run(resolve(args.failed))
    if result["exitCode"] == 2:
        return result
    require(not launch["preview"], "Choose an execution run, not a discovery preview")
    failed = [test["id"] for test in result["tests"] if test["status"] in ("failed", "timedOut")]
    if not failed:
        return dict(exitCode=0, message="No failed or timed-out tests. Nothing launched.")
    require(launch.get("customArguments") is False,
            "This run used custom Gradle arguments. Repeat it with the original launcher options and exact IDs: "
            + ", ".join(failed))
    request = {key: launch.get(key) for key in project.RUNTIME_FIELDS}
    for key in ("serverTask", "clientTask", "prepareClientTask"):
        if request[key] and not request[key].startswith(":"):
            request[key] = ":" + request[key]
    project.check_eula(args, request["runtime"])
    request.update(tests=project.selection(failed, False, True), selectionMode="exact", preview=False)
    return start(args, request)


def latest_catalog(args):
    """Match only the requested runtime. Never infer which of two different classpaths the caller meant."""
    candidates = {}
    for parent in (RUNS, CATALOGS):
        if not parent.is_dir():
            continue
        for path in parent.iterdir():
            if path.is_symlink() or not (path / ".horizonqa-run.json").is_file():
                continue
            try:
                launch, completed = metadata(path.resolve())
                if (launch["exitCode"] == 2 or launch["runtime"] != (args.runtime or "server")
                        or launch.get("customArguments") or launch["runtimeMods"] != [str(p.resolve()) for p in args.runtime_mod]
                        or launch["horizonQaJar"] != (str(args.horizon_qa_jar.resolve()) if args.horizon_qa_jar else None)):
                    continue
                task = launch[launch["runtime"] + "Task"]
                if (args.client_task or args.server_task) not in (None, task):
                    continue
                if not (path / ("horizonqa-preview.json" if launch["preview"] else "horizonqa-catalog.json")).is_file():
                    continue
                if task not in candidates or completed > candidates[task][0]:
                    candidates[task] = (completed, path.resolve())
            except (OSError, KeyError, ValueError, TypeError):
                continue
    require(len(candidates) <= 1, "Several catalogs match. Choose a runtime task or --from RUN")
    return next(iter(candidates.values()))[1] if candidates else None


def lookup(args):
    if args.catalog:
        require(not (args.runtime or args.server_task or args.client_task or args.horizon_qa_jar
                     or args.runtime_mod or args.accept_eula or args.game_heap), "--from uses the saved runtime. Omit launch options")
        path = resolve(args.catalog)
    else:
        require(not ((args.runtime == "client" and args.server_task) or (args.runtime != "client" and args.client_task)),
                "Choose the task for the requested runtime")
        path = None if args.refresh else latest_catalog(args)
    if path:
        launch, result = read_run(path)
        if result["exitCode"] == 2:
            return result
        data = result if launch["preview"] else catalog(path, launch)
        result = dict(runId=result["runId"], reportDir=str(path), completedAt=result["completedAt"], runtime=data["runtime"],
                      tests=data["tests"], unavailable=data["unavailable"], selectedIds=data["selectedIds"],
                      discoveryIssues=data["discoveryIssues"], provisional=True, exitCode=0)
    else:
        require(args.refresh, "No saved catalog. Run hqa list --refresh with your runtime options")
        request = project.runtime(args)
        request.update(tests="", selectionMode="prefix", preview=True)
        result = start(args, request)
    if args.command == "describe" and result["exitCode"] == 0:
        for field in ("tests", "unavailable"):
            result[field] = [case for case in result[field] if case["id"] == args.id]
        result["selectedIds"] = [case["id"] for case in result["tests"]]
        if not result["tests"] and not result["unavailable"]:
            result.update(exitCode=2, error=f"Unknown test ID {args.id}. Check the runtime or refresh with hqa list --refresh")
    return result
