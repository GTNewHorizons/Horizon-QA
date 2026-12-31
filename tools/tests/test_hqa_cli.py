"""Run the public CLI with real temporary report pairs, without requiring Gradle or Minecraft."""
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from tools.test_verify_client_reports import ReportFixture, VERIFIER, load_tool

CLI = VERIFIER.with_name("hqa")
main = load_tool(CLI)["main"]


class CliTest(ReportFixture):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name).resolve()
        self.reports_dir = self.root / "build/horizonqa"
        self.addCleanup(os.chdir, Path.cwd())
        os.chdir(self.root)

    def invoke(self, *args, code=0):
        # The wrapper inherits stderr, so give it a real file descriptor.
        with tempfile.TemporaryFile(mode="w+") as log, redirect_stderr(log), redirect_stdout(StringIO()) as out:
            status = main([*map(str, args), "--json"])
            log.seek(0)
            self.assertEqual(status, code, (log.read(), out.getvalue()))
        data = json.loads(out.getvalue())
        self.assertEqual((data["schemaVersion"], data["exitCode"]), (1, code))
        return data

    def launch(self, state="passed", code=0, required=True, name="abc", **changes):
        path = self.reports_dir / name
        path.mkdir(parents=True, exist_ok=True)
        _, selector = self.reports(state=state, required=required, code=code, directory=path)
        identity = dict(launchId="abc", reportDir=str(path))
        marker = dict(identity, projectRoot=str(self.root), completedAt=2000, version=1)
        (path / ".horizonqa-run.json").write_text(json.dumps(marker))
        launch = dict(identity, startedAt=1, tests=selector, selectionMode="prefix", preview=False,
                      runtime="client", serverTask=None, clientTask=":app:runClient17", players=[],
                      horizonQaJar=None, runtimeMods=[], prepareClientTask=None, customArguments=False,
                      exitCode=code, processExitCode=int(code != 0), timedOut=False, forcedTermination=False)
        launch.update(changes)
        (path / "launch-result.json").write_text(json.dumps(launch))
        return path

    def test_explicit_selection_and_no_implicit_eula(self):
        for args in ([], ["--all", "mod"], ["--all", "--exact"], [""], ["*"], ["--exact", "not_an_id"],
                     ["--exact", "mod:Suite.run,mod:Suite.run"], ["--exact", "mod:Suite.run[]"]):
            error = self.invoke("run", "--dry-run", "--server-task", ":runServer", *args, code=2)["error"]
            self.assertNotIn("wrapper", error)
        self.assertIn("--accept-eula", self.invoke("run", "mod", "--server-task", ":runServer", code=2)["error"])
        self.assertIn("--accept-eula", self.invoke("run", "mod", code=2)["error"])
        for flag, value in (("--game-heap", "2"), ("--horizon-qa-jar", "missing.jar"), ("--runtime-mod", "missing.jar")):
            data = self.invoke("run", "--all", "--dry-run", flag, value, code=2)
            self.assertNotIn("wrapper", data["error"])
        self.assertIn("wrapper", self.invoke("doctor", code=2)["error"])
        self.assertFalse(self.reports_dir.exists())

    @unittest.skipIf(os.name == "nt", "POSIX Gradle wrapper fixture")
    def test_gradle_task_choices_and_dry_run(self):
        wrapper = self.root / "gradlew"
        wrapper.write_text(f"""#!{sys.executable}
import json, sys
from pathlib import Path
print("Gradle logging on stdout")
assert sys.argv[-1] == ":hqaDoctor"
assert "-Porg.gradle.java.installations.auto-download=false" in sys.argv
assert "--offline" in sys.argv and "--max-workers=2" in sys.argv
path = next(arg.split("=", 1)[1] for arg in sys.argv if arg.startswith("-PhorizonQaDoctorFile="))
Path(path).write_text(json.dumps(dict(java="25", gradle="9", horizonQa=["1"],
    tasks=dict(server=[":pack:headless", ":runServer"], client=[":integrated"]),
    explicitTasks=[":pack:prepare"],
    gameJvms={{":pack:headless":dict(java=8), ":runServer":dict(error="No local game JDK"),
              ":integrated":dict(java=17), ":pack:prepare":dict(java=17)}},
    defaults=dict(server=None, client=None))))
""")
        wrapper.chmod(0o755)
        jar = self.root / "gradle/wrapper/gradle-wrapper.jar"
        jar.parent.mkdir(parents=True)
        jar.touch()
        options = ["--offline", "--workers", "2"]
        self.assertIn(":pack:headless", self.invoke("doctor", *options)["tasks"]["server"])
        run = ["run", "--dry-run", "--all", *options]
        self.assertIn("--server-task", self.invoke(*run, code=2)["error"])
        self.invoke(*run, "--server-task", ":integrated", code=2)
        self.assertIn("No local game JDK", self.invoke(*run, "--server-task", ":runServer", code=2)["error"])
        data = self.invoke(*run, "--server-task", ":pack:headless", "--game-heap", "2g")
        self.assertEqual(data["request"]["gameHeap"], "2g")
        self.assertEqual(data["request"]["serverTask"], ":pack:headless")
        self.assertEqual(data["request"]["tests"], "")
        self.assertEqual(self.invoke(*run, "--runtime", "client")["request"]["clientTask"], ":integrated")
        pack = self.invoke(*run, "--runtime", "multiplayer", "--server-task", ":pack:headless",
                           "--prepare-client-task", ":pack:prepare")["request"]
        self.assertEqual(pack["prepareClientTask"], ":pack:prepare")
        self.assertIsNone(pack["clientTask"])
        self.assertFalse(self.reports_dir.exists())

    def test_verified_results_and_exact_retries(self):
        for state, required, code in [("failed", True, 1), ("timedOut", False, 0)]:
            run = self.launch(state, code, required)
            data = self.invoke("result", run, code=code)
            self.assertEqual(data["tests"][0]["status"], state)
            self.assertEqual(data["firstFailure"]["id"], "mod:Suite.run[row.2]")
            retry = self.invoke("rerun", "--failed", "abc", "--dry-run")["request"]
            self.assertEqual(retry["clientTask"], ":app:runClient17")
            self.assertEqual(retry["selectionMode"], "exact")
            self.assertEqual(retry["tests"], "mod:Suite.run[row.2]")
        for state in ("passed", "skipped"):
            run = self.launch(state)
            self.assertEqual(self.invoke("result", run)["tests"][0]["status"], state)
            self.assertIn("Nothing launched", self.invoke("rerun", "--failed", run)["message"])

    def test_multiplayer_retains_the_original_preparation_and_rechecks_shutdown(self):
        options = dict(runtime="multiplayer", players=["Bob"], serverTask=":pack:server", clientTask=None, gameHeap="2g",
                       prepareClientTask=":pack:prepare", clientExitCodes={"Bob": 0}, runtimeMods=["pack.jar"])
        run = self.launch("failed", 1, **options)
        retry = self.invoke("rerun", "--failed", run, "--dry-run")["request"]
        for key in ("runtime", "players", "prepareClientTask", "clientTask", "serverTask", "runtimeMods", "gameHeap"):
            self.assertEqual(retry[key], options[key])
        options.update(clientExitCodes={"Bob": 1})
        run = self.launch(**options)
        status = self.invoke("result", run, code=2)
        self.assertEqual(status["tests"][0]["status"], "passed")
        self.assertIn("client", status["error"])

    def test_supervisor_and_result_use_the_same_process_verdict(self):
        for state, code, worker, expected in (("passed", 0, 0, 0), ("failed", 1, 1, 1), ("passed", 0, 1, 2)):
            path = self.launch(state, code, processExitCode=worker)
            verification = subprocess.run([sys.executable, VERIFIER, path, "--supervised"],
                                          input=(path / "launch-result.json").read_text(),
                                          text=True, capture_output=True, timeout=10)
            self.assertEqual(verification.returncode, expected, verification.stderr)
            self.assertEqual(verification.stdout.strip(), "" if expected == 2 else f"abc:{code}")
            self.invoke("result", path, code=expected)

    def test_select_all_must_be_confirmed_by_the_runtime(self):
        run = self.launch(tests="")
        self.invoke("result", run, code=2)
        path = run / "horizonqa-result.json"
        report = json.loads(path.read_text())
        report["configuration"].update(tests="", selectsAllTests=True)
        path.write_text(json.dumps(report))
        self.assertEqual(self.invoke("result", run)["selectedIds"], ["mod:Suite.run[row.2]"])

    def test_moved_expired_and_unfinished_launches_are_rejected(self):
        run = self.launch()
        marker = run / ".horizonqa-run.json"
        marker.write_text(json.dumps(dict(json.loads(marker.read_text()), projectRoot="/another/project")))
        self.invoke("result", run, code=2)
        marker.unlink()
        self.invoke("result", run, code=2)
        self.assertIn("expired", self.invoke("rerun", "--failed", "gone", code=2)["error"])

    def test_deadline_failure_retains_the_thread_dump(self):
        run = self.launch(timedOut=True, exitCode=2)
        (run / "horizonqa-result.json").unlink()
        dump = run / "threads.txt"
        dump.touch()
        data = self.invoke("result", run, code=2)
        self.assertIn("timed out", data["error"])
        self.assertIn(str(dump), data["artifacts"])

    def test_untrusted_or_failed_launch_cannot_pass(self):
        for changes in (dict(launchId="different"), dict(startedAt=10**11), dict(processExitCode=1),
                        dict(gameHeap="--init-script"), dict(players=["Bob"]), dict(serverTask=":wrong"),
                        dict(tests="mod:Other"), dict(forcedTermination=True), dict(exitCode=2),
                        dict(runtime="multiplayer", players=["Bob"], clientExitCodes={"Bob": 1}),
                        dict(clientFailure="Bob exited", exitCode=2)):
            with self.subTest(changes=changes):
                run = self.launch(**changes)
                self.invoke("result", run, code=2)
                self.invoke("rerun", "--failed", run, "--dry-run", code=2)

    def test_no_report_explains_the_nested_build_error_but_logs_cannot_set_a_verdict(self):
        run = self.launch()
        (run / "launch.log").write_text("* What went wrong:\nExecution failed\n> Use a matching HQA JAR\n\n* Try:\n")
        self.invoke("result", run)
        (run / "horizonqa-result.json").unlink()
        self.assertIn("Use a matching HQA JAR", self.invoke("result", run, code=2)["error"])

    def test_custom_build_options_cannot_be_silently_dropped_on_retry(self):
        run = self.launch("failed", 1, customArguments=True)
        self.invoke("result", run, code=1)
        self.assertIn("mod:Suite.run[row.2]", self.invoke("rerun", "--failed", run, code=2)["error"])

    def test_discovery_only_launches_on_explicit_refresh(self):
        for flags in ([], ["--accept-eula"], ["--runtime", "client"]):
            self.assertIn("--refresh", self.invoke("list", *flags, code=2)["error"])
        self.assertFalse(self.reports_dir.exists())

    def test_json_is_also_a_global_option_and_errors_are_machine_readable(self):
        result = subprocess.run([sys.executable, CLI, "--json", "run", "--unknown"], cwd=self.root,
                                text=True, capture_output=True, timeout=10)
        self.assertEqual(result.returncode, 2)
        self.assertIn("--unknown", json.loads(result.stdout)["error"])

    def test_text_result_shows_optional_failure_and_artifact_paths(self):
        run = self.launch("failed", required=False)
        result = subprocess.run([sys.executable, CLI, "result", "abc"], text=True, capture_output=True, timeout=10)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("failed mod:Suite.run[row.2] (optional)", result.stdout)
        self.assertIn("First failure mod:Suite.run[row.2]", result.stdout)
        self.assertIn(str(run / "TEST-horizonqa.xml"), result.stdout)
        self.assertIn(str(run / "horizonqa-result.json"), result.stdout)

    def test_saved_execution_catalog_and_explicit_preview_both_work_offline(self):
        run = self.launch()
        case = dict(id="mod:Suite.test", availability="available", required=True)
        snapshot = dict(schemaVersion=1, launchId="abc", runtime="client", provisional=True,
                        selectionMode="prefix", discoveryIssues=[], tests=[case], unavailable=[], selectedIds=[case["id"]])
        (run / "horizonqa-catalog.json").write_text(json.dumps(snapshot))
        data = self.invoke("describe", case["id"], "--runtime", "client")
        self.assertTrue(data["provisional"])
        self.assertEqual(data["tests"], [case])
        self.invoke("list", "--runtime", "server", code=2)
        self.invoke("list", "--from", run, "--runtime", "server", code=2)
        self.invoke("list", "--runtime", "client", "--client-task", ":other", code=2)
        self.invoke("describe", "unknown", "--from", run, code=2)
        preview = self.launch(preview=True, tests="", name="catalogs/example")
        file = preview / "horizonqa-preview.json"
        file.write_text(json.dumps(dict(snapshot, provisional=False, issues=[], exitCode=0)))
        self.assertTrue(self.invoke("list", "--from", "example")["provisional"])
        self.invoke("rerun", "--failed", preview, code=2)
        file.write_text(json.dumps(dict(snapshot, provisional=False, launchId="other", issues=[], exitCode=0)))
        self.invoke("list", "--from", preview, code=2)


if __name__ == "__main__":
    unittest.main()
