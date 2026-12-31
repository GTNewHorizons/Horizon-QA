"""Resolve a consumer's real RFG tasks and submit one request to the portable supervisor."""
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
import tempfile

from .reports import read_json, require

SCRIPTS = Path(__file__).resolve().parents[2] / "scripts"
TASKS = {"server": "runServerTests", "client": "runClientTests", "multiplayer": "runMultiplayerTests"}
RUNTIME_FIELDS = ("runtime", "serverTask", "clientTask", "prepareClientTask", "players", "gameHeap", "horizonQaJar", "runtimeMods")


def gradle(args):
    wrapper = Path("gradlew.bat" if os.name == "nt" else "gradlew").resolve()
    require(wrapper.is_file() and Path("gradle/wrapper/gradle-wrapper.jar").is_file(),
            "Run hqa in the project root containing the Gradle wrapper and gradle/wrapper/gradle-wrapper.jar")
    require(os.access(wrapper, os.X_OK), f"Make {wrapper} executable")
    java = Path(os.environ["JAVA_HOME"]) / "bin/java" if os.getenv("JAVA_HOME") else "java"
    require(shutil.which(str(java)), "Set JAVA_HOME to a JDK 17+ or add java to PATH")
    options = ["--offline"] if args.offline else []
    if args.workers is not None:
        require(args.workers > 0, "--workers must be positive")
        options.append(f"--max-workers={args.workers}")
    return [str(wrapper), "--console=plain", "--no-daemon", *options], options


def doctor(args):
    command, _ = gradle(args)
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory).resolve() / "project.json"
        status = subprocess.run([*command, "-q", "--no-configuration-cache", "-Porg.gradle.java.installations.auto-download=false",
                                 "-I", str(SCRIPTS / "client-test-isolation.init.gradle"),
                                 f"-PhorizonQaDoctorFile={path}", ":hqaDoctor"], stdout=sys.stderr)
        require(not status.returncode and path.is_file(),
                "Cannot inspect this Gradle project. Check the wrapper, supported JDK and dependencies in the log")
        info = read_json(path)
    info["python"] = platform.python_version()
    require(int(info["java"].split(".")[0]) >= 17, "The supervisor needs Gradle running on JDK 17 or newer")
    require(info["gameJvms"], "No runtime tasks. Check the Minecraft plugin and selected project")
    if args.command == "doctor":
        for role in info["tasks"]:
            task = getattr(args, role + "_task") or info["defaults"][role]
            if task:
                choose_task(info, role, task, args.offline)
    if not info["horizonQa"]:
        info["message"] = "No direct HQA dependency found. Check the runtime classpath or supply --runtime-mod for a pack"
    return info


def choose_task(info, role, requested, offline):
    choices = info["tasks"][role]
    task = requested or info["defaults"][role] or (choices[0] if len(choices) == 1 else None)
    options = choices + info["explicitTasks"]
    require(options, f"No {role} task found. Run hqa doctor to inspect the project")
    hint = f"Choose --{role}-task from {', '.join(options)}"
    require(task, hint)
    require(task in options, f"Unknown {role} task {task}. {hint}")
    jvm = info["gameJvms"][task]
    if offline and "error" in jvm:
        raise ValueError(jvm["error"])
    return task


def selection(values, all_tests, exact):
    require(bool(values) != all_tests and not (all_tests and exact),
            "Provide selectors or --all. Use --exact only with selectors")
    tokens = [token.strip() for value in values for token in value.split(",")]
    for token in tokens:
        require(token and "*" not in token and not token.startswith(("-", ":")) and not token.endswith(":")
                and token.count(":") <= 1, f"Invalid selector {token!r}")
        if exact:
            require(re.fullmatch(r"[a-z0-9_.-]+:[^.\[\]#:\s]+\.[^.\[\]#:\s]+(?:\[[A-Za-z0-9_.-]{1,128}\])?", token),
                    f"Expected a complete namespace:Holder.method or namespace:Holder.method[row] ID, got {token!r}")
    require(not exact or len(tokens) == len(set(tokens)), "Repeated exact test ID")
    return ",".join(tokens)


def check_eula(args, runtime):
    require(runtime == "client" or args.accept_eula or getattr(args, "dry_run", False),
            "Server runs require --accept-eula after accepting https://www.minecraft.net/eula")


def runtime(args):
    """Use explicit choices, project defaults or a unique task. Never infer a side from a task name."""
    kind = args.runtime or "server"
    check_eula(args, kind)
    require(args.game_heap is None or re.fullmatch(r"[1-9]\d*[mMgG]", args.game_heap),
            "Expected --game-heap in megabytes or gigabytes, e.g. 2g")
    for path in [args.horizon_qa_jar, *args.runtime_mod]:
        require(path is None or path.is_file() and path.suffix == ".jar", f"Expected an existing JAR, got {path}")
    server, client, prepare = args.server_task, args.client_task, getattr(args, "prepare_client_task", None)
    players = getattr(args, "players", None)
    require(not (kind == "server" and client or kind == "client" and server),
            f"Task option does not match --runtime {kind}")
    require(kind == "multiplayer" or (players is None and not prepare),
            "--players and --prepare-client-task require --runtime multiplayer")
    names = []
    if kind == "multiplayer":
        names = [name.strip() for name in (players if players is not None else "Alice,Bob").split(",")]
        require(all(re.fullmatch(r"[A-Za-z0-9_]{1,16}", name) for name in names)
                and len(set(name.lower() for name in names)) == len(names), "Use distinct Minecraft usernames")
    tasks = {"server": server, "client": client or prepare}
    roles = ("server", "client") if kind == "multiplayer" else (kind,)
    if getattr(args, "dry_run", False) or any(not tasks[role] for role in roles):
        info = doctor(args)
        for role in roles:
            tasks[role] = choose_task(info, role, tasks[role], args.offline)
    return dict(runtime=kind, serverTask=tasks["server"], clientTask=None if prepare else tasks["client"],
                prepareClientTask=prepare, players=names, gameHeap=args.game_heap,
                horizonQaJar=str(args.horizon_qa_jar.resolve()) if args.horizon_qa_jar else None,
                runtimeMods=[str(path.resolve()) for path in args.runtime_mod])


def launch(args, request, identity, directory):
    command, options = gradle(args)
    command += ["-p", str(SCRIPTS / "client-tests"), TASKS[request["runtime"]],
                "--project-root", str(Path.cwd()), "--report-dir", str(directory), "--python", sys.executable,
                f"-PhorizonQaLaunchId={identity}", "--selection-mode", request["selectionMode"]]
    for name, flag in (("serverTask", "--server-task"), ("clientTask", "--client-task"),
                       ("prepareClientTask", "--prepare-client-task")):
        task = request[name]
        if task:
            require(re.fullmatch(r"(?::[\w.-]+)+", task), f"Expected an absolute Gradle task path, got {task}")
            command += [flag, task]
    if request["players"]:
        command += ["--players", ",".join(request["players"])]
    if request["gameHeap"]:
        command += ["--game-heap", request["gameHeap"]]
    if request["horizonQaJar"]:
        command += ["--horizon-qa-jar", request["horizonQaJar"]]
    for mod in request["runtimeMods"]:
        command += ["--runtime-mod", mod]
    command += ["--tests", request["tests"]] if request["tests"] else ["--all-tests"]
    if request["preview"]:
        command.append("--preview")
    if args.accept_eula:
        command.append("--accept-eula")
    command += ["--gradle-argument=" + option for option in options]
    return subprocess.run(command, stdout=sys.stderr).returncode
